package ch.urinet.archiv.produktivimport;

import ch.urinet.archiv.gemeinsam.Testanmeldung;
import ch.urinet.archiv.verarbeitung.VerarbeitungTestHilfe;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.agroal.api.AgroalDataSource;
import io.cucumber.java.After;
import io.cucumber.java.de.Dann;
import io.cucumber.java.de.Wenn;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Map;
import java.util.UUID;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

/** Schritte für die Online-Anforderung nach lokaler Klassifizierung (Spec 09, Req 18.13–18.14). */
public class OnlineVorschlagSchritte {

    private static final String MANDANT = "urinet";
    private static final String SIGNATUR = "%Online-Ersatz 2026-198%";
    private static final ObjectMapper JSON = new ObjectMapper();

    @Inject
    Instance<AgroalDataSource> datenbank;

    @Inject
    VerarbeitungTestHilfe hilfe;

    private UUID id;
    private Response antwort;

    @After
    public void aufraeumen() {
        id = null;
        antwort = null;
    }

    @Wenn("die berechtigte Person den Titel «{}» ändert")
    public void titelAendern(String titel) throws SQLException {
        antwort = mitVersion().body(Map.of("titel", titel))
                .patch("/api/v1/dokumente/" + id());
    }

    @Dann("wird die Titeländerung mit Status {int} angenommen")
    public void titelAenderungStatus(int status) {
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(status);
    }

    @Wenn("die berechtigte Person für den Beleg den Online-Vorschlag anfordert")
    public void onlineVorschlagAnfordern() throws SQLException {
        antwort = mitVersion().post("/api/v1/dokumente/" + id() + "/ki-vorschlag");
    }

    @Wenn("«{word}» für den lokalen Beleg einen Online-Vorschlag anfordert")
    public void onlineVorschlagAls(String benutzer) throws SQLException {
        int version = ((Number) hilfe.kiVorschlag(MANDANT, id()).get("version")).intValue();
        antwort = given().auth().oauth2(Testanmeldung.token(benutzer))
                .header("If-Match", "\"" + version + "\"")
                .post("/api/v1/dokumente/" + id() + "/ki-vorschlag");
    }

    @Dann("wird die Online-Anforderung mit Status {int} angenommen")
    public void onlineAnforderungStatus(int status) {
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(status);
    }

    @Dann("wird die Online-Anforderung mit Status {int} und Fehlercode «{word}» abgelehnt")
    public void onlineAnforderungAbgelehnt(int status, String fehlercode) {
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(status);
        assertThat(antwort.jsonPath().getString("fehlercode")).isEqualTo(fehlercode);
    }

    @Dann("für den Beleg ist ein Auftrag «KI_VORSCHLAG» eingereiht")
    public void auftragEingereiht() throws Exception {
        assertThat(hilfe.auftragStatus("KI_VORSCHLAG", id())).contains("OFFEN");
    }

    @Dann("der Beleg behält den manuell geänderten Titel «{}»")
    public void titelBleibt(String titel) throws Exception {
        assertThat(hilfe.kiVorschlag(MANDANT, id())).containsEntry("titel", titel);
    }

    @Dann("der Online-Vorschlag ersetzt den lokalen Betrag")
    public void betragErsetzt() throws Exception {
        Map<String, Object> dokument = hilfe.kiVorschlag(MANDANT, id());
        JsonNode vorschlag = JSON.readTree((String) dokument.get("ki_vorschlag"));
        assertThat(vorschlag.path("betrag").decimalValue()).isEqualByComparingTo("123.40");
    }

    @Dann("die Herkunft des Vorschlags ist «{word}»")
    public void herkunft(String erwartet) throws Exception {
        Map<String, Object> dokument = hilfe.kiVorschlag(MANDANT, id());
        JsonNode vorschlag = JSON.readTree((String) dokument.get("ki_vorschlag"));
        assertThat(vorschlag.path("herkunft").path("vorschlag").asText()).isEqualTo(erwartet);
    }

    @Dann("der lokale Rohvorschlag bleibt gespeichert")
    public void lokalerRohvorschlagBleibt() throws Exception {
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(
                     "select lokaler_vorschlag is not null from m_urinet.dokument where id = ?")) {
            abfrage.setObject(1, id());
            try (ResultSet zeile = abfrage.executeQuery()) {
                assertThat(zeile.next()).isTrue();
                assertThat(zeile.getBoolean(1)).isTrue();
            }
        }
    }

    private RequestSpecification mitVersion() throws SQLException {
        int version = ((Number) hilfe.kiVorschlag(MANDANT, id()).get("version")).intValue();
        return given().auth().oauth2(Testanmeldung.token("inhaber-urinet"))
                .contentType(ContentType.JSON).header("If-Match", "\"" + version + "\"");
    }

    private UUID id() throws SQLException {
        if (id != null) {
            return id;
        }
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement("""
                     select id from m_urinet.dokument
                     where lokales_modell = 'Test' and volltext like ?
                     order by eingang desc limit 1
                     """)) {
            abfrage.setString(1, SIGNATUR);
            try (ResultSet zeile = abfrage.executeQuery()) {
                if (!zeile.next()) {
                    throw new IllegalStateException("Testdokument für den Online-Vorschlag fehlt");
                }
                id = zeile.getObject(1, UUID.class);
                return id;
            }
        }
    }
}
