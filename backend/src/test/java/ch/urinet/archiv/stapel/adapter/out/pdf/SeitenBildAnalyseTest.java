package ch.urinet.archiv.stapel.adapter.out.pdf;

import ch.urinet.archiv.stapel.domain.AnalysierteSeite;
import ch.urinet.archiv.stapel.domain.SeitenAnalyse;
import ch.urinet.archiv.stapel.domain.TrennblattCode;
import ch.urinet.archiv.stapel.domain.TrennblattSatz;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.qrcode.QRCodeWriter;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.junit.jupiter.api.Test;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.util.List;
import java.util.Random;

import static org.assertj.core.api.Assertions.assertThat;

class SeitenBildAnalyseTest {
    private static final BigDecimal SCHWELLE = new BigDecimal("0.005");

    @Test
    void grauwertUndRandgrenzeWerdenGenauGemessen() {
        BufferedImage bild = new BufferedImage(100, 100, BufferedImage.TYPE_BYTE_GRAY);
        var raster = bild.getRaster();
        for (int y = 0; y < 100; y++) {
            for (int x = 0; x < 100; x++) {
                raster.setSample(x, y, 0, 255);
            }
        }
        raster.setSample(4, 50, 0, 0);
        raster.setSample(5, 50, 0, 159);
        raster.setSample(6, 50, 0, 160);
        var seite = SeitenBildAnalyse.analysieren(1, bild, SCHWELLE);
        assertThat(seite.tintenanteil()).isEqualByComparingTo("0.000123456790");
        assertThat(seite.typ()).isEqualTo(AnalysierteSeite.Typ.LEER);
    }

    @Test
    void erzeugtesTrennblattBeiAllenDrehungenUndInvertiertAlsInhalt() throws IOException {
        TrennblattCode code = TrennblattCode.trenn("QUITTUNG");
        byte[] pdf = new PdfBoxTrennblattPdf().erzeugen(List.of(new TrennblattSatz(code, "Quittung", 1)));
        try (PDDocument dokument = Loader.loadPDF(pdf)) {
            for (int drehung : List.of(0, 90, 180, 270)) {
                dokument.getPage(0).setRotation(drehung);
                BufferedImage bild = new PDFRenderer(dokument).renderImageWithDPI(0, 150, ImageType.GRAY);
                var seite = SeitenBildAnalyse.analysieren(1, bild, SCHWELLE);
                assertThat(seite.code()).isEqualTo(code);
                assertThat(seite.tintenanteil()).isLessThanOrEqualTo(SeitenAnalyse.MAX_TRENNBLATT_TINTENANTEIL);
                assertThat(seite.typ()).isEqualTo(AnalysierteSeite.Typ.TRENN);
                var raster = bild.getRaster();
                for (int y = 0; y < bild.getHeight(); y++) {
                    for (int x = 0; x < bild.getWidth(); x++) {
                        raster.setSample(x, y, 0, 255 - raster.getSample(x, y, 0));
                    }
                }
                var invertiert = SeitenBildAnalyse.analysieren(1, bild, SCHWELLE);
                assertThat(invertiert.code()).isEqualTo(code);
                assertThat(invertiert.typ()).isEqualTo(AnalysierteSeite.Typ.INHALT);
            }
        }
    }

    @Test
    void schwachGedrucktesLesbaresTrennblattBleibtErkannt() throws IOException {
        TrennblattCode code = TrennblattCode.trenn("QUITTUNG");
        byte[] pdf = new PdfBoxTrennblattPdf().erzeugen(List.of(new TrennblattSatz(code, "Quittung", 1)));
        try (PDDocument dokument = Loader.loadPDF(pdf)) {
            BufferedImage bild = new PDFRenderer(dokument).renderImageWithDPI(0, 150, ImageType.GRAY);
            var raster = bild.getRaster();
            for (int y = 0; y < bild.getHeight(); y++) {
                for (int x = 0; x < bild.getWidth(); x++) {
                    if (raster.getSample(x, y, 0) < 160) {
                        raster.setSample(x, y, 0, 159);
                    }
                }
            }

            var seite = SeitenBildAnalyse.analysieren(1, bild, SCHWELLE);

            assertThat(seite.code()).isEqualTo(code);
            assertThat(seite.typ()).isEqualTo(AnalysierteSeite.Typ.TRENN);
            assertThat(seite.tintenanteil()).isLessThanOrEqualTo(SeitenAnalyse.MAX_TRENNBLATT_TINTENANTEIL);
        }
    }

