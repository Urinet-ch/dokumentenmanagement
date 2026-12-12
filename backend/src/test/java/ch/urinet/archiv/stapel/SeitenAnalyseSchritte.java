package ch.urinet.archiv.stapel;

import ch.urinet.archiv.gemeinsam.Testanmeldung;
import ch.urinet.archiv.stapel.adapter.out.pdf.PdfBoxSeitenAnalyse;
import ch.urinet.archiv.stapel.adapter.out.pdf.PdfBoxTrennblattPdf;
import ch.urinet.archiv.stapel.adapter.out.pdf.SeitenBildAnalyse;
import ch.urinet.archiv.stapel.domain.AnalysierteSeite;
import ch.urinet.archiv.stapel.domain.SeitenAnalyse;
import ch.urinet.archiv.stapel.domain.StapelTrenner;
import ch.urinet.archiv.stapel.domain.TrennblattCode;
import ch.urinet.archiv.stapel.domain.TrennblattSatz;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.qrcode.QRCodeWriter;
import io.cucumber.java.After;
import io.cucumber.java.de.Angenommen;
import io.cucumber.java.de.Dann;
import io.cucumber.java.de.Wenn;
import io.restassured.response.Response;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertAll;

public class SeitenAnalyseSchritte {
    private static final String EINSTELLUNGEN = "/api/v1/mandant/einstellungen";

    private Path pdf;
    private List<AnalysierteSeite> seiten;
    private BufferedImage bild;
    private AnalysierteSeite seite;
    private BigDecimal schwelle;
    private String urinetEtag;
    private String urinetSchwelleVorher;
    private String vhfSchwelleVorher;
    private boolean urinetGeaendert;

    @Angenommen("ein synthetisches Trennblatt ist um {int} Grad gedreht")
    public void gedrehtesTrennblatt(int drehung) throws IOException {
        TrennblattCode code = TrennblattCode.trenn("QUITTUNG");
        pdf = Files.createTempFile("seitenanalyse-", ".pdf");
        Files.delete(pdf);
        try (var dokument = org.apache.pdfbox.Loader.loadPDF(
                new PdfBoxTrennblattPdf().erzeugen(List.of(new TrennblattSatz(code, "Quittung", 1))))) {
            dokument.getPage(0).setRotation(drehung);
            dokument.save(pdf.toFile());
        }
    }

    @Wenn("die Seitenanalyse den Stapel auswertet")
    public void stapelAuswerten() throws IOException, InterruptedException {
        seiten = new PdfBoxSeitenAnalyse().analysieren(pdf, new BigDecimal("0.005"));
    }

    @Dann("wird Seite {int} als TRENN mit dem Trennblattcode erkannt")
    public void trennblattErkannt(int nummer) {
        assertThat(seiten).filteredOn(s -> s.nummer() == nummer).singleElement().satisfies(s -> {
            assertThat(s.typ()).isEqualTo(AnalysierteSeite.Typ.TRENN);
            assertThat(s.code()).isEqualTo(TrennblattCode.trenn("QUITTUNG"));
        });
    }

    @Angenommen("ein synthetischer Seitenstapel mit Code-Seite und Inhaltsseite vorliegt")
    public void seitenstapelMitCodeUndInhalt() throws Exception {
        byte[] trennblatt = new PdfBoxTrennblattPdf().erzeugen(
                List.of(new TrennblattSatz(TrennblattCode.trenn("QUITTUNG"), "Quittung", 1)));
        pdf = Files.createTempFile("seitenanalyse-", ".pdf");
        Files.delete(pdf);
        try (PDDocument stapel = new PDDocument(); PDDocument trennblaetter = Loader.loadPDF(trennblatt)) {
            PDPage inhaltsseite = new PDPage(PDRectangle.A4);
            stapel.addPage(inhaltsseite);
            var matrix = new QRCodeWriter().encode(TrennblattCode.trenn("QUITTUNG").inhalt(),
                    BarcodeFormat.QR_CODE, 300, 300);
            BufferedImage qr = new BufferedImage(matrix.getWidth(), matrix.getHeight(), BufferedImage.TYPE_BYTE_GRAY);
            for (int y = 0; y < matrix.getHeight(); y++) {
                for (int x = 0; x < matrix.getWidth(); x++) {
                    qr.getRaster().setSample(x, y, 0, matrix.get(x, y) ? 0 : 255);
                }
            }
            try (PDPageContentStream inhalt = new PDPageContentStream(stapel, inhaltsseite)) {
                inhalt.drawImage(LosslessFactory.createFromImage(stapel, qr), 65, 690, 120, 120);
                inhalt.setNonStrokingColor(Color.BLACK);
                for (int zeile = 0; zeile < 18; zeile++) {
                    inhalt.addRect(65, 630 - zeile * 20, 470, 10);
                }
                inhalt.fill();
            }
            stapel.importPage(trennblaetter.getPage(0));
            stapel.importPage(trennblaetter.getPage(1));
            stapel.save(pdf.toFile());
        }
    }

