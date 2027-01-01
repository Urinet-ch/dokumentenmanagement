package ch.urinet.archiv.verarbeitung.adapter.out.ocr;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.client.j2se.MatrixToImageWriter;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.PDResources;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.common.PDStream;
import org.apache.pdfbox.pdmodel.encryption.AccessPermission;
import org.apache.pdfbox.pdmodel.encryption.StandardProtectionPolicy;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.pdmodel.graphics.image.JPEGFactory;
import org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory;
import org.apache.pdfbox.pdmodel.interactive.digitalsignature.PDSignature;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAppearanceDictionary;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAppearanceStream;
import org.apache.pdfbox.pdmodel.interactive.form.PDAcroForm;
import org.apache.pdfbox.pdmodel.interactive.form.PDCheckBox;
import org.apache.pdfbox.pdmodel.interactive.form.PDComboBox;
import org.apache.pdfbox.pdmodel.interactive.form.PDTextField;
import org.bouncycastle.asn1.x500.X500Name;
import org.bouncycastle.cert.jcajce.JcaCertStore;
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter;
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder;
import org.bouncycastle.cms.CMSProcessableByteArray;
import org.bouncycastle.cms.CMSSignedDataGenerator;
import org.bouncycastle.cms.jcajce.JcaSignerInfoGeneratorBuilder;
import org.bouncycastle.operator.ContentSigner;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;
import org.bouncycastle.operator.jcajce.JcaDigestCalculatorProviderBuilder;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.math.BigInteger;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.cert.X509Certificate;
import java.time.Duration;
import java.time.Instant;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Map;

/**
 * Synthetische Testdateien für den OCR-Adapter (keine echten Belege, Req 16.15): Fotos mit gezeichnetem Text,
 * Mehrseiten-PDF ohne Textebene, PDF mit Textebene und Tabelle, verschlüsseltes und signiertes PDF. HEIC liegt als
 * Fixture unter {@code src/test/resources/ocr/} (Herkunft dort in der README).
 */
public final class OcrTestdateien {

    static {
        System.setProperty("java.awt.headless", "true");
    }

    private OcrTestdateien() {
    }

