package ch.urinet.archiv.verarbeitung;

import ch.urinet.archiv.dokument.Testdokumente;
import ch.urinet.archiv.gemeinsam.Testanmeldung;
import ch.urinet.archiv.ki.domain.ErfassungPrompt;
import ch.urinet.archiv.ki.domain.Vorschlagsdatei;
import ch.urinet.archiv.konfiguration.application.KonfigurationCache;
import ch.urinet.archiv.konfiguration.domain.Konfiguration;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherheit.application.ApiTokenVerwaltung;
import ch.urinet.archiv.sicherheit.domain.ApiToken;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.agroal.api.AgroalDataSource;
import io.cucumber.java.After;
import io.cucumber.java.de.Angenommen;
import io.cucumber.java.de.Dann;
import io.cucumber.java.de.Wenn;
import io.restassured.response.Response;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;

import java.io.IOException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

/** Integrationsschritte für die REST-Eingänge der lokalen Klassifizierung mit synthetischen Dokumenten. */
public class KlassifizierungSchritte {

    private static final String MANDANT = "urinet";
    private static final String SCHEMA = new MandantCode(MANDANT).schema();
    private static final ZoneId ZEITZONE = ZoneId.of("Europe/Zurich");
    private static final String ABHOLEN = "/api/v1/klassifizierung/abholen";

    @Inject
    Instance<AgroalDataSource> datenbank;

    @Inject
    ApiTokenVerwaltung tokens;

    @Inject
    AuftragTestHilfe arbeiter;

    @Inject
    Clock uhr;

    @Inject
    ObjectMapper json;

    @Inject
    VerarbeitungTestHilfe hilfe;

    @Inject
    KonfigurationCache konfigurationCache;

    private final List<UUID> dokumente = new ArrayList<>();
    private final Map<String, String> tokenTexte = new HashMap<>();
    private final Map<String, String> tokenIds = new HashMap<>();
    private final Map<String, String> tokenMandanten = new HashMap<>();
    private final Map<UUID, UUID> sperren = new HashMap<>();
    private final Map<UUID, String> hashes = new HashMap<>();
    private UUID fremdesDokument;
    private String fremdesDokumentMandant;
    private UUID mandantenfremdeSperre;
    private String fremdeAbholungHash;
    private Response antwort;
    private Response unbekannteDokumentAntwort;
    private List<Map<String, Object>> letzteAbholung = List.of();
    private UUID dokumentOhneErgebnis;
    private UUID neuerBereitgestellt;
    private UUID menschlicherPartner;
    private String menschlicherPartnerName;
    private UUID vorgeschlagenerPartner;
    private UUID onlineDokument;
    private String vorgeschlagenerName;

    private Konfiguration originaleKonfiguration;

    @Angenommen("die lokale Erstklassifizierung ist aktiviert")
    public void lokalZuerstAktivieren() {
        Response antwort = given().auth().oauth2(Testanmeldung.token("inhaber-urinet"))
                .get("/api/v1/konfiguration");
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(200);
        int version = Integer.parseInt(antwort.header("ETag").replace("\"", ""));
        originaleKonfiguration = konfigurationCache.finden(new MandantCode(MANDANT), version)
                .orElseThrow(() -> new IllegalStateException("Mandantenkonfiguration fehlt im Cache"));
        Konfiguration.Einstellungen einstellungen = originaleKonfiguration.einstellungen();
        Konfiguration lokal = new Konfiguration(originaleKonfiguration.version(), new Konfiguration.Einstellungen(
                einstellungen.geschaeftsjahrEnde(), einstellungen.kennungen(), einstellungen.branding(),
                einstellungen.chat(), einstellungen.webseitenChat(), einstellungen.wissen(), einstellungen.stapel(),
                new Konfiguration.ErstklassifizierungEinstellungen("lokal-zuerst")),
                originaleKonfiguration.arten(), originaleKonfiguration.klassifikationen(),
                originaleKonfiguration.regeln(), originaleKonfiguration.kiTexte(),
                originaleKonfiguration.dateinamenRegeln(), originaleKonfiguration.steuer());
        konfigurationCache.speichern(new MandantCode(MANDANT), lokal);
    }

    @Angenommen("es gibt {int} bereitgestellte Klassifizierungsdokumente")
    public void dokumenteBereitstellen(int anzahl) throws SQLException {
        for (int i = 0; i < anzahl; i++) {
            dokumentBereitstellen();
        }
    }

    @Angenommen("ein Dokument liegt nur im Mandanten «{word}»")
    public void fremdesDokumentAnlegen(String mandant) throws SQLException {
        fremdesDokumentMandant = mandant;
        fremdesDokument = Testdokumente.anlegen(datenbank.get(), new Testdokumente.Angaben(
                mandant, null, "NORMAL", false, "probe-klassifizierung", null, "EINGANGSKORB"));
    }

