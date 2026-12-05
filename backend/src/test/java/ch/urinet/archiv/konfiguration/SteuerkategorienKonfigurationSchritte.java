package ch.urinet.archiv.konfiguration;

import ch.urinet.archiv.dokument.Testdokumente;
import ch.urinet.archiv.gemeinsam.Testanmeldung;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.agroal.api.AgroalDataSource;
import io.cucumber.java.After;
import io.cucumber.java.de.Dann;
import io.cucumber.java.de.Wenn;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;

import java.io.IOException;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.ArrayList;
import java.util.Objects;
import java.util.UUID;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

public class SteuerkategorienKonfigurationSchritte {

    private static final String KONFIGURATION = "/api/v1/konfiguration";
    private static final ObjectMapper JSON = new ObjectMapper();

    @Inject
    Instance<AgroalDataSource> datenbank;

    private ObjectNode datei;
    private ObjectNode ausgangsdatei;
    private Response antwort;
    private int basisVersion;
    private int versionMitTestkategorie;
    private boolean dateiWiederherstellen;
    private String testkategorieCode = "TEST_STEUER_AUFWAND";
    private final List<UUID> markierteTestdokumente = new ArrayList<>();

    @Wenn("«{word}» die Steuerkonfiguration exportiert")
    public void steuerkonfigurationExportieren(String benutzer) throws IOException {
        antwort = given().auth().oauth2(Testanmeldung.token(benutzer)).when().get(KONFIGURATION);
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(200);
        datei = (ObjectNode) JSON.readTree(antwort.asString());
        basisVersion = datei.path("basisVersion").asInt();
        if ("inhaber-urinet".equals(benutzer) && ausgangsdatei == null) {
            ausgangsdatei = datei.deepCopy();
        }
    }

    @Wenn("in der Steuerkonfiguration wird der Steuerschalter aktiviert")
    public void schalterAktivieren() {
        steuer().put("funktionAktiv", true);
    }

    @Wenn("in der Steuerkonfiguration wird eine Testkategorie ergänzt")
    public void testkategorieErgaenzen() {
        testkategorieCode = "TEST_STEUER_AUFWAND";
        kategorien().add(testkategorie(testkategorieCode, false));
    }

    @Wenn("in der Steuerkonfiguration wird eine Testkategorie entfernt")
    public void testkategorieEntfernen() {
        versionMitTestkategorie = basisVersion;
        for (int i = 0; i < kategorien().size(); i++) {
            if (testkategorieCode.equals(kategorien().get(i).path("code").asText())) {
                kategorien().remove(i);
                return;
            }
        }
        throw new AssertionError("Die synthetische Testkategorie fehlt");
    }

    @Wenn("in der Steuerkonfiguration wird eine Testkategorie mit privatem Bereich ergänzt")
    public void privateTestkategorieErgaenzen() {
        ObjectNode kategorie = testkategorie("TEST_STEUER_PRIVAT", false);
        kategorie.put("bereich", "PRIVAT");
        kategorien().add(kategorie);
    }

    @Wenn("in der Steuerkonfiguration wird eine Testkategorie ohne Mindest-Vertraulichkeit ergänzt")
    public void testkategorieOhneVertraulichkeitErgaenzen() {
        ObjectNode kategorie = testkategorie("TEST_STEUER_OHNE_SCHUTZ", false);
        kategorie.remove("mindestVertraulichkeit");
        kategorien().add(kategorie);
    }

    @Wenn("in der Steuerkonfiguration wird eine gesperrte Testkategorie ergänzt")
    public void gesperrteTestkategorieErgaenzen() {
        testkategorieCode = "TEST_STEUER_SCHUTZ";
        kategorien().add(testkategorie(testkategorieCode, true));
    }

    @Wenn("eine entfernte Testkategorie ohne Schutz erneut ergänzt wird")
    public void entfernteTestkategorieUngeschuetztErneutErgaenzen() {
        kategorien().add(testkategorie(testkategorieCode, false));
    }

