package ch.urinet.archiv.stapel;

import ch.urinet.archiv.gemeinsam.Testanmeldung;
import ch.urinet.archiv.mandant.domain.MandantCode;
import io.agroal.api.AgroalDataSource;
import io.cucumber.java.After;
import io.cucumber.java.de.Dann;
import io.cucumber.java.de.Wenn;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

public class PrivatSeedScanSchritte {
    private static final MandantCode MANDANT = new MandantCode("fabian-aschwanden");
    @Inject ScanWorkerTestSupport worker;
    @Inject Instance<AgroalDataSource> datenbank;
    private Path wurzel;
    private String hash;

    @Wenn("ein Scan mit einem privaten Trennblatt über die Zuordnung «{}» eingeht")
    public void scan(String zuordnung) throws Exception {
        byte[] trennblatt = given().auth().oauth2(Testanmeldung.token("inhaber-kbexport-test"))
                .contentType("application/json")
                .body(Map.of("blaetter", List.of(Map.of("typ", "TRENN", "art", "BANKAUSZUG", "anzahl", 1))))
                .post("/api/v1/trennblaetter").then().statusCode(200).extract().asByteArray();
        wurzel = Files.createTempDirectory("privat-scan-");
        for (String profil : List.of("stapel", "einzeln", "glas")) {
            Files.createDirectories(wurzel.resolve("scan-fabian").resolve(profil));
        }
        Path datei = wurzel.resolve("scan-fabian/stapel/probe.pdf");
        try (PDDocument stapel = new PDDocument(); PDDocument trenn = Loader.loadPDF(trennblatt)) {
            stapel.importPage(trenn.getPage(0));
            stapel.importPage(trenn.getPage(1));
            PDPage seite = new PDPage(PDRectangle.A4);
            stapel.addPage(seite);
            try (PDPageContentStream inhalt = new PDPageContentStream(stapel, seite)) {
                inhalt.addRect(80, 500, 140, 140);
                inhalt.fill();
            }
            stapel.save(datei.toFile());
        }
        hash = worker.sha256(datei);
        worker.vorbereiten();
        worker.beobachten(wurzel, zuordnung);
        assertThat(worker.stapelAnzahl(MANDANT, hash)).isZero();
        worker.nachRuhezeit();
        assertThat(worker.stapelAnzahl(MANDANT, hash)).isEqualTo(1);
        assertThat(worker.analyseAuftraege(MANDANT, hash)).isEqualTo(1);
        assertThat(datei).doesNotExist();
        worker.analysierenUndTrennen(MANDANT, hash);
    }

    @Dann("wird der Stapel im privaten Mandanten mit der vorbelegten Art «{word}» getrennt")
    public void getrennt(String art) throws Exception {
        try (Connection c = datenbank.get().getConnection(); PreparedStatement s = c.prepareStatement("""
                select s.status, d.quelle, d.hinweis::jsonb ->> 'artVorbelegt'
                from m_fabian_aschwanden.stapel s join m_fabian_aschwanden.dokument d on d.stapel_id = s.id
                where s.sha256 = ?
                """)) {
            s.setString(1, hash);
            try (var r = s.executeQuery()) {
                assertThat(r.next()).isTrue();
                assertThat(r.getString(1)).isEqualTo("GETRENNT");
                assertThat(r.getString(2)).isEqualTo("SCAN");
                assertThat(r.getString(3)).isEqualTo(art);
                assertThat(r.next()).isFalse();
            }
        }
    }

    @After(value = "@kbprivatablauf", order = 100)
    public void aufraeumen() throws Exception {
        if (wurzel != null) {
            try (var pfade = Files.walk(wurzel)) {
                for (Path pfad : pfade.sorted(Comparator.reverseOrder()).toList()) {
                    Files.delete(pfad);
                }
            }
        }
    }
}
