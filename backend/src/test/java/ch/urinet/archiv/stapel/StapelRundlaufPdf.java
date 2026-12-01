package ch.urinet.archiv.stapel;

import ch.urinet.archiv.stapel.adapter.out.pdf.PdfBoxTrennblattPdf;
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

import java.awt.image.BufferedImage;
import java.util.List;

/** Synthetischer Stapel aus gedrehter Seite, beidseitigem Trennblatt, Swiss-QR, Ordnerblatt und knapp leerer Rückseite. */
public final class StapelRundlaufPdf {
    private StapelRundlaufPdf() {
    }

    public static byte[] erzeugen() throws Exception {
        byte[] trennblatt = new PdfBoxTrennblattPdf().erzeugen(List.of(
                new TrennblattSatz(TrennblattCode.trenn("QUITTUNG"), "Quittung", 1)));
        byte[] ordnerblatt = new PdfBoxTrennblattPdf().erzeugen(List.of(
                new TrennblattSatz(TrennblattCode.ordner("Versicherungen \"alt\""), "Versicherungen", 1)));
        try (PDDocument dokument = new PDDocument();
             PDDocument trennPdf = Loader.loadPDF(trennblatt);
             PDDocument ordnerPdf = Loader.loadPDF(ordnerblatt)) {
            PDPage gedrehteSeite = new PDPage(PDRectangle.A4);
            gedrehteSeite.setRotation(90);
            dokument.addPage(gedrehteSeite);
            try (PDPageContentStream inhalt = new PDPageContentStream(dokument, gedrehteSeite)) {
                inhalt.addRect(80, 500, 140, 140);
                inhalt.fill();
            }
            dokument.importPage(trennPdf.getPage(0));
            dokument.importPage(trennPdf.getPage(1));
            schweizerQrSeite(dokument);
            dokument.importPage(ordnerPdf.getPage(0));
            inhaltsseite(dokument);
            PDPage knappLeereSeite = new PDPage(PDRectangle.A4);
            dokument.addPage(knappLeereSeite);
            try (PDPageContentStream inhalt = new PDPageContentStream(dokument, knappLeereSeite)) {
                inhalt.addRect(100, 700, 1, 1);
                inhalt.fill();
            }
            var ausgabe = new java.io.ByteArrayOutputStream();
            dokument.save(ausgabe);
            return ausgabe.toByteArray();
        }
    }

    private static void inhaltsseite(PDDocument dokument) throws Exception {
        PDPage seite = new PDPage(PDRectangle.A4);
        dokument.addPage(seite);
        try (PDPageContentStream inhalt = new PDPageContentStream(dokument, seite)) {
            inhalt.addRect(80, 500, 140, 140);
            inhalt.fill();
        }
    }

    private static void schweizerQrSeite(PDDocument dokument) throws Exception {
        String swissQr = "SPC\n0200\n1\nCH4431999123000889012";
        var matrix = new QRCodeWriter().encode(swissQr, BarcodeFormat.QR_CODE, 180, 180);
        BufferedImage bild = new BufferedImage(matrix.getWidth(), matrix.getHeight(), BufferedImage.TYPE_BYTE_GRAY);
        for (int y = 0; y < matrix.getHeight(); y++) {
            for (int x = 0; x < matrix.getWidth(); x++) {
                bild.getRaster().setSample(x, y, 0, matrix.get(x, y) ? 0 : 255);
            }
        }
        PDPage seite = new PDPage(PDRectangle.A4);
        dokument.addPage(seite);
        var bildObjekt = LosslessFactory.createFromImage(dokument, bild);
        try (PDPageContentStream inhalt = new PDPageContentStream(dokument, seite)) {
            inhalt.drawImage(bildObjekt, 80, 620, 120, 120);
        }
    }
}
