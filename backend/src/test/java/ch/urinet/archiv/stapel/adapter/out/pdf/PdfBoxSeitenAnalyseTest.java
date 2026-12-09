package ch.urinet.archiv.stapel.adapter.out.pdf;

import ch.urinet.archiv.stapel.application.ScanPdfPort;
import ch.urinet.archiv.stapel.domain.AnalysierteSeite;
import ch.urinet.archiv.stapel.domain.TrennblattCode;
import ch.urinet.archiv.stapel.domain.TrennblattSatz;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.qrcode.QRCodeWriter;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.cos.COSStream;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.PDResources;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.common.PDStream;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PdfBoxSeitenAnalyseTest {
    private static final BigDecimal SCHWELLE = new BigDecimal("0.005");
    @TempDir Path temp;

    @Test
    void analysiertSeitenEinzelnUndInReihenfolge() throws Exception {
        Path datei = temp.resolve("stapel.pdf");
        try (PDDocument dokument = new PDDocument()) {
            dokument.addPage(new PDPage(PDRectangle.A4));
            PDPage inhalt = new PDPage(PDRectangle.A4);
            dokument.addPage(inhalt);
            try (var stream = new PDPageContentStream(dokument, inhalt)) {
                stream.addRect(150, 200, 200, 200);
                stream.fill();
            }
            dokument.save(datei.toFile());
        }
        var seiten = analyseStandard().analysieren(datei, SCHWELLE);
        assertThat(seiten).extracting(AnalysierteSeite::nummer).containsExactly(1, 2);
        assertThat(seiten).extracting(AnalysierteSeite::typ)
                .containsExactly(AnalysierteSeite.Typ.LEER, AnalysierteSeite.Typ.INHALT);
        assertThat(seiten.get(0).tintenanteil()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(seiten.get(1).tintenanteil()).isGreaterThan(SCHWELLE);
        assertThat(seiten).extracting(AnalysierteSeite::aufloesungDpi).containsExactly(null, null);
    }

    @Test
    void lehntUngueltigeUndZuGrosseSeitenAb() throws Exception {
        Path ungueltig = temp.resolve("ungueltig.pdf");
        Files.writeString(ungueltig, "kein PDF");
        assertThatThrownBy(() -> analyseStandard().analysieren(ungueltig, SCHWELLE))
                .isInstanceOf(IOException.class);
        Path gross = temp.resolve("gross.pdf");
        try (PDDocument dokument = new PDDocument()) {
            dokument.addPage(new PDPage(new PDRectangle(10_000, 10_000)));
            dokument.save(gross.toFile());
        }
        assertThatThrownBy(() -> analyseStandard().analysieren(gross, SCHWELLE))
                .isInstanceOf(IOException.class);
        Path viele = temp.resolve("viele.pdf");
        try (PDDocument dokument = new PDDocument()) {
            for (int i = 0; i < 301; i++) {
                dokument.addPage(new PDPage(PDRectangle.A4));
            }
            dokument.save(viele.toFile());
        }
        assertThatThrownBy(() -> analyseStandard().analysieren(viele, SCHWELLE))
                .isInstanceOf(IOException.class);
    }

    @Test
    void nutztKonfigurierteGroessenUndSeitengrenzen() throws Exception {
        Path datei = temp.resolve("grenzen.pdf");
        try (PDDocument dokument = new PDDocument()) {
            dokument.addPage(new PDPage(PDRectangle.A4));
            dokument.addPage(new PDPage(PDRectangle.A4));
            dokument.save(datei.toFile());
        }

        assertThatThrownBy(() -> new PdfBoxSeitenAnalyse(Files.size(datei) - 1, 300,
                Duration.ofSeconds(30), Duration.ofMinutes(10)).analysieren(datei, SCHWELLE))
                .isInstanceOf(IOException.class).hasMessageContaining("Grössengrenze");
        assertThatThrownBy(() -> new PdfBoxSeitenAnalyse(Files.size(datei) + 1, 1,
                Duration.ofSeconds(30), Duration.ofMinutes(10)).analysieren(datei, SCHWELLE))
                .isInstanceOf(IOException.class);
        assertThatThrownBy(() -> new ScanPdfPruefung(1).seiten(datei, Files.size(datei),
                Files.size(datei) + 1, temp))
                .isInstanceOf(ScanPdfPort.UngueltigesPdf.class);
    }

    @Test
    void erkenntGedrehtesDeckblattAuchUeberDieProzessgrenze() throws Exception {
        TrennblattCode code = TrennblattCode.ordner("Unterlagen & Zürich");
        byte[] pdf = new PdfBoxTrennblattPdf().erzeugen(List.of(new TrennblattSatz(code, code.titel(), 1)));
        Path datei = temp.resolve("deckblatt.pdf");
        try (PDDocument dokument = Loader.loadPDF(pdf)) {
            dokument.getPage(0).setRotation(90);
            dokument.save(datei.toFile());
        }
        var seite = analyseStandard().analysieren(datei, SCHWELLE).getFirst();
        assertThat(seite.typ()).isEqualTo(AnalysierteSeite.Typ.ORDNER);
        assertThat(seite.code()).isEqualTo(code);
    }

    @Test
    @Tag("spec-09")
    @Tag("req-3.1")
    void ungueltigeTrennblattCodesBleibenSeiteninhalt() throws Exception {
        Path datei = temp.resolve("seiten.pdf");
        try (PDDocument dokument = new PDDocument()) {
            for (String text : List.of("URINET-TRENN;v=2;art=QUITTUNG",
                    "URINET-ORDNER;v=1;titel=Probe;titel=Andere",
                    "URINET-TRENN;v=1;art=QUITTUNG;extra=1")) {
                var matrix = new QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 300, 300);
                var bild = new BufferedImage(300, 300, BufferedImage.TYPE_BYTE_GRAY);
                for (int y = 0; y < 300; y++) {
                    for (int x = 0; x < 300; x++) {
                        bild.getRaster().setSample(x, y, 0, matrix.get(x, y) ? 0 : 255);
                    }
                }
                PDPage seite = new PDPage(PDRectangle.A4);
                dokument.addPage(seite);
                try (var inhalt = new PDPageContentStream(dokument, seite)) {
                    inhalt.drawImage(LosslessFactory.createFromImage(dokument, bild), 200, 300, 170, 170);
                }
            }
            dokument.save(datei.toFile());
        }
        var seiten = analyseStandard().analysieren(datei, SCHWELLE);
        assertThat(seiten).extracting(AnalysierteSeite::typ).containsOnly(AnalysierteSeite.Typ.INHALT);
        assertThat(seiten).extracting(AnalysierteSeite::code).containsOnlyNulls();
    }

    @ParameterizedTest
    @ValueSource(strings = {"JBIG2Decode", "JPXDecode", "DCTDecode"})
    void nichtDekodierbareBilderBrechenRasterungAb(String filter) throws Exception {
        Path datei = pdfMitDefektemBild(filter);

        assertThatThrownBy(() -> analyseStandard().analysieren(datei, SCHWELLE))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("PDF-Seite konnte nicht gerendert werden");
    }

    @Test
    void jbig2BildWirdImWorkerprozessDekodiert() throws Exception {
        Path datei = pdfMitSynthetischemJbig2Bild();

        var seite = analyseStandard().analysieren(datei, SCHWELLE).getFirst();

        assertThat(seite.typ()).isEqualTo(AnalysierteSeite.Typ.INHALT);
        assertThat(seite.tintenanteil()).isGreaterThan(SCHWELLE);
    }

    @ParameterizedTest
    @ValueSource(ints = {150, 300, 600})
    void farbigerA4ScanWirdUeberDieProzessgrenzeGerendert(int dpi) throws Exception {
        Path scan = temp.resolve("scan-" + dpi + ".jpg");
        int breite = Math.round(PDRectangle.A4.getWidth() / 72 * dpi);
        int hoehe = Math.round(PDRectangle.A4.getHeight() / 72 * dpi);
        BufferedImage bild = new BufferedImage(breite, hoehe, BufferedImage.TYPE_3BYTE_BGR);
        try {
            Graphics2D grafik = bild.createGraphics();
            try {
                grafik.setColor(Color.WHITE);
                grafik.fillRect(0, 0, breite, hoehe);
                grafik.setColor(new Color(25, 55, 85));
                grafik.fillRect(breite / 5, hoehe / 3, breite * 3 / 5, hoehe / 8);
            } finally {
                grafik.dispose();
            }
            assertThat(ImageIO.write(bild, "jpeg", scan.toFile())).isTrue();
        } finally {
            bild.flush();
        }

        Path pdf = pdfMitScan(scan);
        var seite = analyseStandard().analysieren(pdf, SCHWELLE).getFirst();

        assertThat(seite.typ()).isEqualTo(AnalysierteSeite.Typ.INHALT);
        assertThat(seite.tintenanteil()).isGreaterThan(SCHWELLE);
        assertThat(seite.aufloesungDpi().doubleValue()).isCloseTo(dpi, org.assertj.core.data.Offset.offset(0.1));
    }

    @Test
    void aufloesungNutztDasGroessteGezeichneteBildUndDieSeiteneinheit() throws Exception {
        Path datei = temp.resolve("mehrere-bilder.pdf");
        try (PDDocument dokument = new PDDocument()) {
            PDPage seite = new PDPage(new PDRectangle(72, 72));
            seite.setUserUnit(2);
            dokument.addPage(seite);
            BufferedImage klein = new BufferedImage(100, 100, BufferedImage.TYPE_BYTE_GRAY);
            BufferedImage gross = new BufferedImage(300, 300, BufferedImage.TYPE_BYTE_GRAY);
            BufferedImage ungenutzt = new BufferedImage(600, 600, BufferedImage.TYPE_BYTE_GRAY);
            seite.setResources(new PDResources());
            seite.getResources().add(LosslessFactory.createFromImage(dokument, ungenutzt));
            try (PDPageContentStream inhalt = new PDPageContentStream(dokument, seite)) {
                inhalt.drawImage(LosslessFactory.createFromImage(dokument, klein), 0, 0, 72, 72);
                inhalt.drawImage(LosslessFactory.createFromImage(dokument, gross), 0, 0, 36, 36);
            } finally {
                klein.flush();
                gross.flush();
                ungenutzt.flush();
            }
            dokument.save(datei.toFile());
        }

        assertThat(analyseStandard().analysieren(datei, SCHWELLE).getFirst().aufloesungDpi())
                .isEqualByComparingTo("150");
    }

    @Test
    void zeitgrenzeBeendetDenProzessUndGibtDenPlatzWiederFrei() throws Exception {
        Path datei = temp.resolve("stapel.pdf");
        try (PDDocument dokument = new PDDocument()) {
            dokument.addPage(new PDPage(PDRectangle.A4));
            dokument.save(datei.toFile());
        }
        assertThatThrownBy(() -> new PdfBoxSeitenAnalyse(Duration.ofMillis(1), Duration.ofMinutes(10))
                .analysieren(datei, SCHWELLE))
                .isInstanceOf(IOException.class).hasMessageContaining("Zeitgrenze");
        assertThat(analyseStandard().analysieren(datei, SCHWELLE)).hasSize(1);
        try (var dateien = Files.list(temp)) {
            assertThat(dateien.map(path -> path.getFileName().toString())).containsExactly("stapel.pdf");
        }
    }

    @Test
    void gesamtzeitgrenzeBeendetDieAnalyseUndLaesstDasOriginalUnveraendert() throws Exception {
        Path datei = temp.resolve("stapel-mit-zwei-seiten.pdf");
        try (PDDocument dokument = new PDDocument()) {
            dokument.addPage(new PDPage(PDRectangle.A4));
            dokument.addPage(new PDPage(PDRectangle.A4));
            dokument.save(datei.toFile());
        }

        assertThatThrownBy(() -> new PdfBoxSeitenAnalyse(Duration.ofSeconds(30), Duration.ofMillis(1))
                .analysieren(datei, SCHWELLE))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("Gesamtzeitgrenze der Stapelanalyse überschritten");
        assertThat(Files.size(datei)).isPositive();
        assertThat(analyseStandard().analysieren(datei, SCHWELLE)).hasSize(2);
    }

    @Test
    void unterbrechungBeendetDenProzessUndRaeumtAuf() throws Exception {
        Path datei = temp.resolve("unterbrechung.pdf");
        try (PDDocument dokument = new PDDocument()) {
            dokument.addPage(new PDPage(PDRectangle.A4));
            dokument.save(datei.toFile());
        }
        var fehler = new AtomicReference<Throwable>();
        Thread analyse = Thread.ofPlatform().start(() -> {
            try {
                analyseStandard().analysieren(datei, SCHWELLE);
            } catch (IOException | InterruptedException e) {
                fehler.set(e);
            }
        });
        long ende = System.nanoTime() + Duration.ofSeconds(5).toNanos();
        boolean gestartet = false;
        while (System.nanoTime() < ende && analyse.isAlive()) {
            try (var dateien = Files.list(temp)) {
                gestartet = dateien.anyMatch(pfad -> pfad.getFileName().toString().startsWith("seitenanalyse-"));
            }
            if (gestartet) {
                break;
            }
            Thread.sleep(5);
        }
        analyse.interrupt();
        analyse.join(Duration.ofSeconds(10));
        assertThat(gestartet).isTrue();
        assertThat(analyse.isAlive()).isFalse();
        assertThat(fehler.get()).isInstanceOf(InterruptedException.class);
        try (var dateien = Files.list(temp)) {
            assertThat(dateien.map(pfad -> pfad.getFileName().toString())).containsExactly("unterbrechung.pdf");
        }
    }
    private Path pdfMitDefektemBild(String filter) throws IOException {
        Path datei = temp.resolve("defektes-" + filter + ".pdf");
        try (PDDocument dokument = new PDDocument()) {
            PDPage seite = new PDPage(PDRectangle.A4);
            dokument.addPage(seite);
            PDResources ressourcen = new PDResources();
            seite.setResources(ressourcen);
            COSStream bildStrom = dokument.getDocument().createCOSStream();
            bildStrom.setInt(COSName.WIDTH, 16);
            bildStrom.setInt(COSName.HEIGHT, 16);
            bildStrom.setInt(COSName.BITS_PER_COMPONENT, 8);
            bildStrom.setItem(COSName.COLORSPACE, COSName.DEVICEGRAY);
            try (OutputStream ausgabe = bildStrom.createRawOutputStream()) {
                ausgabe.write("not a decodable image stream".getBytes(StandardCharsets.US_ASCII));
            }
            bildStrom.setItem(COSName.FILTER, COSName.getPDFName(filter));
            PDImageXObject bild = new PDImageXObject(new PDStream(bildStrom), ressourcen);
            try (PDPageContentStream inhalt = new PDPageContentStream(dokument, seite)) {
                inhalt.drawImage(bild, 100, 100, 100, 100);
            }
            dokument.save(datei.toFile());
        }
        return datei;
    }

    private Path pdfMitSynthetischemJbig2Bild() throws IOException {
        Path datei = temp.resolve("synthetisches-jbig2.pdf");
        try (PDDocument dokument = new PDDocument()) {
            PDPage seite = new PDPage(PDRectangle.A4);
            dokument.addPage(seite);
            PDResources ressourcen = new PDResources();
            seite.setResources(ressourcen);
            COSStream bildStrom = dokument.getDocument().createCOSStream();
            bildStrom.setInt(COSName.WIDTH, 2);
            bildStrom.setInt(COSName.HEIGHT, 1);
            bildStrom.setInt(COSName.BITS_PER_COMPONENT, 1);
            bildStrom.setItem(COSName.COLORSPACE, COSName.DEVICEGRAY);
            bildStrom.setItem(COSName.FILTER, COSName.getPDFName("JBIG2Decode"));
            try (OutputStream ausgabe = bildStrom.createRawOutputStream()) {
                ausgabe.write(jbig2SeiteMitSchwarzenPixeln());
            }
            PDImageXObject bild = new PDImageXObject(new PDStream(bildStrom), ressourcen);
            try (PDPageContentStream inhalt = new PDPageContentStream(dokument, seite)) {
                inhalt.drawImage(bild, 0, 0, PDRectangle.A4.getWidth(), PDRectangle.A4.getHeight());
            }
            dokument.save(datei.toFile());
        }
        return datei;
    }

    private static byte[] jbig2SeiteMitSchwarzenPixeln() throws IOException {
        byte[] mmr = mmrSchwarzweissZeile();
        try (var bytes = new java.io.ByteArrayOutputStream();
             var ausgabe = new java.io.DataOutputStream(bytes)) {
            segmentKopf(ausgabe, 1, 48, 1, 19);
            ausgabe.writeInt(2);
            ausgabe.writeInt(1);
            ausgabe.writeInt(0);
            ausgabe.writeInt(0);
            ausgabe.writeByte(0);
            ausgabe.writeShort(0);

            segmentKopf(ausgabe, 2, 38, 1, 18 + mmr.length);
            ausgabe.writeInt(2);
            ausgabe.writeInt(1);
            ausgabe.writeInt(0);
            ausgabe.writeInt(0);
            ausgabe.writeByte(0);
            ausgabe.writeByte(1);
            ausgabe.write(mmr);

            segmentKopf(ausgabe, 3, 49, 1, 0);
            return bytes.toByteArray();
        }
    }

    private static byte[] mmrSchwarzweissZeile() {
        // MMR: horizontal mode, white run 0, black run 2, End-of-Block.
        String bits = "001" + "00110101" + "11" + "000000000001" + "000000000001";
        byte[] bytes = new byte[(bits.length() + 7) / 8];
        for (int i = 0; i < bits.length(); i++) {
            if (bits.charAt(i) == '1') {
                bytes[i / 8] |= (byte) (1 << (7 - i % 8));
            }
        }
        return bytes;
    }

    private static void segmentKopf(java.io.DataOutputStream ausgabe, int nummer, int typ, int seite, int laenge)
            throws IOException {
        ausgabe.writeInt(nummer);
        ausgabe.writeByte(typ);
        ausgabe.writeByte(0);
        ausgabe.writeByte(seite);
        ausgabe.writeInt(laenge);
    }

    private Path pdfMitScan(Path scan) throws IOException {
        Path datei = temp.resolve("farbscan.pdf");
        try (PDDocument dokument = new PDDocument()) {
            PDPage seite = new PDPage(PDRectangle.A4);
            dokument.addPage(seite);
            PDImageXObject bild = PDImageXObject.createFromFileByContent(scan.toFile(), dokument);
            try (PDPageContentStream inhalt = new PDPageContentStream(dokument, seite)) {
                inhalt.drawImage(bild, 0, 0, PDRectangle.A4.getWidth(), PDRectangle.A4.getHeight());
            }
            dokument.save(datei.toFile());
        }
        return datei;
    }

    private static PdfBoxSeitenAnalyse analyseStandard() {
        return new PdfBoxSeitenAnalyse(Duration.ofSeconds(30), Duration.ofMinutes(10));
    }
}
