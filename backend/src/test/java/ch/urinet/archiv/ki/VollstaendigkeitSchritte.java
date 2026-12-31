package ch.urinet.archiv.ki;

import ch.urinet.archiv.dokument.Testdokumente;
import ch.urinet.archiv.gemeinsam.Testanmeldung;
import ch.urinet.archiv.gemeinsam.domain.Normalisierer;
import ch.urinet.archiv.ki.adapter.in.werkzeug.ArchivWerkzeuge;
import ch.urinet.archiv.ki.application.chat.WerkzeugAuswahl;
import ch.urinet.archiv.ki.application.chat.WerkzeugKontext;
import ch.urinet.archiv.ki.application.chat.WerkzeugKontextRegister;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import ch.urinet.archiv.vollstaendigkeit.application.VollstaendigkeitBerichtDaten;
import ch.urinet.archiv.vollstaendigkeit.application.VollstaendigkeitPdfPort;
import ch.urinet.archiv.vollstaendigkeit.adapter.out.crypto.HmacVollstaendigkeitIdentitaet;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.agroal.api.AgroalDataSource;
import io.cucumber.datatable.DataTable;
import io.cucumber.java.After;
import io.cucumber.java.de.Angenommen;
import io.cucumber.java.de.Dann;
import io.cucumber.java.de.Wenn;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.function.Executable;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static io.restassured.RestAssured.given;
import static org.junit.jupiter.api.Assertions.assertAll;

/**
 * Schritte zu Spec 02, Aufgabe 7.1c (Req 3.6, 4.2, 5.2): synthetische Dokumente per JDBC, das Werkzeug
 * {@code vollstaendigkeit} direkt über CDI, jeder Aufruf in einem eigenen Thread ohne Anmeldung (wie bei den anderen
 * Werkzeug-Szenarien). Rolle und Mandant folgen aus dem Namen des Testbenutzers ({@code <rolle>-<mandant>}). Die Daten
 * liegen im Jahr 2003, damit sie nicht mit anderen Szenarien zusammenfallen und die Monate sicher abgeschlossen sind.
 */
public class VollstaendigkeitSchritte {

    private record Ort(String mandant, UUID id) {
    }

    private record Kontakt(String mandant, String name, UUID id) {
    }

    private static final ObjectMapper JSON = new ObjectMapper().findAndRegisterModules();
    private static final String ABANINJA = "Lieferantenbelege ohne Archivdokument: nur mit AbaNinja";

    @Inject
    Instance<AgroalDataSource> datenbank;

    @Inject
    ArchivWerkzeuge werkzeuge;

    @Inject
    WerkzeugAuswahl auswahl;

    @Inject
    WerkzeugKontextRegister register;

    @Inject
    VollstaendigkeitPdfPort pdf;

    private final String lauf = "luecken-" + UUID.randomUUID();
    private final List<Ort> dokumente = new ArrayList<>();
    private final Map<String, Kontakt> kontakte = new HashMap<>();
    private final Set<String> laeufe = new HashSet<>();
    /** {@code mandant:art} → von diesem Szenario angelegt. */
    private final Map<String, Boolean> angelegteArten = new HashMap<>();
    private final Map<String, String> antworten = new LinkedHashMap<>();
    private JsonNode antwort;
    private String antwortText;
    private String begruendeteRegel;
    private String begruendeterSchluessel;
    private int protokollVorher;
    private int berichtStatus;
    private UUID bestandsQuelle;
    private UUID bestandsDokument;
    private UUID bestandsStapel;
    private JsonNode bestandVorher;

    @After
    public void aufraeumen() {
        Map<String, List<UUID>> jeMandant = new HashMap<>();
        dokumente.forEach(o -> jeMandant.computeIfAbsent(o.mandant(), m -> new ArrayList<>()).add(o.id()));
        assertAll("Vollständigkeit zurücksetzen",
                () -> {
                    if (bestandsQuelle != null) {
                        assertAll("Bestand entfernen", List.of("stapel", "dokument", "quelle").stream()
                                .<Executable>map(tabelle -> () -> {
                                    UUID id = switch (tabelle) {
                                        case "stapel" -> bestandsStapel;
                                        case "dokument" -> bestandsDokument;
                                        default -> bestandsQuelle;
                                    };
                                    loeschen("delete from m_urinet." + tabelle + " where id = ?", id);
                                }));
                    }
                },
                () -> {
                    if (begruendeterSchluessel != null) {
                        loeschen("delete from m_urinet.luecke_begruendung where regel_code = ? "
                                        + "and geschaeftsjahr = 2003 and schluessel = ?",
                                begruendeteRegel, begruendeterSchluessel);
                    }
                },
                () -> assertAll("Läufe entfernen", laeufe.stream().<Executable>map(id -> () -> register.entfernen(id))),
                () -> assertAll("Dokumente entfernen", jeMandant.entrySet().stream().<Executable>map(eintrag -> () ->
                        Testdokumente.loeschen(datenbank.get(), eintrag.getKey(), eintrag.getValue()))),
                () -> assertAll("Kontakte entfernen", kontakte.values().stream().<Executable>map(kontakt -> () ->
                        loeschen("delete from " + new MandantCode(kontakt.mandant()).schema()
                                + ".kontakt where id = ?", kontakt.id()))),
                () -> assertAll("Dokumentarten entfernen", angelegteArten.entrySet().stream()
                        .filter(Map.Entry::getValue).<Executable>map(art -> () -> {
                            String[] teile = art.getKey().split(":", 2);
                            loeschen("delete from " + new MandantCode(teile[0]).schema()
                                    + ".dokumentart where code = ?", teile[1]);
                        })));
        laeufe.clear();
        angelegteArten.clear();
        dokumente.clear();
        kontakte.clear();
    }

