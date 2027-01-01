package ch.urinet.archiv.verarbeitung.adapter.out.ocr;

import ch.urinet.archiv.verarbeitung.domain.OcrEingabe;
import ch.urinet.archiv.verarbeitung.domain.OcrErgebnis;
import ch.urinet.archiv.verarbeitung.domain.OcrFehlgeschlagen;
import ch.urinet.archiv.verarbeitung.domain.OcrQuelle;
import ch.urinet.archiv.verarbeitung.domain.PdfaFehlt;
import ch.urinet.archiv.verarbeitung.domain.Quelltyp;
import ch.urinet.archiv.wissen.domain.WissenVertraulichkeitsvermerk;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDDocumentNameDictionary;
import org.apache.pdfbox.pdmodel.PDEmbeddedFilesNameTreeNode;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.common.filespecification.PDComplexFileSpecification;
import org.apache.pdfbox.pdmodel.common.filespecification.PDEmbeddedFile;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageTypeSpecifier;
import javax.imageio.metadata.IIOMetadataNode;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import java.util.zip.CRC32;
import java.util.zip.DeflaterOutputStream;

import static ch.urinet.archiv.verarbeitung.adapter.out.ocr.OcrTestdateien.seite;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * OCR-Adapter gegen den Werkzeug-Dienst-Container; PDF/A-Prüfung mit
 * veraPDF. Nachweis auf Adapterebene für Req 5.1, 5.2, 5.8, 5.9 und 5.10 (Teil a von Aufgabe 2.6; Status und Handler
 * folgen in Teil b).
 */
class OcrMyPdfAdapterTest {

    private static final Path BASIS = Path.of("target/ocr-arbeit/adapter").toAbsolutePath();
    private static final Path HEIC_PIXEL_PROBE = Path.of("target/ocr-arbeit/heic-pixel-probe").toAbsolutePath();
    private static final Pattern HEIF_BILD =
            Pattern.compile("(?m)^image:\\s*(\\d+)x(\\d+)\\s+\\(id=\\d+\\)");
    private static String dienstAdresse;
    private static WerkzeugTestDienst testDienst;
    private static long heicPixel;

    private final List<Befehl> befehle = Collections.synchronizedList(new ArrayList<>());
    private OcrMyPdfAdapter adapter;

    @BeforeAll
    static void imageBauen() throws Exception {
        testDienst = WerkzeugTestDienst.starten(BASIS);
        dienstAdresse = testDienst.adresse().toString();
        heicPixel = heicPixelAusTestdatei();
    }

    @AfterAll
    static void dienstBeenden() throws Exception {
        if (testDienst != null) {
            testDienst.close();
        }
    }

    @BeforeEach
    void anlegen() {
        var einstellungen = new OcrEinstellungen(Duration.ofMinutes(5), 1, BASIS,
                Optional.of(URI.create(dienstAdresse)), "/usr/bin:/bin");
        var starter = new Werkzeugstarter(einstellungen, Clock.systemUTC()) {
            @Override
            Lauf ausfuehren(Befehl befehl, Path laufverzeichnis, Instant frist) throws InterruptedException {
                befehle.add(befehl);
                return super.ausfuehren(befehl, laufverzeichnis, frist);
            }
        };
        adapter = new OcrMyPdfAdapter(einstellungen, starter, Clock.systemUTC());
    }

    @Test
    void verarbeitungFunktioniertNebenThreadsDerselbenUid() throws Exception {
        try (AutoCloseable nebenlast = WerkzeugTestDienst.nebenThreadsStarten()) {
            var einstellungen = new OcrEinstellungen(Duration.ofSeconds(60), 1, BASIS,
                    Optional.of(URI.create(dienstAdresse)), "/usr/bin:/bin");
            adapter = new OcrMyPdfAdapter(einstellungen, new Werkzeugstarter(einstellungen, Clock.systemUTC()),
                    Clock.systemUTC());
            assertThat(verarbeiten(OcrEingabe.von(quelle(Quelltyp.HEIC, OcrTestdateien.heic()))).pdfa).isTrue();
            assertThat(verarbeiten(OcrEingabe.von(quelle(Quelltyp.JPEG,
                    OcrTestdateien.jpeg(seite(0, "Synthetische Testseite", "Testinhalt neutral"))))).pdfa).isTrue();
        }
    }

    @Test
    void schiefesFotoWirdZuDurchsuchbaremPdfa() throws Exception {
        byte[] foto = OcrTestdateien.jpeg(seite(3, "Testbeleg Fotografie", "Rechnung Nummer 4711", "Betrag CHF 99.00"));

        Pruefung p = verarbeiten(OcrEingabe.von(quelle(Quelltyp.JPEG, foto)));

        assertThat(p.pdfa).isTrue();
        assertThat(p.ergebnis.ocrAusgefuehrt()).isTrue();
        assertThat(p.ergebnis.volltext()).contains("Rechnung").contains("4711");
        assertThat(p.ergebnis.vorschaubilder()).hasSize(1);
        assertThat(befehle).extracting(Befehl::programm).containsExactly("pruefe-bild", "img2pdf", "pdfinfo", "pdfinfo",
                "pdfimages", "ocrmypdf", "pdftotext", "pdfinfo", "pdfinfo", "pdftoppm");
        assertThat(ocrmypdf().argumente()).contains("--rotate-pages", "--deskew", "deu+eng", "pdfa-2")
                .containsSubsequence("--max-image-mpixels", "36", "--oversample", "10").doesNotContain("--skip-text");
    }

    @Test
    void heicWirdUeberJpegZuPdfa() throws Exception {
        Pruefung p = verarbeiten(OcrEingabe.von(quelle(Quelltyp.HEIC, OcrTestdateien.heic())));

        assertThat(p.pdfa).isTrue();
        assertThat(p.ergebnis.volltext()).contains("Quittung");
        assertThat(befehle).extracting(Befehl::programm)
                .startsWith("heif-info", "heif-convert", "pruefe-bild", "img2pdf", "pdfinfo", "pdfinfo", "pdfimages",
                        "ocrmypdf");
    }

    @Test
    void mehrseitigesPdfBehaeltSeitentrennerUndVorschauJeSeite() throws Exception {
        byte[] pdf = OcrTestdateien.bildPdf(List.of(seite(0, "Erste Seite Alpha"), seite(0, "Zweite Seite Beta"),
                seite(0, "Dritte Seite Gamma")));

        Pruefung p = verarbeiten(OcrEingabe.von(quelle(Quelltyp.PDF, pdf)));

        assertThat(p.pdfa).isTrue();
        String[] seiten = p.ergebnis.volltext().split("\f");
        assertThat(seiten).hasSizeGreaterThanOrEqualTo(3);
        assertThat(seiten[0]).contains("Alpha");
        assertThat(seiten[1]).contains("Beta");
        assertThat(seiten[2]).contains("Gamma");
        assertThat(p.vorschauNamen).containsExactly("vorschau-1.png", "vorschau-2.png", "vorschau-3.png");
    }

    @Test
    void seiteMit35MegapixelnWirdMitEinemGibAdressraumVerarbeitet() throws Exception {
        byte[] pdf = OcrTestdateien.bildPdf(List.of(grosseScanSeite()));

        Pruefung p = verarbeiten(OcrEingabe.von(quelle(Quelltyp.PDF, pdf)));

        assertThat(p.pdfa).isTrue();
        assertThat(p.ergebnis.volltext()).contains("Testseite");
        assertThat(ocrmypdf().argumente()).containsSubsequence("--max-image-mpixels", "36");
    }