    @Wenn("ein archiviertes Testdokument eine Markierung für die Testkategorie erhält")
    public void markierungFuerTestkategorieAnlegen() throws SQLException, IOException {
        UUID dokumentId = Testdokumente.anlegen(datenbank.get(),
                new Testdokumente.Angaben("urinet", null, "NORMAL", true, "probe", null, "ARCHIVIERT"));
        markierteTestdokumente.add(dokumentId);
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement aendern = verbindung.prepareStatement(
                     "update m_urinet.dokument set geschaeftsjahr = 2026 where id = ?")) {
            aendern.setObject(1, dokumentId);
            aendern.executeUpdate();
        }
        ObjectNode markierung = JSON.createObjectNode();
        markierung.put("steuerjahr", 2026);
        markierung.put("kategorieCode", testkategorieCode);
        markierung.put("betrag", new BigDecimal("12.34"));
        markierung.put("waehrung", "CHF");
        markierung.put("betragQuelle", "MANUELL");
        markierung.put("teilbetrag", false);
        markierung.put("begruendung", "Synthetischer Konfigurationstest");
        antwort = given().auth().oauth2(Testanmeldung.token("inhaber-urinet"))
                .contentType(ContentType.JSON).body(JSON.writeValueAsString(markierung))
                .when().post("/api/v1/dokumente/" + dokumentId + "/steuer-markierungen");
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(201);
    }

    @Dann("bleibt die entfernte Testkategorie deaktiviert erhalten")
    public void entfernteKategorieDeaktiviertErhalten() {
        JsonNode kategorie = null;
        for (JsonNode eintrag : kategorien()) {
            if (testkategorieCode.equals(eintrag.path("code").asText())) {
                kategorie = eintrag;
                break;
            }
        }
        assertThat(kategorie).isNotNull();
        assertThat(kategorie.path("status").asText()).isEqualTo("INAKTIV");
    }

    @Wenn("in der Steuerkonfiguration werden alle Kategorien inaktiv gesetzt und der Schalter aktiviert")
    public void alleKategorienInaktivSetzen() {
        if (kategorien().isEmpty()) {
            kategorien().add(testkategorie("TEST_STEUER_AUFWAND", false));
        }
        steuer().put("funktionAktiv", true);
        kategorien().forEach(kategorie -> {
            if (!kategorie.path("besondersSchuetzenswert").asBoolean()) {
                ((ObjectNode) kategorie).put("status", "INAKTIV");
            }
        });
    }

    @Wenn("in der Steuerkonfiguration wird der Schutz einer besonders schützenswerten Kategorie entfernt")
    public void schutzEntfernen() {
        JsonNode sensible = null;
        for (JsonNode kategorie : kategorien()) {
            if (kategorie.path("besondersSchuetzenswert").asBoolean()) {
                sensible = kategorie;
                break;
            }
        }
        assertThat(sensible).as("Die Konfiguration enthält eine gesperrte Testkategorie").isNotNull();
        ((ObjectNode) sensible).put("besondersSchuetzenswert", false);
        ((ObjectNode) sensible).put("status", "AKTIV");
    }

    @Wenn("«{word}» spielt die geänderte Steuerkonfiguration ein")
    public void steuerkonfigurationEinspielen(String benutzer) throws IOException {
        antwort = given().auth().oauth2(Testanmeldung.token(benutzer))
                .header("X-Aenderungsgrund", "Steuerkategorien im Szenario angepasst")
                .contentType(ContentType.JSON).body(JSON.writeValueAsString(datei)).when().put(KONFIGURATION);
        dateiWiederherstellen |= antwort.statusCode() == 200;
    }

    @Wenn("«{word}» die Steuerkonfiguration erneut exportiert")
    public void steuerkonfigurationErneutExportieren(String benutzer) throws IOException {
        steuerkonfigurationExportieren(benutzer);
    }

    @Dann("enthält der Export die Steuerkategorie «{word}» mit Pflichtfeldern")
    public void kategorieMitPflichtfeldern(String code) {
        JsonNode kategorie = null;
        for (JsonNode eintrag : kategorien()) {
            if (Objects.equals(eintrag.path("code").asText(), code)) {
                kategorie = eintrag;
                break;
            }
        }
        assertThat(kategorie).isNotNull();
        assertThat(kategorie.hasNonNull("code")).isTrue();
        assertThat(kategorie.hasNonNull("name")).isTrue();
        assertThat(kategorie.has("beschreibung")).isTrue();
        assertThat(kategorie.hasNonNull("bereich")).isTrue();
        assertThat(kategorie.hasNonNull("status")).isTrue();
        assertThat(kategorie.hasNonNull("mindestVertraulichkeit")).isTrue();
        assertThat(kategorie.hasNonNull("reihenfolge")).isTrue();
    }

    @Dann("enthält der Export die Steuerkategorie «{word}» nicht")
    public void kategorieFehlt(String code) {
        assertThat(kategorien()).noneMatch(kategorie -> code.equals(kategorie.path("code").asText()));
    }

    @Dann("die frühere Konfigurationsversion enthält weiterhin die Steuerkategorie «{word}»")
    public void fruehereKonfigurationsversionEnthaeltKategorie(String code) throws SQLException, IOException {
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(
                     "select inhalt::text from m_urinet.konfiguration_version where version = ?")) {
            abfrage.setInt(1, versionMitTestkategorie);
            try (ResultSet zeile = abfrage.executeQuery()) {
                assertThat(zeile.next()).as("Vorherige Konfigurationsversion %d", versionMitTestkategorie).isTrue();
                JsonNode historisch = JSON.readTree(zeile.getString(1));
                JsonNode historischKategorie = null;
                for (JsonNode kategorie : historisch.path("steuer").path("kategorien")) {
                    if (code.equals(kategorie.path("code").asText())) {
                        historischKategorie = kategorie;
                        break;
                    }
                }
                assertThat(historischKategorie).isNotNull();
                assertThat(historischKategorie.path("name").asText()).isEqualTo("Synthetische Testkategorie");
            }
        }
    }

    @Dann("antwortet die Steuerkonfiguration mit Status {int}")
    public void statusPruefen(int status) {
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(status);
    }

    @Dann("ist der Steuerschalter im Mandantenstand aktiviert")
    public void schalterImMandantenstandAktiv() throws IOException {
        assertThat(antwort.statusCode()).isEqualTo(200);
        assertThat(antwort.jsonPath().getInt("version")).isEqualTo(basisVersion + 1);
        steuerkonfigurationErneutExportieren("inhaber-urinet");
        assertThat(steuer().path("funktionAktiv").asBoolean()).isTrue();
    }

    private ObjectNode steuer() {
        return (ObjectNode) datei.path("steuer");
    }

    private ArrayNode kategorien() {
        return (ArrayNode) datei.path("steuer").path("kategorien");
    }

    private static ObjectNode testkategorie(String code, boolean schuetzenswert) {
        ObjectNode kategorie = JSON.createObjectNode();
        kategorie.put("code", code);
        kategorie.put("name", "Synthetische Testkategorie");
        kategorie.put("beschreibung", "Test");
        kategorie.put("bereich", "FIRMA");
        kategorie.put("status", schuetzenswert ? "GESPERRT_SCHUTZ_33_3" : "AKTIV");
        kategorie.put("mindestVertraulichkeit", schuetzenswert ? "PERSONAL" : "NORMAL");
        kategorie.put("besondersSchuetzenswert", schuetzenswert);
        kategorie.put("reihenfolge", 10);
        return kategorie;
    }

    @After
    public void ausgangskonfigurationWiederherstellen() throws IOException, SQLException {
        if (!markierteTestdokumente.isEmpty()) {
            Testdokumente.loeschen(datenbank.get(), "urinet", markierteTestdokumente);
        }
        if (!dateiWiederherstellen || ausgangsdatei == null) {
            return;
        }
        Response stand = given().auth().oauth2(Testanmeldung.token("inhaber-urinet")).when().get(KONFIGURATION);
        assertThat(stand.statusCode()).as(stand.asString()).isEqualTo(200);
        ObjectNode zurueck = ausgangsdatei.deepCopy();
        zurueck.put("basisVersion", stand.jsonPath().getInt("basisVersion"));
        Response einspielen = given().auth().oauth2(Testanmeldung.token("inhaber-urinet"))
                .header("X-Aenderungsgrund", "Testwerte wiederherstellen").contentType(ContentType.JSON)
                .body(JSON.writeValueAsString(zurueck)).when().put(KONFIGURATION);
        assertThat(einspielen.statusCode()).as(einspielen.asString()).isEqualTo(200);
    }
}