    @Test
    void dichtesDeckblattIstLesbar() throws IOException {
        TrennblattCode code = TrennblattCode.ordner("ẞ".repeat(60));
        byte[] pdf = new PdfBoxTrennblattPdf().erzeugen(List.of(new TrennblattSatz(code, code.titel(), 1)));
        try (PDDocument dokument = Loader.loadPDF(pdf)) {
            BufferedImage bild = new PDFRenderer(dokument).renderImageWithDPI(0, 150, ImageType.GRAY);
            var seite = SeitenBildAnalyse.analysieren(1, bild, SCHWELLE);
            assertThat(seite.code()).isEqualTo(code);
            assertThat(seite.tintenanteil()).isLessThanOrEqualTo(SeitenAnalyse.MAX_TRENNBLATT_TINTENANTEIL);
            assertThat(seite.typ()).isEqualTo(AnalysierteSeite.Typ.ORDNER);
        }
    }

    @Test
    void langeBeschriftungenBleibenAuchMitScanstoerungenUnterDerGrenze() throws IOException {
        String breit = "WM".repeat(30);
        var saetze = List.of(
                new TrennblattSatz(TrennblattCode.trenn("W".repeat(40)), breit, 1),
                new TrennblattSatz(TrennblattCode.ordner(breit), breit, 1),
                new TrennblattSatz(TrennblattCode.ordner("ẞ".repeat(60)), "ẞ".repeat(60), 1));
        byte[] pdf = new PdfBoxTrennblattPdf().erzeugen(saetze);
        try (PDDocument dokument = Loader.loadPDF(pdf)) {
            PDFRenderer renderer = new PDFRenderer(dokument);
            for (int dpi : List.of(150, 200, 300)) {
                for (int satz = 0; satz < saetze.size(); satz++) {
                    BufferedImage original = renderer.renderImageWithDPI(satz * 2, dpi, ImageType.GRAY);
                    for (String stoerung : List.of("original", "rauschen", "staub", "falz", "schief", "rand",
                            "kombiniert")) {
                        BufferedImage bild = scanStoerung(original, stoerung, dpi);
                        var seite = SeitenBildAnalyse.analysieren(1, bild, SCHWELLE);
                        assertThat(seite.code()).as("%d dpi, Satz %d, %s", dpi, satz, stoerung)
                                .isEqualTo(saetze.get(satz).code());
                        assertThat(seite.typ()).as("%d dpi, Satz %d, %s", dpi, satz, stoerung)
                                .isEqualTo(satz == 0 ? AnalysierteSeite.Typ.TRENN : AnalysierteSeite.Typ.ORDNER);
                        assertThat(seite.tintenanteil()).as("%d dpi, Satz %d, %s", dpi, satz, stoerung)
                                .isLessThanOrEqualTo(SeitenAnalyse.MAX_TRENNBLATT_TINTENANTEIL
                                        .multiply(new BigDecimal("0.75")));
                        if (dpi > 150 && (stoerung.equals("original") || stoerung.equals("kombiniert"))) {
                            var scan = SeitenBildAnalyse.analysieren(1, scanAlsPdf(bild), SCHWELLE);
                            assertThat(scan.code()).as("Scan %d dpi, Satz %d, %s", dpi, satz, stoerung)
                                    .isEqualTo(saetze.get(satz).code());
                            assertThat(scan.typ()).as("Scan %d dpi, Satz %d, %s", dpi, satz, stoerung)
                                    .isEqualTo(satz == 0 ? AnalysierteSeite.Typ.TRENN : AnalysierteSeite.Typ.ORDNER);
                            assertThat(scan.tintenanteil()).as("Scan %d dpi, Satz %d, %s", dpi, satz, stoerung)
                                    .isLessThanOrEqualTo(SeitenAnalyse.MAX_TRENNBLATT_TINTENANTEIL
                                            .multiply(new BigDecimal("0.75")));
                        }
                    }
                }
            }
        }
    }