    @Test
    void iosPdfMitBildBei72DpiWirdDurchsuchbarePdfa() throws Exception {
        BufferedImage bild = new BufferedImage(2121, 2903, BufferedImage.TYPE_INT_RGB);
        Graphics2D grafik = bild.createGraphics();
        grafik.setColor(Color.WHITE);
        grafik.fillRect(0, 0, bild.getWidth(), bild.getHeight());
        grafik.setColor(Color.BLACK);
        grafik.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 72));
        grafik.drawString("SYNTHETIC SCAN TEST 12345", 150, 240);
        grafik.dispose();
        byte[] pdf = OcrTestdateien.jpegBildPdf(bild, 2121, 2903);
        bild.flush();

        Pruefung p = verarbeiten(OcrEingabe.von(quelle(Quelltyp.PDF, pdf)));

        assertThat(p.pdfa).isTrue();
        assertThat(p.ergebnis.ocrAusgefuehrt()).isTrue();
        assertThat(p.ergebnis.volltext()).contains("SYNTHETIC").contains("12345");
        assertThat(ocrmypdf().argumente()).contains("--oversample", "10");
    }

    @Test
    void grosseBildseiteMitVektorstrichWirdVorOcrAbgelehnt() throws Exception {
        BufferedImage bild = new BufferedImage(2121, 2903, BufferedImage.TYPE_BYTE_GRAY);
        byte[] scan = OcrTestdateien.jpegBildPdf(bild, 2121, 2903);
        bild.flush();
        byte[] pdf;
        try (PDDocument dokument = Loader.loadPDF(scan); var ausgabe = new ByteArrayOutputStream()) {
            PDPage seite = dokument.getPage(0);
            try (var inhalt = new PDPageContentStream(dokument, seite, PDPageContentStream.AppendMode.APPEND, true)) {
                inhalt.moveTo(10, 10);
                inhalt.lineTo(100, 100);
                inhalt.stroke();
            }
            dokument.save(ausgabe);
            pdf = ausgabe.toByteArray();
        }

        assertThatThrownBy(() -> adapter.verarbeiten(OcrEingabe.von(quelle(Quelltyp.PDF, pdf)), ergebnis -> ergebnis))
                .isInstanceOf(OcrFehlgeschlagen.class)
                .satisfies(e -> assertThat(((OcrFehlgeschlagen) e).art())
                        .isEqualTo(OcrFehlgeschlagen.Art.PIXEL_GRENZE));
        assertThat(befehle).extracting(Befehl::programm).containsExactly("pdfinfo", "pdfinfo", "pdfimages");
    }

    @Test
    void uebergrosserKomprimierterInhaltsstromWirdKonservativMitPixelgrenzeAbgelehnt() throws Exception {
        byte[] pdf = OcrTestdateien.pdfMitInhaltsstroemen(2121, 2903, 20 * 1024 * 1024);

        assertThatThrownBy(() -> adapter.verarbeiten(OcrEingabe.von(quelle(Quelltyp.PDF, pdf)), ergebnis -> ergebnis))
                .isInstanceOf(OcrFehlgeschlagen.class)
                .satisfies(e -> assertThat(((OcrFehlgeschlagen) e).art())
                        .isEqualTo(OcrFehlgeschlagen.Art.PIXEL_GRENZE));
        assertThat(befehle).extracting(Befehl::programm).containsExactly("pdfinfo", "pdfinfo", "pdfimages");
    }

    @Test
    void textPdfMitHochaufgeloestemLogoWirdNichtStrengerGeprueft() throws Exception {
        byte[] pdf;
        try (PDDocument dokument = new PDDocument(); var ausgabe = new ByteArrayOutputStream()) {
            PDPage seite = new PDPage(PDRectangle.A4);
            dokument.addPage(seite);
            var logo = LosslessFactory.createFromImage(dokument, new BufferedImage(100, 100, BufferedImage.TYPE_BYTE_GRAY));
            try (var inhalt = new PDPageContentStream(dokument, seite)) {
                inhalt.beginText();
                inhalt.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 18);
                inhalt.newLineAtOffset(72, 700);
                inhalt.showText("Synthetische Testseite");
                inhalt.endText();
                inhalt.drawImage(logo, 72, 650, 6, 6);
            }
            dokument.save(ausgabe);
            pdf = ausgabe.toByteArray();
        }
        Pruefung p = verarbeiten(OcrEingabe.von(quelle(Quelltyp.PDF, pdf)));
        assertThat(p.pdfa).isTrue();
        assertThat(p.ergebnis.volltext()).contains("Synthetische Testseite");
    }

    @Test
    void decompressionBombWirdOhneWiederholungAlsPixelgrenzeBehandelt() throws Exception {
        var einstellungen = new OcrEinstellungen(Duration.ofMinutes(5), 1, BASIS,
                Optional.of(URI.create(dienstAdresse)), "/usr/bin:/bin");
        var starter = new Werkzeugstarter(einstellungen, Clock.systemUTC()) {
            @Override
            Lauf ausfuehren(Befehl befehl, Path laufverzeichnis, Instant frist) throws InterruptedException {
                befehle.add(befehl);
                return befehl.programm().equals("ocrmypdf")
                        ? new Lauf(15, "PIL.Image.DecompressionBombError: synthetic")
                        : super.ausfuehren(befehl, laufverzeichnis, frist);
            }
        };
        adapter = new OcrMyPdfAdapter(einstellungen, starter, Clock.systemUTC());
        byte[] pdf;
        try (PDDocument dokument = new PDDocument(); var ausgabe = new ByteArrayOutputStream()) {
            PDPage seite = new PDPage(PDRectangle.A4);
            dokument.addPage(seite);
            var bild = LosslessFactory.createFromImage(dokument, new BufferedImage(100, 100, BufferedImage.TYPE_BYTE_GRAY));
            try (var inhalt = new PDPageContentStream(dokument, seite)) {
                inhalt.drawImage(bild, 72, 650, 6, 6);
            }
            dokument.save(ausgabe);
            pdf = ausgabe.toByteArray();
        }

        assertThatThrownBy(() -> adapter.verarbeiten(OcrEingabe.von(quelle(Quelltyp.PDF, pdf)), ergebnis -> ergebnis))
                .isInstanceOf(OcrFehlgeschlagen.class)
                .satisfies(e -> assertThat(((OcrFehlgeschlagen) e).art())
                        .isEqualTo(OcrFehlgeschlagen.Art.PIXEL_GRENZE));
        assertThat(befehle).filteredOn(b -> b.programm().equals("ocrmypdf")).hasSize(1);
    }

    @Test
    void texterkennungsfehlerWirdAlsNichtWiederholbarBehandelt() throws Exception {
        var einstellungen = new OcrEinstellungen(Duration.ofMinutes(5), 1, BASIS,
                Optional.of(URI.create(dienstAdresse)), "/usr/bin:/bin");
        var starter = new Werkzeugstarter(einstellungen, Clock.systemUTC()) {
            @Override
            Lauf ausfuehren(Befehl befehl, Path laufverzeichnis, Instant frist) throws InterruptedException {
                befehle.add(befehl);
                return befehl.programm().equals("ocrmypdf")
                        ? new Lauf(7, "synthetisch")
                        : super.ausfuehren(befehl, laufverzeichnis, frist);
            }
        };
        adapter = new OcrMyPdfAdapter(einstellungen, starter, Clock.systemUTC());

        assertThatThrownBy(() -> adapter.verarbeiten(OcrEingabe.von(quelle(Quelltyp.PDF, einPixelPdf())),
                ergebnis -> ergebnis))
                .isInstanceOf(OcrFehlgeschlagen.class)
                .satisfies(e -> assertThat(((OcrFehlgeschlagen) e).art())
                        .isEqualTo(OcrFehlgeschlagen.Art.TEXTERKENNUNG));
        assertThat(befehle).filteredOn(b -> b.programm().equals("ocrmypdf")).hasSize(1);
    }

    @Test
    void einPixelBildPdfEndetOhneWiederholbarenWerkzeugfehler() throws Exception {
        assertThatThrownBy(() -> adapter.verarbeiten(OcrEingabe.von(quelle(Quelltyp.PDF, einPixelPdf())),
                ergebnis -> ergebnis))
                .isInstanceOf(OcrFehlgeschlagen.class)
                .satisfies(e -> assertThat(((OcrFehlgeschlagen) e).art())
                        .isEqualTo(OcrFehlgeschlagen.Art.TEXTERKENNUNG));
        assertThat(befehle).filteredOn(b -> b.programm().equals("ocrmypdf")).hasSize(1);
    }

    private static byte[] einPixelPdf() throws IOException {
        try (PDDocument dokument = new PDDocument(); var ausgabe = new ByteArrayOutputStream()) {
            PDPage seite = new PDPage(PDRectangle.A4);
            dokument.addPage(seite);
            var bild = LosslessFactory.createFromImage(dokument, new BufferedImage(1, 1, BufferedImage.TYPE_BYTE_GRAY));
            try (var inhalt = new PDPageContentStream(dokument, seite)) {
                inhalt.drawImage(bild, 72, 650, 6, 6);
            }
            dokument.save(ausgabe);
            return ausgabe.toByteArray();
        }
    }

    @Test
    void pdfBildUeber36MegapixelnWirdAbgelehnt() throws Exception {
        BufferedImage bild = new BufferedImage(6001, 6000, BufferedImage.TYPE_BYTE_GRAY);
        byte[] pdf = OcrTestdateien.bildPdf(List.of(bild));
        bild.flush();

        assertThatThrownBy(() -> adapter.verarbeiten(OcrEingabe.von(quelle(Quelltyp.PDF, pdf)), ergebnis -> ergebnis))
                .isInstanceOf(OcrFehlgeschlagen.class)
                .satisfies(e -> assertThat(((OcrFehlgeschlagen) e).art())
                        .isEqualTo(OcrFehlgeschlagen.Art.PIXEL_GRENZE))
                .hasMessageContaining("Pixelgrenze");
        assertThat(befehle).extracting(Befehl::programm).containsExactly("pdfinfo", "pdfinfo", "pdfimages");
        assertThat(laufverzeichnisse()).isEmpty();
    }

    @Test
    void uebergrosseVektorseiteWirdAbgelehnt() throws Exception {
        byte[] pdf = pdfMitFormat(2121, 2903);

        assertThatThrownBy(() -> adapter.verarbeiten(OcrEingabe.von(quelle(Quelltyp.PDF, pdf)), ergebnis -> ergebnis))
                .isInstanceOf(OcrFehlgeschlagen.class)
                .satisfies(e -> assertThat(((OcrFehlgeschlagen) e).art())
                        .isEqualTo(OcrFehlgeschlagen.Art.PIXEL_GRENZE))
                .hasMessageContaining("Pixelgrenze");
        assertThat(befehle).extracting(Befehl::programm).containsExactly("pdfinfo", "pdfinfo", "pdfimages");
        assertThat(laufverzeichnisse()).isEmpty();
    }

    @Test
    void bildKnappUnterDerPixelgrenzeWirdUnveraendertVerarbeitet() throws Exception {
        adapter = adapterMitGrenzen(10_000, 500);
        Pruefung p = verarbeiten(OcrEingabe.von(quelle(Quelltyp.PNG, synthetischesBild(99, 100))));

        assertThat(p.pdfa).isTrue();
        assertThat(ocrmypdf().argumente()).containsSubsequence("--max-image-mpixels", "0.01");
        assertThat(p.vorschauNamen).containsExactly("vorschau-1.png");
    }

    @Test
    void bildKnappUeberDerPixelgrenzeWirdKontrolliertAbgelehnt() throws Exception {
        adapter = adapterMitGrenzen(10_000, 500);

        assertThatThrownBy(() -> adapter.verarbeiten(
                OcrEingabe.von(quelle(Quelltyp.PNG, synthetischesBild(101, 100))), ergebnis -> ergebnis))
                .isInstanceOf(OcrFehlgeschlagen.class)
                .satisfies(e -> assertThat(((OcrFehlgeschlagen) e).art())
                        .isEqualTo(OcrFehlgeschlagen.Art.PIXEL_GRENZE))
                .hasMessageContaining("Pixelgrenze");
        assertThat(befehle).extracting(Befehl::programm).containsExactly("pruefe-bild");
        assertThat(laufverzeichnisse()).isEmpty();
    }

    @Test
    void pngPruefungBegrenztPixelUndAnimierteFramesImWerkzeugImage() throws Exception {
        Path job = Files.createTempDirectory(BASIS, "lauf-");
        try {
            Path gross = Files.write(job.resolve("quelle-1.png"), synthetischesBild(101, 100));
            Path erlaubt = Files.write(job.resolve("quelle-2.png"), animiertesPng(500));
            Path zuViele = Files.write(job.resolve("quelle-3.png"), animiertesPng(501));
            var einstellungen = new OcrEinstellungen(Duration.ofMinutes(1), 1, BASIS,
                    Optional.of(URI.create(dienstAdresse)), "/usr/bin:/bin");
            Werkzeugstarter starter = new Werkzeugstarter(einstellungen, Clock.systemUTC());
            Instant frist = Instant.now().plusSeconds(60);
            assertThat(starter.ausfuehren(Befehl.von("pruefe-bild", gross.toString(), "10000", "500"),
                    job, frist).exitCode()).isEqualTo(42);
            assertThat(starter.ausfuehren(Befehl.von("pruefe-bild", erlaubt.toString(), "10000", "500"),
                    job, frist).exitCode()).isZero();
            assertThat(starter.ausfuehren(Befehl.von("pruefe-bild", zuViele.toString(), "10000", "500"),
                    job, frist).exitCode()).isEqualTo(43);
        } finally {
            try (var dateien = Files.list(job)) {
                for (Path datei : dateien.toList()) {
                    Files.delete(datei);
                }
            }
            Files.delete(job);
        }
    }

    static byte[] animiertesPng(int frames) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream png = new DataOutputStream(bytes);
        png.write(new byte[]{(byte) 137, 80, 78, 71, 13, 10, 26, 10});
        ByteArrayOutputStream header = new ByteArrayOutputStream();
        DataOutputStream h = new DataOutputStream(header);
        h.writeInt(1);
        h.writeInt(1);
        h.write(new byte[]{8, 6, 0, 0, 0});
        pngChunk(png, "IHDR", header.toByteArray());
        ByteArrayOutputStream animation = new ByteArrayOutputStream();
        DataOutputStream a = new DataOutputStream(animation);
        a.writeInt(frames);
        a.writeInt(0);
        pngChunk(png, "acTL", animation.toByteArray());
        ByteArrayOutputStream komprimiert = new ByteArrayOutputStream();
        try (DeflaterOutputStream z = new DeflaterOutputStream(komprimiert)) {
            z.write(new byte[]{0, 0, 0, 0, (byte) 255});
        }
        int sequenz = 0;
        for (int i = 0; i < frames; i++) {
            ByteArrayOutputStream steuerung = new ByteArrayOutputStream();
            DataOutputStream f = new DataOutputStream(steuerung);
            f.writeInt(sequenz++);
            f.writeInt(1);
            f.writeInt(1);
            f.writeInt(0);
            f.writeInt(0);
            f.writeShort(1);
            f.writeShort(100);
            f.writeByte(0);
            f.writeByte(0);
            pngChunk(png, "fcTL", steuerung.toByteArray());
            if (i == 0) {
                pngChunk(png, "IDAT", komprimiert.toByteArray());
            } else {
                ByteArrayOutputStream bilddaten = new ByteArrayOutputStream();
                DataOutputStream d = new DataOutputStream(bilddaten);
                d.writeInt(sequenz++);
                d.write(komprimiert.toByteArray());
                pngChunk(png, "fdAT", bilddaten.toByteArray());
            }
        }
        pngChunk(png, "IEND", new byte[0]);
        return bytes.toByteArray();
    }

    private static void pngChunk(DataOutputStream png, String typ, byte[] daten) throws IOException {
        byte[] name = typ.getBytes(StandardCharsets.US_ASCII);
        CRC32 crc = new CRC32();
        crc.update(name);
        crc.update(daten);
        png.writeInt(daten.length);
        png.write(name);
        png.write(daten);
        png.writeInt((int) crc.getValue());
    }

    @Test
    @DisplayName("SR-B5-02: HEIC knapp unter der Pixelgrenze")
    void heicKnappUnterDerPixelgrenzeWirdVerarbeitet() throws Exception {
        adapter = adapterMitGrenzen(heicPixel + 1, 500);

        Pruefung p = verarbeiten(OcrEingabe.von(quelle(Quelltyp.HEIC, OcrTestdateien.heic())));

        assertThat(p.pdfa).isTrue();
        assertThat(befehle).extracting(Befehl::programm).startsWith("heif-info", "heif-convert");
    }

    @Test
    @DisplayName("SR-B5-02: HEIC knapp über der Pixelgrenze")
    void heicKnappUeberDerPixelgrenzeWirdVorDerUmwandlungAbgelehnt() throws Exception {
        adapter = adapterMitGrenzen(heicPixel - 1, 500);

        assertThatThrownBy(() -> adapter.verarbeiten(
                OcrEingabe.von(quelle(Quelltyp.HEIC, OcrTestdateien.heic())), ergebnis -> ergebnis))
                .isInstanceOf(OcrFehlgeschlagen.class)
                .satisfies(e -> assertThat(((OcrFehlgeschlagen) e).art())
                        .isEqualTo(OcrFehlgeschlagen.Art.PIXEL_GRENZE))
                .hasMessageContaining("Pixelgrenze");
        assertThat(befehle).extracting(Befehl::programm).containsExactly("heif-info");
        assertThat(laufverzeichnisse()).isEmpty();
    }

    @Test
    void jpegUndMehrseitigesTiffWerdenVorDerUmwandlungGeprueft() throws Exception {
        adapter = adapterMitGrenzen(10_000, 500);
        byte[] jpeg = OcrTestdateien.jpeg(neuesBild(101, 100));
        byte[] tiff = tiffMitZweiSeiten();

        for (var quelle : List.of(quelle(Quelltyp.JPEG, jpeg), quelle(Quelltyp.TIFF, tiff))) {
            befehle.clear();
            assertThatThrownBy(() -> adapter.verarbeiten(OcrEingabe.von(quelle), ergebnis -> ergebnis))
                    .isInstanceOf(OcrFehlgeschlagen.class).hasMessageContaining("Pixelgrenze");
            assertThat(befehle).extracting(Befehl::programm).containsExactly("pruefe-bild");
            assertThat(laufverzeichnisse()).isEmpty();
        }
    }

    @Test
    void bildMitSeitenformatKnappUnterDerVorschaugrenzeWirdVerarbeitet() throws Exception {
        var einstellungen = new OcrEinstellungen(Duration.ofMinutes(5), 1, 512L * 1024 * 1024, 10_000, 500,
                BASIS, Optional.of(URI.create(dienstAdresse)), "/usr/bin:/bin");
        var starter = new Werkzeugstarter(einstellungen, Clock.systemUTC()) {
            @Override
            Lauf ausfuehren(Befehl befehl, Path laufverzeichnis, Instant frist) throws InterruptedException {
                befehle.add(befehl);
                if (befehl.programm().equals("ocrmypdf")) {
                    try {
                        Files.write(Path.of(befehl.argumente().getLast()), pdfMitFormat(98, 98));
                    } catch (IOException e) {
                        throw new IllegalStateException(e);
                    }
                    return new Lauf(0, "");
                }
                return super.ausfuehren(befehl, laufverzeichnis, frist);
            }
        };
        adapter = new OcrMyPdfAdapter(einstellungen, starter, Clock.systemUTC());
        byte[] bild = pngMitAufloesung(20, 20, 580);

        int pixel = adapter.verarbeiten(OcrEingabe.von(quelle(Quelltyp.PNG, bild)), ergebnis -> {
            BufferedImage vorschau = ImageIO.read(ergebnis.vorschaubilder().getFirst().toFile());
            return vorschau.getWidth() * vorschau.getHeight();
        });

        assertThat(pixel).isEqualTo(98 * 98);
        assertThat(befehle).extracting(Befehl::programm).contains("pdftoppm");
        assertThat(laufverzeichnisse()).isEmpty();
    }

    @Test
    void bildMitSeitenformatKnappUeberDerVorschaugrenzeWirdAbgelehnt() throws Exception {
        adapter = adapterMitGrenzen(10_000, 500);
        byte[] bild = pngMitAufloesung(20, 20, 568);

        assertThatThrownBy(() -> adapter.verarbeiten(OcrEingabe.von(quelle(Quelltyp.PNG, bild)), ergebnis -> ergebnis))
                .isInstanceOf(OcrFehlgeschlagen.class).hasMessageContaining("Pixelgrenze");
        assertThat(befehle).extracting(Befehl::programm).containsExactly("pruefe-bild", "img2pdf", "pdfinfo",
                "pdfinfo", "pdfimages");
        assertThat(laufverzeichnisse()).isEmpty();
    }

    @Test
    void verarbeiteteFassungWirdVorDerVorschauErneutGeprueft() throws Exception {
        var einstellungen = new OcrEinstellungen(Duration.ofMinutes(5), 1, 512L * 1024 * 1024, 10_000, 500,
                BASIS, Optional.of(URI.create(dienstAdresse)), "/usr/bin:/bin");
        var starter = new Werkzeugstarter(einstellungen, Clock.systemUTC()) {
            @Override
            Lauf ausfuehren(Befehl befehl, Path laufverzeichnis, Instant frist) throws InterruptedException {
                befehle.add(befehl);
                Lauf lauf = super.ausfuehren(befehl, laufverzeichnis, frist);
                if (befehl.programm().equals("ocrmypdf") && lauf.erfolgreich()) {
                    try {
                        Files.write(Path.of(befehl.argumente().getLast()), pdfMitFormat(101, 101));
                    } catch (IOException e) {
                        throw new IllegalStateException(e);
                    }
                }
                return lauf;
            }
        };
        adapter = new OcrMyPdfAdapter(einstellungen, starter, Clock.systemUTC());

        assertThatThrownBy(() -> adapter.verarbeiten(
                OcrEingabe.von(quelle(Quelltyp.PNG, synthetischesBild(20, 20))), ergebnis -> ergebnis))
                .isInstanceOf(OcrFehlgeschlagen.class).hasMessageContaining("Pixelgrenze");
        assertThat(befehle).extracting(Befehl::programm).contains("ocrmypdf").doesNotContain("pdftoppm");
        assertThat(laufverzeichnisse()).isEmpty();
    }

    @Test
    void unlesbarerBildkopfWirdVorDerUmwandlungAbgelehnt() throws Exception {
        assertThatThrownBy(() -> adapter.verarbeiten(
                OcrEingabe.von(quelle(Quelltyp.PNG, "kein Bild".getBytes())), ergebnis -> ergebnis))
                .isInstanceOf(OcrFehlgeschlagen.class);
        assertThat(befehle).extracting(Befehl::programm).containsExactly("pruefe-bild");
        assertThat(laufverzeichnisse()).isEmpty();
    }

    @Test
    void pdfKnappUeberDerSeitengrenzeWirdVorOcrAbgelehnt() throws Exception {
        adapter = adapterMitGrenzen(25_000_000, 2);
        byte[] pdf = OcrTestdateien.bildPdf(List.of(seite(0), seite(0), seite(0)));

        assertThatThrownBy(() -> adapter.verarbeiten(OcrEingabe.von(quelle(Quelltyp.PDF, pdf)), ergebnis -> ergebnis))
                .isInstanceOf(OcrFehlgeschlagen.class)
                .satisfies(e -> assertThat(((OcrFehlgeschlagen) e).art())
                        .isEqualTo(OcrFehlgeschlagen.Art.SEITEN_GRENZE))
                .hasMessageContaining("Seitengrenze");
        assertThat(befehle).extracting(Befehl::programm).containsExactly("pdfinfo");
        assertThat(laufverzeichnisse()).isEmpty();
    }

    @Test
    void bildseitenKnappUeberDerSeitengrenzeWerdenVorWerkzeugaufrufAbgelehnt() throws Exception {
        adapter = adapterMitGrenzen(25_000_000, 2);
        byte[] bild = synthetischesBild(20, 20);

        assertThatThrownBy(() -> adapter.verarbeiten(
                OcrEingabe.von(quelle(Quelltyp.PNG, bild), quelle(Quelltyp.PNG, bild), quelle(Quelltyp.PNG, bild)),
                ergebnis -> ergebnis))
                .isInstanceOf(OcrFehlgeschlagen.class)
                .hasMessageContaining("Seitengrenze");
        assertThat(befehle).isEmpty();
        assertThat(laufverzeichnisse()).isEmpty();
    }

    @Test
    void pdfKnappUnterDerSeitengrenzeWirdVerarbeitet() throws Exception {
        adapter = adapterMitGrenzen(25_000_000, 3);
        byte[] pdf = OcrTestdateien.bildPdf(List.of(seite(0), seite(0)));

        Pruefung p = verarbeiten(OcrEingabe.von(quelle(Quelltyp.PDF, pdf)));

        assertThat(p.pdfa).isTrue();
        assertThat(p.vorschauNamen).containsExactly("vorschau-1.png", "vorschau-2.png");
        assertThat(befehle).extracting(Befehl::programm).contains("ocrmypdf");
    }

    @Test
    @Tag("spec-01")
    @Tag("req-5.2")
    @Tag("mf-17")
    void pdfSeiteKnappUeberDerPixelgrenzeWirdVorOcrAbgelehnt() throws Exception {
        adapter = adapterMitGrenzen(10_000, 500);
        byte[] pdf = pdfMitFormat(24, 24);

        assertThatThrownBy(() -> adapter.verarbeiten(OcrEingabe.von(quelle(Quelltyp.PDF, pdf)), ergebnis -> ergebnis))
                .isInstanceOf(OcrFehlgeschlagen.class)
                .satisfies(e -> assertThat(((OcrFehlgeschlagen) e).art())
                        .isEqualTo(OcrFehlgeschlagen.Art.PIXEL_GRENZE))
                .hasMessageContaining("Pixelgrenze");
        assertThat(befehle).extracting(Befehl::programm).containsExactly("pdfinfo", "pdfinfo", "pdfimages");
        assertThat(laufverzeichnisse()).isEmpty();
    }

    @Test
    void pdfMitTextebeneOhneNeuesOcr() throws Exception {
        Pruefung p = verarbeiten(OcrEingabe.von(quelle(Quelltyp.PDF, OcrTestdateien.textPdf("Digitale Rechnung",
                "Textebene vorhanden"))));

        assertThat(p.pdfa).isTrue();
        assertThat(p.ergebnis.ocrAusgefuehrt()).isFalse();
        assertThat(p.ergebnis.volltext()).contains("Textebene vorhanden");
        assertThat(befehle.stream().filter(b -> b.programm().equals("pdftotext"))
                .map(Befehl::argumente).toList()).anySatisfy(argumente -> assertThat(argumente).contains("-layout"));
        assertThat(ocrmypdf().argumente()).contains("--skip-text");
    }

    @Test
    void formularwerteWerdenDemBisherigenSeitentextErgaenzt() throws Exception {
        byte[] eingabe = OcrTestdateien.formularPdf();
        Path original = Files.createTempFile(BASIS, "formular-", ".pdf");
        try {
            Files.write(original, eingabe);
            String vorher = adapter.layoutText(original, Duration.ofMinutes(1));
            assertThat(vorher).contains("Synthetisches Formular", "Weitere Angaben", "Auswahlbegriff",
                    "Erste Zeile", "Zweite Zeile").doesNotContain("Formularsuchwort", "Markierungswert");
            Pruefung p = verarbeiten(OcrEingabe.von(quelle(Quelltyp.PDF, eingabe)));
            String[] seiten = p.ergebnis.volltext().split("\f");
            assertThat(seiten).hasSize(2);
            assertThat(seiten[0]).contains("Formularsuchwort").doesNotContain("Auswahlbegriff", "Markierungswert");
            assertThat(seiten[1]).contains("Auswahlbegriff", "Erste Zeile", "Zweite Zeile")
                    .doesNotContain("Formularsuchwort", "Markierungswert");
            assertThat(seiten[0]).containsOnlyOnce("Formularsuchwort");
            assertThat(seiten[1]).containsOnlyOnce("Auswahlbegriff");
            assertThat(Files.readAllBytes(original)).isEqualTo(eingabe);
        } finally {
            Files.deleteIfExists(original);
        }
    }

    @Test
    @Tag("spec-01")
    @Tag("req-5.1")
    void eingebetteteDateiWirdNichtAlsSeitentextUebernommen() throws Exception {
        byte[] eingabe = OcrTestdateien.textPdf("Sichtbarer Seitentext");
        try (var dokument = Loader.loadPDF(eingabe); var ausgabe = new ByteArrayOutputStream()) {
            var datei = new PDComplexFileSpecification();
            datei.setFile("beilage.txt");
            datei.setEmbeddedFile(new PDEmbeddedFile(dokument,
                    new ByteArrayInputStream("Inhalt der Beilage".getBytes(StandardCharsets.UTF_8))));
            var baum = new PDEmbeddedFilesNameTreeNode();
            baum.setNames(Map.of("beilage.txt", datei));
            var namen = new PDDocumentNameDictionary(dokument.getDocumentCatalog());
            namen.setEmbeddedFiles(baum);
            dokument.getDocumentCatalog().setNames(namen);
            dokument.save(ausgabe);
            eingabe = ausgabe.toByteArray();
        }

        Pruefung p = verarbeiten(OcrEingabe.von(quelle(Quelltyp.PDF, eingabe)));

        assertThat(p.ergebnis.volltext()).contains("Sichtbarer Seitentext").doesNotContain("Inhalt der Beilage");
        assertThat(p.vorschauNamen).containsExactly("vorschau-1.png");
    }

    @Test
    void tabellenzeilenBehaltenSpaltenbezugUmbruchUndPlatzhalter() throws Exception {
        Pruefung p = verarbeiten(OcrEingabe.von(quelle(Quelltyp.PDF, OcrTestdateien.tabellenPdf())));

        assertThat(p.ergebnis.volltext()).contains("Bezeichnung", "Beschreibung", "Preis", "Service A",
                "Zusatzleistung mit", "mehrzeiliger Beschreibung", "––")
                .containsPattern("(?m)^.*Service A\\s+Zusatzleistung mit\\s+––.*$");
    }

    @Test
    void scanMitTabelleUndVermerkWirdPerOcrMitLayoutAusgelesen() throws Exception {
        Pruefung p = verarbeiten(OcrEingabe.von(quelle(Quelltyp.PDF, OcrTestdateien.tabellenScanPdf())));

        assertThat(p.pdfa).isTrue();
        assertThat(p.ergebnis.ocrAusgefuehrt()).isTrue();
        assertThat(p.ergebnis.volltext()).contains("Vertraulichkeit", "INTERN", "Leistung", "Service A", "120.00",
                "CHF", "Service B", "85.00");
        assertThat(p.ergebnis.volltext())
                .containsPattern("(?m)^.*Service A\\s+120\\.00\\s+CHF.*$");
        assertThat(WissenVertraulichkeitsvermerk.istIntern(p.ergebnis.volltext())).isTrue();
        assertThat(befehle).filteredOn(b -> b.programm().equals("pdftotext"))
                .anySatisfy(b -> assertThat(b.argumente()).contains("-layout"));
        assertThat(befehle).extracting(Befehl::programm).contains("ocrmypdf");
    }

    /** Textebene nur aus Satzzeichen: pdftotext findet keinen Text, OCRmyPDF schon (Exit-Code 6) → mit --skip-text. */
    @Test
    void nichtErkannteTextebeneWirdMitSkipTextWiederholt() throws Exception {
        Pruefung p = verarbeiten(OcrEingabe.von(quelle(Quelltyp.PDF, OcrTestdateien.textPdf("... --- ... !!! ???"))));

        assertThat(p.pdfa).isTrue();
        assertThat(p.ergebnis.ocrAusgefuehrt()).isFalse();
        assertThat(befehle).filteredOn(b -> b.programm().equals("ocrmypdf")).hasSize(2)
                .extracting(b -> b.argumente().contains("--skip-text")).containsExactly(false, true);
    }

    @Test
    void signiertesPdfErhaeltPdfaUndOriginalBleibtUnveraendert() throws Exception {
        Path original = Files.createDirectories(BASIS.getParent().resolve("quellen")).resolve("signiert.pdf");
        Files.write(original, OcrTestdateien.signiertesPdf());
        String vorher = sha256(original);

        Pruefung p = verarbeiten(OcrEingabe.von(new OcrQuelle(Quelltyp.PDF, () -> Files.newInputStream(original))));

        assertThat(p.pdfa).isTrue();
        assertThat(p.ergebnis.signaturUngueltig()).isTrue();
        assertThat(ocrmypdf().argumente()).contains("--invalidate-digital-signatures");
        assertThat(sha256(original)).isEqualTo(vorher);
    }

    @Test
    @DisplayName("SR-B5-02: Verarbeitungsprüfung")
    void fehlendeSeitenpruefungStartetKeineWeiterenWerkzeuge() throws Exception {
        OcrErgebnis ergebnis = verarbeiten(
                OcrEingabe.von(quelle(Quelltyp.PDF, OcrTestdateien.verschluesseltesPdf()))).ergebnis;

        assertThat(ergebnis.pdfa()).isEmpty();
        assertThat(ergebnis.pdfaFehlt()).contains(new PdfaFehlt(PdfaFehlt.Grund.VERSCHLUESSELT));
        assertThat(ergebnis.volltext()).isEmpty();
        assertThat(ergebnis.vorschaubilder()).isEmpty();
        assertThat(befehle).extracting(Befehl::programm).containsExactly("pdfinfo");
        assertThat(laufverzeichnisse()).isEmpty();
    }

    @Test
    @DisplayName("SR-B5-02: lesbares PDF mit Berechtigungsschutz")
    void pdfMitBesitzerpasswortUndTitelEncryptedBleibtLesbar() throws Exception {
        OcrErgebnis ergebnis = verarbeiten(
                OcrEingabe.von(quelle(Quelltyp.PDF, OcrTestdateien.pdfMitBesitzerpasswort()))).ergebnis;

        assertThat(ergebnis.pdfaFehlt()).contains(new PdfaFehlt(PdfaFehlt.Grund.KONVERTIERUNG));
        assertThat(ergebnis.volltext()).contains("Lesbarer Testbeleg");
        assertThat(ergebnis.vorschaubilder()).hasSize(1);
        assertThat(befehle).extracting(Befehl::programm).contains("pdftotext", "pdftoppm")
                .doesNotContain("encrypted");
    }

    @Test
    @DisplayName("SR-B5-02: Verarbeitungsprüfung")
    void abgeschnitteneSeitenpruefungStartetKeineWeiterenWerkzeuge() throws Exception {
        var einstellungen = new OcrEinstellungen(Duration.ofMinutes(5), 1, BASIS, Optional.of(URI.create(dienstAdresse)),
                "/usr/bin:/bin");
        var starter = new Werkzeugstarter(einstellungen, Clock.systemUTC()) {
            @Override
            Lauf ausfuehren(Befehl befehl, Path laufverzeichnis, Instant frist) {
                befehle.add(befehl);
                return new Lauf(0, "Synthetische Seitenprüfung", true);
            }
        };
        adapter = new OcrMyPdfAdapter(einstellungen, starter, Clock.systemUTC());

        OcrErgebnis ergebnis = verarbeiten(OcrEingabe.von(
                quelle(Quelltyp.PDF, OcrTestdateien.textPdf("Testseite", "neutraler synthetischer Text")))).ergebnis;

        assertThat(ergebnis.pdfa()).isEmpty();
        assertThat(ergebnis.pdfaFehlt()).contains(new PdfaFehlt(PdfaFehlt.Grund.PRUEFUNG));
        assertThat(befehle).extracting(Befehl::programm).containsExactly("pdfinfo");
        assertThat(laufverzeichnisse()).isEmpty();
    }

    @Test
    @DisplayName("SR-B5-02: Verarbeitungsprüfung")
    void beschaedigtesPdfBleibtWerkzeugfehlerOhneDateiinhalt() throws Exception {
        String inhalt = "Synthetischer PDF-Inhalt der ungueltig ist";

        assertThatThrownBy(() -> adapter.verarbeiten(
                OcrEingabe.von(quelle(Quelltyp.PDF, inhalt.getBytes(StandardCharsets.UTF_8))), ergebnis -> ergebnis))
                .isInstanceOf(OcrFehlgeschlagen.class)
                .satisfies(e -> {
                    OcrFehlgeschlagen fehler = (OcrFehlgeschlagen) e;
                    assertThat(fehler.art()).isEqualTo(OcrFehlgeschlagen.Art.WERKZEUG);
                    assertThat(fehler.getMessage()).doesNotContain(inhalt);
                });
        assertThat(befehle).extracting(Befehl::programm).containsExactly("pdfinfo");
        assertThat(laufverzeichnisse()).isEmpty();
    }

    @Test
    void arbeitsfassungenDerHandyErfassungWerdenSeitenEinesPdfa() throws Exception {
        Path quellen = Files.createDirectories(BASIS.getParent().resolve("quellen"));
        Path seite1 = Files.write(quellen.resolve("arbeitsfassung-1.jpg"),
                OcrTestdateien.jpeg(seite(0, "Arbeitsfassung Seite Eins")));
        Path seite2 = Files.write(quellen.resolve("arbeitsfassung-2.png"),
                OcrTestdateien.png(seite(0, "Arbeitsfassung Seite Zwei")));
        String sha1 = sha256(seite1);
        String sha2 = sha256(seite2);

        Pruefung p = verarbeiten(OcrEingabe.von(new OcrQuelle(Quelltyp.JPEG, () -> Files.newInputStream(seite1)),
                new OcrQuelle(Quelltyp.PNG, () -> Files.newInputStream(seite2))));

        assertThat(p.pdfa).isTrue();
        String[] seiten = p.ergebnis.volltext().split("\f");
        assertThat(seiten[0]).contains("Eins");
        assertThat(seiten[1]).contains("Zwei");
        assertThat(sha256(seite1)).isEqualTo(sha1);
        assertThat(sha256(seite2)).isEqualTo(sha2);
    }

    @Test
    void befehlszeilenEnthaltenNurFesteNamenImLaufverzeichnis() throws Exception {
        verarbeiten(OcrEingabe.von(quelle(Quelltyp.HEIC, OcrTestdateien.heic()),
                quelle(Quelltyp.PNG, OcrTestdateien.png(seite(0, "Zweites Bild"))),
                quelle(Quelltyp.JPEG, OcrTestdateien.jpeg(seite(0, "Drittes Bild")))));

        Pattern erlaubt = Pattern.compile("-[a-z-]*|[A-Za-z0-9+-]+|" + Pattern.quote(BASIS.toString())
                + "/lauf-[0-9]+/[a-z0-9.-]+");
        assertThat(befehle).isNotEmpty().allSatisfy(b -> {
            if (b.programm().equals("pruefe-bild")) {
                assertThat(b.argumente()).hasSize(3);
                assertThat(b.argumente()).allSatisfy(a -> assertThat(a).matches(erlaubt));
            } else {
                assertThat(b.argumente()).allSatisfy(a -> assertThat(a).matches(erlaubt));
            }
        });
    }

    @Test
    void laufverzeichnisWirdAuchNachFehlerGeloescht() throws Exception {
        OcrQuelle quelle = new OcrQuelle(Quelltyp.PDF, () -> {
            throw new IOException("Synthetischer Lesefehler");
        });

        assertThatThrownBy(() -> adapter.verarbeiten(OcrEingabe.von(quelle), e -> e))
                .isInstanceOf(OcrFehlgeschlagen.class)
                .satisfies(e -> assertThat(((OcrFehlgeschlagen) e).art())
                        .isEqualTo(OcrFehlgeschlagen.Art.EIN_AUSGABE));
        assertThat(laufverzeichnisse()).isEmpty();
    }

    @Test
    @DisplayName("SR-B5-02: Verarbeitungsprüfung")
    void verarbeitungspruefung() throws Exception {
        Pruefung p = verarbeiten(OcrEingabe.von(
                quelle(Quelltyp.PDF, OcrTestdateien.textPdf("Testseite", "synthetischer Text"))));
        assertThat(p.pdfa).isTrue();
        assertThat(befehle).extracting(Befehl::programm).contains("ocrmypdf");
    }

    @Test
    @DisplayName("SR-B5-02: Speichergrenze")
    void speichergrenzeImWerkzeugImageWirdBeiFehlercodeEinsErkannt() throws Exception {
        var einstellungen = new OcrEinstellungen(Duration.ofMinutes(5), 1, BASIS,
                Optional.of(URI.create(dienstAdresse)), "/usr/bin:/bin");
        Process prozess = new ProcessBuilder("docker", "run", "--rm", "--network", "none", "--read-only",
                "--memory=384m", "--entrypoint", "/usr/bin/prlimit", WerkzeugImage.sicherstellen(),
                "--as=134217728", "--", "/usr/bin/python3", "-c", "bytearray(268435456)")
                .redirectErrorStream(true).start();
        if (!prozess.waitFor(60, TimeUnit.SECONDS)) {
            prozess.destroyForcibly();
            throw new IllegalStateException("Speichergrenzenprobe überschritt die Zeitgrenze");
        }
        String ausgabe = new String(prozess.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        Werkzeugstarter.Lauf speicherfehler = new Werkzeugstarter.Lauf(prozess.exitValue(), ausgabe, false);
        List<Werkzeugstarter.Lauf> grenzlaeufe = new ArrayList<>();
        var starter = new Werkzeugstarter(einstellungen, Clock.systemUTC()) {
            @Override
            Lauf ausfuehren(Befehl befehl, Path laufverzeichnis, Instant frist) throws InterruptedException {
                befehle.add(befehl);
                if (befehl.programm().equals("ocrmypdf")) {
                    Lauf lauf = speicherfehler;
                    grenzlaeufe.add(lauf);
                    return lauf;
                }
                return super.ausfuehren(befehl, laufverzeichnis, frist);
            }
        };
        adapter = new OcrMyPdfAdapter(einstellungen, starter, Clock.systemUTC());
        byte[] pdf = OcrTestdateien.bildPdf(List.of(seite(0, "Synthetische Testseite", "Testinhalt neutral")));

        assertThatThrownBy(() -> adapter.verarbeiten(
                OcrEingabe.von(quelle(Quelltyp.PDF, pdf)), ergebnis -> ergebnis))
                .isInstanceOf(OcrFehlgeschlagen.class)
                .satisfies(e -> assertThat(((OcrFehlgeschlagen) e).art())
                        .isEqualTo(OcrFehlgeschlagen.Art.RESSOURCEN_GRENZE));
        assertThat(grenzlaeufe).singleElement().satisfies(lauf -> {
            assertThat(lauf.exitCode()).isEqualTo(1);
            assertThat(lauf.ausgabe()).isNotBlank();
        });
        assertThat(befehle).extracting(Befehl::programm).contains("ocrmypdf");
        assertThat(laufverzeichnisse()).isEmpty();
    }

    @Test
    @DisplayName("SR-B5-02: img2pdf-Speichergrenze")
    void img2pdfMemoryErrorImWerkzeugImageGiltAlsRessourcengrenze() throws Exception {
        String script = """
                import subprocess
                from PIL import Image
                Image.new("RGBA", (6000, 6000), (17, 31, 47, 63)).save("/tmp/quelle.png")
                lauf = subprocess.run(
                    ["/usr/bin/prlimit", "--as=268435456", "--", "/usr/bin/img2pdf", "-v",
                     "-o", "/tmp/bilder.pdf", "/tmp/quelle.png"],
                    stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True)
                print(lauf.returncode)
                print(lauf.stdout)
                """;
        Process prozess = new ProcessBuilder("docker", "run", "--rm", "--network", "none", "--memory=1g",
                "--read-only", "--tmpfs=/tmp:size=256m,mode=1777", "--entrypoint", "/usr/bin/python3",
                WerkzeugImage.sicherstellen(), "-c", script).redirectErrorStream(true).start();
        if (!prozess.waitFor(2, TimeUnit.MINUTES)) {
            prozess.destroyForcibly();
            throw new IllegalStateException("img2pdf-Speichergrenzenprobe überschritt die Zeitgrenze");
        }
        String ausgabe = new String(prozess.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertThat(prozess.exitValue()).as(ausgabe).isZero();
        assertThat(ausgabe).containsPattern("(?s)^1\\R.*MemoryError");
        OcrFehlgeschlagen fehler = OcrMyPdfAdapter.werkzeugFehler("img2pdf",
                new Werkzeugstarter.Lauf(1, ausgabe));
        assertThat(fehler.art()).isEqualTo(OcrFehlgeschlagen.Art.RESSOURCEN_GRENZE);
    }

    @Test
    @DisplayName("SR-B5-02: Speichergrenze")
    void mallocFehlermeldungWirdAlsSpeichergrenzeErkannt() throws Exception {
        var einstellungen = new OcrEinstellungen(Duration.ofMinutes(5), 1, BASIS, Optional.of(URI.create(dienstAdresse)),
                "/usr/bin:/bin");
        var starter = new Werkzeugstarter(einstellungen, Clock.systemUTC()) {
            @Override
            Lauf ausfuehren(Befehl befehl, Path laufverzeichnis, Instant frist) throws InterruptedException {
                befehle.add(befehl);
                if (befehl.programm().equals("ocrmypdf")) {
                    return new Lauf(1, "Error in pixCreate: malloc fail for data", false);
                }
                return super.ausfuehren(befehl, laufverzeichnis, frist);
            }
        };
        adapter = new OcrMyPdfAdapter(einstellungen, starter, Clock.systemUTC());

        assertThatThrownBy(() -> adapter.verarbeiten(
                OcrEingabe.von(quelle(Quelltyp.PDF, OcrTestdateien.textPdf("Testseite", "neutraler Testtext"))),
                ergebnis -> ergebnis))
                .isInstanceOf(OcrFehlgeschlagen.class)
                .satisfies(e -> assertThat(((OcrFehlgeschlagen) e).art())
                        .isEqualTo(OcrFehlgeschlagen.Art.RESSOURCEN_GRENZE));
        assertThat(laufverzeichnisse()).isEmpty();
    }

    private Befehl ocrmypdf() {
        return befehle.stream().filter(b -> b.programm().equals("ocrmypdf")).reduce((a, b) -> b).orElseThrow();
    }

    private static long heicPixelAusTestdatei() throws Exception {
        Files.createDirectories(HEIC_PIXEL_PROBE);
        Path laufverzeichnis = Files.createTempDirectory(HEIC_PIXEL_PROBE, "lauf-");
        Path heic = laufverzeichnis.resolve("quelle-1.heic");
        try {
            Files.write(heic, OcrTestdateien.heic());
            try (WerkzeugTestDienst probeDienst = WerkzeugTestDienst.starten(HEIC_PIXEL_PROBE)) {
            var einstellungen = new OcrEinstellungen(Duration.ofMinutes(5), 1, laufverzeichnis,
                    Optional.of(probeDienst.adresse()), "/usr/bin:/bin");
            var starter = new Werkzeugstarter(einstellungen, Clock.systemUTC());
            var lauf = starter.ausfuehren(Befehl.von("heif-info", heic.toString()), laufverzeichnis,
                    Instant.now().plus(Duration.ofMinutes(5)));
            assertThat(lauf.exitCode()).as("heif-info für die synthetische Testdatei").isZero();

            Matcher bild = HEIF_BILD.matcher(lauf.ausgabe());
            long pixel = 0;
            while (bild.find()) {
                pixel = Math.max(pixel, Math.multiplyExact(
                        Long.parseLong(bild.group(1)), Long.parseLong(bild.group(2))));
            }
            assertThat(pixel).as("Pixelzahl der HEIC-Testdatei").isPositive();
            return pixel;
            }
        } finally {
            try (var dateien = Files.list(laufverzeichnis)) {
                for (Path datei : dateien.toList()) {
                    Files.deleteIfExists(datei);
                }
            }
            Files.deleteIfExists(laufverzeichnis);
            Files.deleteIfExists(HEIC_PIXEL_PROBE);
        }
    }

    private OcrMyPdfAdapter adapterMitGrenzen(long maxPixel, int maxSeiten) {
        var einstellungen = new OcrEinstellungen(Duration.ofMinutes(5), 1, 512L * 1024 * 1024, maxPixel, maxSeiten,
                BASIS, Optional.of(URI.create(dienstAdresse)), "/usr/bin:/bin");
        var starter = new Werkzeugstarter(einstellungen, Clock.systemUTC()) {
            @Override
            Lauf ausfuehren(Befehl befehl, Path laufverzeichnis, Instant frist) throws InterruptedException {
                befehle.add(befehl);
                return super.ausfuehren(befehl, laufverzeichnis, frist);
            }
        };
        return new OcrMyPdfAdapter(einstellungen, starter, Clock.systemUTC());
    }

    private static byte[] synthetischesBild(int breite, int hoehe) {
        return OcrTestdateien.png(neuesBild(breite, hoehe));
    }

    private static BufferedImage grosseScanSeite() {
        BufferedImage bild = new BufferedImage(4960, 7016, BufferedImage.TYPE_BYTE_GRAY);
        Graphics2D grafik = bild.createGraphics();
        grafik.setColor(Color.WHITE);
        grafik.fillRect(0, 0, bild.getWidth(), bild.getHeight());
        grafik.setColor(Color.BLACK);
        grafik.setFont(new java.awt.Font(java.awt.Font.SANS_SERIF, java.awt.Font.PLAIN, 120));
        grafik.drawString("Synthetische Testseite", 300, 600);
        grafik.dispose();
        return bild;
    }

    private static BufferedImage neuesBild(int breite, int hoehe) {
        BufferedImage bild = new BufferedImage(breite, hoehe, BufferedImage.TYPE_INT_RGB);
        Graphics2D grafik = bild.createGraphics();
        grafik.setColor(Color.WHITE);
        grafik.fillRect(0, 0, breite, hoehe);
        grafik.dispose();
        return bild;
    }

    private static byte[] tiffMitZweiSeiten() throws IOException {
        var writer = ImageIO.getImageWritersByFormatName("tiff").next();
        try (var bytes = new ByteArrayOutputStream(); var aus = new MemoryCacheImageOutputStream(bytes)) {
            writer.setOutput(aus);
            writer.prepareWriteSequence(null);
            writer.writeToSequence(new IIOImage(neuesBild(99, 100), null, null), null);
            writer.writeToSequence(new IIOImage(neuesBild(101, 100), null, null), null);
            writer.endWriteSequence();
            aus.flush();
            return bytes.toByteArray();
        } finally {
            writer.dispose();
        }
    }

    private static byte[] pngMitAufloesung(int breite, int hoehe, int pixelProMeter) throws IOException {
        BufferedImage bild = neuesBild(breite, hoehe);
        var writer = ImageIO.getImageWritersByFormatName("png").next();
        try (var bytes = new ByteArrayOutputStream(); var aus = new MemoryCacheImageOutputStream(bytes)) {
            writer.setOutput(aus);
            var metadata = writer.getDefaultImageMetadata(ImageTypeSpecifier.createFromRenderedImage(bild), null);
            var phys = new IIOMetadataNode("pHYs");
            phys.setAttribute("pixelsPerUnitXAxis", Integer.toString(pixelProMeter));
            phys.setAttribute("pixelsPerUnitYAxis", Integer.toString(pixelProMeter));
            phys.setAttribute("unitSpecifier", "meter");
            var wurzel = new IIOMetadataNode("javax_imageio_png_1.0");
            wurzel.appendChild(phys);
            metadata.mergeTree("javax_imageio_png_1.0", wurzel);
            writer.write(null, new IIOImage(bild, null, metadata), null);
            aus.flush();
            return bytes.toByteArray();
        } finally {
            writer.dispose();
        }
    }

    private static byte[] pdfMitFormat(float breite, float hoehe) throws IOException {
        try (PDDocument dokument = new PDDocument(); ByteArrayOutputStream ausgabe = new ByteArrayOutputStream()) {
            dokument.addPage(new PDPage(new PDRectangle(breite, hoehe)));
            dokument.save(ausgabe);
            return ausgabe.toByteArray();
        }
    }

    /** Prüft während der Verwertung (die Dateien bestehen nur dann) und danach, dass das Laufverzeichnis weg ist. */
    private Pruefung verarbeiten(OcrEingabe eingabe) throws Exception {
        Pruefung p = adapter.verarbeiten(eingabe, ergebnis -> {
            try {
                boolean pdfa = ergebnis.pdfa().isPresent() && PdfaPruefung.istPdfa2b(ergebnis.pdfa().get());
                for (Path vorschau : ergebnis.vorschaubilder()) {
                    assertThat(Files.readAllBytes(vorschau)).startsWith(0x89, 'P', 'N', 'G');
                }
                return new Pruefung(ergebnis, pdfa,
                        ergebnis.vorschaubilder().stream().map(v -> v.getFileName().toString()).toList());
            } catch (IOException e) {
                throw e;
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });
        assertThat(laufverzeichnisse()).isEmpty();
        return p;
    }

    private static List<Path> laufverzeichnisse() throws IOException {
        if (!Files.exists(BASIS)) {
            return List.of();
        }
        try (Stream<Path> inhalt = Files.list(BASIS)) {
            return inhalt.toList();
        }
    }

    private static OcrQuelle quelle(Quelltyp typ, byte[] inhalt) {
        return new OcrQuelle(typ, () -> new ByteArrayInputStream(inhalt));
    }

    private static String sha256(Path datei) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(datei)));
    }

    private record Pruefung(OcrErgebnis ergebnis, boolean pdfa, List<String> vorschauNamen) {
    }
}
