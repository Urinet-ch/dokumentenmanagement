package ch.urinet.archiv.sicherheit;

import ch.urinet.archiv.ablage.TestAblage;
import ch.urinet.archiv.ablage.application.AblagePort;
import ch.urinet.archiv.ablage.domain.AbgelegteDatei;
import ch.urinet.archiv.ablage.domain.DateiSchluessel;
import ch.urinet.archiv.dokument.Testdokumente;
import ch.urinet.archiv.gemeinsam.Testanmeldung;
import ch.urinet.archiv.integration.RohClient;
import ch.urinet.archiv.sicherheit.application.ApiTokenPruefGrenzen;
import ch.urinet.archiv.sicherheit.application.LeseTokenGrenzen;
import ch.urinet.archiv.sicherheit.application.LeseTokenVerweigerungsgrenze;
import ch.urinet.archiv.sicherheit.domain.ApiToken;
import ch.urinet.archiv.mandant.domain.MandantCode;
import io.agroal.api.AgroalDataSource;
import io.cucumber.datatable.DataTable;
import io.cucumber.java.After;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.restassured.RestAssured;
import io.cucumber.java.de.Angenommen;
import io.cucumber.java.de.Dann;
import io.cucumber.java.de.Wenn;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import org.junit.jupiter.api.function.Executable;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.SocketException;
import java.security.SecureRandom;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertAll;

/**
 * Schritte zu Spec 15, Aufgaben 50.1–50.5 und 55.3: Ein Lese-Token erreicht nur Suche, Metadaten, Datei und
 * Dokumentarten mit {@code GET}, mit der Sicht der Rolle {@code inhaber} im Mandanten des Tokens, ohne verworfene
 * Dokumente, und erhält Dateien immer als Stream; jede Suche steht als {@code SUCHEN} im Protokoll, und Anfragen,
 * Suchen und Streams sind je Token begrenzt. Dokumente und Dateien sind synthetisch (Datei-Inhalt «PDF/A Name» usw.),
 * tragen einen eigenen Lauf-Tag und werden nach dem Szenario gelöscht; die Tokens räumt {@link LeseTokenTestbestand}
 * auf, offene Streams und geänderte Prüfgrenzen setzt {@link #aufraeumen()} zurück.
 */
public class LesezugriffSchritte {

    private static final int JAHR = 2026;
    private static final String DOKUMENTE = "/api/v1/dokumente";
    private static final String DOKUMENTARTEN = "/api/v1/dokumentarten";
    private static final String KONTAKTE = "/api/v1/kontakte";
    private static final String KONTAKTE_TREFFER = KONTAKTE + "/treffer";
    private static final Pattern PLATZHALTER = Pattern.compile("\\{\\s*([A-Za-z]+)\\s*(:([^{}]|\\{[^{}]*})*)?}");

    private record Ort(String mandant, UUID id) {
    }

    @Inject
    Instance<AgroalDataSource> datenbank;

    @Inject
    AblagePort ablage;

    @Inject
    LeseTokenTestbestand tokens;

    @Inject
    LeseTokenGrenzen grenzen;

    @Inject
    LeseTokenVerweigerungsgrenze verweigerungsgrenze;

    @Inject
    ApiTokenPruefGrenzen pruefGrenzen;

    @Inject
    MeterRegistry registry;

    private final List<RohClient> offeneStreams = new ArrayList<>();
    private final Map<RohClient, Integer> streamBereitsGelesen = new HashMap<>();
    private RohClient.Kopf streamKopf;
    private String streamText;
    private Response ablehnung;
    private int ablehnungNr;
    private int erfolgreich;
    private ApiTokenPruefGrenzen.Einstellung pruefGrenzenVorher;
    private final List<Response> abgelehnt = new ArrayList<>();
    private final List<Response> versuche = new ArrayList<>();
    private final List<String> gesendet = new ArrayList<>();
    private Object[] vorher;
    private ch.urinet.archiv.gemeinsam.LogMitschnitt mitschnitt;

    private final String lauf = "lese" + UUID.randomUUID().toString().replace("-", "").substring(0, 16);
    private final Map<String, Ort> dokumente = new LinkedHashMap<>();
    private final Map<String, Long> protokollStand = new HashMap<>();
    private Response antwort;
    private Response leseTokenListe;
    private String letzteAnfrage;

    /**
     * Läuft nach den übrigen Hooks (Cucumber: höhere {@code order} zuerst, Standard 10000): Das Widerrufen der Tokens
     * schreibt ins Zugriffsprotokoll und braucht darum einen zuvor entfernten Fehler-Trigger
     * ({@code ZugriffProtokollSchritte}).
     */
    @After(order = 5000)
    public void aufraeumen() {
        offeneStreams.forEach(RohClient::close);
        offeneStreams.clear();
        Map<String, List<UUID>> jeMandant = new HashMap<>();
        dokumente.values().forEach(o -> jeMandant.computeIfAbsent(o.mandant(), m -> new ArrayList<>()).add(o.id()));
        try {
            assertAll("Lesezugriff zurücksetzen",
                    () -> tokens.aufraeumen(),
                    () -> assertAll("Dokumente entfernen", jeMandant.entrySet().stream().<Executable>map(e -> () ->
                            assertAll("Mandant zurücksetzen",
                                    () -> steuerMarkierungenLoeschen(e.getKey(), e.getValue()),
                                    () -> Testdokumente.loeschen(datenbank.get(), e.getKey(), e.getValue()),
                                    () -> assertAll("Dateien entfernen", e.getValue().stream().<Executable>map(
                                            id -> () -> TestAblage.loeschen(e.getKey(), "eingang/" + JAHR + "/" + id
                                                    + "/", k -> true)))))));
        } finally {
            dokumente.clear();
            verweigerungsgrenze.zuruecksetzen();
        }
    }

    @Angenommen("für «{word}» gibt es das Lese-Token «{word}»")
    public void leseToken(String mandant, String name) {
        tokens.leseTokenAnlegen(mandant, name);
    }

    @Angenommen("für «{word}» gibt es zum Vergleich das Token «{word}» mit Scope «{word}»")
    public void anderesToken(String mandant, String name, String scope) {
        tokens.tokenAnlegen(mandant, name, scope);
    }

    @Angenommen("im Mandanten «{word}» liegen für das Lese-Token diese Dokumente:")
    public void dokumenteAnlegen(String mandant, DataTable tabelle) throws SQLException {
        protokollStand.putIfAbsent(mandant, protokollStand(mandant));
        String schema = new MandantCode(mandant).schema();
        for (Map<String, String> z : tabelle.asMaps()) {
            UUID id = UUID.randomUUID();
            boolean bestaetigt = "ja".equals(z.get("bestaetigt"));
            String name = z.get("name");
            ausfuehren("insert into " + schema + ".dokument (id, art, titel, quelle, tags, vertraulichkeit, "
                            + "person_benutzer, erstellt_von, status, bestaetigt, bestaetigt_von, volltext, dateiname) "
                            + "values (?, ?, ?, 'UPLOAD', ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                    id, null, name, new String[] {lauf}, z.get("vertraulichkeit"),
                    z.get("person") == null ? null : Testanmeldung.sub(z.get("person")),
                    Testanmeldung.sub(z.get("erfasser")), z.get("status"),
                    bestaetigt ? OffsetDateTime.now() : null, bestaetigt ? "probe" : null,
                    "Probebeleg " + name, name.toLowerCase() + ".pdf");
            dokumente.put(name, new Ort(mandant, id));
            String dateien = z.get("dateien");
            if (dateien != null) {
                for (String variante : dateien.split(",")) {
                    datei(mandant, id, name, variante.trim());
                }
            }
        }
    }

    @Angenommen("«{word}» hat eine synthetische Steuermarkierung einer besonders schützenswerten Kategorie")
    public void steuerMarkierung(String name) throws SQLException {
        Ort ort = dokumente.get(name);
        String s = new MandantCode(ort.mandant()).schema();
        UUID markierung = UUID.randomUUID();
        ausfuehren("insert into " + s + ".steuer_markierung (id, dokument_id, erstellt_von, erstellt_am) "
                + "values (?, ?, ?, now())", markierung, ort.id(), Testanmeldung.sub("inhaber-urinet"));
        ausfuehren("insert into " + s + ".steuer_markierung_version (markierung_id, version, steuerjahr, "
                + "kategorie_code, kategorie_name, kategorie_bereich, status, status_vorher, betrag_uebernommen, "
                + "waehrung, betrag_quelle, teilbetrag, begruendung, konfigurationsversion, geaendert_von, zeit_utc) "
                + "values (?, 1, ?, 'PRIVAT_GESUNDHEIT_PROBE', 'Gesundheit (synthetisch)', 'PRIVAT', 'BESTAETIGT', "
                + "null, 0, 'CHF', 'DOKUMENT', false, null, 'synthetischer-test', ?, now())",
                markierung, JAHR, Testanmeldung.sub("inhaber-urinet"));
    }

    @Angenommen("«{word}» hat ein synthetisches Original Nr. 2 mit Endung «{}» und Typ «{}»")
    public void weiteresOriginal(String name, String endung, String mime) throws SQLException {
        Ort ort = dokumente.get(name);
        AbgelegteDatei datei = ablegen(ort.mandant(), DateiSchluessel.original(JAHR, ort.id(), 2, endung),
                "Weiteres Original " + name);
        ausfuehren("insert into " + new MandantCode(ort.mandant()).schema()
                        + ".dokument_datei (dokument_id, nr, rolle, sha256, s3_schluessel, s3_version, mime, groesse) "
                        + "values (?, 2, 'ORIGINAL', ?, ?, ?, ?, ?)",
                ort.id(), datei.sha256(), datei.schluessel(), datei.versionId(), mime.isEmpty() ? null : mime,
                datei.groesse());
    }

    @Wenn("der Benutzer «{word}» die Datei von «{word}» als JSON verlangt")
    public void benutzerDateiAlsJson(String benutzer, String name) {
        antwort = given().auth().oauth2(Testanmeldung.token(benutzer)).redirects().follow(false)
                .accept("application/json").when().get(DOKUMENTE + "/" + id(name) + "/datei");
    }

