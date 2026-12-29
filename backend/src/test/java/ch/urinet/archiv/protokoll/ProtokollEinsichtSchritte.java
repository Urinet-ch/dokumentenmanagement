package ch.urinet.archiv.protokoll;

import ch.urinet.archiv.dokument.Testdokumente;
import ch.urinet.archiv.gemeinsam.Testanmeldung;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.protokoll.application.ProtokollZeilenSerialisierung;
import ch.urinet.archiv.protokoll.domain.IpAdresse;
import ch.urinet.archiv.protokoll.domain.ProtokollHash;
import ch.urinet.archiv.sicherheit.ProblemDetails;
import ch.urinet.archiv.sicherheit.domain.ApiToken;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.agroal.api.AgroalDataSource;
import io.cucumber.datatable.DataTable;
import io.cucumber.java.de.Angenommen;
import io.cucumber.java.de.Dann;
import io.cucumber.java.de.Wenn;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Schritte zu Req 2.19, 10.5 und 10.10 (Aufgabe 5.1): Einsicht ins Zugriffsprotokoll und Benutzerverzeichnis über
 * {@code /api/v1/protokoll}. Das Verzeichnis ist nur Einfügen; die Szenarien vergleichen darum nur Zeilen nach dem
 * gemerkten Stand. Frühere Namen und Rollen entstehen als synthetische Zeilen, die Testbenutzer im Realm bleiben gleich.
 */
public class ProtokollEinsichtSchritte {

    private static final String PFAD = "/api/v1/protokoll";
    private static final ObjectMapper JSON = new ObjectMapper();

    @Inject
    Instance<AgroalDataSource> datenbank;

    private final Map<String, Long> stand = new HashMap<>();
    private final Map<String, String> auskunftKennungen = new HashMap<>();
    private final Map<Long, String> protokollHashes = new HashMap<>();
    private Instant start;
    private Instant ende;
    private Response antwort;
    private Response antwortFremderMandant;

    @Angenommen("Protokolleinträge von «{word}» und «{word}» sind angelegt")
    public void auskunftEintraege(String betroffenePerson, String anderePerson) throws SQLException {
        String person = UUID.randomUUID().toString();
        String andere = UUID.randomUUID().toString();
        auskunftKennungen.put(betroffenePerson, person);
        auskunftKennungen.put(anderePerson, andere);
        String schema = schema("urinet");
        try (Connection verbindung = datenbank.get().getConnection()) {
            try (PreparedStatement einfuegen = verbindung.prepareStatement(
                    "insert into " + schema + ".benutzer_verzeichnis "
                            + "(benutzer, name, rolle, gueltig_von, anlass) "
                            + "values (?, ?, 'MITARBEITER', clock_timestamp(), 'ANLAGE')")) {
                einfuegen.setString(1, person);
                einfuegen.setString(2, "Synthetische Auskunftsperson");
                einfuegen.executeUpdate();
                einfuegen.setString(1, andere);
                einfuegen.setString(2, "Andere synthetische Person");
                einfuegen.executeUpdate();
            }
            try (PreparedStatement einfuegen = verbindung.prepareStatement(
                    "insert into " + schema + ".zugriff_protokoll (benutzer, rolle, aktion, ip) "
                            + "values (?, 'MITARBEITER', ?, ?::inet)")) {
                einfuegen.setString(1, person);
                einfuegen.setString(2, "ANZEIGEN");
                einfuegen.setString(3, "192.0.2.42");
                einfuegen.executeUpdate();
                einfuegen.setString(1, person);
                einfuegen.setString(2, "HERUNTERLADEN");
                einfuegen.setString(3, "192.0.2.42");
                einfuegen.executeUpdate();
                einfuegen.setString(1, andere);
                einfuegen.setString(2, "ANZEIGEN");
                einfuegen.setString(3, "198.51.100.8");
                einfuegen.executeUpdate();
            }
        }
    }

