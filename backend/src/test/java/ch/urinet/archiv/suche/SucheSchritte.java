package ch.urinet.archiv.suche;

import ch.urinet.archiv.dokument.Testdokumente;
import ch.urinet.archiv.dokument.adapter.in.kommando.VolltextNfcKommando;
import ch.urinet.archiv.gemeinsam.LogMitschnitt;
import ch.urinet.archiv.gemeinsam.Testanmeldung;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherheit.ProblemDetails;
import io.agroal.api.AgroalDataSource;
import io.cucumber.datatable.DataTable;
import io.cucumber.java.After;
import io.cucumber.java.de.Angenommen;
import io.cucumber.java.de.Dann;
import io.cucumber.java.de.Und;
import io.cucumber.java.de.Wenn;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import org.junit.jupiter.api.function.Executable;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Types;
import java.text.Normalizer;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertAll;

/**
 * Schritte zu Aufgabe 4.5 (Req 14.1–14.5, 14.7): synthetische Dokumente per JDBC mit Finanzangaben und Volltext,
 * Suche über REST. Jedes Szenario hängt seinen Dokumenten einen eigenen Lauf-Tag an und filtert jede Suche darauf.
 */
public class SucheSchritte {

    private record Ort(String mandant, UUID id) {
    }

    @Inject
    Instance<AgroalDataSource> datenbank;

    @Inject
    Instance<VolltextNfcKommando> volltextNfcKommando;

    private static final Pattern TAGS = Pattern.compile("\\{(\\d+) Tags}");

    private final String lauf = "lauf" + UUID.randomUUID().toString().replace("-", "").substring(0, 16);
    private final Map<String, Ort> dokumente = new LinkedHashMap<>();
    private final Map<UUID, String> namen = new HashMap<>();
    private final Map<String, String> volltexteVorher = new HashMap<>();
    private final Map<String, List<Object>> archivmetadatenVorher = new HashMap<>();
    private Response antwort;
    private LogMitschnitt log;
    private String volltextNfcAusgabe;

    @After(order = 1)
    public void aufraeumen() {
        Map<String, List<UUID>> jeMandant = new HashMap<>();
        dokumente.values().forEach(o -> jeMandant.computeIfAbsent(o.mandant(), m -> new ArrayList<>()).add(o.id()));
        assertAll("Suche zurücksetzen",
                () -> {
                    if (log != null) {
                        log.close();
                        log = null;
                    }
                },
                () -> assertAll("Mandanten zurücksetzen", jeMandant.entrySet().stream().<Executable>map(eintrag -> () ->
                        assertAll("Mandant zurücksetzen",
                                () -> beziehungenLoeschen(eintrag.getKey(), eintrag.getValue()),
                                () -> Testdokumente.loeschen(datenbank.get(), eintrag.getKey(), eintrag.getValue())))));
        dokumente.clear();
        namen.clear();
        volltexteVorher.clear();
        archivmetadatenVorher.clear();
    }