    @Dann("erhält der Benutzer die Download-Adresse als JSON")
    public void benutzerErhaeltAdresse() {
        assertThat(antwort.statusCode()).isEqualTo(200);
        assertThat(antwort.contentType()).startsWith("application/json");
        assertThat(antwort.header("Location")).isNull();
        assertThat(antwort.header("Cache-Control")).contains("no-store");
        assertThat(antwort.jsonPath().getString("url")).isNotBlank();
        assertThat(antwort.jsonPath().getString("gueltigBis")).isNotBlank();
    }

    @Wenn("das Lese-Token «{word}» die Dokumente sucht mit «{}»")
    public void tokenSucht(String token, String anfrage) {
        letzteAnfrage = anfrage;
        antwort = suchen(mitToken(token), anfrage);
    }

    @Wenn("das Lese-Token «{word}» die Kontakte mit Suche «{}» sucht")
    public void tokenKontakteSucht(String token, String text) {
        letzteAnfrage = "suche=" + text;
        antwort = mitToken(token).queryParam("suche", text).when().get(KONTAKTE_TREFFER);
    }

    @Wenn("das Lese-Token «{word}» die Kontakte ohne Suchtext liest")
    public void tokenKontakteOhneSuchtext(String token) {
        antwort = mitToken(token).when().get(KONTAKTE_TREFFER);
    }

    @Wenn("das Lese-Token «{word}» mit Suche «{}» und q-Parameter «{}» die Kontakte abfragt")
    public void tokenKontakteMitUnerlaubtemParameter(String token, String text, String q) {
        antwort = mitToken(token).queryParam("suche", text).queryParam("q", q).when().get(KONTAKTE_TREFFER);
    }

    @Wenn("das Lese-Token «{word}» die Kontakte sucht, bis eine Anfrage abgelehnt wird")
    public void tokenKontakteBisAbgelehnt(String token) {
        bisAbgelehnt(() -> mitToken(token).queryParam("suche", "Lese-Partner").when().get(KONTAKTE_TREFFER));
    }

    @Wenn("«{word}» die Kontakte mit Suche «{}» sucht")
    public void benutzerKontakteSucht(String benutzer, String text) {
        antwort = given().auth().oauth2(Testanmeldung.token(benutzer)).queryParam("suche", text)
                .when().get(KONTAKTE_TREFFER);
    }

    @Dann("findet die Kontaktabfrage genau «{}»")
    public void kontaktTreffer(String namen) {
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(200);
        List<String> erwartet = namen.isBlank() ? List.of() : List.of(namen.split(",\\s*"));
        assertThat(antwort.jsonPath().<String>getList("name")).containsExactlyInAnyOrderElementsOf(erwartet);
    }

    @Dann("enthält jeder Kontakt nur die freigegebenen Felder")
    public void kontaktFeldbeschraenkung() {
        List<Map<String, Object>> treffer = antwort.jsonPath().getList("");
        assertThat(treffer).isNotEmpty();
        treffer.forEach(kontakt -> assertThat(kontakt).containsOnlyKeys(
                "id", "name", "vorname", "uid", "ort", "kategorie"));
    }

    @Dann("enthält die Kontaktantwort weder E-Mail noch IBAN noch Adresse")
    public void kontaktAntwortOhnePrivateAngaben() {
        assertThat(antwort.asString()).doesNotContain(
                "kontakt-lese-private@example.invalid", "CH930076201162852957", "Synthetische Privatstrasse 1");
    }

    @Dann("antwortet die Kontaktabfrage mit Status {int} und Fehlercode «{word}»")
    public void kontaktFehler(int status, String fehlercode) {
        assertThat(ProblemDetails.pruefen(antwort, status)).isEqualTo(fehlercode);
    }

    @Dann("ist die Kontaktabfrage auf höchstens 25 Treffer begrenzt")
    public void kontaktTrefferBegrenzt() {
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(200);
        assertThat(antwort.jsonPath().<List<String>>getList("name")).hasSize(25);
    }

    @Dann("steht für das Lese-Token «{word}» in «{word}» genau eine Kontaktsuche im Protokoll")
    public void kontaktSuchprotokoll(String token, String mandant) throws SQLException {
        assertThat(protokollZaehlen(mandant, "aktion = 'SUCHEN' and benutzer = ? "
                + "and details ->> 'modus' = 'kontakte'", tokens.principal(token))).isEqualTo(1);
        try (Connection verbindung = datenbank.get().getConnection(); PreparedStatement abfrage =
                verbindung.prepareStatement("select rolle, dokument_id, details::text from "
                        + new MandantCode(mandant).schema() + ".zugriff_protokoll where aktion = 'SUCHEN' "
                        + "and benutzer = ? order by id desc limit 1")) {
            abfrage.setString(1, tokens.principal(token));
            try (ResultSet zeile = abfrage.executeQuery()) {
                assertThat(zeile.next()).isTrue();
                assertThat(zeile.getString(1)).isNull();
                assertThat(zeile.getObject(2)).isNull();
                Map<String, Object> details = io.restassured.path.json.JsonPath.from(zeile.getString(3)).getMap("");
                assertThat(details).containsOnlyKeys("modus", "seite", "treffer")
                        .containsEntry("modus", "kontakte").containsEntry("seite", 0)
                        .containsEntry("treffer", 1);
                assertThat(zeile.getString(3)).doesNotContain("Lese-Partner", "kontakt-lese-private");
            }
        }
    }

    @Wenn("das Lese-Token «{word}» mit Tailnet-Login «{}» «{word}» abruft")
    public void tailnetAbrufeMitLogin(String token, String login, String name) {
        tailnetAbrufe(token, name, List.of(login));
    }

    @Wenn("das Lese-Token «{word}» ohne Tailnet-Login «{word}» abruft")
    public void tailnetAbrufeOhneLogin(String token, String name) {
        tailnetAbrufe(token, name, List.of());
    }

    @Wenn("das Lese-Token «{word}» mit mehrdeutigem Tailnet-Login «{word}» abruft")
    public void tailnetAbrufeMitMehrdeutigemLogin(String token, String name) {
        tailnetAbrufe(token, name, List.of("eins", "zwei"));
    }

    @Wenn("das Lese-Token «{word}» mit Login ohne Zugangsweg die Dokumentarten liest")
    public void tailnetLoginOhneWeg(String token) {
        antwort = tokenAnfrage(token).header("Tailscale-User-Login", "probe@example.invalid").get(DOKUMENTARTEN);
        assertThat(antwort.statusCode()).isEqualTo(401);
    }

    @Dann("steht die Ablehnung des Lese-Tokens «{word}» in «{word}» ohne Tailnet-Login im Protokoll")
    public void ablehnungOhneTailnetLogin(String token, String mandant) throws SQLException {
        assertThat(protokollZaehlen(mandant, "benutzer = ? and aktion = 'VERWEIGERT' "
                + "and details ->> 'fehlercode' = 'ZUGANGSWEG' and details ->> 'tailnetLogin' is null",
                tokens.principal(token))).isEqualTo(1);
    }

    private void tailnetAbrufe(String token, String name, List<String> logins) {
        RequestSpecification suche = mitToken(token);
        RequestSpecification metadaten = mitToken(token);
        RequestSpecification datei = mitToken(token);
        for (String login : logins) {
            suche.header("Tailscale-User-Login", login);
            metadaten.header("Tailscale-User-Login", login);
            datei.header("Tailscale-User-Login", login);
        }
        assertThat(suchen(suche, "").statusCode()).isEqualTo(200);
        assertThat(metadaten.get(DOKUMENTE + "/" + dokumente.get(name).id()).statusCode()).isEqualTo(200);
        assertThat(datei.get(DOKUMENTE + "/" + dokumente.get(name).id() + "/datei?variante=pdfa&ansicht=download")
                .statusCode()).isEqualTo(200);
    }

    @Dann("stehen die Tailnet-Abrufe des Lese-Tokens «{word}» in «{word}» mit Login «{}» im Protokoll")
    public void tailnetProtokollMitLogin(String token, String mandant, String login) throws SQLException {
        for (String aktion : List.of("SUCHEN", "ANZEIGEN", "HERUNTERLADEN")) {
            assertThat(protokollZaehlen(mandant, "benutzer = ? and aktion = ? and details ->> 'tailnetLogin' = ?",
                    tokens.principal(token), aktion, login)).isEqualTo(1);
        }
    }

    @Dann("stehen die Tailnet-Abrufe des Lese-Tokens «{word}» in «{word}» auch ohne Login im Protokoll")
    public void tailnetProtokollOhneLogin(String token, String mandant) throws SQLException {
        for (String aktion : List.of("SUCHEN", "ANZEIGEN", "HERUNTERLADEN")) {
            assertThat(protokollZaehlen(mandant, "benutzer = ? and aktion = ? and details ->> 'tailnetLogin' is null",
                    tokens.principal(token), aktion)).isEqualTo(1);
        }
    }

    @Wenn("das Lese-Token «{word}» die Dokumente sucht, mit Mandant «{word}» in Kopfzeile und Parameter")
    public void tokenSuchtMitFremdemMandant(String token, String mandant) {
        letzteAnfrage = "";
        antwort = suchen(mitToken(token).header("X-Mandant", mandant).queryParam("mandant", mandant), "");
    }

    @Dann("findet die Suche genau «{}»")
    public void findet(String namen) {
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(200);
        List<String> erwartet = namen.isBlank() ? List.of() : List.of(namen.split(",\\s*"));
        assertThat(antwort.jsonPath().<String>getList("treffer.titel")).containsExactlyInAnyOrderElementsOf(erwartet);
        assertThat(antwort.jsonPath().getLong("gesamt")).isEqualTo(erwartet.size());
    }

    @Dann("zeigt die Suche den Status «{word}» für «{word}»")
    public void status(String status, String name) {
        assertThat(antwort.jsonPath().<String>getList("treffer.findAll { it.titel == '" + name + "' }.status"))
                .containsExactly(status);
    }

    @Dann("liefert die Suche dem Lese-Token dieselbe Antwort wie «{word}»")
    public void gleicheSuche(String benutzer) {
        Response vergleich = suchen(given().auth().oauth2(Testanmeldung.token(benutzer)), letzteAnfrage);
        assertThat(vergleich.statusCode()).isEqualTo(200);
        assertThat(antwort.jsonPath().getMap("")).isEqualTo(vergleich.jsonPath().getMap(""));
    }