    private static BufferedImage scanAlsPdf(BufferedImage bild) throws IOException {
        try (PDDocument scan = new PDDocument()) {
            PDPage seite = new PDPage(PDRectangle.A4);
            scan.addPage(seite);
            try (PDPageContentStream inhalt = new PDPageContentStream(scan, seite)) {
                inhalt.drawImage(LosslessFactory.createFromImage(scan, bild), 0, 0,
                        PDRectangle.A4.getWidth(), PDRectangle.A4.getHeight());
            }
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            scan.save(bytes);
            try (PDDocument gelesen = Loader.loadPDF(bytes.toByteArray())) {
                return new PDFRenderer(gelesen).renderImageWithDPI(0, 150, ImageType.GRAY);
            }
        }
    }

    private static BufferedImage scanStoerung(BufferedImage original, String stoerung, int dpi) {
        boolean kombiniert = stoerung.equals("kombiniert");
        BufferedImage bild = new BufferedImage(original.getWidth(), original.getHeight(), BufferedImage.TYPE_BYTE_GRAY);
        Graphics2D grafik = bild.createGraphics();
        grafik.setColor(Color.WHITE);
        grafik.fillRect(0, 0, bild.getWidth(), bild.getHeight());
        grafik.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        if (kombiniert || stoerung.equals("schief")) {
            grafik.rotate(Math.toRadians(1), bild.getWidth() / 2.0, bild.getHeight() / 2.0);
        }
        grafik.drawImage(original, 0, 0, null);
        grafik.dispose();
        var raster = bild.getRaster();
        Random zufall = new Random(504);
        if (kombiniert || stoerung.equals("rauschen")) {
            int anzahl = bild.getWidth() * bild.getHeight() / 20000;
            for (int i = 0; i < anzahl; i++) {
                raster.setSample(zufall.nextInt(bild.getWidth()), zufall.nextInt(bild.getHeight()), 0, 100);
            }
        }
        grafik = bild.createGraphics();
        if (kombiniert || stoerung.equals("staub")) {
            grafik.setColor(Color.DARK_GRAY);
            for (int i = 0; i < 50; i++) {
                grafik.fillRect(zufall.nextInt(bild.getWidth()), zufall.nextInt(bild.getHeight()),
                        Math.max(1, dpi / 150), Math.max(1, dpi / 150));
            }
        }
        if (kombiniert || stoerung.equals("falz")) {
            grafik.setColor(new Color(150, 150, 150));
            grafik.fillRect(bild.getWidth() / 3, 0, Math.max(1, dpi / 32), bild.getHeight());
        }
        if (kombiniert || stoerung.equals("rand")) {
            grafik.setColor(Color.BLACK);
            grafik.fillRect(0, 0, bild.getWidth() * 3 / 100, bild.getHeight());
        }
        grafik.dispose();
        return bild;
    }