    /** Bild einer Seite mit Textzeilen, wahlweise um {@code grad} gedreht (schief fotografiert). */
    public static BufferedImage seite(double grad, String... zeilen) {
        BufferedImage bild = new BufferedImage(1240, 1754, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = bild.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, bild.getWidth(), bild.getHeight());
        g.rotate(Math.toRadians(grad), bild.getWidth() / 2.0, bild.getHeight() / 2.0);
        g.setColor(Color.BLACK);
        g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 40));
        for (int i = 0; i < zeilen.length; i++) {
            g.drawString(zeilen[i], 120, 200 + i * 80);
        }
        g.dispose();
        return bild;
    }

    public static byte[] jpeg(BufferedImage bild) {
        return bild("jpg", bild);
    }

    public static byte[] png(BufferedImage bild) {
        return bild("png", bild);
    }

    private static byte[] bild(String format, BufferedImage bild) {
        try {
            var aus = new ByteArrayOutputStream();
            if (!ImageIO.write(bild, format, aus)) {
                throw new IllegalStateException("Kein Writer für " + format);
            }
            return aus.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public static byte[] heic() {
        try (InputStream ein = OcrTestdateien.class.getResourceAsStream("/ocr/foto.heic")) {
            return ein.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** PDF aus Bildern, ohne Textebene (gescannt). */
    public static byte[] bildPdf(List<BufferedImage> seiten) {
        try (PDDocument dok = new PDDocument()) {
            for (BufferedImage bild : seiten) {
                PDPage seite = new PDPage(PDRectangle.A4);
                dok.addPage(seite);
                var bildObjekt = LosslessFactory.createFromImage(dok, bild);
                try (var inhalt = new PDPageContentStream(dok, seite)) {
                    inhalt.drawImage(bildObjekt, 0, 0, PDRectangle.A4.getWidth(), PDRectangle.A4.getHeight());
                }
            }
            return speichern(dok);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Gescannter PDF-Beleg mit einem gültigen, synthetischen Swiss QR Code. */
    public static byte[] swissQrPdf(String betrag) {
        String payload = String.join("\n", "SPC", "0200", "1", "CH9300762011623852957", "S", "Lieferant GmbH",
                "Teststrasse", "1", "6000", "Luzern", "CH", "", "", "", "", "", "", "", betrag, "CHF", "", "",
                "", "", "", "", "", "NON", "", "", "EPD");
        BufferedImage seite = seite(0, "Synthetischer QR-Beleg", "Total CHF " + betrag);
        Graphics2D g = seite.createGraphics();
        try {
            var matrix = new QRCodeWriter().encode(payload, BarcodeFormat.QR_CODE, 300, 300,
                    Map.of(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M,
                            EncodeHintType.CHARACTER_SET, "UTF-8"));
            g.drawImage(MatrixToImageWriter.toBufferedImage(matrix), 400, 1300, null);
        } catch (com.google.zxing.WriterException e) {
            throw new IllegalStateException("Synthetischer Swiss QR Code konnte nicht erstellt werden", e);
        } finally {
            g.dispose();
        }
        return bildPdf(List.of(seite));
    }

    /** Einseitiges JPEG-PDF mit explizitem Seitenformat. */
    public static byte[] jpegBildPdf(BufferedImage bild, float seitenBreite, float seitenHoehe) {
        try (PDDocument dok = new PDDocument()) {
            PDPage seite = new PDPage(new PDRectangle(seitenBreite, seitenHoehe));
            dok.addPage(seite);
            var bildObjekt = JPEGFactory.createFromImage(dok, bild, 0.95f);
            try (var inhalt = new PDPageContentStream(dok, seite)) {
                inhalt.drawImage(bildObjekt, 0, 0, seitenBreite, seitenHoehe);
            }
            return speichern(dok);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Bildseiten mit grossen, stark komprimierten Inhaltsströmen. */
    public static byte[] pdfMitInhaltsstroemen(int seitenBreite, int seitenHoehe, int... stromBytes) {
        try (PDDocument dokument = new PDDocument()) {
            byte[] leerraum = new byte[8192];
            for (int laenge : stromBytes) {
                PDPage seite = new PDPage(new PDRectangle(seitenBreite, seitenHoehe));
                dokument.addPage(seite);
                var bild = LosslessFactory.createFromImage(dokument,
                        new BufferedImage(10, 10, BufferedImage.TYPE_BYTE_GRAY));
                COSName bildname = COSName.getPDFName("Img");
                PDResources ressourcen = new PDResources();
                ressourcen.put(bildname, bild);
                seite.setResources(ressourcen);
                PDStream inhalt = new PDStream(dokument);
                try (OutputStream ausgabe = inhalt.createOutputStream(COSName.FLATE_DECODE)) {
                    for (int rest = laenge; rest > 0; rest -= Math.min(rest, leerraum.length)) {
                        ausgabe.write(leerraum, 0, Math.min(rest, leerraum.length));
                    }
                    ausgabe.write(("q 10 0 0 10 0 0 cm /" + bildname.getName() + " Do Q")
                            .getBytes(java.nio.charset.StandardCharsets.US_ASCII));
                }
                seite.setContents(inhalt);
            }
            return speichern(dokument);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** PDF mit Textebene (digital erzeugt). */
    public static byte[] textPdf(String... zeilen) {
        try (PDDocument dok = new PDDocument()) {
            textSeite(dok, zeilen);
            return speichern(dok);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Zwei synthetische Seiten mit ausgefüllten Formularfeldern; ein Erscheinungsbild ist leer. */
    public static byte[] formularPdf() {
        try (PDDocument dokument = new PDDocument()) {
            textSeite(dokument, "Synthetisches Formular");
            textSeite(dokument, "Weitere Angaben");
            var formular = new PDAcroForm(dokument);
            dokument.getDocumentCatalog().setAcroForm(formular);
            var ressourcen = new PDResources();
            ressourcen.put(COSName.getPDFName("Helv"), new PDType1Font(Standard14Fonts.FontName.HELVETICA));
            formular.setDefaultResources(ressourcen);
            formular.setDefaultAppearance("/Helv 12 Tf 0 g");
            var text = new PDTextField(formular);
            text.setPartialName("text");
            text.getCOSObject().setString(COSName.V, "Formularsuchwort");
            formular.getFields().add(text);
            text.getWidgets().getFirst().setRectangle(new PDRectangle(72, 650, 200, 25));
            var leer = new PDAppearanceStream(dokument);
            leer.setBBox(new PDRectangle(200, 25));
            var erscheinung = new PDAppearanceDictionary();
            erscheinung.setNormalAppearance(leer);
            text.getWidgets().getFirst().setAppearance(erscheinung);
            dokument.getPage(0).getAnnotations().add(text.getWidgets().getFirst());
            var mehrzeilig = new PDTextField(formular);
            mehrzeilig.setPartialName("mehrzeilig");
            mehrzeilig.setMultiline(true);
            mehrzeilig.getCOSObject().setString(COSName.V, "Erste Zeile\nZweite Zeile");
            formular.getFields().add(mehrzeilig);
            mehrzeilig.getWidgets().getFirst().setRectangle(new PDRectangle(72, 620, 200, 50));
            dokument.getPage(1).getAnnotations().add(mehrzeilig.getWidgets().getFirst());
            var auswahl = new PDComboBox(formular);
            auswahl.setPartialName("auswahl");
            auswahl.setOptions(List.of("wert"), List.of("Auswahlbegriff"));
            auswahl.getCOSObject().setString(COSName.V, "wert");
            formular.getFields().add(auswahl);
            auswahl.getWidgets().getFirst().setRectangle(new PDRectangle(72, 570, 200, 25));
            dokument.getPage(1).getAnnotations().add(auswahl.getWidgets().getFirst());
            var box = new PDCheckBox(formular);
            box.setPartialName("box");
            box.getCOSObject().setName(COSName.V, "Markierungswert");
            formular.getFields().add(box);
            box.getWidgets().getFirst().setRectangle(new PDRectangle(72, 600, 20, 20));
            dokument.getPage(0).getAnnotations().add(box.getWidgets().getFirst());
            return speichern(dokument);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Synthetische Tabelle mit mehrzeiliger Zelle und Gedankenstrich-Platzhalter. */
    public static byte[] tabellenPdf() {
        try (PDDocument dok = new PDDocument()) {
            PDPage seite = new PDPage(PDRectangle.A4);
            dok.addPage(seite);
            try (var inhalt = new PDPageContentStream(dok, seite)) {
                tabellenText(inhalt, "Bezeichnung", 50, 760);
                tabellenText(inhalt, "Beschreibung", 170, 760);
                tabellenText(inhalt, "Preis", 450, 760);
                tabellenText(inhalt, "Service A", 50, 730);
                tabellenText(inhalt, "Zusatzleistung mit", 170, 730);
                tabellenText(inhalt, "––", 450, 730);
                tabellenText(inhalt, "mehrzeiliger Beschreibung", 170, 710);
            }
            return speichern(dok);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Gescannte Tabelle als Bild-PDF mit eigenständigem Vertraulichkeitsvermerk. */
    public static byte[] tabellenScanPdf() {
        BufferedImage bild = new BufferedImage(1240, 1754, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = bild.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, bild.getWidth(), bild.getHeight());
        g.setColor(Color.BLACK);
        g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 40));
        g.drawString("Vertraulichkeit: INTERN", 100, 330);

        int links = 100;
        int spalte1 = 520;
        int spalte2 = 900;
        int rechts = 1140;
        int oben = 480;
        int zeilenhoehe = 120;
        for (int zeile = 0; zeile <= 3; zeile++) {
            int y = oben + zeile * zeilenhoehe;
            g.drawLine(links, y, rechts, y);
        }
        for (int x : new int[]{links, spalte1, spalte2, rechts}) {
            g.drawLine(x, oben, x, oben + 3 * zeilenhoehe);
        }

        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 34));
        g.drawString("Leistung", links + 20, oben + 78);
        g.drawString("Betrag", spalte1 + 20, oben + 78);
        g.drawString("Waehrung", spalte2 + 20, oben + 78);
        g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 34));
        g.drawString("Service A", links + 20, oben + 198);
        g.drawString("120.00", spalte1 + 20, oben + 198);
        g.drawString("CHF", spalte2 + 20, oben + 198);
        g.drawString("Service B", links + 20, oben + 318);
        g.drawString("85.00", spalte1 + 20, oben + 318);
        g.drawString("CHF", spalte2 + 20, oben + 318);
        g.dispose();
        return bildPdf(List.of(bild));
    }

    /** PDF mit Benutzerpasswort: ohne Passwort nicht lesbar. */
    public static byte[] verschluesseltesPdf() {
        try (PDDocument dok = new PDDocument()) {
            textSeite(dok, "Verschluesselter Testbeleg");
            var schutz = new StandardProtectionPolicy("eigner-test", "benutzer-test", new AccessPermission());
            schutz.setEncryptionKeyLength(256);
            dok.protect(schutz);
            return speichern(dok);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** PDF mit Besitzerpasswort und leerem Benutzerpasswort; ohne Passwort lesbar. */
    public static byte[] pdfMitBesitzerpasswort() {
        try (PDDocument dok = new PDDocument()) {
            textSeite(dok, "Lesbarer Testbeleg");
            dok.getDocumentInformation().setTitle("encrypted ledger");
            var schutz = new StandardProtectionPolicy("eigner-test", "", new AccessPermission());
            schutz.setEncryptionKeyLength(256);
            dok.protect(schutz);
            return speichern(dok);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** PDF mit Textebene und CMS-Signatur (selbstsigniertes Testzertifikat, nur im Speicher). */
    public static byte[] signiertesPdf() {
        try {
            byte[] unsigniert = textPdf("Signierter Testbeleg", "Vertrag Muster");
            KeyPairGenerator erzeuger = KeyPairGenerator.getInstance("RSA");
            erzeuger.initialize(2048);
            KeyPair paar = erzeuger.generateKeyPair();
            X509Certificate zertifikat = zertifikat(paar);
            try (PDDocument dok = Loader.loadPDF(unsigniert)) {
                PDSignature signatur = new PDSignature();
                signatur.setFilter(PDSignature.FILTER_ADOBE_PPKLITE);
                signatur.setSubFilter(PDSignature.SUBFILTER_ADBE_PKCS7_DETACHED);
                signatur.setName("Test");
                signatur.setSignDate(Calendar.getInstance());
                dok.addSignature(signatur, inhalt -> {
                    try {
                        ContentSigner signierer = new JcaContentSignerBuilder("SHA256withRSA").build(paar.getPrivate());
                        var generator = new CMSSignedDataGenerator();
                        generator.addSignerInfoGenerator(new JcaSignerInfoGeneratorBuilder(
                                new JcaDigestCalculatorProviderBuilder().build()).build(signierer, zertifikat));
                        generator.addCertificates(new JcaCertStore(List.of(zertifikat)));
                        return generator.generate(new CMSProcessableByteArray(inhalt.readAllBytes()), false)
                                .getEncoded();
                    } catch (Exception e) {
                        throw new IOException(e);
                    }
                });
                var aus = new ByteArrayOutputStream();
                dok.saveIncremental(aus);
                return aus.toByteArray();
            }
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static X509Certificate zertifikat(KeyPair paar) throws Exception {
        var name = new X500Name("CN=Testsignatur UriNet Archiv");
        Instant jetzt = Instant.now();
        var bauer = new JcaX509v3CertificateBuilder(name, BigInteger.ONE, Date.from(jetzt.minus(Duration.ofDays(1))),
                Date.from(jetzt.plus(Duration.ofDays(30))), name, paar.getPublic());
        return new JcaX509CertificateConverter().getCertificate(bauer.build(
                new JcaContentSignerBuilder("SHA256withRSA").build(paar.getPrivate())));
    }

    private static void textSeite(PDDocument dok, String... zeilen) throws IOException {
        PDPage seite = new PDPage(PDRectangle.A4);
        dok.addPage(seite);
        try (var inhalt = new PDPageContentStream(dok, seite)) {
            inhalt.beginText();
            inhalt.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 14);
            inhalt.newLineAtOffset(72, 760);
            for (String zeile : zeilen) {
                inhalt.showText(zeile);
                inhalt.newLineAtOffset(0, -20);
            }
            inhalt.endText();
        }
    }

    private static void tabellenText(PDPageContentStream inhalt, String text, float x, float y)
            throws IOException {
        inhalt.beginText();
        inhalt.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
        inhalt.newLineAtOffset(x, y);
        inhalt.showText(text);
        inhalt.endText();
    }

    private static byte[] speichern(PDDocument dok) throws IOException {
        var aus = new ByteArrayOutputStream();
        dok.save(aus);
        return aus.toByteArray();
    }
}