    @Wenn("das Lese-Token «{word}» die Metadaten von «{word}» liest")
    public void metadaten(String token, String name) {
        antwort = mitToken(token).when().get(DOKUMENTE + "/" + id(name));
    }

    @Dann("sind die Metadaten von «{word}» für das Lese-Token gleich wie für «{word}»")
    public void gleicheMetadaten(String name, String benutzer) {
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(200);
        Response vergleich = given().auth().oauth2(Testanmeldung.token(benutzer)).when()
                .get(DOKUMENTE + "/" + id(name));
        assertThat(vergleich.statusCode()).isEqualTo(200);
        assertThat(antwort.jsonPath().getMap("")).isEqualTo(vergleich.jsonPath().getMap(""));
        assertThat(antwort.header("ETag")).isEqualTo(vergleich.header("ETag"));
    }

    @Dann("antwortet das Archiv dem Lese-Token «{word}» für «{word}», «{word}», eine unbekannte und eine ungültige ID gleich mit 404")
    public void ununterscheidbar(String token, String erstes, String zweites) {
        List<String> pfade = List.of(DOKUMENTE + "/" + id(erstes), DOKUMENTE + "/" + id(zweites),
                DOKUMENTE + "/" + UUID.randomUUID(), DOKUMENTE + "/keine-uuid",
                DOKUMENTE + "/" + id(erstes) + "/datei", DOKUMENTE + "/" + id(zweites) + "/datei",
                DOKUMENTE + "/" + UUID.randomUUID() + "/datei");
        List<Map<String, Object>> antworten = new ArrayList<>();
        for (String pfad : pfade) {
            Response r = mitToken(token).redirects().follow(false).when().get(pfad);
            assertThat(ProblemDetails.pruefen(r, 404)).as(pfad).isEqualTo("NICHT_GEFUNDEN");
            assertThat(r.header("Location")).as(pfad).isNull();
            Map<String, Object> inhalt = new HashMap<>(r.jsonPath().getMap(""));
            inhalt.remove("instance");
            antworten.add(inhalt);
        }
        assertThat(antworten).as("fremd, verworfen, unbekannt und ungültig sind nicht unterscheidbar")
                .allSatisfy(a -> assertThat(a).isEqualTo(antworten.getFirst()));
    }

    @Wenn("das Lese-Token «{word}» die Datei von «{word}» mit «{}» holt")
    public void datei(String token, String name, String anfrage) {
        RequestSpecification spez = mitToken(token).redirects().follow(false);
        parameter(spez, anfrage);
        antwort = spez.when().get(DOKUMENTE + "/" + id(name) + "/datei");
    }

    /** Wie das Werkzeug tools/archiv_lesen.py: Lese-Token, Zugangsweg tailnet und ein ausdrückliches Accept. */
    @Wenn("das Lese-Token «{word}» mit Accept «{}» die Datei von «{word}» mit «{}» holt")
    public void dateiMitAccept(String token, String accept, String name, String anfrage) {
        RequestSpecification spez = mitToken(token).redirects().follow(false).accept(accept);
        parameter(spez, anfrage);
        antwort = spez.when().get(DOKUMENTE + "/" + id(name) + "/datei");
    }

    /**
     * Vertrag mit tools/archiv_lesen.py: Accept, Parameter und User-Agent von «holen» stammen aus dem Quelltext des
     * Werkzeugs, damit eine Änderung dort ohne passendes Backend hier rot wird.
     */
    @Wenn("das Lese-Token «{word}» die Datei von «{word}» wie das Werkzeug archiv_lesen.py holt")
    public void dateiWieWerkzeug(String token, String name) throws IOException {
        String quelle = Files.readString(werkzeug(), StandardCharsets.UTF_8);
        Matcher holen = Pattern.compile("/datei\", token,\\s*\\[\\(\"variante\", variante\\), "
                + "\\(\"ansicht\", \"(\\w+)\"\\)\\], accept=\"([^\"]+)\"\\)").matcher(quelle);
        Matcher agent = Pattern.compile("\"User-Agent\": \"([^\"]+)\"").matcher(quelle);
        assertThat(holen.find()).as("Aufruf von /datei in tools/archiv_lesen.py").isTrue();
        assertThat(agent.find()).as("User-Agent in tools/archiv_lesen.py").isTrue();
        antwort = mitToken(token).redirects().follow(false).accept(holen.group(2))
                .header("User-Agent", agent.group(1))
                .queryParam("variante", "pdfa").queryParam("ansicht", holen.group(1))
                .when().get(DOKUMENTE + "/" + id(name) + "/datei");
    }

    private static Path werkzeug() {
        for (Path kandidat : List.of(Path.of("..", "tools", "archiv_lesen.py"), Path.of("tools", "archiv_lesen.py"))) {
            if (Files.isRegularFile(kandidat)) {
                return kandidat;
            }
        }
        throw new IllegalStateException("tools/archiv_lesen.py nicht gefunden");
    }

    @Dann("hat die Datei-Antwort den Typ «{}»")
    public void typ(String typ) {
        assertThat(antwort.contentType().split(";")[0]).isEqualTo(typ);
    }

    @Wenn("das Lese-Token «{word}» die Datei von «{word}» als JSON verlangt")
    public void dateiAlsJson(String token, String name) {
        antwort = mitToken(token).redirects().follow(false).accept("application/json").when()
                .get(DOKUMENTE + "/" + id(name) + "/datei");
    }

