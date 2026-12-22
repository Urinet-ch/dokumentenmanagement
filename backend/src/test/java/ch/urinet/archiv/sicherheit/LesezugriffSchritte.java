package ch.urinet.archiv.sicherheit;

import ch.urinet.archiv.ablage.TestAblage;
import ch.urinet.archiv.ablage.application.AblagePort;
import ch.urinet.archiv.ablage.domain.AbgelegteDatei;
import ch.urinet.archiv.ablage.domain.DateiSchluessel;
import ch.urinet.archiv.dokument.Testdokumente;
import ch.urinet.archiv.gemeinsam.Testanmeldung;
import ch.urinet.archiv.mandant.domain.MandantCode;
import io.agroal.api.AgroalDataSource;
import io.cucumber.datatable.DataTable;
import io.cucumber.java.After;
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
import java.nio.charset.StandardCharsets;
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
 * Schritte zu Spec 15, Aufgaben 50.1–50.3: Ein Lese-Token erreicht nur Suche, Metadaten, Datei und Dokumentarten mit
 * {@code GET}, mit der Sicht der Rolle {@code inhaber} im Mandanten des Tokens, ohne verworfene Dokumente, und erhält
 * Dateien immer als Stream. Dokumente und Dateien sind synthetisch (Datei-Inhalt «PDF/A Name» usw.), tragen einen
 * eigenen Lauf-Tag und werden nach dem Szenario gelöscht; die Tokens räumt {@link LeseTokenTestbestand} auf.
 */
public class LesezugriffSchritte {

    private static final int JAHR = 2026;
    private static final String DOKUMENTE = "/api/v1/dokumente";
    private static final String DOKUMENTARTEN = "/api/v1/dokumentarten";
    private static final Pattern PLATZHALTER = Pattern.compile("\\{\\s*([A-Za-z]+)\\s*(:([^{}]|\\{[^{}]*})*)?}");

    private record Ort(String mandant, UUID id) {
    }

    @Inject
    Instance<AgroalDataSource> datenbank;

    @Inject
    AblagePort ablage;

    @Inject
    LeseTokenTestbestand tokens;

    private final String lauf = "lese" + UUID.randomUUID().toString().replace("-", "").substring(0, 16);
    private final Map<String, Ort> dokumente = new LinkedHashMap<>();
    private final Map<String, Long> protokollStand = new HashMap<>();
    private Response antwort;
    private String letzteAnfrage;

    @After
    public void aufraeumen() {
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

    @Wenn("das Lese-Token «{word}» die Dokumente sucht mit «{}»")
    public void tokenSucht(String token, String anfrage) {
        letzteAnfrage = anfrage;
        antwort = suchen(mitToken(token), anfrage);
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

    @Wenn("das Lese-Token «{word}» die Dokumentarten liest")
    public void dokumentarten(String token) {
        antwort = mitToken(token).when().get(DOKUMENTARTEN);
    }

    @Dann("sind die Dokumentarten für das Lese-Token gleich wie für «{word}»")
    public void gleicheArten(String benutzer) {
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(200);
        Response vergleich = given().auth().oauth2(Testanmeldung.token(benutzer)).when().get(DOKUMENTARTEN);
        assertThat(antwort.jsonPath().getList("")).isNotEmpty().isEqualTo(vergleich.jsonPath().getList(""));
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
        int geprueft = 0;
        for (EndpunktWaechterTest.InventarEndpunkt endpunkt : EndpunktWaechterTest.inventarEndpunkte()) {
            if (endpunkt.rechte().contains("@Oeffentlich") || endpunkt.rechte().contains("Lese-Token")) {
                continue;
            }
            String pfad = pfad(endpunkt.pfad(), id(name));
            Response r = mitToken(token).redirects().follow(false).contentType(ContentType.JSON).body("{}")
                    .when().request(endpunkt.methode(), pfad);
            if (r.statusCode() == 415) {
                // Upload-Endpunkte nehmen nur multipart an; die Abweisung muss auch dann vor jeder Verarbeitung kommen
                r = mitToken(token).redirects().follow(false)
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
        assertThat(protokollZaehlen(mandant, "aktion = 'VERWEIGERT' and benutzer = ?", tokens.principal(token)))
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
                    .redirects().follow(false).contentType(ContentType.JSON).body("{}")
                    .when().request(z.get("methode"), pfad);
            if (r.statusCode() < 400) {
                falsch.add(z.get("methode") + " " + pfad + " → " + r.statusCode());
            }
        }
        assertThat(falsch).as("Pfadschreibweisen").isEmpty();
    }

    @Dann("erreicht das Token «{word}» keinen Lese-Endpunkt, mit Dokument «{word}»")
    public void andererScope(String token, String name) {
        for (String pfad : List.of(DOKUMENTE, DOKUMENTE + "/" + id(name), DOKUMENTE + "/" + id(name) + "/datei",
                DOKUMENTARTEN)) {
            Response r = mitToken(token).redirects().follow(false).when().get(pfad);
            assertThat(ProblemDetails.pruefen(r, 403)).as(pfad).isEqualTo("NICHT_ERLAUBT");
        }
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
            String wert = m.group(2) != null ? "1" : name.equalsIgnoreCase("id") || name.endsWith("Id")
                    ? dokument.toString() : "probe";
            m.appendReplacement(pfad, Matcher.quoteReplacement(wert));
        }
        m.appendTail(pfad);
        return pfad.toString();
    }

    private RequestSpecification mitToken(String token) {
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