    @Angenommen("Webseiten-Erfassungseinträge für «{word}» und «{word}» sind angelegt")
    public void webseitenAuskunftEintraege(String betroffenePerson, String anderePerson) throws SQLException {
        String person = UUID.randomUUID().toString();
        String andere = UUID.randomUUID().toString();
        String token = "token:" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        auskunftKennungen.put(betroffenePerson, person);
        auskunftKennungen.put(anderePerson, andere);
        auskunftKennungen.put("webseiten-token", token);
        String schema = schema("urinet");
        try (Connection verbindung = datenbank.get().getConnection()) {
            try (PreparedStatement einfuegen = verbindung.prepareStatement(
                    "insert into " + schema + ".benutzer_verzeichnis "
                            + "(benutzer, name, rolle, gueltig_von, anlass) "
                            + "values (?, ?, 'GESCHAEFTSSTELLE', clock_timestamp(), 'ANLAGE')")) {
                einfuegen.setString(1, person);
                einfuegen.setString(2, "Synthetische Webseiten-Bearbeitung");
                einfuegen.executeUpdate();
                einfuegen.setString(1, andere);
                einfuegen.setString(2, "Andere synthetische Webseiten-Bearbeitung");
                einfuegen.executeUpdate();
            }
            try (PreparedStatement einfuegen = verbindung.prepareStatement(
                    "insert into " + schema + ".zugriff_protokoll "
                            + "(benutzer, aktion, ip, bearbeiter) values (?, ?, ?::inet, ?)")) {
                einfuegen.setString(1, token);
                einfuegen.setString(2, "ERFASSEN");
                einfuegen.setString(3, "192.0.2.42");
                einfuegen.setString(4, person);
                einfuegen.executeUpdate();
                einfuegen.setString(1, token);
                einfuegen.setString(2, "ERFASSEN");
                einfuegen.setString(3, "198.51.100.8");
                einfuegen.setString(4, andere);
                einfuegen.executeUpdate();
            }
        }
    }