    @Dann("erhält das Lese-Token den Datei-Stream «{}» ohne Object-Storage-Adresse")
    public void stream(String inhalt) {
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(200);
        assertThat(antwort.header("Location")).isNull();
        assertThat(antwort.header("Cache-Control")).contains("private", "no-store");
        assertThat(antwort.header("Content-Disposition")).startsWith("attachment");
        assertThat(antwort.header("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(antwort.contentType()).doesNotStartWith("application/json");
        assertThat(antwort.asString()).isEqualTo(inhalt).doesNotContain("X-Amz-");
    }

    @Dann("antwortet das Archiv dem Lese-Token mit Status {int} und Fehlercode «{word}»")
    public void fehler(int status, String code) {
        assertThat(ProblemDetails.pruefen(antwort, status)).isEqualTo(code);
        assertThat(antwort.header("Location")).isNull();
        for (String wert : tokens.werte()) {
            assertThat(antwort.asString()).doesNotContain(wert);
        }
    }

    @Dann("enthält die Antwort keine Angaben zum Zugangsweg")
    public void antwortOhneZugangswegDetails() {
        assertThat(antwort.jsonPath().getMap("")).containsOnlyKeys(
                "type", "title", "status", "detail", "instance", "fehlercode");
        assertThat(antwort.jsonPath().getString("detail")).doesNotContain("tailnet", "Zugangsweg");
    }

    @Wenn("das Lese-Token «{word}» widerrufen wird")
    public void widerrufen(String token) {
        tokens.widerrufen(token);
    }

    @Wenn("das Ablaufdatum des Lese-Tokens «{word}» vorbei ist")
    public void abgelaufen(String token) throws SQLException {
        ausfuehren("update public.api_client set gueltig_bis = now() - interval '1 second' where id = ?",
                tokens.id(token));
    }

    @Dann("hat das Zugriffsprotokoll von «{word}» für das Lese-Token «{word}» {int} Eintrag\\/Einträge «{word}» für «{word}»")
    public void protokoll(String mandant, String token, int anzahl, String aktion, String name) throws SQLException {
        assertThat(protokollZaehlen(mandant, "aktion = ? and benutzer = ? and dokument_id = ?", aktion,
                tokens.principal(token), id(name))).isEqualTo(anzahl);
    }

    @Dann("ist jeder Eintrag des Lese-Tokens «{word}» im Zugriffsprotokoll von «{word}» ohne Rolle und mit IP-Spalte")
    public void protokollOhneRolle(String token, String mandant) throws SQLException {
        assertThat(protokollZaehlen(mandant, "benutzer = ?", tokens.principal(token))).isPositive();
        assertThat(protokollZaehlen(mandant, "benutzer = ? and rolle is not null", tokens.principal(token)))
                .isZero();
    }

    @Dann("sind die Anzeige- und Datei-Einträge des Lese-Tokens «{word}» in «{word}» mit Adresse «{}» protokolliert")
    public void protokollMitAdresse(String token, String mandant, String adresse) throws SQLException {
        List<String> aktionen = new ArrayList<>();
        List<String> ips = new ArrayList<>();
        try (Connection verbindung = datenbank.get().getConnection(); PreparedStatement abfrage =
                verbindung.prepareStatement("select aktion, host(ip) as ip from "
                        + new MandantCode(mandant).schema()
                        + ".zugriff_protokoll where benutzer = ? and aktion in ('ANZEIGEN', 'HERUNTERLADEN') "
                        + "and dokument_id is not null")) {
            abfrage.setString(1, tokens.principal(token));
            try (ResultSet zeilen = abfrage.executeQuery()) {
                while (zeilen.next()) {
                    aktionen.add(zeilen.getString("aktion"));
                    ips.add(zeilen.getString("ip"));
                }
            }
        }
        assertThat(aktionen).containsExactlyInAnyOrder("ANZEIGEN", "HERUNTERLADEN");
        assertThat(ips).containsExactly(adresse, adresse);
    }

    @Wenn("das Lese-Token «{word}» die Dokumentarten liest")
    public void dokumentarten(String token) {
        antwort = mitToken(token).when().get(DOKUMENTARTEN);
    }

    @Wenn("«{word}» die Lese-Tokens auflistet")
    public void leseTokensAuflisten(String benutzer) {
        leseTokenListe = given().auth().oauth2(Testanmeldung.token(benutzer)).when().get("/api/v1/api-tokens");
    }

    @Dann("enthält die Verwaltungsliste das Lese-Token «{word}» mit Halter, Ablauf und letzter Verwendung")
    public void leseTokenListeMitLetzterVerwendung(String name) {
        assertThat(leseTokenListe.statusCode()).isEqualTo(200);
        List<Map<String, Object>> eintraege = leseTokenListe.jsonPath().getList("");
        assertThat(eintraege).filteredOn(e -> tokens.id(name).equals(e.get("id"))).singleElement()
                .satisfies(e -> {
                    assertThat(e).containsEntry("scope", "lesen");
                    assertThat(e.get("halter")).isNotNull();
                    assertThat(e.get("gueltigBis")).isNotNull();
                    assertThat(e.get("zuletzt")).isNotNull();
                });
    }

    @Wenn("das Lese-Token «{word}» die Dokumentarten mit Herkunft «{}» liest")
    public void dokumentartenMitHerkunft(String token, String herkunft) {
        antwort = mitToken(token).redirects().follow(false).header("Origin", herkunft)
                .when().get(DOKUMENTARTEN);
    }

    @Dann("erhält die Anfrage eine direkte Antwort ohne Zusatzfreigabe")
    public void direkteAntwortOhneZusatzfreigabe() {
        assertThat(antwort.statusCode()).isEqualTo(200);
        assertThat(antwort.header("Location")).isNull();
        assertThat(antwort.header("Access-Control-Allow-Origin")).isNull();
        assertThat(antwort.header("Access-Control-Allow-Credentials")).isNull();
        assertThat(antwort.header("Access-Control-Allow-Methods")).isNull();
        assertThat(antwort.header("Access-Control-Allow-Headers")).isNull();
    }

    @Wenn("das Lese-Token «{word}» die Dokumentarten ohne Zugangsweg liest")
    public void dokumentartenOhneZugangsweg(String token) {
        antwort = tokenAnfrage(token).when().get(DOKUMENTARTEN);
    }

    @Wenn("das Lese-Token «{word}» die Dokumentarten mit Zugangsweg «{}» liest")
    public void dokumentartenMitZugangsweg(String token, String zugangsweg) {
        antwort = tokenAnfrage(token).header("X-Archiv-Zugangsweg", zugangsweg).when().get(DOKUMENTARTEN);
    }

    @Wenn("das Lese-Token «{word}» die Dokumentarten mit zweifachem Zugangsweg liest")
    public void dokumentartenMitZweifachemZugangsweg(String token) {
        antwort = tokenAnfrage(token).header("X-Archiv-Zugangsweg", "tailnet")
                .header("X-Archiv-Zugangsweg", "tailnet").when().get(DOKUMENTARTEN);
    }

    @Wenn("das Lese-Token «{word}» den Pfad «{}» mit Zugangsweg «{}» liest")
    public void pfadMitZugangsweg(String token, String pfad, String zugangsweg) {
        antwort = tokenAnfrage(token).header("X-Archiv-Zugangsweg", zugangsweg).when().get(pfad);
    }

    @Wenn("das Lese-Token «{word}» den Pfad «{}» ohne Zugangsweg liest")
    public void pfadOhneZugangsweg(String token, String pfad) {
        antwort = tokenAnfrage(token).when().get(pfad);
    }

    @Wenn("der Benutzer «{word}» die Dokumentarten ohne Zugangsweg liest")
    public void benutzerDokumentartenOhneZugangsweg(String benutzer) {
        antwort = given().auth().oauth2(Testanmeldung.token(benutzer)).when().get(DOKUMENTARTEN);
    }

    @Wenn("der Benutzer «{word}» die Dokumentarten mit Zugangsweg liest")
    public void benutzerDokumentartenMitZugangsweg(String benutzer) {
        antwort = given().auth().oauth2(Testanmeldung.token(benutzer))
                .header("X-Archiv-Zugangsweg", "tailnet").when().get(DOKUMENTARTEN);
    }

    @Dann("sind die Dokumentarten für das Lese-Token gleich wie für «{word}»")
    public void gleicheArten(String benutzer) {
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(200);
        Response vergleich = given().auth().oauth2(Testanmeldung.token(benutzer)).when().get(DOKUMENTARTEN);
        assertThat(antwort.jsonPath().getList("")).isNotEmpty().isEqualTo(vergleich.jsonPath().getList(""));
    }

    @Dann("wird die Dokumentarten-Anfrage des Benutzers erfolgreich beantwortet")
    public void dokumentartenBenutzerErfolgreich() {
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(200);
    }

    @Dann("wird die Zugangsweg-Ablehnung des Lese-Tokens «{word}» als VERWEIGERT protokolliert")
    public void zugangswegVerweigertProtokolliert(String token) throws SQLException {
        assertThat(protokollZaehlen(tokens.mandant(token),
                "benutzer = ? and aktion = 'VERWEIGERT' and details->>'fehlercode' = 'ZUGANGSWEG'",
                tokens.principal(token))).isEqualTo(1);
    }

    @Dann("sind die Antworten für SR-B16-01 mit «{word}», «{word}» und «{word}» gleich, mit Dokument «{word}»")
    public void einheitlicheAntwort(String token, String widerrufen, String abgelaufen, String dokument) {
        String falsch = "ua_" + tokens.id(token) + "_" + ApiToken.neu(new SecureRandom()).geheimnis();
        for (String pfad : List.of(DOKUMENTE, DOKUMENTARTEN, DOKUMENTE + "/" + id(dokument),
                DOKUMENTE + "/" + id(dokument) + "/datei")) {
            Response vergleich = tokenAnfrage(token).when().get(pfad);
            assertThat(vergleich.statusCode()).isEqualTo(401);
            assertThat(vergleich.header("WWW-Authenticate")).isEqualTo("Bearer");
            for (String wert : List.of(falsch, tokens.wert(widerrufen), tokens.wert(abgelaufen))) {
                Response andere = given().header("Authorization", "Bearer " + wert).when().get(pfad);
                assertThat(andere.statusCode()).isEqualTo(vergleich.statusCode());
                assertThat(andere.headers().asList().stream().map(h -> h.getName() + ": " + h.getValue()).toList())
                        .containsExactlyElementsOf(vergleich.headers().asList().stream()
                                .map(h -> h.getName() + ": " + h.getValue()).toList());
                assertThat(andere.asByteArray()).isEqualTo(vergleich.asByteArray());
            }
        }
    }

    /**
     * Req 1.2, 1.4, 5.1, 10.1, 10.2: jeder Endpunkt des Inventars ausser den vier Lese-Endpunkten und den öffentlichen
     * (Anmeldung, Zustand) antwortet dem Lese-Token mit 403 und schreibt {@code VERWEIGERT}; Pfad-Platzhalter sind
     * synthetische Werte, {@code {id}} ist ein sichtbares Dokument, damit 404 nichts verdecken kann.
     */
    @Dann("erreicht das Lese-Token «{word}» ausser den Lese-Endpunkten keinen Endpunkt, mit Dokument «{word}»")
    public void keinAndererEndpunkt(String token, String name) throws SQLException {
        String mandant = tokens.mandant(token);
        long vorher = protokollZaehlen(mandant, "aktion = 'VERWEIGERT' and benutzer = ?", tokens.principal(token));
        List<String> falsch = new ArrayList<>();
        List<String> pruefTokens = new ArrayList<>();
        pruefTokens.add(token);
        String aktuell = token;
        int geprueft = 0;
        for (EndpunktWaechterTest.InventarEndpunkt endpunkt : EndpunktWaechterTest.inventarEndpunkte()) {
            if (endpunkt.rechte().contains("@Oeffentlich") || endpunkt.rechte().contains("Lese-Token")) {
                continue;
            }
            if (geprueft > 0 && geprueft % 8 == 0) {
                aktuell = "inventar" + geprueft;
                tokens.leseTokenAnlegen(mandant, aktuell);
                pruefTokens.add(aktuell);
            }
            String pfad = pfad(endpunkt.pfad(), id(name));
            Response r = mitToken(aktuell).redirects().follow(false).contentType(ContentType.JSON).body("{}")
                    .when().request(endpunkt.methode(), pfad);
            if (r.statusCode() == 415) {
                // Upload-Endpunkte nehmen nur multipart an; die Abweisung muss auch dann vor jeder Verarbeitung kommen
                r = mitToken(aktuell).redirects().follow(false)
                        .multiPart("datei", "probe.pdf", "%PDF-probe".getBytes(StandardCharsets.UTF_8),
                                "application/pdf")
                        .when().request(endpunkt.methode(), pfad);
            }
            geprueft++;
            if (r.statusCode() != 403 || r.asString().contains(id(name).toString())) {
                falsch.add(endpunkt.methode() + " " + pfad + " → " + r.statusCode());
            }
        }
        assertThat(geprueft).isGreaterThan(100);
        assertThat(falsch).as("Endpunkte, die das Lese-Token nicht mit 403 abweisen").isEmpty();
        long protokolliert = 0;
        for (String pruefToken : pruefTokens) {
            protokolliert += protokollZaehlen(mandant, "aktion = 'VERWEIGERT' and benutzer = ?",
                    tokens.principal(pruefToken));
        }
        assertThat(protokolliert)
                .as("jede Abweisung als VERWEIGERT protokolliert").isGreaterThanOrEqualTo(vorher + geprueft);
    }

    @Dann("lehnt das Archiv das Lese-Token «{word}» an den Lese-Pfaden mit jeder anderen Methode ab, mit Dokument «{word}»")
    public void andereMethoden(String token, String name) {
        List<String> falsch = new ArrayList<>();
        for (String pfad : List.of(DOKUMENTE, DOKUMENTE + "/" + id(name), DOKUMENTE + "/" + id(name) + "/datei",
                DOKUMENTARTEN)) {
            for (String methode : List.of("HEAD", "POST", "PUT", "PATCH", "DELETE", "TRACE")) {
                Response r = mitToken(token).redirects().follow(false).contentType(ContentType.JSON).body("{}")
                        .when().request(methode, pfad);
                if (r.statusCode() < 400 || r.asString().contains(id(name).toString())) {
                    falsch.add(methode + " " + pfad + " → " + r.statusCode());
                }
            }
            // OPTIONS beantwortet das Framework ohne Ressourcen-Methode und ohne Daten, für jede Anmeldung gleich
            Response mit = mitToken(token).redirects().follow(false).when().options(pfad);
            Response benutzer = given().auth().oauth2(Testanmeldung.token("inhaber-urinet")).redirects().follow(false)
                    .when().options(pfad);
            if (mit.statusCode() != benutzer.statusCode() || !mit.asString().isEmpty()
                    || !java.util.Objects.equals(mit.header("Allow"), benutzer.header("Allow"))) {
                falsch.add("OPTIONS " + pfad + " → " + mit.statusCode() + " (Benutzer " + benutzer.statusCode() + ")");
            }
        }
        assertThat(falsch).as("andere Methoden an Lese-Pfaden").isEmpty();
    }

    @Dann("lehnt das Archiv das Lese-Token «{word}» bei diesen Schreibweisen ab, mit Dokument «{word}»:")
    public void schreibweisen(String token, String name, DataTable tabelle) {
        List<String> falsch = new ArrayList<>();
        for (Map<String, String> z : tabelle.asMaps()) {
            String pfad = z.get("pfad").replace("{id}", id(name).toString());
            Response r = given().urlEncodingEnabled(false).header("Authorization", "Bearer " + tokens.wert(token))
                    .header("X-Archiv-Zugangsweg", "tailnet")
                    .redirects().follow(false).contentType(ContentType.JSON).body("{}")
                    .when().request(z.get("methode"), pfad);
            if (r.statusCode() < 400) {
                falsch.add(z.get("methode") + " " + pfad + " → " + r.statusCode());
            }
        }
        assertThat(falsch).as("Pfadschreibweisen").isEmpty();
    }

    /**
     * Review #1681: Matrix-Parameter und Schrägstrich am Ende an den Lese-Pfaden. Erwartet ist je Schreibweise ein fester
     * Status; eine 200 an einem Dokumentpfad gilt nur für das sichtbare Dokument und nennt das verworfene nie, ein 404
     * kommt mit {@code NICHT_GEFUNDEN} ohne Daten.
     */
    @Dann("antwortet das Archiv dem Lese-Token «{word}» an diesen Schreibweisen der Lese-Pfade, mit «{word}» als id und «{word}» als verworfen:")
    public void schreibweisenLesepfade(String token, String sichtbar, String verworfen, DataTable tabelle) {
        List<String> falsch = new ArrayList<>();
        for (Map<String, String> z : tabelle.asMaps()) {
            String pfad = z.get("pfad").replace("{id}", id(sichtbar).toString())
                    .replace("{verworfen}", id(verworfen).toString());
            Response r = given().urlEncodingEnabled(false).header("Authorization", "Bearer " + tokens.wert(token))
                    .header("X-Archiv-Zugangsweg", "tailnet")
                    .redirects().follow(false).when().get(pfad);
            int erwartet = Integer.parseInt(z.get("status"));
            boolean ok = r.statusCode() == erwartet && !r.asString().contains(id(verworfen).toString())
                    && r.header("Location") == null;
            if (ok && erwartet == 404) {
                ok = "NICHT_GEFUNDEN".equals(r.jsonPath().getString("fehlercode"));
            }
            if (!ok) {
                falsch.add(pfad.replace(id(sichtbar).toString(), "{id}").replace(id(verworfen).toString(),
                        "{verworfen}") + " → " + r.statusCode());
            }
        }
        assertThat(falsch).as("Schreibweisen der Lese-Pfade").isEmpty();
    }

    @Dann("erreicht das Token «{word}» keinen Lese-Endpunkt, mit Dokument «{word}»")
    public void andererScope(String token, String name) {
        for (String pfad : List.of(DOKUMENTE, DOKUMENTE + "/" + id(name), DOKUMENTE + "/" + id(name) + "/datei",
                DOKUMENTARTEN)) {
            Response r = mitToken(token).redirects().follow(false).when().get(pfad);
            assertThat(ProblemDetails.pruefen(r, 403)).as(pfad).isEqualTo("NICHT_ERLAUBT");
        }
    }

    // --- Aufgabe 51.3: Angriffs-Tests (design.md «Prüfbereich B16») ---

    /**
     * Pfade gehen roh über den Socket ({@link RohClient}), damit kein Client Punktsegmente, Kodierung oder
     * Schreibweise vorher normalisiert. {@code 200} verlangt genau diesen Status; {@code abgewiesen} einen Status ab 400
     * ohne Inhalt eines Dokuments. Keine Antwort nennt das verworfene Dokument oder liefert eine Arbeitsfassung.
     */
    @Dann("antwortet das Archiv dem Lese-Token «{word}» auf diese rohen Pfade, mit «{word}» als id und «{word}» als verworfen:")
    public void rohePfade(String token, String sichtbar, String verworfen, DataTable tabelle) throws IOException {
        String sichtbarId = id(sichtbar).toString();
        String verworfenId = id(verworfen).toString();
        List<String> falsch = new ArrayList<>();
        for (Map<String, String> z : tabelle.asMaps()) {
            String pfad = z.get("pfad").replace("{ID}", sichtbarId.toUpperCase(java.util.Locale.ROOT))
                    .replace("{VERWORFEN}", verworfenId.toUpperCase(java.util.Locale.ROOT))
                    .replace("{id}", sichtbarId).replace("{verworfen}", verworfenId);
            try (RohClient client = RohClient.get("localhost", RestAssured.port, pfad,
                    "Authorization: Bearer " + tokens.wert(token), "X-Archiv-Zugangsweg: tailnet")) {
                RohClient.Kopf kopf = client.kopf();
                String koerper = new String(client.koerper().readNBytes(1 << 20), StandardCharsets.UTF_8);
                boolean ok = !koerper.contains(verworfenId) && !koerper.toLowerCase(java.util.Locale.ROOT)
                        .contains(verworfenId) && !koerper.contains(verworfen) && !koerper.contains("Arbeitsfassung")
                        && !kopf.header().containsKey("location");
                if ("200".equals(z.get("erwartet"))) {
                    ok &= kopf.status() == 200;
                } else {
                    ok &= kopf.status() >= 400 && !koerper.contains("Probebeleg") && !koerper.contains("PDF/A ")
                            && !koerper.contains("Original ");
                }
                if (!ok) {
                    falsch.add(z.get("pfad") + " → " + kopf.status());
                }
            }
        }
        assertThat(falsch).as("rohe Pfadschreibweisen").isEmpty();
    }

    /**
     * B16 «auch über HEAD oder OPTIONS»: jeder GET-Endpunkt des Inventars ausser den Lese-Endpunkten weist {@code HEAD}
     * mit 403 ab; {@code OPTIONS} beantwortet das Framework an jedem Endpunkt ohne Daten und gleich wie für den Inhaber.
     */
    @Dann("prüft das Lese-Token «{word}» HEAD und OPTIONS ohne Ressourceninhalt, mit Dokument «{word}»")
    public void headUndOptions(String token, String name) {
        String inhaber = Testanmeldung.token("inhaber-" + tokens.mandant(token));
        List<String> falsch = new ArrayList<>();
        int head = 0;
        int options = 0;
        String aktuell = token;
        for (EndpunktWaechterTest.InventarEndpunkt endpunkt : EndpunktWaechterTest.inventarEndpunkte()) {
            if (endpunkt.rechte().contains("@Oeffentlich") || endpunkt.rechte().contains("Lese-Token")) {
                continue;
            }
            String pfad = pfad(endpunkt.pfad(), id(name));
            if ("GET".equals(endpunkt.methode())) {
                if (head > 0 && head % 8 == 0) {
                    aktuell = "head" + head;
                    tokens.leseTokenAnlegen(tokens.mandant(token), aktuell);
                }
                Response r = mitToken(aktuell).redirects().follow(false).when().head(pfad);
                head++;
                if (r.statusCode() != 403 || !r.asString().isEmpty()) {
                    falsch.add("HEAD " + pfad + " → " + r.statusCode());
                }
            }
            Response mit = mitToken(token).redirects().follow(false).when().options(pfad);
            Response benutzer = given().auth().oauth2(inhaber).header("X-Archiv-Zugangsweg", "tailnet")
                    .redirects().follow(false).when().options(pfad);
            options++;
            if (mit.statusCode() != benutzer.statusCode() || !mit.asString().isEmpty()
                    || !java.util.Objects.equals(mit.header("Allow"), benutzer.header("Allow"))) {
                falsch.add("OPTIONS " + pfad + " → " + mit.statusCode() + " (Inhaber " + benutzer.statusCode() + ")");
            }
        }
        assertThat(head).isGreaterThan(30);
        assertThat(options).isGreaterThan(100);
        assertThat(falsch).as("HEAD und OPTIONS ausserhalb der Lese-Endpunkte").isEmpty();
    }

    @Wenn("das Lese-Token «{word}» versucht, sich selbst zu verlängern, das Token «{word}» zu widerrufen und ein neues Token auszustellen")
    public void inhaberRechteVersuchen(String token, String anderes) {
        vorher = new Object[] {tokens.client(token).gueltigBis(), tokens.client(anderes).aktiv(),
                tokens.anzahl(tokens.mandant(token))};
        String eigen = "/api/v1/api-tokens/" + tokens.id(token);
        versuche.clear();
        versuche.add(mitToken(token).contentType(ContentType.JSON)
                .body(Map.of("gueltigBis", OffsetDateTime.now().plusMonths(11).toLocalDate().toString()))
                .when().put(eigen + "/gueltig-bis"));
        versuche.add(mitToken(token).when().delete(eigen + "/gueltig-bis"));
        versuche.add(mitToken(token).when().delete("/api/v1/api-tokens/" + tokens.id(anderes)));
        versuche.add(mitToken(token).contentType(ContentType.JSON).body(Map.of("name", "Probe neu", "scope", "lesen",
                        "umfangBestaetigt", true,
                        "gueltigBis", OffsetDateTime.now().plusDays(2).toLocalDate().toString()))
                .when().post("/api/v1/api-tokens"));
    }

    @Dann("weist das Archiv jeden Versuch mit 403 ab, und die Tokens von «{word}» und «{word}» bleiben unverändert")
    public void inhaberRechteAbgewiesen(String token, String anderes) {
        assertThat(versuche).hasSize(4).allSatisfy(r -> {
            assertThat(ProblemDetails.pruefen(r, 403)).isEqualTo("NICHT_ERLAUBT");
            for (String wert : tokens.werte()) {
                assertThat(r.asString()).doesNotContain(wert);
            }
        });
        assertThat(tokens.client(token).gueltigBis()).isEqualTo(vorher[0]);
        assertThat(tokens.client(anderes).aktiv()).isEqualTo(vorher[1]).isEqualTo(true);
        assertThat(tokens.anzahl(tokens.mandant(token))).isEqualTo(vorher[2]);
    }

    @Dann("lehnt der Stream des Lese-Tokens mit 401 «NICHT_ANGEMELDET» ab")
    public void streamNichtAngemeldet() {
        assertThat(streamKopf.status()).isEqualTo(401);
        assertThat(streamText).contains("\"fehlercode\":\"NICHT_ANGEMELDET\"");
        for (String wert : tokens.werte()) {
            assertThat(streamText).doesNotContain(wert);
        }
    }

    /** Req 8.1: ohne Merkmal erhält das Token an keinem Lese-Endpunkt Daten, nur 401 ohne Hinweis auf den Grund. */
    @Dann("erhält das Lese-Token «{word}» ohne gültigen Zugangsweg an keinem Lese-Endpunkt Daten, mit Dokument «{word}»")
    public void ohneZugangswegKeineDaten(String token, String name) {
        List<String> falsch = new ArrayList<>();
        for (String pfad : List.of(DOKUMENTE, DOKUMENTE + "/" + id(name), DOKUMENTE + "/" + id(name) + "/datei",
                DOKUMENTARTEN)) {
            for (String wert : new String[] {null, "", "Tailnet", "tailnet,tailnet", "tailnet;x", "oeffentlich"}) {
                RequestSpecification spez = tokenAnfrage(token).redirects().follow(false);
                if (wert != null) {
                    spez.header("X-Archiv-Zugangsweg", wert);
                }
                Response r = spez.when().get(pfad);
                if (r.statusCode() != 401 || !"NICHT_ANGEMELDET".equals(r.jsonPath().getString("fehlercode"))
                        || r.asString().contains("Probebeleg") || r.asString().contains(id(name).toString())) {
                    falsch.add(pfad + " mit " + wert + " → " + r.statusCode());
                }
            }
        }
        assertThat(falsch).as("Lese-Endpunkte ohne gültigen Zugangsweg").isEmpty();
    }

    @Angenommen("die Logausgabe der Lese-Tokens wird mitgeschnitten")
    public void logMitschneiden() {
        mitschnitt = ch.urinet.archiv.gemeinsam.LogMitschnitt.starten();
    }

    @Wenn("das Lese-Token «{word}» mit falschem Geheimnis die Dokumente sucht")
    public void falschesGeheimnis(String token) {
        String falsch = "ua_" + tokens.id(token) + "_" + ApiToken.neu(new SecureRandom()).geheimnis();
        gesendet.add(falsch);
        antwort = given().header("Authorization", "Bearer " + falsch).header("X-Archiv-Zugangsweg", "tailnet")
                .when().get(DOKUMENTE);
    }

    /**
     * B16 «Taucht das Token in Logs, Fehlermeldungen, Metriken auf?»: Die Fehlerantworten prüft schon jeder Schritt
     * «antwortet das Archiv dem Lese-Token mit Status … und Fehlercode …»; hier Log und Kennzahlen.
     */
    @Dann("enthalten weder Log noch Kennzahlen einen Lese-Token-Wert, ein Geheimnis oder eine Token-ID")
    public void logUndKennzahlenOhneToken() {
        List<String> werte = new ArrayList<>(gesendet);
        tokens.werte().forEach(werte::add);
        assertThat(werte).hasSizeGreaterThan(1);
        String log = mitschnitt.volltext();
        StringBuilder kennzahlen = new StringBuilder();
        registry.getMeters().forEach(m -> kennzahlen.append(m.getId().getName()).append(m.getId().getTags())
                .append('\n'));
        for (String wert : werte) {
            ApiToken t = ApiToken.lesen(wert).orElseThrow();
            assertThat(log).as("Log").doesNotContain(wert).doesNotContain(t.geheimnis());
            assertThat(kennzahlen).as("Kennzahlen").doesNotContain(wert).doesNotContain(t.geheimnis())
                    .doesNotContain(t.id());
        }
        assertThat(log).as("Log").doesNotContain("Bearer ua_");
    }

    @After(order = 6000)
    public void mitschnittBeenden() {
        if (mitschnitt != null) {
            mitschnitt.close();
            mitschnitt = null;
        }
        gesendet.clear();
    }

    // --- Aufgabe 50.4: Protokoll ---

    @Wenn("das Lese-Token «{word}» die Dokumente von der Adresse «{}» sucht mit «{}»")
    public void tokenSuchtVonAdresse(String token, String adresse, String anfrage) {
        letzteAnfrage = anfrage;
        antwort = suchen(mitToken(token).header("X-Real-Ip", adresse), anfrage);
    }

    @Wenn("das Lese-Token «{word}» die Metadaten von «{word}» von der Adresse «{}» liest")
    public void metadatenVonAdresse(String token, String name, String adresse) {
        antwort = mitToken(token).header("X-Real-Ip", adresse).when().get(DOKUMENTE + "/" + id(name));
    }

    @Wenn("das Lese-Token «{word}» die Datei von «{word}» von der Adresse «{}» holt")
    public void dateiVonAdresse(String token, String name, String adresse) {
        antwort = mitToken(token).header("X-Real-Ip", adresse).redirects().follow(false).when()
                .get(DOKUMENTE + "/" + id(name) + "/datei");
    }

    @Dann("hat das Zugriffsprotokoll von «{word}» für das Lese-Token «{word}» {int} Eintrag\\/Einträge «{word}» ohne Dokument")
    public void protokollOhneDokument(String mandant, String token, int anzahl, String aktion) throws SQLException {
        assertThat(protokollZaehlen(mandant, "aktion = ? and benutzer = ? and dokument_id is null", aktion,
                tokens.principal(token))).isEqualTo(anzahl);
        assertThat(protokollZaehlen(mandant, "aktion = ? and benutzer = ? and dokument_id is not null", aktion,
                tokens.principal(token))).isZero();
    }

    @Dann("ist für das Lese-Token «{word}» kein Abrufhinweis vorgemerkt")
    public void keinAbrufhinweis(String token) throws SQLException {
        assertThat(abrufhinweise(token)).isZero();
    }

    @Dann("ist für das Lese-Token «{word}» ein Abrufhinweis vorgemerkt")
    public void abrufhinweis(String token) throws SQLException {
        assertThat(abrufhinweise(token)).isEqualTo(1);
    }

    private int abrufhinweise(String token) throws SQLException {
        String schema = new MandantCode(tokens.mandant(token)).schema();
        try (Connection verbindung = datenbank.get().getConnection(); PreparedStatement abfrage =
                verbindung.prepareStatement("select count(*) from " + schema
                        + ".api_token_alarm t join " + schema + ".alarm a on a.schluessel = t.schluessel "
                        + "where t.token_id = ? and a.schluessel like 'apitoken:%:LESEABRUF_SCHWELLE_ERREICHT'")) {
            abfrage.setString(1, tokens.id(token));
            try (ResultSet zeile = abfrage.executeQuery()) {
                zeile.next();
                return zeile.getInt(1);
            }
        }
    }

    /**
     * Req 6.2, OD-7: der jüngste Eintrag {@code SUCHEN} des Tokens hat genau die Details Modus, Seite und Trefferzahl,
     * keine Rolle, kein Dokument, die IP der Anfrage, und in keiner Spalte den Suchbegriff oder einen Filterwert.
     */
    @Dann("steht zuletzt für das Lese-Token «{word}» im Zugriffsprotokoll von «{word}» «SUCHEN» mit Modus «{word}», Seite {int}, {int} Treffern und der Adresse «{}», ohne Suchbegriff und Filterwerte")
    public void suchenEintrag(String token, String mandant, String modus, int seite, int treffer, String adresse)
            throws SQLException {
        List<String> verboten = new ArrayList<>();
        for (String paar : letzteAnfrage.split("&")) {
            String[] teile = paar.split("=", 2);
            if (teile.length == 2 && !List.of("modus", "seite", "groesse").contains(teile[0])) {
                verboten.add(teile[1]);
            }
        }
        suchenEintrag(token, mandant, modus, seite, treffer, adresse, verboten);
    }

    @Dann("steht zuletzt für das Lese-Token «{word}» im Zugriffsprotokoll von «{word}» «SUCHEN» mit Modus «{word}», Seite {int} und {int} Treffern, ohne «{}»")
    public void suchenEintragOhne(String token, String mandant, String modus, int seite, int treffer, String begriff)
            throws SQLException {
        suchenEintrag(token, mandant, modus, seite, treffer, null, List.of(begriff));
    }

    private void suchenEintrag(String token, String mandant, String modus, int seite, int treffer, String adresse,
                               List<String> verboten) throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection(); PreparedStatement abfrage =
                verbindung.prepareStatement("select rolle, dokument_id, host(ip) as ip, details::text as details, "
                        + "z::text as zeile from " + new MandantCode(mandant).schema() + ".zugriff_protokoll z "
                        + "where aktion = 'SUCHEN' and benutzer = ? order by id desc limit 1")) {
            abfrage.setString(1, tokens.principal(token));
            try (ResultSet z = abfrage.executeQuery()) {
                assertThat(z.next()).as("Eintrag SUCHEN").isTrue();
                assertThat(z.getString("rolle")).isNull();
                assertThat(z.getObject("dokument_id")).isNull();
                if (adresse != null) {
                    assertThat(z.getString("ip")).isEqualTo(adresse);
                }
                Map<String, Object> details = io.restassured.path.json.JsonPath.from(z.getString("details"))
                        .getMap("");
                assertThat(details).containsOnlyKeys("modus", "seite", "treffer")
                        .containsEntry("modus", modus).containsEntry("seite", seite).containsEntry("treffer", treffer);
                String zeile = z.getString("zeile");
                assertThat(zeile).doesNotContain(lauf);
                verboten.forEach(wert -> assertThat(zeile).as("Suchbegriff oder Filterwert").doesNotContain(wert));
            }
        }
    }