    private void beziehungenLoeschen(String mandant, List<UUID> dokumentIds) throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection()) {
            verbindung.setAutoCommit(false);
            try (var befehl = verbindung.createStatement()) {
                befehl.execute("set local session_replication_role = replica");
                try (PreparedStatement loeschen = verbindung.prepareStatement(
                        "delete from " + new MandantCode(mandant).schema()
                                + ".dokument_beziehung where von_id = any (?) or zu_id = any (?)")) {
                    var ids = verbindung.createArrayOf("uuid", dokumentIds.toArray());
                    loeschen.setArray(1, ids);
                    loeschen.setArray(2, ids);
                    loeschen.executeUpdate();
                }
                verbindung.commit();
            } catch (SQLException e) {
                verbindung.rollback();
                throw e;
            } finally {
                verbindung.setAutoCommit(true);
            }
        }
    }

    @Angenommen("im Mandanten «{word}» liegen diese Suchdokumente:")
    public void anlegen(String mandant, DataTable tabelle) throws SQLException {
        String schema = new MandantCode(mandant).schema();
        try (Connection verbindung = datenbank.get().getConnection()) {
            for (Map<String, String> zeile : tabelle.asMaps()) {
                UUID id = UUID.randomUUID();
                dokumentEinfuegen(verbindung, schema, id, zeile);
                if (zeile.get("betrag") != null || zeile.get("belegnummer") != null) {
                    finanzEinfuegen(verbindung, schema, id, zeile);
                }
                dokumente.put(zeile.get("name"), new Ort(mandant, id));
                namen.put(id, zeile.get("name"));
            }
        }
    }

    @Angenommen("der gespeicherte Volltext von «{word}» in «{word}» enthält zerlegte Umlaute")
    public void volltextZerlegen(String name, String mandant) throws SQLException {
        Ort ort = dokumente.get(name);
        assertThat(ort).isNotNull();
        assertThat(ort.mandant()).isEqualTo(mandant);
        String volltext = Normalizer.normalize("Einmalige Überprüfung", Normalizer.Form.NFD);
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement befehl = verbindung.prepareStatement(
                     "update " + new MandantCode(mandant).schema() + ".dokument set volltext = ? where id = ?")) {
            befehl.setString(1, volltext);
            befehl.setObject(2, ort.id());
            assertThat(befehl.executeUpdate()).isEqualTo(1);
        }
        volltexteVorher.put(name, volltext);
        archivmetadatenVorher.put(name, archivmetadaten(ort));
    }

    @Angenommen("Titel, Partnername und Tags von «{word}» in «{word}» enthalten zerlegte Umlaute")
    public void metadatenZerlegen(String name, String mandant) throws SQLException {
        Ort ort = dokumente.get(name);
        assertThat(ort).isNotNull();
        assertThat(ort.mandant()).isEqualTo(mandant);
        String zerlegt = Normalizer.normalize("Überprüfung", Normalizer.Form.NFD);
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement befehl = verbindung.prepareStatement(
                     "update " + new MandantCode(mandant).schema()
                             + ".dokument set titel = ?, partner_name = ?, tags = array_append(tags, ?) where id = ?")) {
            befehl.setString(1, zerlegt);
            befehl.setString(2, zerlegt);
            befehl.setString(3, zerlegt);
            befehl.setObject(4, ort.id());
            assertThat(befehl.executeUpdate()).isEqualTo(1);
        }
        archivmetadatenVorher.put(name, archivmetadaten(ort));
    }

    @Wenn("der Volltext-NFC-Lauf für «{word}» im Prüflauf ausgeführt wird")
    public void volltextNfcPruefen(String mandant) {
        volltextNfcAusfuehren(mandant, false);
        assertThat(volltextNfcAusgabe).containsPattern("[1-9]\\d* abweichend, 0 normalisiert\\.");
    }

    @Dann("zählt der Volltext-NFC-Lauf Metadaten pro Feld und gibt keine Inhalte aus")
    public void volltextNfcMetadatenZaehlen() {
        assertThat(volltextNfcAusgabe)
                .contains("Metadaten abweichend: Titel 1, Partnername 1, Tags 1.")
                .doesNotContain("Überprüfung");
    }

    @Wenn("der Volltext-NFC-Lauf für «{word}» mit Schreiben ausgeführt wird")
    public void volltextNfcSchreiben(String mandant) {
        volltextNfcAusfuehren(mandant, true);
    }

    @Dann("bleiben Volltext und Archivmetadaten von «{word}» in «{word}» unverändert")
    public void volltextUndMetadatenUnveraendert(String name, String mandant) throws SQLException {
        Ort ort = dokumente.get(name);
        assertThat(ort.mandant()).isEqualTo(mandant);
        assertThat(volltextLaden(ort)).isEqualTo(volltexteVorher.get(name));
        assertThat(archivmetadaten(ort)).isEqualTo(archivmetadatenVorher.get(name));
    }

    @Dann("ist der Volltext von «{word}» in «{word}» nach NFC gespeichert")
    public void volltextNachNfc(String name, String mandant) throws SQLException {
        Ort ort = dokumente.get(name);
        assertThat(ort.mandant()).isEqualTo(mandant);
        assertThat(volltextLaden(ort)).isEqualTo(Normalizer.normalize(volltexteVorher.get(name),
                Normalizer.Form.NFC));
    }

    @Dann("bleiben die Archivmetadaten von «{word}» in «{word}» unverändert")
    public void archivmetadatenUnveraendert(String name, String mandant) throws SQLException {
        Ort ort = dokumente.get(name);
        assertThat(ort.mandant()).isEqualTo(mandant);
        assertThat(archivmetadaten(ort)).isEqualTo(archivmetadatenVorher.get(name));
    }

    @Dann("meldet der Volltext-NFC-Lauf keine Volltext-Abweichungen")
    public void volltextNfcKeineAbweichungen() {
        assertThat(volltextNfcAusgabe).containsPattern("0 abweichend, 0 normalisiert\\.");
    }

    @Dann("bleibt der Volltext von «{word}» in «{word}» in zerlegter Form")
    public void volltextBleibtZerlegt(String name, String mandant) throws SQLException {
        Ort ort = dokumente.get(name);
        assertThat(ort.mandant()).isEqualTo(mandant);
        assertThat(volltextLaden(ort)).isEqualTo(volltexteVorher.get(name));
    }

    private void volltextNfcAusfuehren(String mandant, boolean schreiben) {
        List<String> argumente = schreiben ? List.of(mandant, "--schreiben") : List.of(mandant);
        ByteArrayOutputStream ausgabe = new ByteArrayOutputStream();
        ByteArrayOutputStream fehler = new ByteArrayOutputStream();
        try (PrintStream aus = new PrintStream(ausgabe, true, StandardCharsets.UTF_8);
             PrintStream stderr = new PrintStream(fehler, true, StandardCharsets.UTF_8)) {
            int exitCode = CompletableFuture.supplyAsync(
                    () -> volltextNfcKommando.get().ausfuehren(argumente, aus, stderr)).join();
            assertThat(exitCode).as(fehler.toString(StandardCharsets.UTF_8)).isZero();
        }
        assertThat(fehler.toString(StandardCharsets.UTF_8)).isEmpty();
        volltextNfcAusgabe = ausgabe.toString(StandardCharsets.UTF_8);
    }

    private String volltextLaden(Ort ort) throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement befehl = verbindung.prepareStatement(
                     "select volltext from " + new MandantCode(ort.mandant()).schema() + ".dokument where id = ?")) {
            befehl.setObject(1, ort.id());
            try (var ergebnis = befehl.executeQuery()) {
                assertThat(ergebnis.next()).isTrue();
                return ergebnis.getString(1);
            }
        }
    }

    private List<Object> archivmetadaten(Ort ort) throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement befehl = verbindung.prepareStatement("""
                     select titel, partner_name, tags::text, status, version, geaendert, archiviert, sperre_bis, sha256_pdfa, s3_pdfa,
                         s3_version_pdfa,
                         (select count(*) from %s.dokument_datei f where f.dokument_id = d.id),
                         (select coalesce(string_agg(f.sha256, ',' order by f.rolle, f.nr), '')
                            from %s.dokument_datei f where f.dokument_id = d.id)
                     from %s.dokument d where id = ?
                     """.formatted(new MandantCode(ort.mandant()).schema(),
                             new MandantCode(ort.mandant()).schema(),
                             new MandantCode(ort.mandant()).schema()))) {
            befehl.setObject(1, ort.id());
            try (var ergebnis = befehl.executeQuery()) {
                assertThat(ergebnis.next()).isTrue();
                List<Object> werte = new ArrayList<>();
                for (int spalte = 1; spalte <= 13; spalte++) {
                    werte.add(ergebnis.getObject(spalte));
                }
                return werte;
            }
        }
    }

    @Angenommen("die Suchdokumente «{}» sind Fassungen von «{word}»")
    public void fassungenVerknuepfen(String fassungen, String hauptfassung) throws SQLException {
        Ort haupt = dokumente.get(hauptfassung);
        try (Connection verbindung = datenbank.get().getConnection()) {
            for (String name : liste(fassungen)) {
                Ort fassung = dokumente.get(name);
                assertThat(fassung.mandant()).isEqualTo(haupt.mandant());
                String schema = new MandantCode(haupt.mandant()).schema();
                try (PreparedStatement aendern = verbindung.prepareStatement(
                        "update " + schema + ".dokument set hauptfassung = false where id = ?");
                     PreparedStatement verknuepfen = verbindung.prepareStatement(
                             "insert into " + schema + ".dokument_beziehung (id, von_id, zu_id, typ, erstellt_von) "
                                     + "values (?, ?, ?, 'FASSUNG', 'synthetischer-test')")) {
                    aendern.setObject(1, fassung.id());
                    aendern.executeUpdate();
                    verknuepfen.setObject(1, UUID.randomUUID());
                    verknuepfen.setObject(2, haupt.id());
                    verknuepfen.setObject(3, fassung.id());
                    verknuepfen.executeUpdate();
                }
            }
        }
    }

    private void dokumentEinfuegen(Connection verbindung, String schema, UUID id, Map<String, String> z)
            throws SQLException {
        boolean bestaetigt = "ja".equals(z.get("bestaetigt"));
        LocalDate datum = z.get("datum") == null ? null : LocalDate.parse(z.get("datum"));
        List<String> tags = new ArrayList<>(z.get("tags") == null ? List.of() : Arrays.asList(z.get("tags").split(",")));
        tags.add(lauf);
        try (PreparedStatement befehl = verbindung.prepareStatement("insert into " + schema + ".dokument (id, art, "
                + "titel, datum, quelle, partner_id, partner_name, tags, vertraulichkeit, person_benutzer, erstellt_von, "
                + "status, bestaetigt, bestaetigt_von, geschaeftsjahr, volltext, dateiname) "
                + "values (?, ?, ?, ?, 'UPLOAD', ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)")) {
            befehl.setObject(1, id);
            befehl.setString(2, z.get("art"));
            befehl.setString(3, z.get("titel"));
            befehl.setObject(4, datum, Types.DATE);
            befehl.setObject(5, z.get("partner") == null ? null : partnerId(z.get("partner")), Types.OTHER);
            befehl.setString(6, z.get("partner"));
            befehl.setArray(7, verbindung.createArrayOf("text", tags.toArray()));
            befehl.setString(8, z.get("vertraulichkeit"));
            befehl.setString(9, z.get("person") == null ? null : Testanmeldung.sub(z.get("person")));
            befehl.setString(10, Testanmeldung.sub(z.get("erfasser")));
            befehl.setString(11, z.get("status"));
            befehl.setObject(12, bestaetigt ? OffsetDateTime.now() : null, Types.TIMESTAMP_WITH_TIMEZONE);
            befehl.setString(13, bestaetigt ? "probe" : null);
            befehl.setObject(14, datum == null ? null : datum.getYear(), Types.INTEGER);
            befehl.setString(15, z.get("text"));
            befehl.setString(16, z.get("dateiname"));
            befehl.executeUpdate();
        }
        String klassifikationen = z.get("klassifikationen");
        if (klassifikationen != null && !klassifikationen.isBlank()) {
            for (String eintrag : klassifikationen.split(",")) {
                String[] teile = eintrag.split("=", 2);
                if (teile.length != 2) {
                    throw new IllegalArgumentException("Ungültige Testklassifikation");
                }
                try (PreparedStatement befehl = verbindung.prepareStatement("insert into " + schema
                        + ".dokument_klassifikation (dokument_id, klassifikation, wert) values (?, ?, ?)")) {
                    befehl.setObject(1, id);
                    befehl.setString(2, teile[0]);
                    befehl.setString(3, teile[1]);
                    befehl.executeUpdate();
                }
            }
        }
    }

    private static void finanzEinfuegen(Connection verbindung, String schema, UUID id, Map<String, String> z)
            throws SQLException {
        try (PreparedStatement befehl = verbindung.prepareStatement("insert into " + schema + ".dokument_finanz "
                + "(dokument_id, belegnummer, richtung, betrag, waehrung) values (?, ?, ?, ?, 'CHF')")) {
            befehl.setObject(1, id);
            befehl.setString(2, z.get("belegnummer"));
            befehl.setString(3, z.get("richtung"));
            befehl.setBigDecimal(4, z.get("betrag") == null ? null : new BigDecimal(z.get("betrag")));
            befehl.executeUpdate();
        }
    }

    /** Synthetische Partner-ID aus dem Namen, damit der Filter {@code partner} den Namen auflösen kann. */
    private static UUID partnerId(String name) {
        return UUID.nameUUIDFromBytes(("partner:" + name).getBytes(StandardCharsets.UTF_8));
    }

    @Angenommen("das Log der Anwendung wird mitgeschnitten")
    public void logMitschneiden() {
        log = LogMitschnitt.starten();
    }

    @Wenn("«{word}» sucht mit:")
    public void suchenMit(String benutzer, DataTable tabelle) {
        List<String[]> parameter = new ArrayList<>();
        tabelle.asLists().forEach(z -> parameter.add(new String[] {z.get(0), z.get(1)}));
        antwort = suchen(benutzer, parameter);
    }

    @Dann("finden die Benutzer mit dem Suchbegriff «{}» diese Dokumente:")
    public void rollen(String begriff, DataTable tabelle) {
        for (Map<String, String> zeile : tabelle.asMaps()) {
            Response r = suchen(zeile.get("benutzer"), List.<String[]>of(new String[] {"q", begriff},
                    new String[] {"groesse", "100"}));
            String fall = zeile.get("benutzer") + " (" + zeile.get("grund") + ")";
            assertThat(r.statusCode()).as(fall).isEqualTo(200);
            assertThat(trefferNamen(r)).as(fall).containsExactlyInAnyOrderElementsOf(liste(zeile.get("treffer")));
            assertThat(r.jsonPath().getLong("gesamt")).as(fall).isEqualTo(Long.parseLong(zeile.get("gesamt")));
        }
    }

    @Dann("findet «{word}» mit diesen Suchbegriffen diese Dokumente:")
    public void begriffe(String benutzer, DataTable tabelle) {
        for (Map<String, String> zeile : tabelle.asMaps()) {
            Response r = suchen(benutzer, List.<String[]>of(new String[] {"q", zeile.get("suchbegriff")}));
            String fall = zeile.get("suchbegriff") + " (" + zeile.get("grund") + ")";
            assertThat(r.statusCode()).as(fall).isEqualTo(200);
            assertThat(trefferNamen(r)).as(fall).containsExactlyInAnyOrderElementsOf(liste(zeile.get("treffer")));
            assertThat(r.jsonPath().getLong("gesamt")).as(fall).isEqualTo(liste(zeile.get("treffer")).size());
        }
    }

    @Dann("findet «{word}» mit diesen Filtern diese Dokumente in dieser Reihenfolge:")
    public void filter(String benutzer, DataTable tabelle) {
        for (Map<String, String> zeile : tabelle.asMaps()) {
            List<String[]> parameter = new ArrayList<>();
            for (String paar : zeile.get("filter").split("&")) {
                String[] teile = paar.split("=", 2);
                String wert = "partner".equals(teile[0]) ? partnerId(teile[1]).toString() : teile[1];
                parameter.add(new String[] {teile[0], wert});
            }
            Response r = suchen(benutzer, parameter);
            String fall = benutzer + ": " + zeile.get("filter");
            assertThat(r.statusCode()).as(fall).isEqualTo(200);
            assertThat(trefferNamen(r)).as(fall).containsExactlyElementsOf(liste(zeile.get("treffer")));
            assertThat(r.jsonPath().getLong("gesamt")).as(fall).isEqualTo(liste(zeile.get("treffer")).size());
        }
    }

    @Dann("zeigt die Suche diese Klassifikationsfacetten:")
    public void klassifikationsfacetten(DataTable tabelle) {
        klassifikationsfacetten(antwort, tabelle);
    }

    static void klassifikationsfacetten(Response antwort, DataTable tabelle) {
        assertThat(antwort.statusCode()).isEqualTo(200);
        List<Map<String, Object>> facetten = antwort.jsonPath().getList("facetten");
        for (Map<String, String> zeile : tabelle.asMaps()) {
            Map<String, Object> klassifikation = facetten.stream()
                    .filter(f -> zeile.get("klassifikation").equals(f.get("code"))).findFirst().orElseThrow();
            assertThat(klassifikation.get("name")).isEqualTo(zeile.get("name"));
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> werte = (List<Map<String, Object>>) klassifikation.get("werte");
            Map<String, Object> wert = werte.stream()
                    .filter(w -> zeile.get("wert").equals(w.get("code"))).findFirst().orElseThrow();
            assertThat(wert.get("name")).isEqualTo(zeile.get("wertName"));
            assertThat(((Number) wert.get("anzahl")).longValue()).isEqualTo(Long.parseLong(zeile.get("anzahl")));
        }
    }

    @Dann("antwortet die Suche für «{word}» so:")
    public void eingaben(String benutzer, DataTable tabelle) {
        for (Map<String, String> zeile : tabelle.asMaps()) {
            List<String[]> parameter = new ArrayList<>();
            String[] namenListe = zeile.get("parameter").split(",");
            String[] werte = namenListe.length > 1 ? zeile.get("wert").split(",") : new String[] {zeile.get("wert")};
            for (int i = 0; i < namenListe.length; i++) {
                switch (werte[i]) {
                    case "{200 Zeichen}" -> parameter.add(new String[] {namenListe[i], "a".repeat(200)});
                    case "{201 Zeichen}" -> parameter.add(new String[] {namenListe[i], "a".repeat(201)});
                    case "{Steuerzeichen}" -> parameter.add(new String[] {namenListe[i], "Rech\u0007nung"});
                    case "{leer}" -> parameter.add(new String[] {namenListe[i], ""});
                    default -> {
                        Matcher tags = TAGS.matcher(werte[i]);
                        if (tags.matches()) {
                            // der Lauf-Tag zählt mit (suchen hängt ihn an)
                            for (int t = 1; t < Integer.parseInt(tags.group(1)); t++) {
                                parameter.add(new String[] {namenListe[i], "t" + t});
                            }
                        } else {
                            parameter.add(new String[] {namenListe[i], werte[i]});
                        }
                    }
                }
            }
            Response r = suchen(benutzer, parameter);
            String fall = zeile.get("parameter") + " = " + zeile.get("wert") + " (" + zeile.get("grund") + ")";
            int status = Integer.parseInt(zeile.get("status"));
            assertThat(r.statusCode()).as(fall).isEqualTo(status);
            if (status == 400) {
                assertThat(ProblemDetails.pruefen(r, 400)).as(fall).isEqualTo("ANFRAGE_UNGUELTIG");
                if (werte[0].length() >= 6) {
                    assertThat(r.asString()).as(fall).doesNotContain(werte[0]);
                }
            } else {
                assertThat(r.jsonPath().getList("treffer")).as(fall).isNotNull();
            }
        }
    }

    @Dann("antwortet die Suche ohne Anmeldung mit {int}")
    public void ohneAnmeldung(int status) {
        given().queryParam("q", "Rechnung").when().get("/api/v1/dokumente").then().statusCode(status);
    }

    @Dann("antwortet die Suche mit Status {int} und Fehlercode «{word}»")
    public void statusUndFehlercode(int status, String fehlercode) {
        assertThat(ProblemDetails.pruefen(antwort, status)).isEqualTo(fehlercode);
    }

    @Dann("ist die Gesamtzahl {int}")
    public void gesamt(int gesamt) {
        assertThat(antwort.statusCode()).isEqualTo(200);
        assertThat(antwort.jsonPath().getLong("gesamt")).isEqualTo(gesamt);
    }

    @Und("die Seite enthält {int} Treffer")
    public void seite(int anzahl) {
        assertThat(antwort.jsonPath().getList("treffer")).hasSize(anzahl);
    }

    @Dann("lauten die Treffer der Reihe nach «{}»")
    public void reihenfolge(String erwartet) {
        assertThat(antwort.statusCode()).isEqualTo(200);
        assertThat(trefferNamen(antwort)).containsExactlyElementsOf(liste(erwartet));
    }

    @Dann("ist der erste Treffer «{word}»")
    public void ersterTreffer(String name) {
        assertThat(antwort.statusCode()).isEqualTo(200);
        assertThat(trefferNamen(antwort)).first().isEqualTo(name);
        assertThat(antwort.jsonPath().getString("treffer[0].belegnummer")).isNotNull();
    }

    @Und("die Treffer enthalten «{word}» nicht")
    public void enthaeltNicht(String name) {
        assertThat(trefferNamen(antwort)).doesNotContain(name);
        assertThat(antwort.jsonPath().getList("treffer.id", String.class))
                .doesNotContain(dokumente.get(name).id().toString());
    }

    @Dann("zeigt der Auszug von «{word}» «{}» hervorgehoben")
    public void auszug(String name, String begriff) {
        List<Map<String, Object>> teile = auszugVon(name);
        assertThat(teile).anySatisfy(t -> {
            assertThat(t.get("treffer")).isEqualTo(true);
            assertThat((String) t.get("text")).isEqualToIgnoringCase(begriff);
        });
        String text = String.join("", teile.stream().map(t -> (String) t.get("text")).toList());
        assertThat(text).doesNotContain("\u0002", "\u0003", "\u001f", "<b>");
    }

    /** Req 14.9: eigenes Feld {@code dateiname}; der Titel bleibt leer und wird nie aus dem Namen gebildet. */
    @Dann("liefert der Treffer «{word}» den Dateinamen «{}» und keinen Titel")
    public void trefferDateiname(String name, String dateiname) {
        assertThat(antwort.statusCode()).isEqualTo(200);
        List<Map<String, Object>> treffer = antwort.jsonPath().getList("treffer");
        String id = dokumente.get(name).id().toString();
        Map<String, Object> eintrag = treffer.stream().filter(t -> id.equals(t.get("id"))).findFirst().orElseThrow();
        assertThat(eintrag.get("dateiname")).isEqualTo(dateiname);
        assertThat(eintrag.get("titel")).isNull();
    }

    @Dann("ist der Auszug von «{word}» leer")
    public void auszugLeer(String name) {
        assertThat(auszugVon(name)).isEmpty();
    }

    @Dann("enthält das Log «{}» nicht")
    public void logOhne(String begriff) {
        assertThat(log.volltext()).doesNotContainIgnoringCase(begriff);
    }

    private List<Map<String, Object>> auszugVon(String name) {
        assertThat(antwort.statusCode()).isEqualTo(200);
        List<Map<String, Object>> treffer = antwort.jsonPath().getList("treffer");
        String id = dokumente.get(name).id().toString();
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> auszug = treffer.stream().filter(t -> id.equals(t.get("id"))).findFirst()
                .map(t -> (List<Map<String, Object>>) t.get("auszug")).orElseThrow();
        return auszug;
    }

    private Response suchen(String benutzer, List<String[]> parameter) {
        RequestSpecification anfrage = given().auth().oauth2(Testanmeldung.token(benutzer)).urlEncodingEnabled(true);
        Map<String, List<String>> werte = new LinkedHashMap<>();
        parameter.forEach(p -> werte.computeIfAbsent(p[0], k -> new ArrayList<>()).add(p[1]));
        werte.computeIfAbsent("tag", k -> new ArrayList<>()).add(lauf);
        werte.forEach((name, liste) -> anfrage.queryParam(name, liste));
        return anfrage.when().get("/api/v1/dokumente");
    }

    private List<String> trefferNamen(Response r) {
        return r.jsonPath().getList("treffer.id", String.class).stream()
                .map(id -> namen.getOrDefault(UUID.fromString(id), "fremd:" + id)).toList();
    }

    private static List<String> liste(String text) {
        return text == null ? List.of() : Arrays.stream(text.split(",")).map(String::trim).toList();
    }
}