    @Angenommen("ein Webseiten-Erfassungseintrag für «{word}» ohne Verzeichniseintrag ist angelegt")
    public void webseitenAuskunftOhneVerzeichniseintrag(String betroffenePerson) throws SQLException {
        String person = UUID.randomUUID().toString();
        auskunftKennungen.put(betroffenePerson, person);
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement einfuegen = verbindung.prepareStatement(
                     "insert into " + schema("urinet") + ".zugriff_protokoll "
                             + "(benutzer, aktion, bearbeiter) values (?, 'ERFASSEN', ?)")) {
            einfuegen.setString(1, "token:" + UUID.randomUUID().toString().replace("-", "").substring(0, 12));
            einfuegen.setString(2, person);
            einfuegen.executeUpdate();
        }
    }

    @Angenommen("die Hashes der vorhandenen Protokollzeilen von «{word}» sind gemerkt")
    public void protokollHashesMerken(String mandant) throws Exception {
        protokollHashes.clear();
        String sql = "select id, zeit, benutzer, rolle, aktion, dokument_id::text as dokument_id, ip::text as ip, "
                + "details::text as details from " + schema(mandant) + ".zugriff_protokoll order by id";
        try (Connection verbindung = datenbank.get().getConnection(); Statement abfrage = verbindung.createStatement();
             ResultSet zeile = abfrage.executeQuery(sql)) {
            while (zeile.next()) {
                Map<String, Object> werte = new LinkedHashMap<>();
                werte.put("id", zeile.getLong("id"));
                werte.put("zeit", zeile.getObject("zeit", OffsetDateTime.class));
                werte.put("benutzer", zeile.getString("benutzer"));
                werte.put("rolle", zeile.getString("rolle"));
                werte.put("aktion", zeile.getString("aktion"));
                werte.put("dokument_id", zeile.getString("dokument_id"));
                werte.put("ip", zeile.getString("ip"));
                String details = zeile.getString("details");
                werte.put("details", details == null ? null : JSON.readValue(details, new TypeReference<Object>() { }));
                protokollHashes.put(zeile.getLong("id"),
                        ProtokollZeilenSerialisierung.sha256(ProtokollHash.ZUGRIFF_PROTOKOLL, werte));
            }
        }
    }

    @Angenommen("der Stand des Benutzerverzeichnisses von «{word}» ist gemerkt")
    public void merken(String mandant) throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection(); Statement befehl = verbindung.createStatement();
             ResultSet zeile = befehl.executeQuery("select coalesce(max(id), 0), clock_timestamp() from "
                     + schema(mandant) + ".benutzer_verzeichnis")) {
            zeile.next();
            stand.put(mandant, zeile.getLong(1));
            start = zeile.getObject(2, OffsetDateTime.class).toInstant();
        }
    }

    @Angenommen("im Benutzerverzeichnis von «{word}» steht «{word}» zuletzt als «{}» mit Rolle «{word}»")
    public void frueher(String mandant, String benutzer, String name, String rolle) throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection(); PreparedStatement einfuegen =
                verbindung.prepareStatement("insert into " + schema(mandant) + ".benutzer_verzeichnis (benutzer, name, "
                        + "rolle, gueltig_von, anlass) values (?, ?, ?, clock_timestamp(), 'AKTION') returning id")) {
            einfuegen.setString(1, Testanmeldung.sub(benutzer));
            einfuegen.setString(2, name);
            einfuegen.setString(3, rolle);
            try (ResultSet zeile = einfuegen.executeQuery()) {
                zeile.next();
                stand.put(mandant, zeile.getLong(1));
            }
        }
    }

    @Angenommen("im Zugriffsprotokoll von «{word}» steht danach ein Eintrag {word} von «{word}» als «{word}» zum "
            + "Probe-Dokument «{word}»")
    public void frueherEintrag(String mandant, String aktion, String benutzer, String rolle, String dokument)
            throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection(); PreparedStatement einfuegen =
                verbindung.prepareStatement("insert into " + schema(mandant) + ".zugriff_protokoll (benutzer, rolle, "
                        + "aktion, dokument_id) values (?, ?, ?, ?)")) {
            einfuegen.setString(1, Testanmeldung.sub(benutzer));
            einfuegen.setString(2, rolle);
            einfuegen.setString(3, aktion);
            einfuegen.setObject(4, Testdokumente.NAMEN.get(dokument));
            einfuegen.executeUpdate();
        }
    }

    @Wenn("«{word}» das Zugriffsprotokoll abfragt")
    public void abfragen(String benutzer) {
        antwort = als(benutzer).when().get(PFAD);
    }

    @Wenn("«{word}» das Zugriffsprotokoll seit dem gemerkten Stand abfragt")
    public void seitStand(String benutzer) {
        antwort = als(benutzer).queryParam("von", start.toString()).when().get(PFAD);
    }

    @Wenn("«{word}» das Zugriffsprotokoll seit dem gemerkten Stand für «{word}» abfragt")
    public void seitStandFuer(String benutzer, String kennung) {
        antwort = als(benutzer).queryParam("von", start.toString()).queryParam("benutzer", Testanmeldung.sub(kennung))
                .when().get(PFAD);
    }

    @Wenn("«{word}» das Zugriffsprotokoll seit dem gemerkten Stand für «{word}» und das Probe-Dokument «{word}» "
            + "abfragt")
    public void seitStandFuerDokument(String benutzer, String kennung, String dokument) {
        antwort = als(benutzer).queryParam("von", start.toString()).queryParam("benutzer", Testanmeldung.sub(kennung))
                .queryParam("dokument", Testdokumente.NAMEN.get(dokument).toString()).when().get(PFAD);
    }

    @Wenn("«{word}» das Zugriffsprotokoll seit dem gemerkten Stand mit Aktion «{word}» abfragt")
    public void seitStandAktion(String benutzer, String aktion) {
        antwort = als(benutzer).queryParam("von", start.toString()).queryParam("aktion", aktion).when().get(PFAD);
    }

    @Angenommen("ein zweiter Stand des Zugriffsprotokolls ist gemerkt")
    public void zweiterStand() throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection(); Statement befehl = verbindung.createStatement();
             ResultSet zeile = befehl.executeQuery("select clock_timestamp()")) {
            zeile.next();
            ende = zeile.getObject(1, OffsetDateTime.class).toInstant();
        }
    }

    @Wenn("«{word}» das Zugriffsprotokoll zwischen den gemerkten Ständen abfragt")
    public void zwischenStaenden(String benutzer) {
        antwort = als(benutzer).queryParam("von", start.toString())
                .queryParam("bis", Objects.requireNonNull(ende, "zweiter Stand nicht gemerkt").toString())
                .when().get(PFAD);
    }

    @Wenn("«{word}» das Zugriffsprotokoll seit dem gemerkten Stand auf Seite {int} mit Grösse {int} abfragt")
    public void seitStandSeite(String benutzer, int seite, int groesse) {
        antwort = als(benutzer).queryParam("von", start.toString()).queryParam("seite", seite)
                .queryParam("groesse", groesse).when().get(PFAD);
    }

    @Wenn("«{word}» das Zugriffsprotokoll mit dem Parameter «{word}» = «{}» abfragt")
    public void mitParameter(String benutzer, String parameter, String wert) {
        antwort = als(benutzer).queryParam(parameter, wert).when().get(PFAD);
    }

    @Wenn("«{word}» das Benutzerverzeichnis abfragt")
    public void verzeichnis(String benutzer) {
        antwort = als(benutzer).when().get(PFAD + "/benutzer");
    }

    @Wenn("«{word}» das Benutzerverzeichnis mit IP «{word}» abfragt")
    public void verzeichnisMitIp(String benutzer, String ip) {
        antwort = als(benutzer).header("X-Real-Ip", ip).when().get(PFAD + "/benutzer");
    }

    @Wenn("«{word}» das Zugriffsprotokoll mit IP «{word}» abfragt")
    public void protokollMitIp(String benutzer, String ip) {
        antwort = als(benutzer).header("X-Real-Ip", ip).when().get(PFAD);
    }

    @Wenn("«{word}» den Protokollexport für «{word}» abruft")
    public void auskunft(String akteur, String betroffenePerson) {
        String kennung = auskunftKennungen.get(betroffenePerson);
        if (kennung == null) {
            kennung = Testanmeldung.sub(betroffenePerson);
        }
        antwort = als(akteur).contentType("application/json").body(Map.of("benutzer", kennung))
                .when().post(PFAD + "/auskunft");
        if ("inhaber-vhf-gsk".equals(betroffenePerson)) {
            antwortFremderMandant = antwort;
        }
    }

    @Wenn("«{word}» den Protokollexport mit einer zufälligen, nicht existierenden Kennung abruft")
    public void auskunftMitZufaelligerKennung(String akteur) {
        antwort = als(akteur).contentType("application/json")
                .body(Map.of("benutzer", UUID.randomUUID().toString()))
                .when().post(PFAD + "/auskunft");
    }

    @Wenn("«{word}» den Protokollexport ohne Kennung abruft")
    public void auskunftOhneKennung(String akteur) {
        antwort = als(akteur).contentType("application/json").body("{}").when().post(PFAD + "/auskunft");
    }

    @Wenn("«{word}» den Protokollexport mit Kennung der Länge {int} abruft")
    public void auskunftLaenge(String akteur, int laenge) {
        antwort = als(akteur).contentType("application/json").body(Map.of("benutzer", "x".repeat(laenge)))
                .when().post(PFAD + "/auskunft");
    }

    @Wenn("«{word}» den Austritt von «{word}» erfasst")
    public void austritt(String benutzer, String person) {
        austrittKennung(benutzer, Testanmeldung.sub(person));
    }

    @Wenn("«{word}» den Austritt der Kennung «{}» erfasst")
    public void austrittKennung(String benutzer, String kennung) {
        antwort = als(benutzer).urlEncodingEnabled(false).when()
                .post(PFAD + "/benutzer/" + URLEncoder.encode(kennung, StandardCharsets.UTF_8).replace("+", "%20")
                        + "/austritt");
    }

    @Wenn("«{word}» den Austritt des Tokens «{}» im Mandanten «{word}» erfasst")
    public void austrittToken(String benutzer, String name, String mandant) throws SQLException {
        austrittKennung(benutzer, tokenKennung(mandant, "Probe " + name));
    }

    @Dann("antwortet das Archiv auf die Einsicht mit Status {int}")
    public void status(int status) {
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(status);
    }

    @Dann("das Protokoll von «{word}» enthält {int} Einsicht mit {int} Treffern und Filter «{}»")
    public void einsichtProtokolliert(String mandant, int anzahl, int treffer, String filter) throws Exception {
        try (Connection verbindung = datenbank.get().getConnection(); PreparedStatement abfrage =
                verbindung.prepareStatement("select benutzer, rolle, dokument_id, details::text, zeit, aktion from "
                        + schema(mandant) + ".zugriff_protokoll where zeit >= ? "
                        + "and jsonb_exists(details, 'protokollEinsicht') order by id")) {
            abfrage.setObject(1, start.atOffset(java.time.ZoneOffset.UTC));
            try (ResultSet zeile = abfrage.executeQuery()) {
                int gelesen = 0;
                var aktiviert = List.of(filter.split(","));
                while (zeile.next()) {
                    gelesen++;
                    assertThat(zeile.getString(1)).isEqualTo(Testanmeldung.sub("inhaber-" + mandant));
                    assertThat(zeile.getString(2)).isEqualTo("INHABER");
                    assertThat(zeile.getObject(3)).isNull();
                    assertThat(zeile.getObject(5, OffsetDateTime.class).toInstant()).isAfterOrEqualTo(start);
                    assertThat(zeile.getString(6)).isEqualTo("PROTOKOLL_EINSICHT");
                    var details = new ObjectMapper().readTree(zeile.getString(4));
                    assertThat(details.size()).isEqualTo(1);
                    var einsicht = details.path("protokollEinsicht");
                    assertThat(einsicht.size()).isEqualTo(8);
                    assertThat(einsicht.path("export").isBoolean()).isTrue();
                    if (gelesen == anzahl) {
                        assertThat(einsicht.path("treffer").asLong()).isEqualTo(treffer);
                        assertThat(einsicht.path("seite").asInt()).isZero();
                        for (String feld : List.of("von", "bis", "benutzer", "dokument", "aktion")) {
                            assertThat(einsicht.path(feld).isBoolean()).isTrue();
                            assertThat(einsicht.path(feld).asBoolean()).isEqualTo(aktiviert.contains(feld));
                        }
                    }
                }
                assertThat(gelesen).isEqualTo(anzahl);
            }
        }
    }

    @Dann("das Protokoll von «{word}» kennzeichnet den Export ohne die Kennung von «{word}»")
    public void exportKennzeichnung(String mandant, String betroffenePerson) throws Exception {
        String kennung = auskunftKennungen.get(betroffenePerson);
        assertThat(kennung).isNotNull();
        try (Connection verbindung = datenbank.get().getConnection(); PreparedStatement abfrage =
                verbindung.prepareStatement("select details::text from " + schema(mandant)
                        + ".zugriff_protokoll where aktion = 'PROTOKOLL_EINSICHT' and zeit >= ? "
                        + "order by id desc limit 1")) {
            abfrage.setObject(1, start.atOffset(java.time.ZoneOffset.UTC));
            try (ResultSet zeile = abfrage.executeQuery()) {
                assertThat(zeile.next()).isTrue();
                var details = new ObjectMapper().readTree(zeile.getString(1));
                assertThat(details.path("protokollEinsicht").path("export").asBoolean()).isTrue();
                assertThat(details.toString()).doesNotContain(kennung);
            }
        }
    }

    @Dann("das Protokoll von «{word}» enthält genau {int} Protokolleinsichten mit Rolle «{word}» und IP «{word}»")
    public void protokolleinsichtMitRolleUndIp(String mandant, int anzahl, String rolle, String ip)
            throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection(); PreparedStatement abfrage =
                verbindung.prepareStatement("select benutzer, rolle, aktion, dokument_id, host(ip) from "
                        + schema(mandant) + ".zugriff_protokoll where zeit >= ? "
                        + "and aktion = 'PROTOKOLL_EINSICHT' order by id")) {
            abfrage.setObject(1, start.atOffset(java.time.ZoneOffset.UTC));
            try (ResultSet zeile = abfrage.executeQuery()) {
                int gelesen = 0;
                while (zeile.next()) {
                    gelesen++;
                    assertThat(zeile.getString(1)).isEqualTo(Testanmeldung.sub("inhaber-" + mandant));
                    assertThat(zeile.getString(2)).isEqualTo(rolle);
                    assertThat(zeile.getString(3)).isEqualTo("PROTOKOLL_EINSICHT");
                    assertThat(zeile.getObject(4)).isNull();
                    assertThat(zeile.getString(5)).isEqualTo(ip);
                }
                assertThat(gelesen).isEqualTo(anzahl);
            }
        }
    }

    @Dann("antwortet das Archiv auf die Einsicht mit Status {int} und Fehlercode «{word}»")
    public void fehlercode(int status, String fehlercode) {
        assertThat(ProblemDetails.pruefen(antwort, status)).isEqualTo(fehlercode);
    }

    @Dann("antwortet das Archiv auf die Einsicht gleich wie für eine Kennung aus dem fremden Mandanten")
    public void antwortWieFremderMandant() {
        assertThat(antwortFremderMandant).isNotNull();
        assertThat(antwort.statusCode()).isEqualTo(antwortFremderMandant.statusCode());
        assertThat(ProblemDetails.pruefen(antwort, 404))
                .isEqualTo(ProblemDetails.pruefen(antwortFremderMandant, 404));
    }

    @Dann("die Auskunft kann die Benutzer- und Bearbeiterindizes verwenden")
    public void auskunftKannBeideIndizesVerwenden() throws SQLException {
        String sql = "explain (costs off) select id from " + schema("urinet")
                + ".zugriff_protokoll where benutzer = ? or bearbeiter = ?";
        try (Connection verbindung = datenbank.get().getConnection()) {
            boolean autocommit = verbindung.getAutoCommit();
            verbindung.setAutoCommit(false);
            try {
                try (Statement einstellung = verbindung.createStatement()) {
                    einstellung.execute("set local enable_seqscan = off");
                }
                try (PreparedStatement abfrage = verbindung.prepareStatement(sql)) {
                    String kennung = UUID.randomUUID().toString();
                    abfrage.setString(1, kennung);
                    abfrage.setString(2, kennung);
                    try (ResultSet zeile = abfrage.executeQuery()) {
                        List<String> plan = new ArrayList<>();
                        while (zeile.next()) {
                            plan.add(zeile.getString(1));
                        }
                        assertThat(String.join("\n", plan))
                                .contains("zugriff_protokoll_benutzer_ix", "zugriff_protokoll_bearbeiter_ix");
                    }
                }
            } finally {
                verbindung.rollback();
                verbindung.setAutoCommit(autocommit);
            }
        }
    }

    /** Neueste zuerst; leere Zelle heisst {@code null}; Benutzer als Name des Testbenutzers. */
    @Dann("enthält die Einsicht genau diese Einträge:")
    public void eintraege(DataTable tabelle) {
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(200);
        assertThat(antwort.jsonPath().getLong("gesamt")).isEqualTo(tabelle.asMaps().size());
        eintraegeDerSeite(tabelle);
    }

    @Dann("enthält die Einsicht auf Seite {int} mit Grösse {int} von {int} Treffern genau diese Einträge:")
    public void seite(int seite, int groesse, int gesamt, DataTable tabelle) {
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(200);
        assertThat(antwort.jsonPath().getInt("seite")).isEqualTo(seite);
        assertThat(antwort.jsonPath().getInt("groesse")).isEqualTo(groesse);
        assertThat(antwort.jsonPath().getLong("gesamt")).isEqualTo(gesamt);
        eintraegeDerSeite(tabelle);
    }

    private void eintraegeDerSeite(DataTable tabelle) {
        List<Map<String, Object>> eintraege = antwort.jsonPath().getList("eintraege");
        List<Map<String, String>> erwartet = tabelle.asMaps();
        assertThat(eintraege).hasSize(erwartet.size());
        for (int i = 0; i < erwartet.size(); i++) {
            Map<String, String> soll = erwartet.get(i);
            Map<String, Object> ist = eintraege.get(i);
            assertThat(ist.get("benutzer")).as("benutzer %d", i).isEqualTo(Testanmeldung.sub(soll.get("benutzer")));
            assertThat(ist.get("name")).as("name %d", i).isEqualTo(soll.get("name"));
            assertThat(ist.get("rolle")).as("rolle %d", i).isEqualTo(soll.get("rolle"));
            assertThat(ist.get("aktion")).as("aktion %d", i).isEqualTo(soll.get("aktion"));
            assertThat(ist.get("dokumentId")).as("dokument %d", i).isEqualTo(soll.get("dokument") == null ? null
                    : Testdokumente.NAMEN.get(soll.get("dokument")).toString());
            String ip = soll.get("ip");
            if ("QUELLADRESSE".equals(ip)) {
                assertThat(IpAdresse.aus((String) ist.get("ip"))).as("gültige Quelladresse %d", i).isPresent();
            } else if ("-".equals(ip) || ip == null || ip.isBlank()) {
                assertThat(ist.get("ip")).as("ip %d", i).isNull();
            } else {
                assertThat(ist.get("ip")).as("ip %d", i).isEqualTo(ip);
            }
        }
    }

    @Dann("enthält der Auskunftsexport für «{word}» nur die passenden Einträge:")
    public void auskunftseintraege(String betroffenePerson, DataTable tabelle) {
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(200);
        assertThat(antwort.getHeader("Content-Disposition"))
                .isEqualTo("attachment; filename=\"protokoll-auskunft.json\"");
        assertThat(antwort.getHeader("Cache-Control")).isEqualTo("no-store");
        List<Map<String, Object>> eintraege = antwort.jsonPath().getList("");
        List<Map<String, String>> erwartet = tabelle.asMaps();
        assertThat(eintraege).hasSize(erwartet.size());
        String kennung = auskunftKennungen.get(betroffenePerson);
        for (int i = 0; i < erwartet.size(); i++) {
            Map<String, Object> ist = eintraege.get(i);
            Map<String, String> soll = erwartet.get(i);
            String benutzer = soll.get("benutzer") == null ? kennung
                    : auskunftKennungen.getOrDefault(soll.get("benutzer"), soll.get("benutzer"));
            assertThat(ist.get("benutzer")).isEqualTo(benutzer);
            if (soll.containsKey("bearbeiter")) {
                assertThat(ist.get("bearbeiter")).isEqualTo(soll.get("bearbeiter") == null ? null
                        : auskunftKennungen.getOrDefault(soll.get("bearbeiter"), soll.get("bearbeiter")));
            }
            assertThat(ist.get("name")).isEqualTo(soll.get("name") == null ? "Synthetische Auskunftsperson"
                    : soll.get("name"));
            assertThat(ist.get("rolle")).isEqualTo(soll.get("rolle"));
            assertThat(ist.get("aktion")).isEqualTo(soll.get("aktion"));
            assertThat(ist.get("ip")).isEqualTo(soll.get("ip"));
        }
    }

    @Dann("die gespeicherten Zeilen des Zugriffsprotokolls von «{word}» behalten ihre Hashes")
    public void protokollHashesUnveraendert(String mandant) throws Exception {
        Map<Long, String> vorher = Map.copyOf(protokollHashes);
        protokollHashesMerken(mandant);
        assertThat(protokollHashes).containsAllEntriesOf(vorher);
    }

    /**
     * Zeilen nach dem gemerkten Stand, in der Reihenfolge des Eintrags. Spalte {@code benutzer}: Testbenutzer oder
     * {@code Token <Name>}; {@code beendet}: ja/nein; {@code erfasst_von}: Testbenutzer oder leer.
     */
    @Dann("hat das Benutzerverzeichnis von «{word}» genau diese neuen Zeilen:")
    public void neueZeilen(String mandant, DataTable tabelle) throws SQLException {
        List<Map<String, String>> ist = zeilenNach(mandant);
        List<Map<String, String>> erwartet = tabelle.asMaps();
        assertThat(ist).hasSize(erwartet.size());
        for (int i = 0; i < erwartet.size(); i++) {
            Map<String, String> soll = erwartet.get(i);
            Map<String, String> zeile = ist.get(i);
            assertThat(zeile.get("benutzer")).as("benutzer %d", i).isEqualTo(kennung(mandant, soll.get("benutzer")));
            assertThat(zeile.get("name")).as("name %d", i).isEqualTo(soll.get("name"));
            assertThat(zeile.get("rolle")).as("rolle %d", i).isEqualTo(soll.get("rolle"));
            assertThat(zeile.get("anlass")).as("anlass %d", i).isEqualTo(soll.get("anlass"));
            assertThat(zeile.get("beendet")).as("beendet %d", i).isEqualTo(soll.get("beendet"));
            assertThat(zeile.get("erfasst_von")).as("erfasst_von %d", i).isEqualTo(
                    soll.get("erfasst_von") == null ? null : Testanmeldung.sub(soll.get("erfasst_von")));
            assertThat(zeile.get("gueltig")).as("gueltig_bis >= gueltig_von %d", i).isEqualTo("ja");
        }
    }

    @Dann("hat das Benutzerverzeichnis von «{word}» keine neue Zeile")
    public void keineNeueZeile(String mandant) throws SQLException {
        assertThat(zeilenNach(mandant)).isEmpty();
    }

    @Dann("beginnt die Austritt-Zeile von «{word}» in «{word}» mit der Zeile davor")
    public void austrittBeginn(String person, String mandant) throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection(); PreparedStatement abfrage =
                verbindung.prepareStatement("select gueltig_von from " + schema(mandant) + ".benutzer_verzeichnis "
                        + "where benutzer = ? order by id desc limit 2")) {
            abfrage.setString(1, Testanmeldung.sub(person));
            try (ResultSet zeile = abfrage.executeQuery()) {
                zeile.next();
                OffsetDateTime austritt = zeile.getObject(1, OffsetDateTime.class);
                zeile.next();
                assertThat(austritt.toInstant()).isEqualTo(zeile.getObject(1, OffsetDateTime.class).toInstant());
            }
        }
    }

    @Dann("liefert das Benutzerverzeichnis für «{word}» als letzte Zeile «{}» mit Rolle «{word}» und Anlass «{word}»")
    public void letzteZeile(String person, String name, String rolle, String anlass) {
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(200);
        String sub = Testanmeldung.sub(person);
        List<Map<String, Object>> zeilen = antwort.jsonPath().getList("");
        List<Map<String, Object>> eigene = zeilen.stream().filter(z -> sub.equals(z.get("benutzer"))).toList();
        assertThat(eigene).isNotEmpty();
        Map<String, Object> letzte = eigene.getLast();
        assertThat(letzte).containsEntry("name", name).containsEntry("rolle", rolle).containsEntry("anlass", anlass);
        assertThat(letzte.get("gueltigVon")).isNotNull();
    }

    @Dann("scheitert im Schema von «{word}» jeder Versuch, das Benutzerverzeichnis zu ändern, zu löschen oder zu leeren")
    public void nurEinfuegen(String mandant) throws SQLException {
        String tabelle = schema(mandant) + ".benutzer_verzeichnis";
        for (String sql : List.of("update " + tabelle + " set name = 'geaendert' where id > " + stand.get(mandant),
                "update " + tabelle + " set gueltig_bis = clock_timestamp() where id > " + stand.get(mandant),
                "delete from " + tabelle + " where id > " + stand.get(mandant),
                "truncate " + tabelle)) {
            try (Connection verbindung = datenbank.get().getConnection(); Statement befehl = verbindung.createStatement()) {
                assertThatThrownBy(() -> befehl.execute(sql)).as(sql).isInstanceOf(SQLException.class)
                        .hasMessageContaining("nur Einfügen erlaubt");
            }
        }
    }

    private List<Map<String, String>> zeilenNach(String mandant) throws SQLException {
        List<Map<String, String>> zeilen = new ArrayList<>();
        try (Connection verbindung = datenbank.get().getConnection(); PreparedStatement abfrage =
                verbindung.prepareStatement("select benutzer, name, rolle, anlass, "
                        + "case when gueltig_bis is null then 'nein' else 'ja' end, erfasst_von, "
                        + "case when gueltig_bis is null or gueltig_bis >= gueltig_von then 'ja' else 'nein' end "
                        + "from " + schema(mandant) + ".benutzer_verzeichnis where id > ? order by id")) {
            abfrage.setLong(1, Objects.requireNonNull(stand.get(mandant), "Stand nicht gemerkt"));
            try (ResultSet zeile = abfrage.executeQuery()) {
                while (zeile.next()) {
                    Map<String, String> eintrag = new HashMap<>();
                    eintrag.put("benutzer", zeile.getString(1));
                    eintrag.put("name", zeile.getString(2));
                    eintrag.put("rolle", zeile.getString(3));
                    eintrag.put("anlass", zeile.getString(4));
                    eintrag.put("beendet", zeile.getString(5));
                    eintrag.put("erfasst_von", zeile.getString(6));
                    eintrag.put("gueltig", zeile.getString(7));
                    zeilen.add(eintrag);
                }
            }
        }
        return zeilen;
    }

    private String kennung(String mandant, String zelle) throws SQLException {
        return zelle.startsWith("Token ") ? tokenKennung(mandant, "Probe " + zelle.substring("Token ".length()))
                : Testanmeldung.sub(zelle);
    }

    /** Kennung {@code token:<id>} des Tokens mit diesem Namen; die Token-Schritte legen «Probe <Name>» an. */
    private String tokenKennung(String mandant, String name) throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection(); PreparedStatement abfrage =
                verbindung.prepareStatement("select id from public.api_client where mandant = ? and name = ?")) {
            abfrage.setString(1, mandant);
            abfrage.setString(2, name);
            try (ResultSet zeile = abfrage.executeQuery()) {
                assertThat(zeile.next()).as("Token %s", name).isTrue();
                return ApiToken.principal(zeile.getString(1));
            }
        }
    }

    private static RequestSpecification als(String benutzer) {
        return given().auth().oauth2(Testanmeldung.token(benutzer));
    }

    private static String schema(String mandant) {
        return new MandantCode(mandant).schema();
    }
}