    private void loeschen(String sql, Object... werte) throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement befehl = verbindung.prepareStatement(sql)) {
            for (int i = 0; i < werte.length; i++) {
                befehl.setObject(i + 1, werte[i]);
            }
            befehl.executeUpdate();
        }
    }

    // --- Daten ------------------------------------------------------------------------------------------------------

    @Wenn("«{word}» den Vollständigkeitsbericht für das Geschäftsjahr {int} über die API abfragt")
    public void berichtUeberApiAbfragen(String benutzer, int jahr) {
        berichtStatus = given().auth().oauth2(Testanmeldung.token(benutzer))
                .queryParam("geschaeftsjahr", jahr).get("/api/v1/vollstaendigkeit").statusCode();
    }

    @Dann("antwortet der Vollständigkeitsbericht mit HTTP {int}")
    public void berichtStatusPruefen(int status) {
        assertThat(berichtStatus).isEqualTo(status);
    }

    @Dann("der Vollständigkeitsbericht von «{word}» für {int} berücksichtigt den Märzbeleg")
    public void privatberichtMitMaerzbeleg(String benutzer, int jahr) {
        Response antwort = given().auth().oauth2(Testanmeldung.token(benutzer))
                .queryParam("geschaeftsjahr", jahr).get("/api/v1/vollstaendigkeit");
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(200);
        List<String> luecken = antwort.jsonPath().getList(
                "kategorien.find { it.art == 'STEUERTEST' }.luecken.wert", String.class);
        assertThat(luecken).contains("2026-01", "2026-02").doesNotContain("2026-03");
    }

    @Wenn("eine offene Quelle, ein Dokument im Eingangskorb und ein angehaltener Stapel hinzukommen")
    public void bestandAnlegen() throws SQLException {
        bestandVorher = antwort.path("bericht").path("bestand").deepCopy();
        bestandsQuelle = UUID.randomUUID();
        bestandsDokument = UUID.randomUUID();
        bestandsStapel = UUID.randomUUID();
        try (Connection c = datenbank.get().getConnection()) {
            try (PreparedStatement p = c.prepareStatement(
                    "insert into m_urinet.quelle (id, code, name, typ) values (?, ?, 'Test', 'ORDNER')")) {
                p.setObject(1, bestandsQuelle);
                p.setString(2, "test-" + bestandsQuelle.toString().substring(0, 8));
                p.executeUpdate();
            }
            try (PreparedStatement p = c.prepareStatement(
                    "insert into m_urinet.dokument (id, quelle, erstellt_von, status, titel, volltext) "
                            + "values (?, 'UPLOAD', 'test-erfasser', 'EINGANGSKORB', "
                            + "'Synthetischer Dokumenttitel', 'Synthetischer Dokumentinhalt')")) {
                p.setObject(1, bestandsDokument);
                p.executeUpdate();
            }
            try (PreparedStatement p = c.prepareStatement(
                    "insert into m_urinet.stapel (id, profil, eingang, sha256, groesse, s3_schluessel, "
                            + "status, empfangen) values (?, 'STAPEL', 'SFTP', ?, 1, 'test', 'ANGEHALTEN', now())")) {
                p.setObject(1, bestandsStapel);
                p.setString(2, bestandsStapel.toString().replace("-", "") + "0".repeat(32));
                p.executeUpdate();
            }
        }
    }

    @Dann("zeigt der Bericht die Rechnungslücke «{}» und alle drei offenen Bestandsprüfungen")
    public void bestandUndLueckePruefen(String wert) {
        assertThat(findeBerichtsLuecke(wert).isMissingNode()).isFalse();
        assertThat(antwort.path("bericht").path("kategorien").findValuesAsText("wert")).contains("2003-02");
        JsonNode stand = antwort.path("bericht").path("bestand");
        for (String feld : List.of("quellenOffen", "eingangskorbSichtbar", "stapelAngehalten")) {
            assertThat(stand.path(feld).asLong()).as(feld).isEqualTo(bestandVorher.path(feld).asLong() + 1);
        }
        assertThat(antwort.path("bericht").path("vollstaendig").asBoolean()).isFalse();
    }

    @Dann("enthalten JSON und PDF keine synthetischen Dokumentinhalte oder Gruppennamen")
    public void berichtOhneDokumentinhalt() throws Exception {
        JsonNode bericht = antwort.path("bericht");
        assertThat(bericht.toString()).doesNotContain("Synthetische Person", "Synthetischer Dokumenttitel",
                "Synthetischer Dokumentinhalt");
        Path datei = Files.createTempFile("vollstaendigkeit-", ".pdf");
        try {
            pdf.schreiben(JSON.treeToValue(bericht, VollstaendigkeitBerichtDaten.class), datei);
            try (var dokument = Loader.loadPDF(datei.toFile())) {
                assertThat(new PDFTextStripper().getText(dokument)).contains("2003-02", "2003-002")
                        .doesNotContain("Synthetische Person", "Synthetischer Dokumenttitel",
                                "Synthetischer Dokumentinhalt");
            }
        } finally {
            Files.deleteIfExists(datei);
        }
    }

    @Wenn("die Quelle läuft und Dokument und Stapel erledigt sind")
    public void bestandErledigen() throws SQLException {
        try (Connection c = datenbank.get().getConnection()) {
            for (var eintrag : Map.of("quelle", bestandsQuelle, "dokument", bestandsDokument,
                    "stapel", bestandsStapel).entrySet()) {
                String status = switch (eintrag.getKey()) {
                    case "quelle" -> "LAUFEND";
                    case "dokument" -> "VERWORFEN";
                    default -> "ABGESCHLOSSEN";
                };
                String zusatz = eintrag.getKey().equals("stapel")
                        ? ", archiv_schluessel = 'archiv/test', archiv_version = 'test', "
                                + "abgeschlossen = now(), gesetzliche_pflicht = false"
                        : "";
                try (PreparedStatement p = c.prepareStatement(
                        "update m_urinet." + eintrag.getKey() + " set status = ?" + zusatz + " where id = ?")) {
                    p.setString(1, status);
                    p.setObject(2, eintrag.getValue());
                    p.executeUpdate();
                }
            }
        }
    }

    @Dann("sind die drei Bestandszähler wieder auf dem vorherigen Stand")
    public void bestandErledigtPruefen() {
        JsonNode stand = antwort.path("bericht").path("bestand");
        for (String feld : List.of("quellenOffen", "eingangskorbSichtbar", "stapelAngehalten")) {
            assertThat(stand.path(feld).asLong()).as(feld).isEqualTo(bestandVorher.path(feld).asLong());
        }
    }

    @Angenommen("im Mandanten «{word}» gibt es für die Lückenprüfung die Kontakte «{}» und «{}»")
    public void kontakteAnlegen(String mandant, String erster, String zweiter) throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection()) {
            for (String name : List.of(erster, zweiter)) {
                UUID id = UUID.randomUUID();
                try (PreparedStatement befehl = verbindung.prepareStatement("insert into "
                        + new MandantCode(mandant).schema() + ".kontakt (id, typ, name, name_normalisiert, quelle) "
                        + "values (?, 'ORGANISATION', ?, ?, 'TEST')")) {
                    befehl.setObject(1, id);
                    befehl.setString(2, name);
                    befehl.setString(3, Normalisierer.name(name));
                    befehl.executeUpdate();
                }
                kontakte.put(mandant + ":" + name, new Kontakt(mandant, name, id));
            }
        }
    }

    @Angenommen("im Mandanten «{word}» liegen bestätigte Ausgangsrechnungen mit den Belegnummern «{}»")
    public void rechnungen(String mandant, String nummern) throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection()) {
            for (String nummer : liste(nummern)) {
                einfuegen(verbindung, mandant, "AUSGANGSRECHNUNG", "NORMAL", LocalDate.of(2003, 1, 15), nummer, null,
                        Map.of(), "ARCHIVIERT", true);
            }
        }
    }

    @Angenommen("im Mandanten «{word}» liegen bestätigte Lohnabrechnungen der Person «{}» für die Monate «{}»")
    public void lohnabrechnungen(String mandant, String person, String monate) throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection()) {
            for (String monat : liste(monate)) {
                einfuegen(verbindung, mandant, "LOHNABRECHNUNG", "PERSONAL", YearMonth.parse(monat).atEndOfMonth(),
                        null, null, Map.of("periode", monat, "person", person), "ARCHIVIERT", true);
            }
        }
    }

    @Angenommen("im Mandanten «{word}» liegen bestätigte Kontoauszüge des Partners «{}» für die Monate «{}»")
    public void kontoauszuege(String mandant, String partner, String monate) throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection()) {
            for (String monat : liste(monate)) {
                YearMonth ym = YearMonth.parse(monat);
                einfuegen(verbindung, mandant, "BANK", "INTERN", ym.atEndOfMonth().plusDays(3), null,
                        kontakte.get(mandant + ":" + partner), Map.of("periode_von", ym.atDay(1).toString(),
                                "periode_bis", ym.atEndOfMonth().toString()), "ARCHIVIERT", true);
            }
        }
    }

    /** Derselbe Partner (gleiche Kontakt-ID), im Beleg aber unter einer Namensvariante gespeichert. */
    @Angenommen("im Mandanten «{word}» liegen bestätigte Kontoauszüge unter dem Namen «{}» des Partners «{}» für die Monate «{}»")
    public void kontoauszuegeUnterVariante(String mandant, String variante, String partner, String monate)
            throws SQLException {
        Kontakt original = kontakte.get(mandant + ":" + partner);
        try (Connection verbindung = datenbank.get().getConnection()) {
            for (String monat : liste(monate)) {
                YearMonth ym = YearMonth.parse(monat);
                einfuegen(verbindung, mandant, "BANK", "INTERN", ym.atEndOfMonth().plusDays(3), null,
                        new Kontakt(mandant, variante, original.id()), Map.of("periode_von", ym.atDay(1).toString(),
                                "periode_bis", ym.atEndOfMonth().toString()), "ARCHIVIERT", true);
            }
        }
    }

    @Angenommen("im Mandanten «{word}» liegen diese weiteren Dokumente für die Lückenprüfung:")
    public void weitere(String mandant, DataTable tabelle) throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection()) {
            for (Map<String, String> z : tabelle.asMaps()) {
                Map<String, String> zusatz = new LinkedHashMap<>();
                for (String feld : List.of("periode", "person", "periode_bis")) {
                    if (z.get(feld) != null) {
                        zusatz.put(feld, z.get(feld));
                    }
                }
                String datumswert = z.get("datum");
                LocalDate datum = datumswert == null || datumswert.isBlank() ? null : LocalDate.parse(datumswert);
                int geschaeftsjahr = z.get("geschaeftsjahr") == null || z.get("geschaeftsjahr").isBlank()
                        ? java.util.Objects.requireNonNull(datum, "Ohne Belegdatum muss das Geschäftsjahr angegeben sein")
                                .getYear()
                        : Integer.parseInt(z.get("geschaeftsjahr"));
                einfuegen(verbindung, mandant, z.get("art"), z.get("vertraulichkeit"), datum,
                        z.get("belegnummer"), z.get("partner") == null ? null : kontakte.get(mandant + ":" + z.get("partner")),
                        zusatz, z.get("status"), "ja".equals(z.get("bestaetigt")), geschaeftsjahr);
            }
        }
    }

    @Angenommen("die Belege der Vollständigkeitsprüfung gingen am {string} ein")
    public void eingangSetzen(String zeitpunkt) throws SQLException {
        OffsetDateTime eingang = OffsetDateTime.parse(zeitpunkt);
        for (Ort dokument : dokumente) {
            try (Connection verbindung = datenbank.get().getConnection();
                 PreparedStatement befehl = verbindung.prepareStatement("update "
                         + new MandantCode(dokument.mandant()).schema() + ".dokument set eingang = ? where id = ?")) {
                befehl.setObject(1, eingang);
                befehl.setObject(2, dokument.id());
                befehl.executeUpdate();
            }
        }
    }

    private void einfuegen(Connection verbindung, String mandant, String art, String vertraulichkeit, LocalDate datum,
                           String belegnummer, Kontakt partner, Map<String, String> zusatz, String status,
                           boolean bestaetigt) throws SQLException {
        einfuegen(verbindung, mandant, art, vertraulichkeit, datum, belegnummer, partner, zusatz, status, bestaetigt,
                datum.getYear());
    }

    private void einfuegen(Connection verbindung, String mandant, String art, String vertraulichkeit, LocalDate datum,
                           String belegnummer, Kontakt partner, Map<String, String> zusatz, String status,
                           boolean bestaetigt, int geschaeftsjahr) throws SQLException {
        UUID id = UUID.randomUUID();
        String schema = new MandantCode(mandant).schema();
        artSicherstellen(verbindung, mandant, art);
        ObjectNode json = JSON.createObjectNode();
        zusatz.forEach(json::put);
        try (PreparedStatement befehl = verbindung.prepareStatement("insert into " + schema + ".dokument (id, art, "
                + "titel, datum, quelle, partner_id, partner_name, tags, vertraulichkeit, erstellt_von, status, "
                + "bestaetigt, bestaetigt_von, geschaeftsjahr, zusatz) values (?, ?, ?, ?, 'UPLOAD', ?, ?, "
                + "cast('{}' as text[]), ?, ?, ?, ?, ?, ?, cast(? as jsonb))")) {
            befehl.setObject(1, id);
            befehl.setString(2, art);
            befehl.setString(3, "Lückenprüfung " + art);
            befehl.setObject(4, datum);
            befehl.setObject(5, partner == null ? null : partner.id());
            befehl.setString(6, partner == null ? null : partner.name());
            befehl.setString(7, vertraulichkeit);
            befehl.setString(8, Testanmeldung.sub("inhaber-" + mandant));
            befehl.setString(9, status);
            befehl.setObject(10, bestaetigt ? OffsetDateTime.now() : null);
            befehl.setString(11, bestaetigt ? "probe" : null);
            befehl.setInt(12, geschaeftsjahr);
            befehl.setString(13, json.toString());
            befehl.executeUpdate();
        }
        if (belegnummer != null) {
            try (PreparedStatement befehl = verbindung.prepareStatement("insert into " + schema + ".dokument_finanz "
                    + "(dokument_id, belegnummer, richtung, betrag, waehrung) values (?, ?, ?, ?, 'CHF')")) {
                befehl.setObject(1, id);
                befehl.setString(2, belegnummer);
                befehl.setString(3, "LIEFERANTENBELEG".equals(art) ? "AUSGABE" : "EINNAHME");
                befehl.setBigDecimal(4, new BigDecimal("100.00"));
                befehl.executeUpdate();
            }
        }
        dokumente.add(new Ort(mandant, id));
    }

    /** Mandanten ohne Seed (vhf-gsk) haben die Art nicht; sie wird für das Szenario angelegt und danach entfernt. */
    private void artSicherstellen(Connection verbindung, String mandant, String art) throws SQLException {
        String schluessel = mandant + ":" + art;
        if (angelegteArten.containsKey(schluessel)) {
            return;
        }
        try (PreparedStatement befehl = verbindung.prepareStatement("insert into " + new MandantCode(mandant).schema()
                + ".dokumentart (code, name, vertraulichkeit, gesetzliche_pflicht, aktiv) values (?, ?, 'NORMAL', false, "
                + "true) on conflict do nothing")) {
            befehl.setString(1, art);
            befehl.setString(2, "Lückenprüfung " + art);
            angelegteArten.put(schluessel, befehl.executeUpdate() > 0);
        }
    }

    // --- Aufrufe ----------------------------------------------------------------------------------------------------

    @Wenn("«{word}» im Chat die Vollständigkeit für das Geschäftsjahr «{int}» abfragt")
    public void abfragen(String benutzer, int jahr) {
        String id = kontext(benutzer);
        lesen(benutzer, imFremdenThread(() -> werkzeuge.vollstaendigkeit(id, jahr)));
    }

    private String kontext(String benutzer) {
        String id = lauf + ":" + benutzer;
        if (!laeufe.contains(id)) {
            int trenner = benutzer.indexOf('-');
            Rolle rolle = Rolle.valueOf(benutzer.substring(0, trenner).toUpperCase(Locale.ROOT));
            register.festhalten(id, WerkzeugKontext.fuer(new MandantCode(benutzer.substring(trenner + 1)),
                    new Benutzer("test-" + benutzer, rolle), null));
            laeufe.add(id);
        }
        return id;
    }

    @Wenn("der Inhaber die Rechnungslücke «{}» mit «{}» begründet")
    public void lueckeBegruenden(String wert, String text) throws SQLException {
        for (JsonNode kategorie : antwort.path("bericht").path("kategorien")) {
            if ("AUSGANGSRECHNUNG".equals(kategorie.path("art").asText())) {
                for (JsonNode luecke : kategorie.path("luecken")) {
                    if (wert.equals(luecke.path("wert").asText())) {
                        begruendeteRegel = kategorie.path("regel").asText();
                        begruendeterSchluessel = luecke.path("schluessel").asText();
                    }
                }
            }
        }
        assertThat(begruendeterSchluessel).isNotBlank();
        protokollVorher = anzahlAenderungen();
        given().auth().oauth2(Testanmeldung.token("inhaber-urinet")).contentType(ContentType.JSON)
                .body(Map.of("text", text)).put(begruendungsPfad()).then().statusCode(204);
    }

    @Wenn("der Inhaber die Begründung der Rechnungslücke zurückzieht")
    public void begruendungZurueckziehen() {
        given().auth().oauth2(Testanmeldung.token("inhaber-urinet")).delete(begruendungsPfad())
                .then().statusCode(204);
    }

    @Dann("enthält der Chat denselben Bericht wie die API und die Rechnungslücke «{}» ist mit «{}» begründet")
    public void chatUndApiGleich(String wert, String text) throws Exception {
        String api = given().auth().oauth2(Testanmeldung.token("inhaber-urinet"))
                .queryParam("geschaeftsjahr", 2003).get("/api/v1/vollstaendigkeit")
                .then().statusCode(200).extract().asString();
        assertThat(JSON.treeToValue(antwort.path("bericht"), VollstaendigkeitBerichtDaten.class))
                .isEqualTo(JSON.readValue(api, VollstaendigkeitBerichtDaten.class));
        JsonNode grund = findeBerichtsLuecke(wert).path("begruendung");
        assertThat(grund.path("text").asText()).isEqualTo(text);
        assertThat(grund.path("benutzer").asText()).isNotBlank();
        assertThat(grund.path("zeit").asText()).isNotBlank();
        assertThat(antwortText).doesNotContain("Lückenprüfung AUSGANGSRECHNUNG");
    }

    @Dann("können die übrigen Rollen die Begründung weder ändern noch zurückziehen")
    public void begruendungNurMitA29() {
        for (String benutzer : List.of("mitarbeiter-urinet", "treuhaender-urinet", "geschaeftsstelle-vhf-gsk")) {
            String token = Testanmeldung.token(benutzer);
            given().auth().oauth2(token).contentType(ContentType.JSON)
                    .body(Map.of("text", "Anderer synthetischer Grund")).put(begruendungsPfad())
                    .then().statusCode(403);
            given().auth().oauth2(token).delete(begruendungsPfad()).then().statusCode(403);
        }
    }

    @Dann("sind Begründen und Zurückziehen ohne Text protokolliert")
    public void begruendungProtokolliert() throws SQLException {
        assertThat(anzahlAenderungen()).isEqualTo(protokollVorher + 2);
    }

    private int anzahlAenderungen() throws SQLException {
        try (Connection c = datenbank.get().getConnection();
             PreparedStatement p = c.prepareStatement("select details::text from m_urinet.zugriff_protokoll "
                     + "where aktion = 'AENDERN' and details->>'sha256' = ?")) {
            p.setString(1, begruendeterSchluessel);
            try (ResultSet zeilen = p.executeQuery()) {
                int anzahl = 0;
                while (zeilen.next()) {
                    assertThat(zeilen.getString(1)).doesNotContain("Synthetischer Grund");
                    anzahl++;
                }
                return anzahl;
            }
        }
    }

    @Dann("ist die Rechnungslücke «{}» im Chat wieder offen")
    public void chatLueckeOffen(String wert) {
        assertThat(findeBerichtsLuecke(wert).path("begruendung").isMissingNode()
                || findeBerichtsLuecke(wert).path("begruendung").isNull()).isTrue();
    }

    private JsonNode findeBerichtsLuecke(String wert) {
        for (JsonNode kategorie : antwort.path("bericht").path("kategorien")) {
            if ("AUSGANGSRECHNUNG".equals(kategorie.path("art").asText())) {
                for (JsonNode luecke : kategorie.path("luecken")) {
                    if (wert.equals(luecke.path("wert").asText())) {
                        return luecke;
                    }
                }
            }
        }
        throw new AssertionError("Rechnungslücke fehlt: " + wert);
    }

    private String begruendungsPfad() {
        return "/api/v1/vollstaendigkeit/" + begruendeteRegel + "/2003/luecken/" + begruendeterSchluessel;
    }

    private static <T> T imFremdenThread(Callable<T> aufruf) {
        ExecutorService thread = Executors.newSingleThreadExecutor();
        try {
            return thread.submit(aufruf).get(60, TimeUnit.SECONDS);
        } catch (Exception e) {
            throw new IllegalStateException("Werkzeugaufruf gescheitert", e);
        } finally {
            thread.shutdownNow();
        }
    }

    private void lesen(String benutzer, String text) {
        antwortText = text;
        try {
            antwort = JSON.readTree(text);
        } catch (Exception e) {
            throw new IllegalStateException("Antwort ist kein JSON", e);
        }
        antworten.put(benutzer, text);
    }

    // --- Ergebnis ---------------------------------------------------------------------------------------------------

    private JsonNode reihe(String art, String gruppe) throws SQLException {
        String kennung = gruppe == null ? null : gruppenKennung(art, gruppe);
        for (JsonNode kategorie : antwort.path("kategorien")) {
            if (art.equals(kategorie.path("art").asText())) {
                for (JsonNode reihe : kategorie.path("reihen")) {
                    if (kennung == null ? !reihe.has("gruppe") : kennung.equals(reihe.path("gruppe").asText(null))) {
                        if (gruppe != null) {
                            assertThat(antwortText).doesNotContain(gruppe);
                        }
                        return reihe;
                    }
                }
            }
        }
        throw new AssertionError("keine Reihe " + art + "/" + gruppe + " in " + antwortText);
    }

    private String gruppenKennung(String art, String gruppe) throws SQLException {
        String regel = null;
        for (JsonNode kategorie : antwort.path("bericht").path("kategorien")) {
            if (art.equals(kategorie.path("art").asText())) {
                regel = kategorie.path("regel").asText();
                break;
            }
        }
        assertThat(regel).as("Regel für " + art).isNotNull();
        String schluessel = kontakte.values().stream().filter(k -> k.name().equals(gruppe))
                .map(k -> k.id().toString()).findFirst().orElse(gruppe.trim().toLowerCase(Locale.ROOT));
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(
                     "select geheimnis from m_urinet.vollstaendigkeit_identitaet_schluessel where id = 1");
             ResultSet zeilen = abfrage.executeQuery()) {
            assertThat(zeilen.next()).as("Mandantengeheimnis für Vollständigkeitskennungen").isTrue();
            byte[] geheimnis = zeilen.getBytes(1);
            assertThat(geheimnis).hasSize(32);
            return new HmacVollstaendigkeitIdentitaet().gruppe(geheimnis, regel, art, schluessel).toString();
        }
    }

    private static List<String> fehlend(JsonNode reihe) {
        List<String> werte = new ArrayList<>();
        reihe.path("fehlend").forEach(n -> werte.add(n.asText()));
        return werte;
    }

    @Dann("fehlen bei den Ausgangsrechnungen die Nummern «{}»")
    public void fehlendeNummern(String erwartet) throws SQLException {
        JsonNode reihe = reihe("AUSGANGSRECHNUNG", null);
        assertThat(fehlend(reihe)).as(antwortText).containsExactlyElementsOf(liste(erwartet));
        assertThat(reihe.path("anzahlFehlend").asInt()).isEqualTo(liste(erwartet).size());
    }

    @Dann("fehlt bei der Art «{word}» nur die Nummer «{}»")
    public void einzigeFolgeluecke(String art, String erwartet) throws SQLException {
        JsonNode reihe = reihe(art, null);
        assertThat(fehlend(reihe)).as(antwortText).containsExactly(erwartet);
        assertThat(reihe.path("anzahlFehlend").asInt()).isEqualTo(1);
    }

    @Dann("erscheint bei der Art «{word}» keine Lücke")
    public void keineArtLuecken(String art) {
        boolean gefunden = false;
        for (JsonNode kategorie : antwort.path("kategorien")) {
            if (art.equals(kategorie.path("art").asText())) {
                gefunden = true;
                for (JsonNode reihe : kategorie.path("reihen")) {
                    assertThat(fehlend(reihe)).as(antwortText).isEmpty();
                }
            }
        }
        assertThat(gefunden).as("Regel für " + art).isTrue();
    }

    @Dann("fehlen bei den Ausgangsrechnungen keine Nummern, die höchste ist «{}»")
    public void keineFehlendenNummern(String hoechste) throws SQLException {
        JsonNode reihe = reihe("AUSGANGSRECHNUNG", null);
        assertThat(fehlend(reihe)).as(antwortText).isEmpty();
        assertThat(reihe.path("hoechste").asText()).isEqualTo(hoechste);
    }

    @Dann("fehlen bei der Art «{word}» für «{}» die Monate «{}»")
    public void fehlendeMonate(String art, String gruppe, String erwartet) throws SQLException {
        JsonNode reihe = reihe(art, gruppe);
        assertThat(fehlend(reihe)).as(antwortText).containsExactlyElementsOf(liste(erwartet));
        assertThat(reihe.path("anzahlFehlend").asInt()).isEqualTo(liste(erwartet).size());
    }

    @Dann("hat die Art «{word}» für «{}» keine fehlenden Monate")
    public void keineFehlendenMonate(String art, String gruppe) throws SQLException {
        assertThat(fehlend(reihe(art, gruppe))).as(antwortText).isEmpty();
    }

    @Dann("hat die Art «{word}» keine Reihe für «{}»")
    public void keineReihe(String art, String gruppe) throws SQLException {
        String kennung = gruppenKennung(art, gruppe);
        for (JsonNode kategorie : antwort.path("kategorien")) {
            if (art.equals(kategorie.path("art").asText())) {
                for (JsonNode reihe : kategorie.path("reihen")) {
                    assertThat(reihe.path("gruppe").asText()).as(antwortText).isNotEqualTo(kennung);
                }
            }
        }
    }

    @Dann("beginnt die Reihe der Art «{word}» für «{}» mit dem Monat «{}»")
    public void beginntMit(String art, String gruppe, String monat) throws SQLException {
        assertThat(reihe(art, gruppe).path("ab").asText()).as(antwortText).isEqualTo(monat);
    }

    @Dann("nennt die Antwort die ausdrückliche Lücke «Lieferantenbelege ohne Archivdokument: nur mit AbaNinja»")
    public void abaNinja() {
        assertThat(antwort.path("nichtGeprueft")).as(antwortText).hasSize(1);
        assertThat(antwort.path("nichtGeprueft").get(0).asText()).isEqualTo(ABANINJA);
        assertThat(antwort.path("datenstand").path("zeitpunkt").asText()).matches("\\d{2}\\.\\d{2}\\.\\d{4} \\d{2}:\\d{2}");
        assertThat(antwort.path("geschaeftsjahr").asInt()).isEqualTo(2003);
    }

    @Dann("liefern «{word}», «{word}» und «{word}» dieselben Lücken")
    public void dieselben(String erster, String zweiter, String dritter) {
        for (String benutzer : List.of(erster, zweiter, dritter)) {
            String id = kontext(benutzer);
            lesen(benutzer, imFremdenThread(() -> werkzeuge.vollstaendigkeit(id, 2003)));
        }
        assertThat(ohneZeitpunkt(antworten.get(zweiter))).as(zweiter).isEqualTo(ohneZeitpunkt(antworten.get(erster)));
        assertThat(ohneZeitpunkt(antworten.get(dritter))).as(dritter).isEqualTo(ohneZeitpunkt(antworten.get(erster)));
        assertThat(antworten.get(erster)).doesNotContain("\"fehler\"");
    }

    private static String ohneZeitpunkt(String text) {
        try {
            ObjectNode ergebnis = (ObjectNode) JSON.readTree(text);
            ergebnis.remove("bericht");
            ((ObjectNode) ergebnis.path("datenstand")).remove("zeitpunkt");
            return JSON.writeValueAsString(ergebnis);
        } catch (Exception e) {
            throw new IllegalStateException("Antwort ist kein gültiger Bericht", e);
        }
    }

    @Dann("nennt der Datenstand die Zahl der bestätigten Belege der Arten «{}» im Mandanten «{word}»")
    public void datenstand(String arten, String mandant) throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement("select count(*) from "
                     + new MandantCode(mandant).schema() + ".dokument where status = 'ARCHIVIERT' "
                     + "and bestaetigt is not null and art = any (?)")) {
            abfrage.setArray(1, verbindung.createArrayOf("text", liste(arten).toArray()));
            try (ResultSet z = abfrage.executeQuery()) {
                z.next();
                assertThat(antwort.path("datenstand").path("anzahl").asLong()).as(antwortText).isEqualTo(z.getLong(1));
            }
        }
    }

    @Dann("hat die Antwort keine Kategorien und den Hinweis «{}»")
    public void ohneKategorien(String hinweis) {
        assertThat(antwort.path("kategorien")).as(antwortText).isEmpty();
        assertThat(antwort.path("hinweis").asText()).isEqualTo(hinweis);
    }

    @Dann("ist die Antwort der Fehler «{}»")
    public void fehler(String meldung) {
        assertThat(antwortText).isEqualTo("{\"fehler\":\"" + meldung + "\"}");
    }

    @Dann("wird «{word}» das Werkzeug vollstaendigkeit angeboten")
    public void angeboten(String benutzer) {
        assertThat(angebot(benutzer)).as(benutzer).contains("vollstaendigkeit");
    }

    @Dann("wird «{word}» das Werkzeug vollstaendigkeit nicht angeboten")
    public void nichtAngeboten(String benutzer) {
        assertThat(angebot(benutzer)).as(benutzer).doesNotContain("vollstaendigkeit");
    }

    private List<String> angebot(String benutzer) {
        int trenner = benutzer.indexOf('-');
        WerkzeugKontext kontext = WerkzeugKontext.fuer(new MandantCode(benutzer.substring(trenner + 1)),
                new Benutzer("test-" + benutzer, Rolle.valueOf(benutzer.substring(0, trenner)
                        .toUpperCase(Locale.ROOT))), null);
        List<String> namen = imFremdenThread(() -> auswahl.angeboten(kontext));
        assertThat(namen).as(benutzer).contains("dokumente_suchen", "dokument_zeigen", "fristen");
        return namen;
    }

    private static List<String> liste(String text) {
        return Arrays.stream(text.split(",")).map(String::strip).filter(t -> !t.isEmpty()).toList();
    }
}