    @Angenommen("das Dokument im Mandanten «{word}» ist mit dem Klassifizierungstoken «{word}» gesperrt")
    public void fremdeSperreAnlegen(String mandant, String token) throws SQLException {
        String schema = new MandantCode(mandant).schema();
        mandantenfremdeSperre = UUID.randomUUID();
        fremdeAbholungHash = "%064x".formatted(8001);
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement einfuegen = verbindung.prepareStatement("insert into " + schema
                     + ".klassifizierung_sperre (id, dokument_id, token_id, dokument_version, erstellt, ablauf, status)"
                     + " values (?, ?, ?, (select version from " + schema
                     + ".dokument where id = ?), clock_timestamp(), clock_timestamp() + interval '10 minutes', 'OFFEN')")) {
            einfuegen.setObject(1, mandantenfremdeSperre);
            einfuegen.setObject(2, fremdesDokument);
            einfuegen.setString(3, tokenIds.get(token));
            einfuegen.setObject(4, fremdesDokument);
            einfuegen.executeUpdate();
        }

    }

    @Wenn("der Inhaber des Mandanten «{word}» dieses fremde Dokument abruft")
    public void fremdesDokumentAbrufen(String mandant) {
        antwort = given().auth().oauth2(Testanmeldung.token("inhaber-" + mandant))
                .when().get("/api/v1/dokumente/" + fremdesDokument);
    }

    @Dann("ist das fremde Dokument für den Mandanten «{word}» nicht auffindbar")
    public void fremdesDokumentNichtAuffindbar(String mandant) {
        assertThat(antwort.statusCode()).isEqualTo(404);
        assertThat(antwort.asString()).doesNotContain(fremdesDokument.toString());
    }

    @Wenn("das Klassifizierungstoken «{word}» die fremde Dokument-ID anfordert")
    public void fremdeDokumentIdAnfordern(String name) {
        antwort = tokenAnfrage(name).get("/api/v1/dokumente/" + fremdesDokument);
        unbekannteDokumentAntwort = tokenAnfrage(name).get("/api/v1/dokumente/" + UUID.randomUUID());
    }

    @Dann("werden fremde und unbekannte Dokument-IDs gleich abgewiesen")
    public void dokumentIdsGleichAbgewiesen() {
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(403);
        assertThat(unbekannteDokumentAntwort.statusCode()).as(unbekannteDokumentAntwort.asString()).isEqualTo(403);
        for (String feld : List.of("type", "title", "detail", "fehlercode")) {
            assertThat(antwort.jsonPath().getString(feld))
                    .isEqualTo(unbekannteDokumentAntwort.jsonPath().getString(feld));
        }
        assertThat(antwort.asString()).doesNotContain(fremdesDokument.toString(), "probe-klassifizierung");
    }

    @Angenommen("das Klassifizierungstoken «{word}» ist im Mandanten «{word}» ausgestellt")
    public void tokenImMandantenAusstellen(String name, String mandant) {
        var erstellt = tokens.erstellen(mandant, "Probe " + name, "klassifizieren",
                Optional.of(LocalDate.now(uhr.withZone(ZEITZONE)).plusDays(1)));
        tokenTexte.put(name, erstellt.token().text());
        tokenIds.put(name, erstellt.token().id());
        tokenMandanten.put(name, mandant);
    }

    @Wenn("das Klassifizierungstoken «{word}» den Abgleich mit dem erwarteten Mandanten «{word}» aufruft")
    public void erwartetenMandantenAbgleichen(String name, String erwarteterMandant) {
        antwort = given().auth().oauth2(tokenTexte.get(name)).header("X-Archiv-Zugangsweg", "tailnet")
                .header("X-Archiv-Erwarteter-Mandant", erwarteterMandant).contentType("application/json")
                .body("{}").when().post(ABHOLEN);
    }

    @Dann("wird der abweichende Mandant nur mit Kennungen im Zugriffsprotokoll erfasst")
    public void mandantenabweichungProtokolliert() throws SQLException {
        String mandant = tokenMandanten.get("vhf");
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(403);
        assertThat(mandant).isNotNull();
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement("select aktion, dokument_id, details::text "
                     + "from " + new MandantCode(mandant).schema()
                     + ".zugriff_protokoll where benutzer = ? order by id desc limit 1")) {
            abfrage.setString(1, ApiToken.principal(tokenIds.get("vhf")));
            try (ResultSet zeile = abfrage.executeQuery()) {
                assertThat(zeile.next()).isTrue();
                assertThat(zeile.getString("aktion")).isEqualTo("VERWEIGERT");
                assertThat(zeile.getObject("dokument_id")).isNull();
                assertThat(zeile.getString("details")).contains("LOKALE_KLASSIFIZIERUNG", "NICHT_ERLAUBT")
                        .doesNotContain("synthetischer", "Belegtext", "pdf");
            }
        }
    }

    @Dann("ist für das zweite Dokument kein lokaler Vorschlag gespeichert")
    public void keinVorschlagFuerZweitesDokumentGespeichert() throws SQLException {
        UUID dokumentId = UUID.fromString((String) letzteAbholung.get(1).get("dokumentId"));
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(
                     "select lokaler_vorschlag from " + SCHEMA + ".dokument where id = ?")) {
            abfrage.setObject(1, dokumentId);
            try (ResultSet zeile = abfrage.executeQuery()) {
                assertThat(zeile.next()).isTrue();
                assertThat(zeile.getObject(1)).isNull();
            }
        }
    }

    @Angenommen("das Klassifizierungstoken «{word}» ist ausgestellt")
    public void tokenAusstellen(String name) {
        var erstellt = tokens.erstellen(MANDANT, "Probe " + name, "klassifizieren",
                Optional.of(LocalDate.now(uhr.withZone(ZEITZONE)).plusDays(1)));
        tokenTexte.put(name, erstellt.token().text());
        tokenIds.put(name, erstellt.token().id());
        tokenMandanten.put(name, MANDANT);
    }

    @Angenommen("das Klassifizierungstoken «{word}» hat sechs Abholungen im letzten Zeitfenster")
    public void abholungenAusschoepfen(String name) throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement einfuegen = verbindung.prepareStatement("insert into " + SCHEMA
                     + ".klassifizierung_abholung (token_id) values (?)")) {
            for (int i = 0; i < 6; i++) {
                einfuegen.setString(1, tokenIds.get(name));
                einfuegen.executeUpdate();
            }
        }
    }

    @Wenn("das Klassifizierungstoken «{word}» die bereitgestellten Dokumente abholt")
    public void dokumenteAbholen(String name) {
        antwort = tokenAnfrage(name).when().post(ABHOLEN);
        if (antwort.statusCode() == 200) {
            try {
                letzteAbholung = json.readValue(antwort.asByteArray(),
                        new TypeReference<List<Map<String, Object>>>() { });
            } catch (IOException e) {
                throw new IllegalStateException("Abhol-Antwort ist kein gültiges JSON", e);
            }
        } else {
            letzteAbholung = List.of();
        }
        letzteAbholung.forEach(eintrag -> sperren.putIfAbsent(
                UUID.fromString((String) eintrag.get("dokumentId")),
                UUID.fromString((String) eintrag.get("sperre"))));
    }

    @Wenn("das Klassifizierungstoken «{word}» das älteste Dokument dreimal ohne Ergebnis freigibt")
    public void aeltestesOhneErgebnis(String name) throws SQLException {
        dokumenteBereitstellen(2);
        dokumentOhneErgebnis = dokumente.get(dokumente.size() - 2);
        neuerBereitgestellt = dokumente.getLast();
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement aendern = verbindung.prepareStatement("update " + SCHEMA
                     + ".dokument set lokal_bereitgestellt_am = case when id = ? "
                     + "then clock_timestamp() - interval '2 minutes' else clock_timestamp() - interval '1 minute' "
                     + "end where id in (?, ?)")) {
            aendern.setObject(1, dokumentOhneErgebnis);
            aendern.setObject(2, dokumentOhneErgebnis);
            aendern.setObject(3, neuerBereitgestellt);
            aendern.executeUpdate();
        }

        for (int versuch = 0; versuch < 3; versuch++) {
            Response abgeholt = tokenAnfrage(name).when().post(ABHOLEN);
            assertThat(abgeholt.statusCode()).as(abgeholt.asString()).isEqualTo(200);
            List<Map<String, Object>> eintraege;
            try {
                eintraege = json.readValue(abgeholt.asByteArray(), new TypeReference<>() { });
            } catch (IOException e) {
                throw new IllegalStateException("Abhol-Antwort ist kein gültiges JSON", e);
            }
            assertThat(eintraege).hasSize(2);
            for (Map<String, Object> eintrag : eintraege) {
                UUID dokument = UUID.fromString((String) eintrag.get("dokumentId"));
                UUID sperre = UUID.fromString((String) eintrag.get("sperre"));
                var freigabe = tokenAnfrage(name);
                if (dokument.equals(dokumentOhneErgebnis)) {
                    freigabe.queryParam("ohneErgebnis", true);
                }
                assertThat(freigabe.when().delete("/api/v1/klassifizierung/" + sperre).statusCode()).isEqualTo(204);
            }
        }
        tokenAusstellen(name + "-nach-fehler");
        dokumenteAbholen(name + "-nach-fehler");
    }

    @Dann("kommen nur neuere Dokumente dran und das ältere gilt als lokal ohne Ergebnis")
    public void nurNeuereUndGescheitert() {
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(200);
        assertThat(letzteAbholung).extracting(eintrag -> eintrag.get("dokumentId"))
                .containsExactly(neuerBereitgestellt.toString());
        Response eingangskorb = given().auth().oauth2(Testanmeldung.token("inhaber-urinet"))
                .when().get("/api/v1/eingangskorb");
        assertThat(eingangskorb.statusCode()).as(eingangskorb.asString()).isEqualTo(200);
        assertThat(lokalerZustand(eingangskorb, dokumentOhneErgebnis)).isEqualTo("OHNE_ERGEBNIS");
        assertThat(lokalerZustand(eingangskorb, neuerBereitgestellt)).isEqualTo("WARTET");
    }

    @Dann("enthält die Abholung höchstens fünf Dokumente mit nur Text- und QR-Eingaben")
    public void abholungPruefen() {
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(200);
        assertThat(letzteAbholung).hasSizeLessThanOrEqualTo(5);
        assertThat(letzteAbholung).allSatisfy(eintrag -> {
            assertThat(eintrag.keySet()).containsExactlyInAnyOrder("sperre", "dokumentId", "dokumentVersion",
                    "laeuftAb", "sha256", "volltext", "qrDaten", "konfigurationVersion", "promptVersion",
                    "schemaVersion", "bildweg", "seiten", "letzteSeiteAnhaengen");
            assertThat(eintrag.get("volltext")).asString().startsWith("synthetischer Volltext");
            assertThat(eintrag.get("qrDaten").toString())
                    .contains("CH9300762011623852957", "Testfirma AG");
            assertThat(eintrag.get("bildweg")).isEqualTo(false);
            assertThat(eintrag.get("letzteSeiteAnhaengen")).isEqualTo(false);
        });
        assertThat(antwort.asString()).doesNotContain("test/original", "s3_schluessel", "original");
    }

    @Wenn("das Klassifizierungstoken «{word}» nochmals abholt")
    public void nochmalsAbholen(String name) {
        dokumenteAbholen(name);
    }

    @Wenn("der Inhaber für das abgeholte Dokument einen Online-Vorschlag anfordert")
    public void onlineVorschlagAnfordern() {
        Map<String, Object> abholung = letzteAbholung.getFirst();
        onlineDokument = UUID.fromString((String) abholung.get("dokumentId"));
        antwort = given().auth().oauth2(Testanmeldung.token("inhaber-urinet"))
                .header("If-Match", "\"" + abholung.get("dokumentVersion") + "\"")
                .when().post("/api/v1/dokumente/" + abholung.get("dokumentId") + "/ki-vorschlag");
    }

    @Dann("ist die Online-Anforderung für das abgeholte Dokument angenommen")
    public void onlineVorschlagAngenommen() {
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(202);
    }

    /** Req 18.14: Die Abholung schliesst ein Dokument mit offenem Online-Auftrag aus, auch ohne offene Sperre. */
    @Dann("enthält die Abholung das Dokument mit offenem Online-Auftrag nicht")
    public void onlineDokumentNichtAbgeholt() throws SQLException {
        assertThat(onlineDokument).isNotNull();
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement("""
                     select (select count(*) from public.auftrag a
                                 where a.typ = 'KI_VORSCHLAG' and a.status in ('OFFEN', 'LAEUFT')
                                     and a.nutzlast->>'dokumentId' = ?
                                     and a.nutzlast->>'onlineVorschlagAnfordern' = 'true'),
                            (select count(*) from %s.klassifizierung_sperre s
                                 where s.dokument_id = ? and s.status = 'OFFEN'),
                            (select ki_vorschlag is null and lokaler_vorschlag is null
                                 from %s.dokument where id = ?)
                     """.formatted(SCHEMA, SCHEMA))) {
            abfrage.setString(1, onlineDokument.toString());
            abfrage.setObject(2, onlineDokument);
            abfrage.setObject(3, onlineDokument);
            try (ResultSet zeile = abfrage.executeQuery()) {
                assertThat(zeile.next()).isTrue();
                assertThat(zeile.getLong(1)).as("offener Online-Auftrag").isEqualTo(1);
                assertThat(zeile.getLong(2)).as("offene Sperre").isZero();
                assertThat(zeile.getBoolean(3)).as("ohne Vorschlag, sonst abholbar").isTrue();
            }
        }
        assertThat(letzteAbholung).extracting(eintrag -> eintrag.get("dokumentId"))
                .doesNotContain(onlineDokument.toString());
    }

    @Dann("ist die Abholung leer")
    public void abholungLeer() {
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(200);
        assertThat(letzteAbholung).isEmpty();
    }

    @Wenn("die offenen Klassifizierungssperren des Tokens «{word}» ablaufen")
    public void sperrenAblaufen(String name) throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement befehl = verbindung.prepareStatement("update " + SCHEMA
                     + ".klassifizierung_sperre set erstellt = clock_timestamp() - interval '20 minutes', "
                     + "ablauf = clock_timestamp() - interval '1 second' "
                     + "where token_id = ? and status = 'OFFEN'")) {
            befehl.setString(1, tokenIds.get(name));
            befehl.executeUpdate();
        }
    }

    @Dann("ist die abgelaufene Sperre nur mit Kennungen protokolliert")
    public void abgelaufeneSperreProtokolliert() throws SQLException {
        UUID dokument = UUID.fromString((String) letzteAbholung.getFirst().get("dokumentId"));
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement("select aktion, details::text from "
                     + SCHEMA + ".zugriff_protokoll where benutzer = ? and dokument_id = ? "
                     + "order by id desc limit 1")) {
            abfrage.setString(1, ApiToken.principal(tokenIds.get("mac")));
            abfrage.setObject(2, dokument);
            try (ResultSet zeile = abfrage.executeQuery()) {
                assertThat(zeile.next()).isTrue();
                assertThat(zeile.getString("aktion")).isEqualTo("VERWEIGERT");
                assertThat(zeile.getString("details")).contains("LOKALE_KLASSIFIZIERUNG", "SPERRE_UNGUELTIG")
                        .doesNotContain("synthetischer", "Volltext", "pdf");
            }
        }
    }

    @Dann("werden die abgelaufenen Dokumente mit neuen Zehn-Minuten-Sperren abgeholt")
    public void abgelaufeneNeuAbholen() throws SQLException {
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(200);
        assertThat(letzteAbholung).isNotEmpty();
        letzteAbholung.forEach(eintrag -> {
            UUID dokument = UUID.fromString((String) eintrag.get("dokumentId"));
            assertThat(sperren.get(dokument)).isNotEqualTo(UUID.fromString((String) eintrag.get("sperre")));
            assertThat(sperrRest(UUID.fromString((String) eintrag.get("sperre"))))
                    .isBetween(Duration.ofMinutes(9), Duration.ofMinutes(10));
        });
    }

    @Angenommen("ein bereitgestelltes Dokument hat drei abgelaufene Klassifizierungssperren")
    public void dritterAblauf() throws SQLException {
        dritterAblauf(null, false);
    }

    @Angenommen("ein bereitgestelltes Dokument des Mitarbeiters hat drei ausdrückliche Freigaben ohne Ergebnis")
    public void dritterAblaufMitarbeiter() throws SQLException {
        dritterAblauf(Testanmeldung.sub("mitarbeiter-urinet"), true);
    }

    private void dritterAblauf(String erstelltVon, boolean ohneErgebnis) throws SQLException {
        dokumenteBereitstellen(1);
        UUID dokument = dokumente.getLast();
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement dokumentAnpassen = verbindung.prepareStatement(
                     "update " + SCHEMA + ".dokument set erstellt_von = ? where id = ?");
             PreparedStatement befehl = verbindung.prepareStatement("insert into " + SCHEMA
                     + ".klassifizierung_sperre (id, dokument_id, token_id, dokument_version, erstellt, ablauf, status)"
                     + " values (?, ?, ?, 0, clock_timestamp() - interval '20 minutes', "
                     + "clock_timestamp() - interval '10 minutes', ?)")) {
            if (erstelltVon != null) {
                dokumentAnpassen.setString(1, erstelltVon);
                dokumentAnpassen.setObject(2, dokument);
                dokumentAnpassen.executeUpdate();
            }
            for (int i = 0; i < 3; i++) {
                befehl.setObject(1, UUID.randomUUID());
                befehl.setObject(2, dokument);
                befehl.setString(3, tokenIds.getOrDefault("mac", "ablauf-" + i));
                befehl.setString(4, ohneErgebnis ? "OHNE_ERGEBNIS" : i == 0 ? "OFFEN" : "ABGELAUFEN");
                befehl.executeUpdate();
            }
        }
    }

    @Angenommen("ein bereitgestelltes Dokument hat drei ausdrückliche Freigaben ohne Ergebnis")
    public void dreiFreigabenOhneErgebnis() throws SQLException {
        dokumenteBereitstellen(1);
        UUID dokument = dokumente.getLast();
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement befehl = verbindung.prepareStatement("insert into " + SCHEMA
                     + ".klassifizierung_sperre (id, dokument_id, token_id, dokument_version, erstellt, ablauf, status)"
                     + " values (?, ?, ?, 0, clock_timestamp() - interval '20 minutes', "
                     + "clock_timestamp() - interval '10 minutes', 'OHNE_ERGEBNIS')")) {
            for (int i = 0; i < 3; i++) {
                befehl.setObject(1, UUID.randomUUID());
                befehl.setObject(2, dokument);
                befehl.setString(3, "ohne-ergebnis-" + i);
                befehl.executeUpdate();
            }
        }
    }

    @Dann("wird das Dokument trotz der abgelaufenen Sperren weiter abgeholt")
    public void abgelaufenesDokumentWirdWeiterAbgeholt() {
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(200);
        assertThat(letzteAbholung).extracting(eintrag -> eintrag.get("dokumentId"))
                .contains(dokumente.getLast().toString());
    }

    @Dann("kennzeichnet der Eingangskorb das Dokument nicht als OHNE_ERGEBNIS")
    public void ohneErgebnisNichtVorhandenPruefen() {
        antwort = given().auth().oauth2(Testanmeldung.token("inhaber-urinet"))
                .when().get("/api/v1/eingangskorb");
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(200);
        assertThat(lokalerZustand(antwort, dokumente.getLast())).isEqualTo("WARTET");
    }

    @Dann("sind abgelaufene Sperren mit Kennungen protokolliert")
    public void abgelaufeneSperrenProtokolliert() throws SQLException {
        UUID dokument = dokumente.getLast();
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement("select details::text from " + SCHEMA
                     + ".zugriff_protokoll where benutzer = ? and dokument_id = ? and aktion = 'AENDERN' "
                     + "and details->>'grund' = 'LOKALE_KLASSIFIZIERUNG' "
                     + "and details->>'fehlercode' in ('SPERRE_ABGELAUFEN', 'SPERRE_UNGUELTIG')")) {
            abfrage.setString(1, ApiToken.principal(tokenIds.get("mac")));
            abfrage.setObject(2, dokument);
            try (ResultSet zeile = abfrage.executeQuery()) {
                assertThat(zeile.next()).isTrue();
                assertThat(zeile.getString(1)).contains("LOKALE_KLASSIFIZIERUNG", "SPERRE_UNGUELTIG")
                        .doesNotContain("synthetischer", "Volltext", "pdf");
            }
        }
    }

    @Dann("kennzeichnet der Eingangskorb das Dokument als lokal ohne Ergebnis")
    public void hinweisPruefen() {
        antwort = given().auth().oauth2(Testanmeldung.token("inhaber-urinet"))
                .when().get("/api/v1/eingangskorb");
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(200);
        assertThat(lokalerZustand(antwort, dokumente.getLast())).isEqualTo("OHNE_ERGEBNIS");
    }

    @Wenn("der Mitarbeiter die lokale Klassifizierung zurücksetzt")
    public void mitarbeiterZuruecksetzen() {
        antwort = given().auth().oauth2(Testanmeldung.token("mitarbeiter-urinet"))
                .when().post("/api/v1/eingangskorb/" + dokumente.getLast()
                        + "/lokale-klassifizierung-zuruecksetzen");
    }

    @Wenn("der Inhaber die lokale Klassifizierung zurücksetzt")
    public void inhaberZuruecksetzen() {
        antwort = given().auth().oauth2(Testanmeldung.token("inhaber-urinet"))
                .when().post("/api/v1/eingangskorb/" + dokumente.getLast()
                        + "/lokale-klassifizierung-zuruecksetzen");
    }

    @Wenn("der Inhaber die fremde lokale Klassifizierung zurücksetzt")
    public void fremdeKlassifizierungZuruecksetzen() {
        antwort = given().auth().oauth2(Testanmeldung.token("inhaber-urinet"))
                .when().post("/api/v1/eingangskorb/" + fremdesDokument
                        + "/lokale-klassifizierung-zuruecksetzen");
    }

    @Dann("wird die lokale Klassifizierung zurückgesetzt und der Eingangskorb zeigt wieder «wartet»")
    public void zuruecksetzenPruefen() {
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(204);
        Response eingangskorb = given().auth().oauth2(Testanmeldung.token("inhaber-urinet"))
                .when().get("/api/v1/eingangskorb");
        assertThat(eingangskorb.statusCode()).as(eingangskorb.asString()).isEqualTo(200);
        assertThat(lokalerZustand(eingangskorb, dokumente.getLast())).isEqualTo("WARTET");
    }

    @Dann("ist die lokale Klassifizierung mit 403 abgewiesen")
    public void zuruecksetzenVerboten() {
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(403);
    }

    @Dann("ist die fremde lokale Klassifizierung mit 404 abgewiesen")
    public void fremdesZuruecksetzenNichtGefunden() {
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(404);
    }

    private static Object lokalerZustand(Response eingangskorb, UUID dokumentId) {
        List<Map<String, Object>> eintraege = eingangskorb.jsonPath().getList("eintraege");
        return eintraege.stream()
                .filter(eintrag -> dokumentId.toString().equals(eintrag.get("id")))
                .map(eintrag -> eintrag.get("lokalerKlassifizierungszustand"))
                .findFirst()
                .orElse(null);
    }

    @Wenn("das Klassifizierungstoken «{word}» den gültigen Vorschlag zurückschreibt")
    public void vorschlagZurueckschreiben(String name) throws Exception {
        antwort = vorschlagZurueckschreiben(name, letzteAbholung.getFirst());
    }

    @Wenn("das Klassifizierungstoken «{word}» einen Vorschlag mit erlaubter Modellangabe zurückschreibt")
    public void vorschlagMitErlaubtemModellZurueckschreiben(String name) throws Exception {
        antwort = vorschlagZurueckschreiben(name, letzteAbholung.getFirst(), "name@q4_k_m");
    }

    @Wenn("das Klassifizierungstoken «{word}» einen Vorschlag mit unzulässiger Modellangabe zurückschreibt")
    public void vorschlagMitUnerlaubtemModellZurueckschreiben(String name) throws Exception {
        antwort = vorschlagZurueckschreiben(name, letzteAbholung.get(1), "name?bad");
    }

    @Dann("wurde der Klassifizierungsvorschlag angenommen")
    public void vorschlagAngenommen() {
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(202);
    }

    @Wenn("ein Mensch den Titel vor der ersten Abholung ändert")
    public void titelVorAbholungAendern() throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement aendern = verbindung.prepareStatement("update " + SCHEMA
                     + ".dokument set titel = 'Von Menschen geändert', version = version + 1, "
                     + "geaendert = clock_timestamp() where id = ?")) {
            aendern.setObject(1, dokumente.getFirst());
            assertThat(aendern.executeUpdate()).isEqualTo(1);
        }
    }

    @Wenn("ein Mensch vor der ersten Abholung nur einen Partnernamen ohne Kontakt setzt")
    public void partnerNameOhneKontaktSetzen() throws SQLException {
        menschlicherPartner = null;
        menschlicherPartnerName = "Importierter Partner " + UUID.randomUUID().toString().substring(0, 8);
        vorgeschlagenerName = "Lieferant Vorschlagsprobe " + UUID.randomUUID().toString().substring(0, 8);
        vorgeschlagenerPartner = hilfe.kontaktAnlegen(MANDANT, vorgeschlagenerName, null);
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement aendern = verbindung.prepareStatement("update " + SCHEMA
                     + ".dokument set partner_id = null, partner_name = ?, version = version + 1, "
                     + "geaendert = clock_timestamp() where id = ?")) {
            aendern.setString(1, menschlicherPartnerName);
            aendern.setObject(2, dokumente.getFirst());
            assertThat(aendern.executeUpdate()).isEqualTo(1);
        }
    }

    @Angenommen("das bereitgestellte Dokument hat Kontakt A als bisherigen KI-Partner")
    public void kontaktAAlsBisherigenKiPartnerSetzen() throws SQLException {
        String kontaktA = "Kontakt A " + UUID.randomUUID().toString().substring(0, 8);
        vorgeschlagenerName = "Kontakt B " + UUID.randomUUID().toString().substring(0, 8);
        menschlicherPartner = hilfe.kontaktAnlegen(MANDANT, kontaktA, null);
        vorgeschlagenerPartner = hilfe.kontaktAnlegen(MANDANT, vorgeschlagenerName, null);
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement aendern = verbindung.prepareStatement("update " + SCHEMA
                     + ".dokument set partner_id = ?, partner_name = ?, ki_partner_id = ? where id = ?")) {
            aendern.setObject(1, menschlicherPartner);
            aendern.setString(2, kontaktA);
            aendern.setObject(3, menschlicherPartner);
            aendern.setObject(4, dokumente.getFirst());
            assertThat(aendern.executeUpdate()).isEqualTo(1);
        }
    }

    @Dann("werden Kontakt und Name gemeinsam durch den Vorschlag ersetzt")
    public void partnerKontaktUndNameGemeinsamErsetzt() throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement("select partner_id, partner_name from "
                     + SCHEMA + ".dokument where id = ?")) {
            abfrage.setObject(1, dokumente.getFirst());
            try (ResultSet zeile = abfrage.executeQuery()) {
                assertThat(zeile.next()).isTrue();
                assertThat(zeile.getObject("partner_id")).isEqualTo(vorgeschlagenerPartner);
                assertThat(zeile.getString("partner_name")).isEqualTo(vorgeschlagenerName);
            }
        }
    }

    @Wenn("ein Mensch den Titel nach dem Zurückschreiben ändert")
    public void titelNachZurueckschreibenAendern() throws SQLException {
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(202);
        titelVorAbholungAendern();
    }

    @Wenn("ein Mensch vor der ersten Abholung einen Partner setzt")
    public void partnerVorAbholungSetzen() throws SQLException {
        String menschName = "Treuhand Menschenwahl " + UUID.randomUUID().toString().substring(0, 8);
        menschlicherPartnerName = menschName;
        menschlicherPartner = hilfe.kontaktAnlegen(MANDANT, menschName, null);
        vorgeschlagenerName = "Lieferant Vorschlagsprobe " + UUID.randomUUID().toString().substring(0, 8);
        vorgeschlagenerPartner = hilfe.kontaktAnlegen(MANDANT, vorgeschlagenerName, null);
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement aendern = verbindung.prepareStatement("update " + SCHEMA
                     + ".dokument set partner_id = ?, partner_name = ?, version = version + 1, "
                     + "geaendert = clock_timestamp() where id = ?")) {
            aendern.setObject(1, menschlicherPartner);
            aendern.setString(2, menschName);
            aendern.setObject(3, dokumente.getFirst());
            assertThat(aendern.executeUpdate()).isEqualTo(1);
        }
    }

    @Wenn("das Klassifizierungstoken «{word}» den gültigen Vorschlag mit einem anderen Partner zurückschreibt")
    public void vorschlagMitPartnerZurueckschreiben(String name) {
        Map<String, Object> abholung = letzteAbholung.getFirst();
        UUID sperre = UUID.fromString((String) abholung.get("sperre"));
        String vorschlag = "{\"promptVersion\":\"" + ErfassungPrompt.VERSION + "\","
                + "\"schemaVersion\":\"" + Vorschlagsdatei.FORMAT + "\","
                + "\"konfigurationVersion\":" + abholung.get("konfigurationVersion") + ","
                + "\"vorschlag\":{\"format\":\"" + Vorschlagsdatei.FORMAT + "\",\"sha256\":\""
                + abholung.get("sha256") + "\",\"modell\":\"lokal-test\",\"felder\":{"
                + "\"titel\":{\"wert\":\"Lokaler Vorschlag\",\"sicherheit\":0.95},"
                + "\"partnerName\":{\"wert\":\"" + vorgeschlagenerName + "\",\"sicherheit\":0.95}}}}";
        antwort = tokenAnfrage(name).contentType("application/json").body(vorschlag)
                .when().put("/api/v1/klassifizierung/" + sperre + "/vorschlag");
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(202);
    }

    @Dann("bleibt der vom Menschen gesetzte Partner erhalten")
    public void menschlicherPartnerBleibt() throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement("select partner_id, partner_name, ki_partner_id from "
                     + SCHEMA + ".dokument where id = ?")) {
            abfrage.setObject(1, dokumente.getFirst());
            try (ResultSet zeile = abfrage.executeQuery()) {
                assertThat(zeile.next()).isTrue();
                assertThat(zeile.getObject("partner_id")).isEqualTo(menschlicherPartner);
                assertThat(zeile.getString("partner_name")).isEqualTo(menschlicherPartnerName);
                assertThat(zeile.getObject("ki_partner_id")).isEqualTo(vorgeschlagenerPartner);
            }
        }
    }

    @Wenn("der Worker den lokalen Vorschlag verarbeitet")
    public void lokalenVorschlagVerarbeiten() throws Exception {
        arbeiter.abarbeiten();
    }

    @Dann("bleibt der menschlich geänderte Titel erhalten")
    public void menschlicherTitelBleibt() throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement("select titel, ki_vorschlag::text from "
                     + SCHEMA + ".dokument where id = ?")) {
            abfrage.setObject(1, dokumente.getFirst());
            try (ResultSet zeile = abfrage.executeQuery()) {
                assertThat(zeile.next()).isTrue();
                assertThat(zeile.getString("titel")).isEqualTo("Von Menschen geändert");
                assertThat(zeile.getString("ki_vorschlag")).contains("Lokaler Vorschlag");
            }
        }
    }

    @Wenn("das Klassifizierungstoken «{word}» versucht, die fremde Sperre für Seite, Vorschlag und Freigabe zu verwenden")
    public void fremdeSperreVerwenden(String name) throws Exception {
        Map<String, Object> abholung = letzteAbholung.getFirst();
        UUID sperre = UUID.fromString((String) abholung.get("sperre"));
        Response seite = tokenAnfrage(name).when().get("/api/v1/klassifizierung/" + sperre + "/seiten/1");
        Response vorschlag = vorschlagZurueckschreiben(name, abholung);
        Response freigabe = tokenAnfrage(name).when().delete("/api/v1/klassifizierung/" + sperre);
        assertThat(seite.statusCode()).as(seite.asString()).isEqualTo(409);
        assertThat(seite.jsonPath().getString("fehlercode")).isEqualTo("SPERRE_UNGUELTIG");
        assertThat(vorschlag.statusCode()).as(vorschlag.asString()).isEqualTo(409);
        assertThat(vorschlag.jsonPath().getString("fehlercode")).isEqualTo("SPERRE_UNGUELTIG");
        assertThat(freigabe.statusCode()).as(freigabe.asString()).isEqualTo(404);
        assertThat(freigabe.jsonPath().getString("fehlercode")).isEqualTo("NICHT_GEFUNDEN");
    }

    @Wenn("das Klassifizierungstoken «{word}» versucht, die mandantenfremde Sperre für Seite, Vorschlag und Freigabe zu verwenden")
    public void mandantenfremdeSperreVerwenden(String name) throws Exception {
        Map<String, Object> abholung = Map.of(
                "sperre", mandantenfremdeSperre.toString(),
                "sha256", fremdeAbholungHash,
                "konfigurationVersion", 1);
        Response seite = tokenAnfrage(name).when()
                .get("/api/v1/klassifizierung/" + mandantenfremdeSperre + "/seiten/1");
        Response vorschlag = vorschlagZurueckschreiben(name, abholung);
        Response freigabe = tokenAnfrage(name).when()
                .delete("/api/v1/klassifizierung/" + mandantenfremdeSperre);
        assertThat(seite.statusCode()).as(seite.asString()).isEqualTo(409);
        assertThat(seite.jsonPath().getString("fehlercode")).isEqualTo("SPERRE_UNGUELTIG");
        assertThat(vorschlag.statusCode()).as(vorschlag.asString()).isEqualTo(409);
        assertThat(vorschlag.jsonPath().getString("fehlercode")).isEqualTo("SPERRE_UNGUELTIG");
        assertThat(freigabe.statusCode()).as(freigabe.asString()).isEqualTo(404);
        assertThat(freigabe.jsonPath().getString("fehlercode")).isEqualTo("NICHT_GEFUNDEN");
    }

    @Dann("werden fremde Seiten und Vorschläge abgewiesen und die fremde Sperre bleibt bestehen")
    public void fremdeSperreBleibt() throws SQLException {
        UUID sperre = UUID.fromString((String) letzteAbholung.getFirst().get("sperre"));
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement("select status from " + SCHEMA
                     + ".klassifizierung_sperre where id = ?")) {
            abfrage.setObject(1, sperre);
            try (ResultSet zeile = abfrage.executeQuery()) {
                assertThat(zeile.next()).isTrue();
                assertThat(zeile.getString("status")).isEqualTo("OFFEN");
            }
        }
    }

    @Dann("werden fremde Seiten und Vorschläge abgewiesen und die mandantenfremde Sperre bleibt bestehen")
    public void mandantenfremdeSperreBleibt() throws SQLException {
        String schema = new MandantCode("vhf-gsk").schema();
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(
                     "select status from " + schema + ".klassifizierung_sperre where id = ?")) {
            abfrage.setObject(1, mandantenfremdeSperre);
            try (ResultSet zeile = abfrage.executeQuery()) {
                assertThat(zeile.next()).isTrue();
                assertThat(zeile.getString("status")).isEqualTo("OFFEN");
            }
        }
    }

    @Wenn("das Klassifizierungstoken «{word}» denselben Vorschlag nochmals zurückschreibt")
    public void vorschlagNochmal(String name) throws Exception {
        antwort = vorschlagZurueckschreiben(name, letzteAbholung.getFirst());
    }

    @Wenn("das Klassifizierungstoken «{word}» die zweite Sperre freigibt")
    public void zweiteSperreFreigeben(String name) {
        UUID sperre = UUID.fromString((String) letzteAbholung.get(1).get("sperre"));
        antwort = tokenAnfrage(name).when().delete("/api/v1/klassifizierung/" + sperre);
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(204);
    }

    @Wenn("das Klassifizierungstoken «{word}» denselben Vorschlag für die zweite Sperre zurückschreibt")
    public void vorschlagFuerZweiteSperre(String name) throws Exception {
        antwort = vorschlagZurueckschreiben(name, letzteAbholung.get(1));
    }

    @Wenn("das Klassifizierungstoken «{word}» die Dokumentmetadaten und das Original anfordert")
    public void dokumentdatenAnfordern(String name) {
        List<Response> antworten = List.of(
                tokenAnfrage(name).when().get("/api/v1/dokumente"),
                tokenAnfrage(name).when().get("/api/v1/dokumente/" + dokumente.getFirst()),
                tokenAnfrage(name).when().get("/api/v1/dokumente/" + dokumente.getFirst() + "/datei"));
        antworten.forEach(r -> assertThat(r.statusCode()).as(r.asString()).isEqualTo(403));
        antwort = antworten.getLast();
    }

    @Dann("werden Dokumentmetadaten und Original mit 403 abgewiesen")
    public void dokumentdatenAbgewiesen() {
        assertThat(antwort.statusCode()).isEqualTo(403);
    }

    @Wenn("das Klassifizierungstoken «{word}» ohne Tailnet-Zugangsweg abholt")
    public void ohneTailnetAbholen(String name) {
        antwort = given().auth().oauth2(tokenTexte.get(name)).when().post(ABHOLEN);
    }

    @Dann("antwortet die öffentliche Klassifizierung mit 401 als Problem-Details")
    public void problemAntwortOeffentlich() {
        assertThat(antwort.statusCode()).isEqualTo(401);
        assertThat(antwort.getContentType()).contains("application/problem+json");
        assertThat(antwort.jsonPath().getString("fehlercode")).isEqualTo("NICHT_ANGEMELDET");
    }

    @Dann("die abgewiesene Klassifizierungsanfrage des Tokens «{word}» steht mit Grund und Pfadklasse im Zugriffsprotokoll")
    public void verweigerteKlassifizierungProtokolliert(String token) throws SQLException {
        String principal = ApiToken.principal(tokenIds.get(token));
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(
                     "select aktion, details->>'grund', details->>'fehlercode', details->>'kanal' from " + SCHEMA
                             + ".zugriff_protokoll where benutzer = ? and dokument_id is null "
                             + "and aktion = 'VERWEIGERT' order by id desc limit 1")) {
            abfrage.setString(1, principal);
            try (ResultSet zeile = abfrage.executeQuery()) {
                assertThat(zeile.next()).isTrue();
                assertThat(zeile.getString(1)).isEqualTo("VERWEIGERT");
                assertThat(zeile.getString(2)).isEqualTo("LOKALE_KLASSIFIZIERUNG");
                assertThat(zeile.getString(3)).isEqualTo("TAILNET");
                assertThat(zeile.getString(4)).isEqualTo("KLASSIFIZIERUNG_ABHOLEN");
            }
        }
    }

    @Dann("bleibt der lokale Vorschlag unbestätigt und ist im Zugriffsprotokoll nur mit Kennungen erfasst")
    public void vorschlagUndProtokollPruefen() throws SQLException {
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(202);
        UUID dokument = dokumente.getFirst();
        String tokenId = tokenIds.values().stream().findFirst().orElseThrow();
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement("select lokaler_vorschlag::text, "
                     + "bestaetigt from " + SCHEMA + ".dokument where id = ?");
             PreparedStatement protokoll = verbindung.prepareStatement("select aktion, dokument_id, details::text "
                     + "from " + SCHEMA + ".zugriff_protokoll where benutzer = ? and dokument_id = ? "
                     + "order by id")) {
            abfrage.setObject(1, dokument);
            try (ResultSet zeile = abfrage.executeQuery()) {
                assertThat(zeile.next()).isTrue();
                assertThat(zeile.getString("lokaler_vorschlag")).contains("lokal-test");
                assertThat(zeile.getObject("bestaetigt")).isNull();
            }
            protokoll.setString(1, ApiToken.principal(tokenId));
            protokoll.setObject(2, dokument);
            try (ResultSet zeile = protokoll.executeQuery()) {
                assertThat(zeile.next()).isTrue();
                assertThat(zeile.getString("aktion")).isEqualTo("ANZEIGEN");
                assertThat(zeile.next()).isTrue();
                assertThat(zeile.getString("aktion")).isEqualTo("AENDERN");
                String details = zeile.getString("details");
                if (details != null) {
                    assertThat(details).doesNotContain("synthetisch", "lokal-test", hashes.get(dokument));
                }
                assertThat(zeile.next()).isFalse();
            }
        }
    }

    @Wenn("das Klassifizierungstoken «{word}» mit veralteter Promptversion zurückschreibt")
    public void veraltetZurueckschreiben(String name) throws Exception {
        zurueckschreiben(name, "veraltet");
    }

    @Wenn("die Klassifizierungssperre des Tokens «{word}» abgelaufen ist")
    public void ablaufUndRueckschreiben(String name) throws Exception {
        sperrenAblaufen(name);
        zurueckschreiben(name, ErfassungPrompt.VERSION);
    }

    @Dann("antwortet der Klassifizierungs-Endpunkt mit 409 «{word}»")
    public void konflikt(String fehlercode) {
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(409);
        assertThat(antwort.jsonPath().getString("fehlercode")).isEqualTo(fehlercode);
    }

    @Dann("antwortet der Klassifizierungs-Endpunkt mit 422 «{word}»")
    public void vorschlagUngueltig(String fehlercode) {
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(422);
        assertThat(antwort.jsonPath().getString("fehlercode")).isEqualTo(fehlercode);
    }

    @Dann("ist kein lokaler Vorschlag gespeichert")
    public void keinVorschlagGespeichert() throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(
                     "select lokaler_vorschlag from " + SCHEMA + ".dokument where id = ?")) {
            abfrage.setObject(1, dokumente.getFirst());
            try (ResultSet zeile = abfrage.executeQuery()) {
                assertThat(zeile.next()).isTrue();
                assertThat(zeile.getObject(1)).isNull();
            }
        }
    }

    @After("@infra-klassifizierung-testcleanup")
    public void aufraeumen() throws SQLException {
        if (originaleKonfiguration != null) {
            konfigurationCache.speichern(new MandantCode(MANDANT), originaleKonfiguration);
            originaleKonfiguration = null;
        }
        if (fremdesDokument != null) {
            String schema = new MandantCode(fremdesDokumentMandant).schema();
            try (Connection verbindung = datenbank.get().getConnection();
                 PreparedStatement sperreLoeschen = verbindung.prepareStatement(
                         "delete from " + schema + ".klassifizierung_sperre where dokument_id = ?")) {
                sperreLoeschen.setObject(1, fremdesDokument);
                sperreLoeschen.executeUpdate();
            }
            Testdokumente.loeschen(datenbank.get(), fremdesDokumentMandant, List.of(fremdesDokument));
        }
        if (!dokumente.isEmpty() || !tokenIds.isEmpty()) {
            try (Connection verbindung = datenbank.get().getConnection()) {
                verbindung.setAutoCommit(false);
                try (PreparedStatement auftraege = verbindung.prepareStatement("delete from public.auftrag "
                             + "where mandant = ? and nutzlast->>'dokumentId' = any (?)");
                     PreparedStatement sperren = verbindung.prepareStatement("delete from " + SCHEMA
                             + ".klassifizierung_sperre where dokument_id = any (?)");
                     PreparedStatement protokoll = verbindung.prepareStatement("delete from " + SCHEMA
                             + ".zugriff_protokoll where dokument_id = any (?)");
                     PreparedStatement abholungen = verbindung.prepareStatement("delete from " + SCHEMA
                             + ".klassifizierung_abholung where token_id = any (?)");
                     PreparedStatement tokenProtokoll = verbindung.prepareStatement("delete from " + SCHEMA
                             + ".zugriff_protokoll where benutzer = any (?)");
                     PreparedStatement tokensLoeschen = verbindung.prepareStatement(
                             "delete from public.api_client where id = any (?)")) {
                    verbindung.createStatement().execute("set local session_replication_role = replica");
                    java.sql.Array dokumentIds = verbindung.createArrayOf("uuid", dokumente.toArray());
                    auftraege.setString(1, MANDANT);
                    auftraege.setArray(2, verbindung.createArrayOf("text",
                            dokumente.stream().map(UUID::toString).toArray()));
                    auftraege.executeUpdate();
                    sperren.setArray(1, dokumentIds);
                    sperren.executeUpdate();
                    protokoll.setArray(1, dokumentIds);
                    protokoll.executeUpdate();
                    if (!tokenIds.isEmpty()) {
                        java.sql.Array tokenIdArray = verbindung.createArrayOf("text", tokenIds.values().toArray());
                        abholungen.setArray(1, tokenIdArray);
                        abholungen.executeUpdate();
                        tokenProtokoll.setArray(1, verbindung.createArrayOf("text", tokenIds.values().stream()
                                .map(ApiToken::principal).toArray()));
                        tokenProtokoll.executeUpdate();
                        tokenMandanten.entrySet().stream()
                                .collect(java.util.stream.Collectors.groupingBy(Map.Entry::getValue))
                                .forEach((mandant, eintraege) -> {
                                    if (!MANDANT.equals(mandant)) {
                                        try (PreparedStatement fremdesProtokoll = verbindung.prepareStatement(
                                                "delete from " + new MandantCode(mandant).schema()
                                                        + ".zugriff_protokoll where benutzer = any (?)")) {
                                            fremdesProtokoll.setArray(1, verbindung.createArrayOf("text",
                                                    eintraege.stream().map(Map.Entry::getKey)
                                                            .map(tokenIds::get).map(ApiToken::principal).toArray()));
                                            fremdesProtokoll.executeUpdate();
                                        } catch (SQLException e) {
                                            throw new IllegalStateException(e);
                                        }
                                    }
                                });
                        tokensLoeschen.setArray(1, verbindung.createArrayOf("text", tokenIds.values().toArray()));
                        tokensLoeschen.executeUpdate();
                    }
                    verbindung.commit();
                } catch (SQLException e) {
                    verbindung.rollback();
                    throw e;
                } finally {
                    verbindung.setAutoCommit(true);
                }
            }
            if (!dokumente.isEmpty()) {
                Testdokumente.loeschen(datenbank.get(), MANDANT, dokumente);
            }
        }
        for (UUID kontakt : java.util.Arrays.asList(menschlicherPartner, vorgeschlagenerPartner)) {
            if (kontakt != null) {
                hilfe.kontaktLoeschen(MANDANT, kontakt);
            }
        }
    }

    private void zurueckschreiben(String name, String promptVersion) {
        Map<String, Object> abholung = letzteAbholung.getFirst();
        UUID sperre = UUID.fromString((String) abholung.get("sperre"));
        String vorschlag = "{\"promptVersion\":\"" + promptVersion + "\","
                + "\"schemaVersion\":\"" + Vorschlagsdatei.FORMAT + "\","
                + "\"konfigurationVersion\":" + abholung.get("konfigurationVersion") + ","
                + "\"vorschlag\":{\"format\":\"" + Vorschlagsdatei.FORMAT + "\",\"sha256\":\""
                + abholung.get("sha256") + "\",\"modell\":\"lokal-test\",\"felder\":{}}}";
        antwort = tokenAnfrage(name).contentType("application/json").body(vorschlag)
                .when().put("/api/v1/klassifizierung/" + sperre + "/vorschlag");
    }

    private UUID dokumentBereitstellen() throws SQLException {
        UUID id = Testdokumente.anlegen(datenbank.get(), new Testdokumente.Angaben(
                MANDANT, null, "NORMAL", false, "probe-klassifizierung", null, "EINGANGSKORB"));
        dokumente.add(id);
        String hash = "%064x".formatted(dokumente.size());
        hashes.put(id, hash);
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement dokument = verbindung.prepareStatement("update " + SCHEMA + ".dokument set "
                     + "lokal_bereitgestellt_am = clock_timestamp(), volltext = ?, qr_daten = ?::jsonb, "
                     + "konfiguration_version = 1, seiten = 2 where id = ?");
             PreparedStatement datei = verbindung.prepareStatement("insert into " + SCHEMA
                     + ".dokument_datei (dokument_id, nr, rolle, sha256, s3_schluessel, mime, groesse) "
                     + "values (?, 1, 'ORIGINAL', ?, 'test/original', 'application/pdf', 1)")) {
            dokument.setString(1, "synthetischer Volltext " + dokumente.size());
            dokument.setString(2, "{\"qr\":{\"gueltig\":true,\"anzahl\":1},"
                    + "\"qrCode\":{\"konto\":\"CH9300762011623852957\",\"betrag\":\"12.50\","
                    + "\"waehrung\":\"CHF\",\"referenztyp\":\"NON\","
                    + "\"zahlungsempfaenger\":\"Testfirma AG\"}}");
            dokument.setObject(3, id);
            dokument.executeUpdate();
            datei.setObject(1, id);
            datei.setString(2, hash);
            datei.executeUpdate();
        }
        return id;
    }

    private Response vorschlagZurueckschreiben(String name, Map<String, Object> abholung) throws Exception {
        return vorschlagZurueckschreiben(name, abholung, "lokal-test");
    }

    private Response vorschlagZurueckschreiben(String name, Map<String, Object> abholung, String modell)
            throws Exception {
        UUID sperre = UUID.fromString((String) abholung.get("sperre"));
        String vorschlag = "{\"promptVersion\":\"" + ErfassungPrompt.VERSION + "\","
                + "\"schemaVersion\":\"" + Vorschlagsdatei.FORMAT + "\","
                + "\"konfigurationVersion\":" + abholung.get("konfigurationVersion") + ","
                + "\"vorschlag\":{\"format\":\"" + Vorschlagsdatei.FORMAT + "\",\"sha256\":\""
                + abholung.get("sha256") + "\",\"modell\":\"" + modell + "\",\"felder\":{"
                + "\"titel\":{\"wert\":\"Lokaler Vorschlag\",\"sicherheit\":0.95}}}}";
        return tokenAnfrage(name).contentType("application/json").body(vorschlag)
                .when().put("/api/v1/klassifizierung/" + sperre + "/vorschlag");
    }

    private io.restassured.specification.RequestSpecification tokenAnfrage(String name) {
        return given().auth().oauth2(tokenTexte.get(name)).header("X-Archiv-Zugangsweg", "tailnet")
                .header("X-Archiv-Erwarteter-Mandant", tokenMandanten.getOrDefault(name, MANDANT));
    }

    private Duration sperrRest(UUID sperre) {
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement("select floor(extract(epoch from "
                     + "(ablauf - clock_timestamp())) * 1000)::bigint from " + SCHEMA
                     + ".klassifizierung_sperre where id = ?")) {
            abfrage.setObject(1, sperre);
            try (ResultSet zeile = abfrage.executeQuery()) {
                if (!zeile.next()) {
                    throw new IllegalStateException("Test-Sperre fehlt");
                }
                return Duration.ofMillis(zeile.getLong(1));
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Sperre konnte nicht geprüft werden", e);
        }
    }
}