    @Dann("hat das Zugriffsprotokoll von «{word}» keinen Eintrag «SUCHEN» eines Benutzers")
    public void keineBenutzersuche(String mandant) throws SQLException {
        assertThat(protokollZaehlen(mandant, "aktion = 'SUCHEN' and (benutzer is null or benutzer not like 'token:%')"))
                .isZero();
    }

    @Wenn("«{word}» das Zugriffsprotokoll nach dem Lese-Token «{word}» filtert")
    public void protokollFiltern(String benutzer, String token) {
        antwort = given().auth().oauth2(Testanmeldung.token(benutzer)).queryParam("benutzer", tokens.principal(token))
                .queryParam("groesse", 100).when().get("/api/v1/protokoll");
    }

    @Wenn("«{word}» das Zugriffsprotokoll nach dem Lese-Token «{word}» und der Aktion «{word}» filtert")
    public void protokollFilternMitAktion(String benutzer, String token, String aktion) {
        antwort = given().auth().oauth2(Testanmeldung.token(benutzer)).queryParam("benutzer", tokens.principal(token))
                .queryParam("aktion", aktion).queryParam("groesse", 100).when().get("/api/v1/protokoll");
    }

    @Dann("enthält die Protokollseite nur Einträge des Lese-Tokens «{word}» mit den Aktionen «{}»")
    public void protokollSeite(String token, String aktionen) {
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(200);
        List<Map<String, Object>> eintraege = antwort.jsonPath().getList("eintraege");
        assertThat(eintraege).isNotEmpty().allSatisfy(e -> {
            assertThat(e.get("benutzer")).isEqualTo(tokens.principal(token));
            assertThat(e.get("rolle")).isEqualTo("API_TOKEN");
        });
        assertThat(eintraege.stream().map(e -> (String) e.get("aktion")).distinct())
                .containsExactlyInAnyOrder(aktionen.split(",\\s*"));
        assertThat(antwort.asString()).doesNotContain(lauf);
    }

