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
import org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.junit.jupiter.api.Test;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.math.BigDecimal;
import java.util.List;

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
    void erzeugtesTrennblattBeiAllenDrehungenUndInvertiertErkannt() throws IOException {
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
