package ch.urinet.archiv.stapel.adapter.out.pdf;

import ch.urinet.archiv.stapel.domain.AnalysierteSeite;
import ch.urinet.archiv.stapel.domain.TrennblattCode;
import ch.urinet.archiv.stapel.domain.TrennblattSatz;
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
import org.junit.jupiter.api.Test;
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
        var seiten = new PdfBoxSeitenAnalyse().analysieren(datei, SCHWELLE);
        assertThat(seiten).extracting(AnalysierteSeite::nummer).containsExactly(1, 2);
        assertThat(seiten).extracting(AnalysierteSeite::typ)
                .containsExactly(AnalysierteSeite.Typ.LEER, AnalysierteSeite.Typ.INHALT);
        assertThat(seiten.get(0).tintenanteil()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(seiten.get(1).tintenanteil()).isGreaterThan(SCHWELLE);
    }

    @Test
    void lehntUngueltigeUndZuGrosseSeitenAb() throws Exception {
        Path ungueltig = temp.resolve("ungueltig.pdf");
        Files.writeString(ungueltig, "kein PDF");
        assertThatThrownBy(() -> new PdfBoxSeitenAnalyse().analysieren(ungueltig, SCHWELLE))
                .isInstanceOf(IOException.class);
        Path gross = temp.resolve("gross.pdf");
        try (PDDocument dokument = new PDDocument()) {
            dokument.addPage(new PDPage(new PDRectangle(10_000, 10_000)));
            dokument.save(gross.toFile());
        }
        assertThatThrownBy(() -> new PdfBoxSeitenAnalyse().analysieren(gross, SCHWELLE))
                .isInstanceOf(IOException.class);
        Path viele = temp.resolve("viele.pdf");
        try (PDDocument dokument = new PDDocument()) {
            for (int i = 0; i < 301; i++) {
                dokument.addPage(new PDPage(PDRectangle.A4));
            }
            dokument.save(viele.toFile());
        }
        assertThatThrownBy(() -> new PdfBoxSeitenAnalyse().analysieren(viele, SCHWELLE))
                .isInstanceOf(IOException.class);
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
        var seite = new PdfBoxSeitenAnalyse().analysieren(datei, SCHWELLE).getFirst();
        assertThat(seite.typ()).isEqualTo(AnalysierteSeite.Typ.ORDNER);
        assertThat(seite.code()).isEqualTo(code);
    }

    @ParameterizedTest
    @ValueSource(strings = {"JBIG2Decode", "JPXDecode", "DCTDecode"})
    void nichtDekodierbareBilderBrechenRasterungAb(String filter) throws Exception {
        Path datei = pdfMitDefektemBild(filter);

        assertThatThrownBy(() -> new PdfBoxSeitenAnalyse().analysieren(datei, SCHWELLE))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("PDF-Seite konnte nicht gerendert werden");
    }

    @ParameterizedTest
    @ValueSource(ints = {300, 600})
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
        var seite = new PdfBoxSeitenAnalyse().analysieren(pdf, SCHWELLE).getFirst();

        assertThat(seite.typ()).isEqualTo(AnalysierteSeite.Typ.INHALT);
        assertThat(seite.tintenanteil()).isGreaterThan(SCHWELLE);
    }

    @Test
    void zeitgrenzeBeendetDenProzessUndGibtDenPlatzWiederFrei() throws Exception {
        Path datei = temp.resolve("stapel.pdf");
        try (PDDocument dokument = new PDDocument()) {
            dokument.addPage(new PDPage(PDRectangle.A4));
            dokument.save(datei.toFile());
        }
        assertThatThrownBy(() -> new PdfBoxSeitenAnalyse(Duration.ofMillis(1)).analysieren(datei, SCHWELLE))
                .isInstanceOf(IOException.class).hasMessageContaining("Zeitgrenze");
        assertThat(new PdfBoxSeitenAnalyse().analysieren(datei, SCHWELLE)).hasSize(1);
        try (var dateien = Files.list(temp)) {
            assertThat(dateien.map(path -> path.getFileName().toString())).containsExactly("stapel.pdf");
        }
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
                new PdfBoxSeitenAnalyse().analysieren(datei, SCHWELLE);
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
}
