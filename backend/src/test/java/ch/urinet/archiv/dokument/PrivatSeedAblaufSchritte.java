package ch.urinet.archiv.dokument;

import ch.urinet.archiv.ablage.TestAblage;
import ch.urinet.archiv.ablage.application.AblagePort;
import ch.urinet.archiv.ablage.domain.DateiRolle;
import ch.urinet.archiv.ablage.domain.DateiSchluessel;
import ch.urinet.archiv.gemeinsam.Testanmeldung;
import ch.urinet.archiv.konfiguration.domain.Konfiguration;
import ch.urinet.archiv.mandant.application.KonfigurationSeed;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.verarbeitung.AuftragTestHilfe;
import ch.urinet.archiv.verarbeitung.VerarbeitungTestHilfe;
import ch.urinet.archiv.verarbeitung.VerarbeitungTestHilfe.Quelle;
import io.agroal.api.AgroalDataSource;
import io.cucumber.datatable.DataTable;
import io.cucumber.java.After;
import io.cucumber.java.de.Dann;
import io.cucumber.java.de.Wenn;
import io.restassured.response.Response;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import org.junit.jupiter.api.function.Executable;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertAll;

public class PrivatSeedAblaufSchritte {
    private static final String CODE = "fabian-aschwanden";
    private static final String BENUTZER = "inhaber-kbexport-test";
    private final Map<String, UUID> dokumente = new LinkedHashMap<>();
    private List<Map<String, String>> arten;

    @Inject VerarbeitungTestHilfe verarbeitung;
    @Inject AuftragTestHilfe auftraege;
    @Inject AblagePort ablage;
    @Inject Instance<AgroalDataSource> datenbank;
    @Inject KonfigurationSeed seed;

    @Wenn("die privaten Arten mit ihren Pflichtfeldern bestätigt werden:")
    public void bestaetigen(DataTable tabelle) throws Exception {
        arten = tabelle.asMaps();
        assertThat(arten).extracting(art -> art.get("art")).containsExactlyInAnyOrderElementsOf(
                seed.lesen(new MandantCode(CODE)).arten().stream()
                        .filter(Konfiguration.Art::aktiv).map(Konfiguration.Art::code).toList());
        auftraege.vorbereiten();
        String token = Testanmeldung.token(BENUTZER);
        for (Map<String, String> art : arten) {
            String code = art.get("art");
            byte[] original = ("%PDF-1.4 synthetisch " + UUID.randomUUID()).getBytes(StandardCharsets.US_ASCII);
            UUID id = verarbeitung.anlegen(CODE, "UPLOAD", "EINGANGSKORB",
                    List.of(new Quelle(DateiRolle.ORIGINAL, 1, "pdf", "application/pdf", original)));
            dokumente.put(code, id);
            byte[] pdfa = ("%PDF-1.4 synthetisch " + UUID.randomUUID()).getBytes(StandardCharsets.US_ASCII);
            var datei = ablage.ablegenEingang(new MandantCode(CODE),
                    DateiSchluessel.pdfa(VerarbeitungTestHilfe.JAHR, id), new ByteArrayInputStream(pdfa), pdfa.length);
            try (Connection c = datenbank.get().getConnection(); PreparedStatement s = c.prepareStatement(
                    "update m_fabian_aschwanden.dokument set sha256_pdfa = ?, s3_pdfa = ?, "
                            + "s3_version_pdfa = ?, seiten = 1 where id = ?")) {
                s.setString(1, datei.sha256());
                s.setString(2, VerarbeitungTestHilfe.pdfaSchluessel(id));
                s.setString(3, datei.versionId());
                s.setObject(4, id);
                s.executeUpdate();
            }
            Response ohneTitel = bestaetigung(token, id, Map.of("art", code, "datum", "2026-03-10"));
            assertThat(ohneTitel.statusCode()).as(code + ": Titel").isEqualTo(422);
            assertThat(ohneTitel.jsonPath().<String>getList("felder")).containsExactly("titel");
            Response ohneDatum = bestaetigung(token, id, Map.of("art", code, "titel", "Seedprobe " + code));
            if ("ja".equals(art.get("datum_pflicht"))) {
                assertThat(ohneDatum.statusCode()).as(code + ": Datum").isEqualTo(422);
                assertThat(ohneDatum.jsonPath().<String>getList("felder")).containsExactly("datum");
                Response vollstaendig = bestaetigung(token, id,
                        Map.of("art", code, "titel", "Seedprobe " + code, "datum", "2026-03-10"));
                assertThat(vollstaendig.statusCode()).as(code + ": " + vollstaendig.asString()).isEqualTo(202);
            } else {
                assertThat(ohneDatum.statusCode()).as(code + ": " + ohneDatum.asString()).isEqualTo(202);
            }
            auftraege.abarbeiten();
        }
    }