    @Test
    void textreicheInhaltsseiteMitTrennblattcodeBleibtInhalt() throws Exception {
        TrennblattCode code = TrennblattCode.trenn("QUITTUNG");
        var matrix = new QRCodeWriter().encode(code.inhalt(), BarcodeFormat.QR_CODE, 300, 300);
        BufferedImage qr = new BufferedImage(300, 300, BufferedImage.TYPE_BYTE_GRAY);
        for (int y = 0; y < 300; y++) {
            for (int x = 0; x < 300; x++) {
                qr.getRaster().setSample(x, y, 0, matrix.get(x, y) ? 0 : 255);
            }
        }
        try (PDDocument dokument = new PDDocument()) {
            PDPage page = new PDPage(PDRectangle.A4);
            dokument.addPage(page);
            try (PDPageContentStream inhalt = new PDPageContentStream(dokument, page)) {
                inhalt.drawImage(LosslessFactory.createFromImage(dokument, qr), 400, 690, 100, 100);
                inhalt.beginText();
                inhalt.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD), 12);
                inhalt.newLineAtOffset(45, 660);
                inhalt.setLeading(14);
                for (int i = 0; i < 40; i++) {
                    inhalt.showText("MUSTER DOKUMENT MIT TEXT UND ZAHLEN 1234567890 ABCDEFGHIJKLMN");
                    inhalt.newLine();
                }
                inhalt.endText();
            }
            BufferedImage bild = new PDFRenderer(dokument).renderImageWithDPI(0, 150, ImageType.GRAY);
            var seite = SeitenBildAnalyse.analysieren(1, bild, SCHWELLE);
            assertThat(seite.code()).isEqualTo(code);
            assertThat(seite.tintenanteil()).isGreaterThan(new BigDecimal("0.15"));
            assertThat(seite.tintenanteil()).isGreaterThan(SeitenAnalyse.MAX_TRENNBLATT_TINTENANTEIL);
            assertThat(seite.typ()).isEqualTo(AnalysierteSeite.Typ.INHALT);
        }
    }

    @Test
    void staubUndRandBleibenLeerAberFotoflaecheUndSwissQrSindInhalt() throws Exception {
        try (PDDocument dokument = new PDDocument()) {
            PDPage leer = new PDPage(PDRectangle.A4);
            dokument.addPage(leer);
            try (PDPageContentStream inhalt = new PDPageContentStream(dokument, leer)) {
                inhalt.setNonStrokingColor(Color.BLACK);
                inhalt.addRect(0, 0, 20, 842);
                inhalt.addRect(300, 400, 1, 1);
                inhalt.fill();
            }
            PDPage foto = new PDPage(PDRectangle.A4);
            dokument.addPage(foto);
            BufferedImage fotoflaeche = new BufferedImage(100, 100, BufferedImage.TYPE_BYTE_GRAY);
            for (int y = 0; y < 100; y++) {
                for (int x = 0; x < 100; x++) {
                    fotoflaeche.getRaster().setSample(x, y, 0, (x * 37 + y * 73) % 192);
                }

            }
            try (PDPageContentStream inhalt = new PDPageContentStream(dokument, foto)) {
                inhalt.drawImage(LosslessFactory.createFromImage(dokument, fotoflaeche), 250, 400, 75, 75);
            }
            var matrix = new QRCodeWriter().encode("SPC\n0200\n1\nCH4431999123000889012",
                    BarcodeFormat.QR_CODE, 300, 300);
            BufferedImage qr = new BufferedImage(300, 300, BufferedImage.TYPE_BYTE_GRAY);
            for (int y = 0; y < 300; y++) {
                for (int x = 0; x < 300; x++) {
                    qr.getRaster().setSample(x, y, 0, matrix.get(x, y) ? 0 : 255);
                }
            }
            PDPage swiss = new PDPage(PDRectangle.A4);
            dokument.addPage(swiss);
            try (PDPageContentStream inhalt = new PDPageContentStream(dokument, swiss)) {
                inhalt.drawImage(LosslessFactory.createFromImage(dokument, qr), 200, 300, 170, 170);
            }
            PDFRenderer renderer = new PDFRenderer(dokument);
            assertThat(SeitenBildAnalyse.analysieren(1, renderer.renderImageWithDPI(0, 150, ImageType.GRAY), SCHWELLE)
                    .typ()).isEqualTo(AnalysierteSeite.Typ.LEER);
            assertThat(SeitenBildAnalyse.analysieren(2, renderer.renderImageWithDPI(1, 150, ImageType.GRAY), SCHWELLE)
                    .typ()).isEqualTo(AnalysierteSeite.Typ.INHALT);
            assertThat(SeitenBildAnalyse.analysieren(3, renderer.renderImageWithDPI(2, 150, ImageType.GRAY), SCHWELLE)
                    .typ()).isEqualTo(AnalysierteSeite.Typ.INHALT);
        }
    }

    @Test
    void kleinerSwissQrUnterDerLeerschwelleBleibtInhalt() throws Exception {
        var matrix = new QRCodeWriter().encode("SPC\n0200\n1\nCH4431999123000889012",
                BarcodeFormat.QR_CODE, 90, 90);
        BufferedImage bild = new BufferedImage(1200, 1600, BufferedImage.TYPE_BYTE_GRAY);
        var raster = bild.getRaster();
        for (int y = 0; y < bild.getHeight(); y++) {
            for (int x = 0; x < bild.getWidth(); x++) {
                raster.setSample(x, y, 0, 255);
            }
        }
        for (int y = 0; y < matrix.getHeight(); y++) {
            for (int x = 0; x < matrix.getWidth(); x++) {
                raster.setSample(8 + x, 8 + y, 0, matrix.get(x, y) ? 0 : 255);
            }
        }
        var seite = SeitenBildAnalyse.analysieren(1, bild, SCHWELLE);
        assertThat(seite.tintenanteil()).isLessThan(SCHWELLE);
        assertThat(seite.typ()).isEqualTo(AnalysierteSeite.Typ.INHALT);
    }
}