    @Dann("wird die Code-Seite als Inhalt protokolliert und das generierte Trennblatt bleibt erkannt")
    public void codeSeiteAlsInhaltProtokolliert() {
        assertThat(seiten).hasSize(3);
        assertThat(seiten.getFirst().typ()).isEqualTo(AnalysierteSeite.Typ.INHALT);
        assertThat(seiten.getFirst().code()).isEqualTo(TrennblattCode.trenn("QUITTUNG"));
        assertThat(seiten.subList(1, 3)).allSatisfy(seite -> {
            assertThat(seite.typ()).isEqualTo(AnalysierteSeite.Typ.TRENN);
            assertThat(seite.tintenanteil()).isLessThanOrEqualTo(SeitenAnalyse.MAX_TRENNBLATT_TINTENANTEIL);
        });
        var ergebnis = StapelTrenner.trennen(StapelTrenner.Profil.STAPEL, seiten.size(), seiten,
                Set.of("QUITTUNG"));
        assertThat(ergebnis.dokumente()).hasSize(1);
        assertThat(ergebnis.dokumente().getFirst().seiten()).containsExactly(1);
        assertThat(ergebnis.meldungen()).containsExactly(new StapelTrenner.Meldung(
                StapelTrenner.Meldungsart.SEITENINHALT_MIT_CODE, 1));
    }

    @Angenommen("ein synthetischer Swiss-QR-Code liegt auf einer sonst weissen Seite")
    public void swissQrSeite() throws Exception {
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
        this.bild = bild;
    }

    @Wenn("die Leerseitenanalyse mit der Schwelle {string} ausgeführt wird")
    public void leerseitenAnalyse(String schwelle) {
        this.schwelle = new BigDecimal(schwelle);
        seite = SeitenBildAnalyse.analysieren(1, bild, this.schwelle);
    }

    @Dann("wird die Seite trotz eines Tintenanteils unter der Schwelle als Inhalt behandelt")
    public void qrBleibtInhalt() {
        assertThat(seite.tintenanteil()).isLessThan(schwelle);
        assertThat(seite.typ()).isEqualTo(AnalysierteSeite.Typ.INHALT);
    }

    @Angenommen("die Leerschwellen beider Mandanten sind gemerkt")
    public void leerschwellenMerken() {
        Response urinet = einstellungen("inhaber-urinet");
        Response vhf = einstellungen("inhaber-vhf-gsk");
        urinetEtag = urinet.header("ETag");
        urinetSchwelleVorher = urinet.jsonPath().getString("einstellungen.stapel.leerSchwelleProzent");
        vhfSchwelleVorher = vhf.jsonPath().getString("einstellungen.stapel.leerSchwelleProzent");
    }

    @Wenn("der Inhaber von «{word}» die Leerschwelle auf {string} Prozent setzt")
    public void leerschwelleSetzen(String mandant, String prozent) {
        String benutzer = "inhaber-" + mandant;
        Response antwort = given().auth().oauth2(Testanmeldung.token(benutzer))
                .header("If-Match", urinetEtag)
                .contentType("application/merge-patch+json")
                .body("{\"stapel\":{\"leerSchwelleProzent\":" + prozent + "}}")
                .patch(EINSTELLUNGEN);
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(200);
        urinetEtag = antwort.header("ETag");
        urinetGeaendert = true;
    }

    @Dann("gilt die neue Leerschwelle nur für diesen Mandanten")
    public void leerschwelleProMandant() {
        Response urinet = einstellungen("inhaber-urinet");
        Response vhf = einstellungen("inhaber-vhf-gsk");
        assertThat(urinet.jsonPath().getString("einstellungen.stapel.leerSchwelleProzent")).isEqualTo("0.125");
        assertThat(vhf.jsonPath().getString("einstellungen.stapel.leerSchwelleProzent"))
                .isEqualTo(vhfSchwelleVorher);
    }

    @After
    public void aufraeumen() {
        assertAll("Seitenanalyse zurücksetzen",
                () -> {
                    if (pdf != null) {
                        Files.deleteIfExists(pdf);
                    }
                },
                () -> {
                    if (urinetGeaendert) {
                        Response aktuell = einstellungen("inhaber-urinet");
                        String wert = urinetSchwelleVorher == null ? "null" : urinetSchwelleVorher;
                        Response antwort = given().auth().oauth2(Testanmeldung.token("inhaber-urinet"))
                                .header("If-Match", aktuell.header("ETag"))
                                .contentType("application/merge-patch+json")
                                .body("{\"stapel\":{\"leerSchwelleProzent\":" + wert + "}}")
                                .patch(EINSTELLUNGEN);
                        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(200);
                    }
                });
    }

    private Response einstellungen(String benutzer) {
        Response antwort = given().auth().oauth2(Testanmeldung.token(benutzer)).get("/api/v1/konfiguration");
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(200);
        return antwort;
    }
}