    // --- Aufgabe 50.5: Grenzen ---

    @Wenn("das Lese-Token «{word}» die Metadaten von «{word}» {int} Mal erfolgreich liest")
    public void metadatenWiederholt(String token, String name, int anzahl) {
        for (int i = 0; i < anzahl; i++) {
            Response r = mitToken(token).when().get(DOKUMENTE + "/" + id(name));
            assertThat(r.statusCode()).as(r.asString()).isEqualTo(200);
        }
    }

    @Wenn("das Lese-Token «{word}» zehnmal abgewiesen wird und eine weitere Verweigerung auslöst")
    public void verweigerungsgrenze(String token) {
        for (int i = 0; i < 10; i++) {
            Response r = i % 2 == 0 ? mitToken(token).when().get("/api/v1/eingangskorb")
                    : mitToken(token).when().get(DOKUMENTE + "/" + UUID.randomUUID());
            assertThat(r.statusCode()).as(r.asString()).isEqualTo(i % 2 == 0 ? 403 : 404);
        }
        ablehnung = mitToken(token).when().get(DOKUMENTE + "/" + UUID.randomUUID());
    }

    @Dann("sind für das Lese-Token «{word}» in «{word}» {int} Verweigerungen protokolliert")
    public void verweigerungenProtokolliert(String token, String mandant, int anzahl) throws SQLException {
        assertThat(protokollZaehlen(mandant, "aktion = 'VERWEIGERT' and benutzer = ?", tokens.principal(token)))
                .isEqualTo(anzahl);
    }

