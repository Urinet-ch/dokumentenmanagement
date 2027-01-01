package ch.urinet.archiv.verarbeitung.adapter.out.ocr;

import ch.urinet.archiv.ki.adapter.out.bild.PpmLeser;
import ch.urinet.archiv.verarbeitung.application.OcrPort.Render;
import ch.urinet.archiv.verarbeitung.domain.OcrFehlgeschlagen;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Aufrufe der Werkzeuge für die Modelleingabe (Review PR #93, M1 und M3) ohne Docker: ein Starter, der nur die
 * Befehle festhält und die erwarteten Dateien anlegt. Die Pixelgrenze bei MediaBox ≠ CropBox und am Rand (Review PR
 * #120) prüfen zwei Tests zusätzlich mit den echten Werkzeugen im Werkzeug-Dienst.
 */
class OcrMyPdfAdapterRenderTest {

    private static final double A4_BREITE = 595.276;
    private static final double A4_HOEHE = 841.89;
    private static final long PIXEL_MAX = 8_750_000;

    @TempDir
    Path arbeit;

    @Test
    void layoutTextWieImGoldenLauf() throws Exception {
        Fake starter = new Fake("Pages: 1\n");
        String text = adapter(starter).layoutText(pdf(), Duration.ofSeconds(30));

        assertThat(text).isEqualTo("Text mit  Layout");
        assertThat(starter.befehle).extracting(Befehl::programm).containsExactly("pdfinfo", "pdftotext");
        assertThat(starter.befehle.getLast().argumente()).containsSubsequence("-layout", "-enc", "UTF-8");
    }

    @Test
    void abgelaufeneFormularfristLaesstDenBisherigenVolltextStehen() throws Exception {
        Path eingang = arbeit.resolve("formular.pdf");
        try (PDDocument dokument = new PDDocument()) {
            dokument.addPage(new PDPage());
            dokument.save(eingang.toFile());
        }
        Path verzeichnis = arbeit.resolve("formular-arbeit");
        Files.createDirectories(verzeichnis);
        assertThatThrownBy(() -> PdfFormularwerte.lesen(eingang, verzeichnis, Instant.EPOCH, Clock.systemUTC()))
                .isInstanceOf(java.io.IOException.class);

        assertThat(adapter(new Fake("Pages: 1\n"))
                .formularwerteErgaenzen(eingang, "bisheriger Volltext", verzeichnis, Instant.EPOCH))
                .isEqualTo("bisheriger Volltext");
    }

    @Test
    void graustufigMit300DpiBeiA4UndDieLetzteSeite() throws Exception {
        Fake starter = new Fake(info(5, A4_BREITE, A4_HOEHE));
        List<Path> seiten = adapter(starter).seitenbilder(pdf(),
                new Render(2, false, PIXEL_MAX, Duration.ofSeconds(30)), List::copyOf);

        List<Befehl> render = starter.befehle.stream().filter(b -> b.programm().equals("pdftoppm")).toList();
        assertThat(render).hasSize(3).allSatisfy(b -> assertThat(b.argumente()).contains("-gray")
                .containsSubsequence("-r", "300").containsSubsequence("-tiff", "-tiffcompression", "lzw")
                .doesNotContain("-png"));
        assertThat(render).extracting(b -> b.argumente().get(b.argumente().indexOf("-f") + 1))
                .containsExactly("1", "2", "5");
        assertThat(seiten).hasSize(3);
    }

    @Test
    void farbigOhneGrayAlsPpm() throws Exception {
        Fake starter = new Fake(info(1, A4_BREITE, A4_HOEHE));
        List<Path> seiten = adapter(starter).seitenbilder(pdf(), new Render(3, true, PIXEL_MAX, Duration.ofSeconds(30)),
                List::copyOf);

        assertThat(seiten).singleElement().satisfies(p -> assertThat(p.toString()).endsWith(".ppm"));
        assertThat(starter.befehle).filteredOn(b -> b.programm().equals("pdftoppm")).singleElement()
                .satisfies(b -> assertThat(b.argumente()).doesNotContain("-gray").containsSubsequence("-r", "300")
                        .doesNotContain("-png", "-tiff", "-jpeg"));
    }

    @Test
    void mehrseitigerFarbscanDurchlaeuftOcrUndRendern() throws Exception {
        Path root = arbeit.resolve("ocr");
        Files.createDirectories(root);
        Path job = Files.createTempDirectory(root, "lauf-");
        Path eingang = job.resolve("quelle-1.pdf");
        Files.write(eingang, OcrTestdateien.bildPdf(Collections.nCopies(12, farbigeSeite())));

        try (WerkzeugTestDienst dienst = WerkzeugTestDienst.starten(root)) {
            OcrEinstellungen einstellungen = new OcrEinstellungen(Duration.ofMinutes(8), 1, root,
                    Optional.of(dienst.adresse()), "/usr/bin:/bin");
            Werkzeugstarter starter = new Werkzeugstarter(einstellungen, Clock.systemUTC());
            Werkzeugstarter.Lauf ocr = starter.ausfuehren(Befehl.von("ocrmypdf", "--output-type", "pdfa-2",
                    "--rotate-pages", "--deskew", "--max-image-mpixels", "8.75", "-l", "deu+eng", "--jobs", "1",
                    "--oversample", "10", eingang.toString(), job.resolve("pdfa.pdf").toString()), job,
                    Instant.now().plus(Duration.ofMinutes(8)));
            assertThat(ocr.exitCode()).as(ocr.ausgabe()).isZero();

            long gerenderteBytes = 0;
            for (int seite = 1; seite <= 12; seite++) {
                Werkzeugstarter.Lauf render = starter.ausfuehren(Befehl.von("pdftoppm", "-q", "-r", "300", "-f",
                        Integer.toString(seite), "-l", Integer.toString(seite), job.resolve("pdfa.pdf").toString(),
                        "seite"), job, Instant.now().plus(Duration.ofMinutes(2)));
                assertThat(render.exitCode()).as("Seite %d: %s", seite, render.ausgabe()).isZero();
                Path bild = job.resolve(String.format("seite-%02d.ppm", seite));
                assertThat(bild).exists();
                gerenderteBytes += Files.size(bild);
            }
            assertThat(gerenderteBytes).isGreaterThan(100L * 1024 * 1024);
        }
    }

    @Test
    void grosseFotosErgebenEinPdfUeber100MiB() throws Exception {
        Path root = Files.createDirectories(arbeit.resolve("ocr"));
        Path job = Files.createTempDirectory(root, "lauf-");
        byte[] jpeg = OcrTestdateien.jpeg(farbigeSeite());
        byte[] segment = new byte[65533];
        List<String> argumente = new ArrayList<>(List.of("-o", job.resolve("bilder.pdf").toString()));
        for (int i = 1; i <= 19; i++) {
            Path foto = job.resolve("quelle-" + i + ".jpg");
            try (var ausgabe = Files.newOutputStream(foto)) {
                ausgabe.write(jpeg, 0, 2);
                for (int j = 0; j < 97; j++) {
                    ausgabe.write(new byte[]{(byte) 0xff, (byte) 0xfe, (byte) 0xff, (byte) 0xff});
                    segment[0] = (byte) i;
                    segment[1] = (byte) j;
                    ausgabe.write(segment);
                }
                ausgabe.write(jpeg, 2, jpeg.length - 2);
            }
            assertThat(Files.size(foto)).isGreaterThan(6L * 1024 * 1024);
            argumente.add(foto.toString());
        }
        try (WerkzeugTestDienst dienst = WerkzeugTestDienst.starten(root)) {
            var einstellungen = new OcrEinstellungen(Duration.ofMinutes(5), 1, root,
                    Optional.of(dienst.adresse()), "/usr/bin:/bin");
            Werkzeugstarter starter = new Werkzeugstarter(einstellungen, Clock.systemUTC());
            Werkzeugstarter.Lauf lauf = starter.ausfuehren(new Befehl("img2pdf", argumente), job,
                    Instant.now().plus(Duration.ofMinutes(5)));
            assertThat(lauf.exitCode()).as(lauf.ausgabe()).isZero();
            assertThat(Files.size(job.resolve("bilder.pdf"))).isGreaterThan(100L * 1024 * 1024);
        }
    }

    @Test
    void grosseFarbbilderWerdenImWerkzeugDienstZuPdf() throws Exception {
        Path root = Files.createDirectories(arbeit.resolve("ocr"));
        try (WerkzeugTestDienst dienst = WerkzeugTestDienst.starten(root)) {
            var einstellungen = new OcrEinstellungen(Duration.ofMinutes(3), 1, root,
                    Optional.of(dienst.adresse()), "/usr/bin:/bin");
            Werkzeugstarter starter = new Werkzeugstarter(einstellungen, Clock.systemUTC());
            for (String format : List.of("tiff", "png")) {
                Path job = Files.createTempDirectory(root, "lauf-");
                Path eingang = job.resolve("quelle-1." + format);
                Path ausgabe = job.resolve("bilder.pdf");
                grossesFarbbild(eingang, format);
                Werkzeugstarter.Lauf lauf = starter.ausfuehren(
                        Befehl.von("img2pdf", "-o", ausgabe.toString(), eingang.toString()), job,
                        Instant.now().plus(Duration.ofMinutes(3)));
                assertThat(lauf.exitCode()).as("%s: %s", format, lauf.ausgabe()).isZero();
                try (PDDocument pdf = Loader.loadPDF(ausgabe.toFile())) {
                    assertThat(pdf.getNumberOfPages()).isEqualTo(1);
                }
            }
        }
    }

    private static void grossesFarbbild(Path datei, String format) throws Exception {
        boolean alpha = format.equals("png");
        BufferedImage bild = new BufferedImage(6000, 6000,
                alpha ? BufferedImage.TYPE_4BYTE_ABGR : BufferedImage.TYPE_3BYTE_BGR);
        Graphics2D grafik = bild.createGraphics();
        grafik.setComposite(AlphaComposite.Src);
        grafik.setColor(new Color(17, 31, 47, alpha ? 127 : 255));
        grafik.fillRect(0, 0, bild.getWidth(), bild.getHeight());
        grafik.dispose();
        var writer = ImageIO.getImageWritersByFormatName(format).next();
        try (var ausgabe = ImageIO.createImageOutputStream(datei.toFile())) {
            writer.setOutput(ausgabe);
            ImageWriteParam parameter = writer.getDefaultWriteParam();
            if (!alpha) {
                parameter.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
                parameter.setCompressionType("LZW");
            }
            writer.write(null, new IIOImage(bild, null, null), parameter);
        } finally {
            writer.dispose();
            bild.flush();
        }
    }

    @Test
    void auftragsverarbeitungLehntUngueltigeUmgebungAb() throws Exception {
        Path pdf = pdf();
        Fake starter = new Fake(info(1, A4_BREITE, A4_HOEHE)) {
            @Override
            Lauf ausfuehren(Befehl befehl, Path laufverzeichnis, Instant frist) {
                if (!befehl.programm().equals("pdfinfo")) {
                    return super.ausfuehren(befehl, laufverzeichnis, frist);
                }
                try {
                    Path ersatz = arbeit.resolve("ersatz");
                    Files.move(laufverzeichnis, ersatz);
                    Files.createSymbolicLink(laufverzeichnis, ersatz);
                    return new Lauf(0, info(1, A4_BREITE, A4_HOEHE));
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            }
        };
        assertThatThrownBy(() -> adapter(starter).layoutText(pdf, Duration.ofSeconds(30)))
                .isInstanceOf(OcrFehlgeschlagen.class);
    }

    @Test
    void dateiVerarbeitungBleibtImAuftrag() throws Exception {
        Path pdf = arbeit.resolve("eingabe.pdf");
        Path fremd = arbeit.resolve("synthetische-datei.txt");
        Files.writeString(fremd, "synthetisch");
        Files.writeString(pdf, "%PDF-1.7");
        Fake starter = new Fake(info(1, A4_BREITE, A4_HOEHE)) {
            @Override
            Lauf ausfuehren(Befehl befehl, Path laufverzeichnis, Instant frist) {
                if (befehl.programm().equals("pdftotext")) {
                    try {
                        Files.createSymbolicLink(Path.of(befehl.argumente().getLast()), fremd);
                        return new Lauf(0, "");
                    } catch (Exception e) {
                        throw new IllegalStateException(e);
                    }
                }
                return super.ausfuehren(befehl, laufverzeichnis, frist);
            }
        };

        assertThatThrownBy(() -> adapter(starter).layoutText(pdf, Duration.ofSeconds(30)))
                .isInstanceOf(OcrFehlgeschlagen.class);
    }

    @Test
    void grosseSeiteMitWenigerDpi() throws Exception {
        Fake starter = new Fake(info(1, 2 * A4_HOEHE, 2 * A4_BREITE * 2));
        adapter(starter).seitenbilder(pdf(), new Render(3, false, PIXEL_MAX, Duration.ofSeconds(30)), List::copyOf);

        Befehl render = starter.befehle.stream().filter(b -> b.programm().equals("pdftoppm")).findFirst()
                .orElseThrow();
        int dpi = Integer.parseInt(render.argumente().get(render.argumente().indexOf("-r") + 1));
        assertThat(dpi).isLessThan(300);
        assertThat((Math.ceil(2 * A4_HOEHE * dpi / 72) + 1) * (Math.ceil(4 * A4_BREITE * dpi / 72) + 1))
                .isLessThanOrEqualTo(PIXEL_MAX);
    }

    @Test
    void grosseMediaBoxBestimmtDieDpi() throws Exception {
        Fake starter = new Fake(info(1, A4_BREITE, A4_HOEHE, "0.00 0.00 2000.00 2000.00"));
        adapter(starter).seitenbilder(pdf(), new Render(3, true, PIXEL_MAX, Duration.ofSeconds(30)), List::copyOf);

        assertThat(starter.befehle).filteredOn(b -> b.programm().equals("pdfinfo")).singleElement()
                .satisfies(b -> assertThat(b.argumente()).contains("-box"));
        Befehl render = starter.befehle.stream().filter(b -> b.programm().equals("pdftoppm")).findFirst()
                .orElseThrow();
        assertThat(render.argumente()).doesNotContain("-cropbox");
        int dpi = Integer.parseInt(render.argumente().get(render.argumente().indexOf("-r") + 1));
        assertThat(dpi).isLessThan(300);
        assertThat((Math.ceil(2000.0 * dpi / 72) + 1) * (Math.ceil(2000.0 * dpi / 72) + 1)).isLessThanOrEqualTo(
                PIXEL_MAX);
    }

    @Test
    void seiteOhneMediaBoxWirdNichtGerendert() throws Exception {
        Fake starter = new Fake("Pages:          1\nPage    1 size: 595.276 x 841.89 pts (A4)\n");
        List<Path> seiten = adapter(starter).seitenbilder(pdf(),
                new Render(3, true, PIXEL_MAX, Duration.ofSeconds(30)), List::copyOf);

        assertThat(seiten).isEmpty();
        assertThat(starter.befehle).noneMatch(b -> b.programm().equals("pdftoppm"));
    }

    @Test
    void seiteninfoNimmtJeRichtungDasGroessereAusMediaBoxUndSize() {
        OcrMyPdfAdapter.Seiteninfo info = OcrMyPdfAdapter.Seiteninfo.lesen(
                info(1, A4_BREITE, A4_HOEHE, "-10.00 -10.00 600.00 850.00")
                        + info(1, A4_BREITE, A4_HOEHE, "0.00 0.00 300.00 2000.00").replace("Page    1", "Page    2"));

        assertThat(info.formate().get(1)).containsExactly(610.0, 860.0);
        assertThat(info.formate().get(2)).containsExactly(A4_BREITE, 2000.0);
    }

    @Test
    void mediaBoxGroesserAlsCropBoxBleibtMitEchtenWerkzeugenUnterDerGrenze() throws Exception {
        Path pdf = arbeit.resolve("mediabox.pdf");
        try (PDDocument dok = new PDDocument()) {
            PDPage seite = new PDPage(new PDRectangle(2000, 2000));
            seite.setCropBox(new PDRectangle(0, 0, (float) A4_BREITE, (float) A4_HOEHE));
            dok.addPage(seite);
            schwarzesFeld(dok, seite);
            dok.save(pdf.toFile());
        }

        List<PpmLeser.Kopf> koepfe = echteSeiten(pdf);

        assertThat(koepfe).singleElement().satisfies(k -> {
            assertThat(k.breite()).isGreaterThan(2000);
            assertThat((long) k.breite() * k.hoehe()).isLessThanOrEqualTo(PIXEL_MAX);
        });
    }

    @Test
    void randformatMitGerundetemPdfinfoBleibtMitEchtenWerkzeugenUnterDerGrenze() throws Exception {
        Path pdf = arbeit.resolve("rand.pdf");
        try (PDDocument dok = new PDDocument()) {
            PDPage seite = new PDPage(new PDRectangle(821, 1000.035f));
            dok.addPage(seite);
            schwarzesFeld(dok, seite);
            dok.save(pdf.toFile());
        }

        List<PpmLeser.Kopf> koepfe = echteSeiten(pdf);

        assertThat(koepfe).singleElement()
                .satisfies(k -> assertThat((long) k.breite() * k.hoehe()).isLessThanOrEqualTo(PIXEL_MAX));
    }

    @Test
    void dpiMitSpielraumFuerGerundetesFormat() {
        // Review PR #120: pdfinfo meldet 1000.03, pdftoppm rendert 1000.035; 235 dpi ergäbe 2680 × 3265 Pixel
        assertThat(OcrMyPdfAdapter.dpi(821, 1000.03, PIXEL_MAX)).hasValue(234);
    }

    @Test
    void dpiBleibtBeiA4UndSinktSonst() {
        assertThat(OcrMyPdfAdapter.dpi(A4_BREITE, A4_HOEHE, PIXEL_MAX)).hasValue(300);
        assertThat(OcrMyPdfAdapter.dpi(A4_BREITE * 4, A4_HOEHE * 4, PIXEL_MAX).getAsInt()).isLessThan(80);
        assertThat(OcrMyPdfAdapter.dpi(1e7, 1e7, PIXEL_MAX)).isEmpty();
        assertThat(OcrMyPdfAdapter.dpi(0, A4_HOEHE, PIXEL_MAX)).isEmpty();
        assertThat(OcrMyPdfAdapter.dpi(Double.NaN, A4_HOEHE, PIXEL_MAX)).isEqualTo(OptionalInt.empty());
    }

    @Test
    void seiteninfoLiestSeitenUndFormate() {
        OcrMyPdfAdapter.Seiteninfo info = OcrMyPdfAdapter.Seiteninfo.lesen(info(3, A4_BREITE, A4_HOEHE));

        assertThat(info.seiten()).isEqualTo(3);
        assertThat(info.formate()).containsOnlyKeys(1, 2, 3);
        assertThat(info.formate().get(2)).containsExactly(A4_BREITE, A4_HOEHE);
    }

    private OcrMyPdfAdapter adapter(Werkzeugstarter starter) {
        OcrEinstellungen einstellungen = einstellungen();
        return new OcrMyPdfAdapter(einstellungen, starter, Clock.systemUTC());
    }

    private OcrEinstellungen einstellungen() {
        return new OcrEinstellungen(Duration.ofMinutes(1), 1, arbeit.resolve("ocr"), Optional.empty(), "/usr/bin");
    }

    private Path pdf() throws Exception {
        Path pdf = arbeit.resolve("eingabe.pdf");
        Files.writeString(pdf, "%PDF-1.7");
        return pdf;
    }

    private static String info(int seiten, double breite, double hoehe) {
        return info(seiten, breite, hoehe, "0.00 0.00 " + breite + " " + hoehe);
    }

    /** Ausgabe von {@code pdfinfo -box} mit derselben MediaBox auf jeder Seite. */
    private static String info(int seiten, double breite, double hoehe, String mediaBox) {
        StringBuilder s = new StringBuilder("Producer: Test\nPages:          " + seiten + "\n");
        for (int i = 1; i <= seiten; i++) {
            String seite = "Page " + String.format("%4d", i);
            s.append(seite).append(" size: ").append(breite).append(" x ").append(hoehe).append(" pts (A4)\n")
                    .append(seite).append(" rot:  0\n")
                    .append(seite).append(" MediaBox:     ").append(mediaBox).append('\n')
                    .append(seite).append(" CropBox:      0.00 0.00 ").append(breite).append(' ').append(hoehe)
                    .append('\n');
        }
        return s.toString();
    }

    private static void schwarzesFeld(PDDocument dok, PDPage seite) throws Exception {
        try (PDPageContentStream inhalt = new PDPageContentStream(dok, seite)) {
            inhalt.setNonStrokingColor(Color.BLACK);
            inhalt.addRect(50, 50, 200, 200);
            inhalt.fill();
        }
    }

    private static java.awt.image.BufferedImage farbigeSeite() {
        var bild = OcrTestdateien.seite(0, "Synthetische Seite");
        Graphics2D grafik = bild.createGraphics();
        grafik.setColor(new Color(210, 45, 45));
        grafik.fillRect(100, 400, 180, 90);
        grafik.setColor(new Color(40, 90, 210));
        grafik.fillRect(340, 400, 180, 90);
        grafik.dispose();
        return bild;
    }

    /** Rendert farbig mit den echten Werkzeugen und gibt die Köpfe der PPM-Seiten zurück. */
    private List<PpmLeser.Kopf> echteSeiten(Path pdf) throws Exception {
        Path root = Path.of("target/ocr-arbeit/render").toAbsolutePath();
        try (WerkzeugTestDienst dienst = WerkzeugTestDienst.starten(root)) {
            OcrEinstellungen echt = new OcrEinstellungen(Duration.ofMinutes(5), 1, root,
                    Optional.of(dienst.adresse()), "/usr/bin:/bin");
            return new OcrMyPdfAdapter(echt).seitenbilder(pdf,
                    new Render(3, true, PIXEL_MAX, Duration.ofMinutes(5)), seiten -> {
                        List<PpmLeser.Kopf> koepfe = new ArrayList<>();
                        for (Path seite : seiten) {
                            koepfe.add(PpmLeser.kopf(seite, Long.MAX_VALUE));
                        }
                        return koepfe;
                    });
        }
    }

    /** Hält Befehle fest; {@code pdfinfo} liefert die Seiteninfo, {@code pdftoppm}/{@code pdftotext} eine Datei. */
    private class Fake extends Werkzeugstarter {

        final List<Befehl> befehle = new ArrayList<>();
        private final String pdfinfo;

        Fake(String pdfinfo) {
            super(einstellungen(), Clock.systemUTC());
            this.pdfinfo = pdfinfo;
        }

        @Override
        Lauf ausfuehren(Befehl befehl, Path laufverzeichnis, Instant frist) {
            befehle.add(befehl);
            List<String> a = befehl.argumente();
            try {
                switch (befehl.programm()) {
                    case "pdfinfo" -> {
                        return new Lauf(0, pdfinfo);
                    }
                    case "pdftotext" -> Files.writeString(Path.of(a.getLast()), "Text mit  Layout",
                            StandardCharsets.UTF_8);
                    case "pdftoppm" -> Files.write(Path.of(a.getLast() + "-" + a.get(a.indexOf("-f") + 1) + (a.contains("-tiff") ? ".tif" : ".ppm")),
                            new byte[]{1});
                    default -> throw new IllegalStateException(befehl.programm());
                }
            } catch (java.io.IOException e) {
                throw new IllegalStateException(e);
            }
            return new Lauf(0, "");
        }
    }
}