    @Dann("sind die privaten Dokumente mit den Werten des Seeds archiviert")
    public void archiviert() throws Exception {
        for (Map<String, String> art : arten) {
            try (Connection c = datenbank.get().getConnection(); PreparedStatement s = c.prepareStatement(
                    "select status, vertraulichkeit, aufbewahren_bis from m_fabian_aschwanden.dokument where id = ?")) {
                s.setObject(1, dokumente.get(art.get("art")));
                try (var r = s.executeQuery()) {
                    assertThat(r.next()).isTrue();
                    assertThat(r.getString(1)).as(art.get("art")).isEqualTo("ARCHIVIERT");
                    assertThat(r.getString(2)).as(art.get("art")).isEqualTo(art.get("vertraulichkeit"));
                    assertThat(r.getString(3)).as(art.get("art")).isEqualTo(
                            "unbefristet".equals(art.get("aufbewahren_bis")) ? null : art.get("aufbewahren_bis"));
                }
            }
        }
    }

    @Dann("der private Bankauszug ist über die Suche auffindbar")
    public void suchen() {
        Response antwort = given().auth().oauth2(Testanmeldung.token(BENUTZER))
                .queryParam("q", "Seedprobe").queryParam("art", "BANKAUSZUG").get("/api/v1/dokumente");
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(200);
        assertThat(antwort.jsonPath().<String>getList("treffer.id"))
                .contains(dokumente.get("BANKAUSZUG").toString());
    }

    @Dann("eine bestätigte private Steuermarkierung erscheint in der Übersicht")
    public void steuer() {
        String token = Testanmeldung.token(BENUTZER);
        UUID dokument = dokumente.get("BANKAUSZUG");
        String basis = "/api/v1/dokumente/" + dokument + "/steuer-markierungen";
        Response angelegt = given().auth().oauth2(token).contentType("application/json")
                .body(Map.of("steuerjahr", 2026, "kategorieCode", "BANKAUSZUG_SALDO",
                        "betrag", "12.34", "waehrung", "CHF", "betragQuelle", "MANUELL",
                        "teilbetrag", false, "begruendung", "Synthetische Prüfung"))
                .post(basis);
        assertThat(angelegt.statusCode()).as(angelegt.asString()).isEqualTo(201);
        String id = angelegt.path("id");
        Response vorgeschlagen = given().auth().oauth2(token).get("/api/v1/steuer/uebersicht/2026");
        assertThat(vorgeschlagen.statusCode()).as(vorgeschlagen.asString()).isEqualTo(200);
        assertThat(vorgeschlagen.jsonPath().<String>getList("zeilen.markierungId")).doesNotContain(id);
        given().auth().oauth2(token).header("If-Match", angelegt.header("ETag"))
                .post(basis + "/" + id + "/bestaetigen").then().statusCode(200);
        Response uebersicht = given().auth().oauth2(token).get("/api/v1/steuer/uebersicht/2026");
        assertThat(uebersicht.statusCode()).as(uebersicht.asString()).isEqualTo(200);
        assertThat(uebersicht.jsonPath().getString("zeilen.find { it.markierungId == '" + id + "' }.dokumentId"))
                .isEqualTo(dokument.toString());
        assertThat(uebersicht.jsonPath().getString("zeilen.find { it.markierungId == '" + id + "' }.kategorieCode"))
                .isEqualTo("BANKAUSZUG_SALDO");
        assertThat(uebersicht.jsonPath().getString("zeilen.find { it.markierungId == '" + id + "' }.jahresSumme"))
                .isEqualTo("12.34");
    }

    @After(value = "@kbprivatablauf", order = 100)
    public void aufraeumen() {
        assertAll("Private Testdokumente entfernen",
                () -> assertAll(dokumente.values().stream().<Executable>map(id -> () ->
                        auftraege.ausfuehren("delete from public.auftrag where mandant = '" + CODE
                                + "' and nutzlast ->> 'dokumentId' = '" + id + "'"))),
                () -> assertAll(dokumente.values().stream().<Executable>map(id -> () -> {
                    TestAblage.loeschen(CODE, "eingang/2026/" + id + "/", k -> true);
                    TestAblage.loeschen(CODE, "archiv/2026/" + id + "/", k -> true);
                })),
                () -> Testdokumente.loeschen(datenbank.get(), CODE, dokumente.values()));
        dokumente.clear();
    }

    private Response bestaetigung(String token, UUID id, Map<String, String> body) throws Exception {
        int version;
        try (Connection c = datenbank.get().getConnection(); PreparedStatement s = c.prepareStatement(
                "select version from m_fabian_aschwanden.dokument where id = ?")) {
            s.setObject(1, id);
            try (var r = s.executeQuery()) {
                assertThat(r.next()).isTrue();
                version = r.getInt(1);
            }
        }
        return given().auth().oauth2(token).header("If-Match", "\"" + version + "\"")
                .contentType("application/json").body(body).post("/api/v1/dokumente/" + id + "/bestaetigen");
    }
}