    @Wenn("das Lese-Token «{word}» einen nicht erlaubten Endpunkt liest")
    public void nichtErlaubterEndpunkt(String token) {
        antwort = mitToken(token).when().get("/api/v1/eingangskorb");
    }

    @Wenn("das Lese-Token «{word}» erneut einen nicht erlaubten Endpunkt liest")
    public void weitereVerweigerung(String token) {
        ablehnung = mitToken(token).when().get("/api/v1/eingangskorb");
    }

    @Dann("erhält «{word}» für {int} unbekannte Dokumente weiterhin 404")
    public void inhaberUnbegrenzt(String benutzer, int anzahl) {
        String anmeldung = Testanmeldung.token(benutzer);
        for (int i = 0; i < anzahl; i++) {
            Response r = given().auth().oauth2(anmeldung).when().get(DOKUMENTE + "/" + UUID.randomUUID());
            assertThat(r.statusCode()).as(r.asString()).isEqualTo(404);
        }
    }

    @Dann("zählt die Kennzahl der Verweigerungsgrenze mindestens {int} ohne Tags")
    public void verweigerungsKennzahl(int mindestens) {
        Counter zaehler = registry.find("archiv.lese.token.verweigerungsgrenze.abgelehnt").counter();
        assertThat(zaehler).isNotNull();
        assertThat(zaehler.getId().getTags()).isEmpty();
        assertThat(zaehler.count()).isGreaterThanOrEqualTo(mindestens);
    }

    @Wenn("das Lese-Token «{word}» die Dokumente sucht, bis eine Anfrage abgelehnt wird")
    public void suchenBisAbgelehnt(String token) {
        bisAbgelehnt(() -> suchen(mitToken(token), "q=Probebeleg"));
    }

    @Wenn("das Lese-Token «{word}» die Metadaten von «{word}» liest, bis eine Anfrage abgelehnt wird")
    public void metadatenBisAbgelehnt(String token, String name) {
        bisAbgelehnt(() -> mitToken(token).when().get(DOKUMENTE + "/" + id(name)));
    }

    private void bisAbgelehnt(java.util.function.Supplier<Response> anfrage) {
        ablehnung = null;
        erfolgreich = 0;
        for (int i = 1; i <= 120; i++) {
            Response r = anfrage.get();
            if (r.statusCode() == 429) {
                ablehnung = r;
                ablehnungNr = i;
                return;
            }
            assertThat(r.statusCode()).as(r.asString()).isEqualTo(200);
            erfolgreich++;
        }
    }

    @Dann("wurde die erste Anfrage des Lese-Tokens zwischen der {int}. und der {int}. abgelehnt")
    public void ersteAblehnung(int von, int bis) {
        assertThat(ablehnung).as("keine Ablehnung").isNotNull();
        assertThat(ablehnungNr).isBetween(von, bis);
    }

    @Dann("ist die Ablehnung 429 «ZU_VIELE_ANFRAGEN» mit «Retry-After» und dem Grund «{word}», ohne das Token zu nennen")
    public void ablehnungPruefen(String grund) {
        assertThat(ProblemDetails.pruefen(ablehnung, 429, "grund")).isEqualTo("ZU_VIELE_ANFRAGEN");
        assertThat(Integer.parseInt(ablehnung.header("Retry-After"))).isBetween(1, 3600);
        assertThat(ablehnung.jsonPath().getString("grund")).isEqualTo(grund);
        String text = ablehnung.asString() + ablehnung.headers();
        for (String wert : tokens.werte()) {
            assertThat(text).doesNotContain(wert).doesNotContain(ApiToken.lesen(wert).orElseThrow().id());
        }
    }

    @Dann("hat das Zugriffsprotokoll von «{word}» für das Lese-Token «{word}» so viele Einträge «SUCHEN» wie angenommene Suchen")
    public void suchenNurAngenommene(String mandant, String token) throws SQLException {
        assertThat(protokollZaehlen(mandant, "aktion = 'SUCHEN' and benutzer = ?", tokens.principal(token)))
                .isEqualTo(erfolgreich);
    }

    @Dann("zählt die Kennzahl der Lese-Token-Grenzen für «{word}» mindestens {int}, nur mit dem Grund als Tag")
    public void kennzahl(String grund, int mindestens) {
        registry.find("archiv.lese.token.grenze.abgelehnt").meters().forEach(m -> assertThat(m.getId().getTags())
                .hasSize(1).allMatch(t -> t.getKey().equals("grund")
                        && List.of("ANFRAGEN", "SUCHE", "LAEUFT").contains(t.getValue())));
        Counter zaehler = registry.find("archiv.lese.token.grenze.abgelehnt").tag("grund", grund).counter();
        assertThat(zaehler).isNotNull();
        assertThat(zaehler.count()).isGreaterThanOrEqualTo(mindestens);
    }

    @Dann("antwortet das Archiv dem Lese-Token mit Status {int}")
    public void status(int status) {
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(status);
    }

    @Wenn("«{word}» die Dokumente {int} Mal sucht")
    public void benutzerSucht(String benutzer, int anzahl) {
        String token = Testanmeldung.token(benutzer);
        for (int i = 0; i < anzahl; i++) {
            antwort = suchen(given().auth().oauth2(token), "q=Probebeleg");
            assertThat(antwort.statusCode()).as("Benutzer bleiben ohne Grenze je Lese-Token").isEqualTo(200);
        }
    }

    @Angenommen("«{word}» hat eine Datei von {int} MB")
    public void grosseDatei(String name, int megabyte) throws SQLException {
        Ort ort = dokumente.get(name);
        long laenge = (long) megabyte * 1024 * 1024;
        InputStream erzeugt = new InputStream() {
            long gelesen;

            @Override
            public int read() {
                return gelesen++ < laenge ? 'x' : -1;
            }

            @Override
            public int read(byte[] b, int off, int len) {
                if (gelesen >= laenge) {
                    return -1;
                }
                int n = (int) Math.min(len, Math.min(laenge - gelesen, 65536));
                java.util.Arrays.fill(b, off, off + n, (byte) 'x');
                gelesen += n;
                return n;
            }
        };
        AbgelegteDatei d = ablage.ablegenEingang(new MandantCode(ort.mandant()), DateiSchluessel.pdfa(JAHR, ort.id()),
                erzeugt, laenge);
        ausfuehren("update " + new MandantCode(ort.mandant()).schema() + ".dokument set s3_pdfa = ?, "
                + "s3_version_pdfa = ?, sha256_pdfa = ? where id = ?", d.schluessel(), d.versionId(), d.sha256(),
                ort.id());
    }

    @Wenn("das Lese-Token «{word}» einen Stream für «{word}» öffnet und nur den Anfang liest")
    public void streamOeffnen(String token, String name) throws IOException {
        RohClient client = RohClient.get("localhost", RestAssured.port, DOKUMENTE + "/" + id(name) + "/datei",
                "Authorization: Bearer " + tokens.wert(token), "X-Archiv-Zugangsweg: tailnet",
                "X-Real-Ip: 192.0.2.77");
        offeneStreams.add(client);
        streamKopf = client.kopf();
        if (streamKopf.status() == 200) {
            byte[] anfang = client.koerper().readNBytes(1024);
            streamBereitsGelesen.put(client, anfang.length);
            assertThat(anfang).hasSize(1024);
            streamText = null;
        } else {
            streamText = new String(client.koerper().readNBytes((int) streamKopf.laenge()), StandardCharsets.UTF_8);
        }
    }

    @Dann("liefert der Stream des Lese-Tokens Status 200")
    public void streamOk() {
        assertThat(streamKopf.status()).isEqualTo(200);
        assertThat(streamKopf.header().get("cache-control")).isEqualTo("private, no-store");
    }

    @Dann("lehnt der Stream des Lese-Tokens mit 429 «ZU_VIELE_ANFRAGEN», Retry-After 5 und dem Grund «LAEUFT» ab")
    public void streamAbgelehnt() {
        assertThat(streamKopf.status()).isEqualTo(429);
        assertThat(streamKopf.header().get("retry-after")).isEqualTo("5");
        assertThat(streamText).contains("\"fehlercode\":\"ZU_VIELE_ANFRAGEN\"").contains("\"grund\":\"LAEUFT\"");
    }

    @Wenn("der Client den ersten offenen Stream des Lese-Tokens schliesst")
    public void ersterStreamZu() {
        offeneStreams.getFirst().close();
    }

    @Dann("ist der erste Stream des Lese-Tokens unvollständig beendet")
    public void ersterStreamUnvollstaendig() throws IOException {
        RohClient client = offeneStreams.getFirst();
        long gelesen = streamBereitsGelesen.getOrDefault(client, 0);
        byte[] puffer = new byte[65536];
        try {
            int n;
            while ((n = client.koerper().read(puffer)) != -1) {
                gelesen += n;
            }
        } catch (SocketException e) {
            // Ein Verbindungsabbruch kann je nach Betriebssystem als Reset statt EOF erscheinen.
        }
        assertThat(gelesen).isLessThan(client.kopf().laenge());
    }

    @Dann("belegen die Lese-Tokens nach höchstens {int} Sekunden noch {int} Plätze für Streams")
    public void plaetze(int sekunden, int anzahl) throws InterruptedException {
        long bis = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(sekunden);
        while (grenzen.belegteStreams() != anzahl && System.nanoTime() < bis) {
            Thread.sleep(50);
        }
        assertThat(grenzen.belegteStreams()).isEqualTo(anzahl);
    }

    @Angenommen("die Schlüsselprüfung lässt je Quelle 10 Fehlversuche in Folge zu und füllt sich kaum nach")
    public void knappePruefgrenze() {
        pruefGrenzenVorher = pruefGrenzen.einstellung();
        pruefGrenzen.einstellen(new ApiTokenPruefGrenzen.Einstellung(0.01, 10, pruefGrenzenVorher.maxQuellen()));
    }

    @After("@infra-lese-token-pruefgrenze-testaufraeumen")
    public void pruefgrenzeZuruecksetzen() {
        if (pruefGrenzenVorher != null) {
            pruefGrenzen.einstellen(pruefGrenzenVorher);
            pruefGrenzenVorher = null;
        }
    }

    @Wenn("{int} unbekannte Lese-Tokens von der Quelle «{}» die Dokumente suchen")
    public void unbekannteTokens(int anzahl, String quelle) {
        abgelehnt.clear();
        SecureRandom zufall = new SecureRandom();
        for (int i = 0; i < anzahl; i++) {
            abgelehnt.add(given().header("Authorization", "Bearer " + ApiToken.neu(zufall).text())
                    .header("X-Real-Ip", quelle).when().get(DOKUMENTE));
        }
    }

    @Dann("werden alle unbekannten Lese-Tokens mit 401 «NICHT_ANGEMELDET» abgelehnt")
    public void alleUnbekanntenAbgelehnt() {
        assertThat(abgelehnt).isNotEmpty()
                .allSatisfy(a -> assertThat(ProblemDetails.pruefen(a, 401)).isEqualTo("NICHT_ANGEMELDET"));
    }

    @Wenn("ein weiteres unbekanntes Lese-Token von der Quelle «{}» die Dokumente sucht")
    public void weiteresUnbekanntes(String quelle) {
        antwort = given().header("Authorization", "Bearer " + ApiToken.neu(new SecureRandom()).text())
                .header("X-Real-Ip", quelle).when().get(DOKUMENTE);
    }

    @Dann("wird die Schlüsselprüfung für das Lese-Token mit 429 und dem Grund «SCHLUESSELPRUEFUNG» abgelehnt")
    public void pruefgrenze429() {
        assertThat(ProblemDetails.pruefen(antwort, 429, "grund")).isEqualTo("ZU_VIELE_ANFRAGEN");
        assertThat(antwort.header("Retry-After")).isNotBlank();
        assertThat(antwort.jsonPath().getString("grund")).isEqualTo("SCHLUESSELPRUEFUNG");
    }

    private Response suchen(RequestSpecification spez, String anfrage) {
        spez.queryParam("tag", lauf);
        parameter(spez, anfrage);
        return spez.when().get(DOKUMENTE);
    }

    private static void parameter(RequestSpecification spez, String anfrage) {
        if (anfrage == null || anfrage.isBlank()) {
            return;
        }
        for (String paar : anfrage.split("&")) {
            String[] teile = paar.split("=", 2);
            spez.queryParam(teile[0], teile[1]);
        }
    }

    private static String pfad(String vorlage, UUID dokument) {
        Matcher m = PLATZHALTER.matcher(vorlage);
        StringBuilder pfad = new StringBuilder();
        while (m.find()) {
            String name = m.group(1);
            String wert = m.group(2) != null || name.equalsIgnoreCase("nr") ? "1"
                    : name.equalsIgnoreCase("id") || name.endsWith("Id") || name.equalsIgnoreCase("sperre")
                            ? dokument.toString() : "probe";
            m.appendReplacement(pfad, Matcher.quoteReplacement(wert));
        }
        m.appendTail(pfad);
        return pfad.toString();
    }

    private RequestSpecification mitToken(String token) {
        return tokenAnfrage(token).header("X-Archiv-Zugangsweg", "tailnet");
    }

    private RequestSpecification tokenAnfrage(String token) {
        return given().header("Authorization", "Bearer " + tokens.wert(token));
    }

    private UUID id(String name) {
        Ort ort = dokumente.get(name);
        if (ort == null) {
            throw new IllegalArgumentException("Unbekanntes Testdokument: " + name);
        }
        return ort.id();
    }

    private void datei(String mandant, UUID id, String name, String variante) throws SQLException {
        String schema = new MandantCode(mandant).schema();
        switch (variante) {
            case "pdfa" -> {
                AbgelegteDatei d = ablegen(mandant, DateiSchluessel.pdfa(JAHR, id), "PDF/A " + name);
                ausfuehren("update " + schema + ".dokument set s3_pdfa = ?, s3_version_pdfa = ?, sha256_pdfa = ? "
                        + "where id = ?", d.schluessel(), d.versionId(), d.sha256(), id);
            }
            case "original" -> zeile(schema, id, "ORIGINAL",
                    ablegen(mandant, DateiSchluessel.original(JAHR, id, 1, "pdf"), "Original " + name));
            case "arbeitsfassung" -> zeile(schema, id, "ARBEITSFASSUNG",
                    ablegen(mandant, DateiSchluessel.arbeitsfassung(JAHR, id, 1), "Arbeitsfassung " + name));
            default -> throw new IllegalArgumentException("Unbekannte Variante: " + variante);
        }
    }

    private void zeile(String schema, UUID id, String rolle, AbgelegteDatei d) throws SQLException {
        ausfuehren("insert into " + schema + ".dokument_datei (dokument_id, nr, rolle, sha256, s3_schluessel, "
                + "s3_version, mime, groesse) values (?, 1, ?, ?, ?, ?, 'application/pdf', ?)", id, rolle, d.sha256(),
                d.schluessel(), d.versionId(), d.groesse());
    }

    private AbgelegteDatei ablegen(String mandant, DateiSchluessel schluessel, String text) {
        byte[] inhalt = text.getBytes(StandardCharsets.UTF_8);
        return ablage.ablegenEingang(new MandantCode(mandant), schluessel, new ByteArrayInputStream(inhalt),
                inhalt.length);
    }

    private void steuerMarkierungenLoeschen(String mandant, List<UUID> ids) throws SQLException {
        String s = new MandantCode(mandant).schema();
        try (Connection verbindung = datenbank.get().getConnection()) {
            verbindung.setAutoCommit(false);
            try (Statement replika = verbindung.createStatement();
                 PreparedStatement versionen = verbindung.prepareStatement("delete from " + s
                         + ".steuer_markierung_version where markierung_id in (select id from " + s
                         + ".steuer_markierung where dokument_id = any (?))");
                 PreparedStatement markierungen = verbindung.prepareStatement("delete from " + s
                         + ".steuer_markierung where dokument_id = any (?)")) {
                replika.execute("set local session_replication_role = replica");
                versionen.setArray(1, verbindung.createArrayOf("uuid", ids.toArray()));
                versionen.executeUpdate();
                markierungen.setArray(1, verbindung.createArrayOf("uuid", ids.toArray()));
                markierungen.executeUpdate();
                verbindung.commit();
            } catch (SQLException e) {
                verbindung.rollback();
                throw e;
            } finally {
                verbindung.setAutoCommit(true);
            }
        }
    }

    private long protokollStand(String mandant) throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection(); Statement befehl = verbindung.createStatement();
             ResultSet zeile = befehl.executeQuery("select coalesce(max(id), 0) from "
                     + new MandantCode(mandant).schema() + ".zugriff_protokoll")) {
            zeile.next();
            return zeile.getLong(1);
        }
    }

    private long protokollZaehlen(String mandant, String bedingung, Object... werte) throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection(); PreparedStatement abfrage =
                verbindung.prepareStatement("select count(*) from " + new MandantCode(mandant).schema()
                        + ".zugriff_protokoll where id > ? and " + bedingung)) {
            abfrage.setLong(1, protokollStand.getOrDefault(mandant, 0L));
            for (int i = 0; i < werte.length; i++) {
                abfrage.setObject(i + 2, werte[i]);
            }
            try (ResultSet zeile = abfrage.executeQuery()) {
                zeile.next();
                return zeile.getLong(1);
            }
        }
    }

    private void ausfuehren(String sql, Object... werte) throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement befehl = verbindung.prepareStatement(sql)) {
            for (int i = 0; i < werte.length; i++) {
                Object wert = werte[i];
                if (wert instanceof String[] liste) {
                    befehl.setArray(i + 1, verbindung.createArrayOf("text", liste));
                } else if (wert instanceof OffsetDateTime zeit) {
                    befehl.setObject(i + 1, zeit, Types.TIMESTAMP_WITH_TIMEZONE);
                } else if (wert == null) {
                    befehl.setNull(i + 1, Types.OTHER);
                } else {
                    befehl.setObject(i + 1, wert);
                }
            }
            befehl.executeUpdate();
        }
    }
}
