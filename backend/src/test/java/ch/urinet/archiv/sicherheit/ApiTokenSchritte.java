package ch.urinet.archiv.sicherheit;

import ch.urinet.archiv.ablage.TestAblage;
import ch.urinet.archiv.dokument.Testdateien;
import ch.urinet.archiv.dokument.Testdokumente;
import ch.urinet.archiv.gemeinsam.LogMitschnitt;
import ch.urinet.archiv.gemeinsam.Testanmeldung;
import ch.urinet.archiv.mandant.application.MandantDatenbank;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherheit.adapter.in.kommando.TokenKommando;
import ch.urinet.archiv.sicherheit.application.ApiTokenPruefGrenzenTeststeuerung;
import ch.urinet.archiv.sicherheit.application.ApiTokenVerwaltung;
import ch.urinet.archiv.sicherheit.domain.ApiToken;
import ch.urinet.archiv.sicherheit.domain.ApiTokenScope;
import ch.urinet.archiv.verarbeitung.application.Ueberwachung;
import io.agroal.api.AgroalDataSource;
import io.cucumber.java.After;
import io.cucumber.java.Before;
import io.cucumber.java.de.Angenommen;
import io.cucumber.java.de.Dann;
import io.cucumber.java.de.Wenn;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.junit.jupiter.api.function.Executable;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertAll;

/**
 * Schritte zu Req 2.5 und 2.20 über die Verwaltung {@code /api/v1/api-tokens}, den Upload {@code POST /api/v1/dokumente}
 * (Scope {@code import}, Aufgabe 2.4) und den Generator {@code POST /api/v1/dokumente/generator} (Scope
 * {@code generator}, Aufgabe 4.7; Metadaten mit der Art aus dem Query-Parameter {@code art}, Standard
 * {@code PROJEKTDOKUMENT}); je Anfrage eine frische synthetische PDF. Tokens entstehen zur Laufzeit; jedes
 * angelegte Token und jedes hochgeladene Dokument wird nach dem Szenario gelöscht.
 */
public class ApiTokenSchritte {

    private record ApiFehler(String type, String title, String detail, String fehlercode) {
    }

    private static final String VERWALTUNG = "/api/v1/api-tokens";
    private static final ZoneId ZEITZONE = ZoneId.of("Europe/Zurich");
    private static final String UPLOAD = "/api/v1/dokumente";
    private static final String GENERATOR = "/api/v1/dokumente/generator";

    @Inject
    ApiTokenVerwaltung verwaltung;

    @Inject
    Ueberwachung ueberwachung;

    @Inject
    Clock uhr;

    @Inject
    Instance<AgroalDataSource> datenbank;

    @Inject
    MandantDatenbank mandantDatenbank;

    @Inject
    TokenKommando kommando;

    @Inject
    ApiTokenPruefGrenzenTeststeuerung pruefGrenzen;

    @ConfigProperty(name = "archiv.entwicklung.mailpit-port")
    Optional<Integer> mailpitPort;

    /** Name im Szenario → Token-Text. */
    private final Map<String, String> tokens = new LinkedHashMap<>();
    /** Name im Szenario → Mandant des Tokens. */
    private final Map<String, String> tokenMandant = new HashMap<>();
    /** Mandant → hochgeladene Dokumente, fürs Aufräumen. */
    private final Map<String, List<UUID>> hochgeladen = new HashMap<>();
    private final List<String> tokenIds = new ArrayList<>();
    private final List<String> mandanten = new ArrayList<>();
    private final Map<String, Long> stand = new HashMap<>();
    /** Alles, was ein Szenario als Bearer-Wert gesendet hat: weder der ganze Wert noch sein Geheimnis darf ins Log. */
    private final List<String> gesendet = new ArrayList<>();
    private final SecureRandom zufall = new SecureRandom();
    private int exitCode;
    private String kommandoFehler;
    private LogMitschnitt mitschnitt;
    private Response antwort;
    private String letzterBenutzer;
    private UUID letzteUnbekannteId;

    @Before(order = 0)
    public void grenzenZuruecksetzen() {
        pruefGrenzen.szenarioZuruecksetzen();
    }

    @Angenommen("alle Logeinträge werden mitgeschnitten")
    public void mitschneiden() {
        mitschnitt = LogMitschnitt.starten();
    }

    @Angenommen("für «{word}» gibt es das Token «{word}» mit Scope «{word}»")
    public void tokenAnlegen(String mandant, String name, String scope) {
        ApiTokenVerwaltung.Erstellt erstellt = verwaltung.erstellen(mandant, "Probe " + name, scope);
        merken(name, erstellt.token().text());
        tokenMandant.put(name, mandant);
    }

    @Angenommen("für «{word}» gibt es das Token «{word}» mit Scope «{word}» und Ablauf in {int} Tagen")
    public void tokenAnlegenMitAblauf(String mandant, String name, String scope, int tage) {
        ApiTokenVerwaltung.Erstellt erstellt = verwaltung.erstellen(mandant, "Probe " + name, scope,
                Optional.of(LocalDate.now(uhr.withZone(ZEITZONE)).plusDays(tage)));
        merken(name, erstellt.token().text());
        tokenMandant.put(name, mandant);
    }

    @Angenommen("für «{word}» gibt es das Klassifizierungs-Gegenprobe-Lese-Token «{word}»")
    public void leseTokenAnlegen(String mandant, String name) {
        ApiTokenVerwaltung.Erstellt erstellt = verwaltung.erstellen(mandant, "Probe " + name, "lesen",
                Optional.of(LocalDate.now(uhr.withZone(ZEITZONE)).plusDays(1)), Optional.empty(),
                Optional.of(Testanmeldung.sub("inhaber-" + mandant)));
        merken(name, erstellt.token().text());
        tokenMandant.put(name, mandant);
    }

    @Angenommen("das Ablaufdatum des Tokens «{word}» liegt in der Vergangenheit")
    public void tokenAbgelaufen(String name) throws SQLException {
        String id = ApiToken.lesen(tokens.get(name)).orElseThrow().id();
        ausfuehren("update public.api_client set gueltig_bis = ?::timestamptz where id = ?",
                uhr.instant().minusSeconds(1).toString(), id);
    }

    @Angenommen("der aktive Mandant «{word}» steht nur im Register")
    public void mandantImRegister(String code) throws SQLException {
        mandanten.add(code);
        ausfuehren("insert into public.mandant (code, name, schema_name, bucket, aktiv) values (?, ?, ?, ?, true) "
                + "on conflict (code) do update set aktiv = true", code, code, new MandantCode(code).schema(),
                "urinet-archiv-" + code);
        mandantDatenbank.schemaAnlegen(new MandantCode(code).schema());
    }

    @Angenommen("der Mandant «{word}» wird deaktiviert")
    public void deaktivieren(String code) throws SQLException {
        ausfuehren("update public.mandant set aktiv = false where code = ?", code);
    }

    @Angenommen("der Stand des Zugriffsprotokolls von «{word}» ist für die Tokens gemerkt")
    public void standMerken(String mandant) throws SQLException {
        stand.put(mandant, Long.parseLong(abfragen("select coalesce(max(id), 0) as stand from " + schema(mandant)
                + ".zugriff_protokoll").getFirst().get("stand")));
    }

    @Wenn("das Token «{word}» an «{}» sendet")
    public void senden(String name, String pfad) {
        antwort = posten(mitToken(tokens.get(name)), pfad);
        if (antwort.statusCode() == 202 && (uploadPfad(pfad) || pfad.startsWith(GENERATOR))) {
            hochgeladen.computeIfAbsent(tokenMandant.get(name), m -> new ArrayList<>())
                    .add(UUID.fromString(antwort.path(uploadPfad(pfad) ? "[0].id" : "id")));
        }
    }

    @Dann("liegt das zuletzt hochgeladene Dokument des Tokens «{word}» im Mandanten «{word}» mit Quelle «DRIVE»")
    public void imMandanten(String name, String mandant) throws SQLException {
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(202);
        assertThat(antwort.<String>path("[0].status")).isEqualTo("NEU");
        String id = antwort.path("[0].id");
        assertThat(abfragen("select quelle, erstellt_von from " + schema(mandant) + ".dokument where id = ?::uuid", id))
                .singleElement().satisfies(z -> {
                    assertThat(z.get("quelle")).isEqualTo("DRIVE");
                    assertThat(z.get("erstellt_von"))
                            .isEqualTo(ApiToken.principal(ApiToken.lesen(tokens.get(name)).orElseThrow().id()));
                });
    }

    @Wenn("das Token «{word}» {word} «{}» mit einem leeren JSON-Objekt aufruft")
    public void aufrufen(String name, String methode, String pfad) {
        antwort = mitToken(tokens.get(name)).contentType(ContentType.JSON).body("{}").when().request(methode, pfad);
    }

    @Wenn("das Klassifizierungstoken «{word}» mit Tailnet den Abhol-Endpunkt aufruft")
    public void klassifizierungAbholen(String name) {
        antwort = mitToken(tokens.get(name)).header("X-Archiv-Zugangsweg", "tailnet")
                .header("X-Archiv-Erwarteter-Mandant", tokenMandant.get(name))
                .contentType(ContentType.JSON).body("{}").when().post("/api/v1/klassifizierung/abholen");
    }

    @Wenn("der öffentliche Zugang den Klassifizierungs-Endpunkt ohne Token aufruft")
    public void klassifizierungOeffentlich() {
        antwort = given().when().post("/api/v1/klassifizierung/abholen");
    }

    @Wenn("das Token «{word}» mit falschem Geheimnis an «{}» sendet")
    public void falschesGeheimnis(String name, String pfad) {
        String id = ApiToken.lesen(tokens.get(name)).orElseThrow().id();
        String fremdesGeheimnis = ApiToken.neu(zufall).geheimnis();
        antwort = posten(gesendet(ApiToken.PRAEFIX + id + "_" + fremdesGeheimnis), pfad);
    }

    @Wenn("das Token «{word}» mit fremder ID an «{}» sendet")
    public void fremdeId(String name, String pfad) {
        String geheimnis = ApiToken.lesen(tokens.get(name)).orElseThrow().geheimnis();
        String fremdeId = ApiToken.neu(zufall).id();
        antwort = posten(gesendet(ApiToken.PRAEFIX + fremdeId + "_" + geheimnis), pfad);
    }

    @Wenn("ein Token mit unbekannter ID an «{}» sendet")
    public void unbekannteId(String pfad) {
        antwort = posten(gesendet(ApiToken.neu(zufall).text()), pfad);
    }

    @Wenn("ein Bearer-Token «{word}» an «{}» sendet")
    public void kaputtesToken(String wert, String pfad) {
        antwort = posten(gesendet(wert), pfad);
    }

    /** Wie die Verwaltungsseite: mit ausdrücklicher Bestätigung des Umfangs (Pflicht für lesen und generator). */
    @Wenn("«{word}» ein Token «{word}» mit Scope «{word}» anlegt")
    public void perRestAnlegen(String benutzer, String name, String scope) {
        tokenPerRest(benutzer, name, scope, "ohne", "true");
    }

    @Wenn("«{word}» ohne Passkey-Stufe ein Token «{word}» mit Scope «{word}» anlegt")
    public void ohnePasskeyAnlegen(String benutzer, String name, String scope) {
        antwort = given().auth().oauth2(Testanmeldung.token("archiv-test-einfach", benutzer))
                .contentType(ContentType.JSON)
                .body(Map.of("name", "Probe " + name, "scope", scope, "umfangBestaetigt", true))
                .when().post(VERWALTUNG);
    }

    @Wenn("«{word}» ein Token «{word}» mit Scope «{word}» und Ablaufdatum «{word}» anlegt")
    public void perRestAnlegenMitAblauf(String benutzer, String name, String scope, String ablauf) {
        tokenPerRest(benutzer, name, scope, ablauf, "true");
    }

    @Wenn("«{word}» das Lese-Token «{word}» mit Ablauf «{word}» und Bestätigung {word} anlegt")
    public void leseTokenPerRest(String benutzer, String name, String ablauf, String bestaetigt) {
        tokenPerRest(benutzer, name, "lesen", ablauf, bestaetigt);
    }

    /** {@code bestaetigt}: {@code true}, {@code false} oder {@code fehlt}; {@code ablauf}: Stichwort oder {@code ohne}. */
    @Wenn("«{word}» das Token «{word}» mit Scope «{word}», Ablauf «{word}» und Bestätigung {word} anlegt")
    public void tokenPerRest(String benutzer, String name, String scope, String ablauf, String bestaetigt) {
        Map<String, Object> daten = new HashMap<>();
        daten.put("name", "Probe " + name);
        daten.put("scope", scope);
        if (!bestaetigt.equals("fehlt")) {
            daten.put("umfangBestaetigt", Boolean.parseBoolean(bestaetigt));
        }
        if (!ablauf.equals("ohne")) {
            daten.put("gueltigBis", datum(ablauf).toString());
        }
        antwort = given().auth().oauth2(Testanmeldung.passkeyToken(benutzer)).contentType(ContentType.JSON)
                .body(daten).when().post(VERWALTUNG);
        if (antwort.statusCode() == 201) {
            merken(name, antwort.path("token"));
            tokenMandant.put(name, benutzer.substring(benutzer.indexOf('-') + 1));
        }
    }

    @Dann("in «{word}» ist kein Token «{word}» angelegt")
    public void tokenNichtAngelegt(String mandant, String name) throws SQLException {
        assertThat(abfragen("select id from public.api_client where mandant = ? and name = ?",
                mandant, "Probe " + name)).isEmpty();
    }

    @Dann("das Zugriffsprotokoll von «{word}» enthält seit dem gemerkten Stand die Passkey-Verweigerung")
    public void passkeyVerweigerung(String mandant) throws SQLException {
        assertThat(abfragen("select aktion, details from " + schema(mandant)
                + ".zugriff_protokoll where id > " + stand.get(mandant)
                + " and aktion = 'VERWEIGERT' and details ->> 'fehlercode' = 'ZWEITER_FAKTOR_NOETIG'"))
                .hasSize(1);
    }

    @Dann("in «{word}» ist kein Lese-Token «{word}» angelegt")
    public void leseTokenNichtAngelegt(String mandant, String name) throws SQLException {
        assertThat(abfragen("select id from public.api_client where mandant = ? and name = ? and scope = 'lesen'",
                mandant, "Probe " + name)).isEmpty();
    }

    @Wenn("das Lese-Kommando für «{word}» das Token «{word}» mit Ablauf «{word}» ausstellt")
    public void leseTokenPerKommando(String mandant, String name, String ablauf) {
        ByteArrayOutputStream aus = new ByteArrayOutputStream();
        ByteArrayOutputStream fehler = new ByteArrayOutputStream();
        List<String> argumente = new ArrayList<>(List.of("erstellen", mandant, "Probe " + name, "lesen",
                "--halter", "person-synthetisch"));
        if (!ablauf.equals("ohne")) {
            argumente.addAll(List.of("--gueltig-bis", datum(ablauf).toString()));
        }
        exitCode = kommando.ausfuehren(argumente,
                new PrintStream(aus, true, StandardCharsets.UTF_8), new PrintStream(fehler, true, StandardCharsets.UTF_8));
        kommandoFehler = fehler.toString(StandardCharsets.UTF_8);
        if (exitCode == 0) {
            String token = aus.toString(StandardCharsets.UTF_8).strip();
            merken(name, token);
            tokenMandant.put(name, mandant);
            assertThat(kommandoFehler).doesNotContain(ApiToken.lesen(token).orElseThrow().geheimnis());
        } else {
            assertThat(aus.toString(StandardCharsets.UTF_8)).isEmpty();
        }
    }

    @Dann("das Lese-Kommando endet mit Exit {int}")
    public void leseKommandoEndet(int erwartet) {
        assertThat(exitCode).as(kommandoFehler).isEqualTo(erwartet);
    }

    @Dann("der Alarm für Token «{word}» ist für den Überwachungstakt vorgemerkt")
    public void alarmVorgemerkt(String name) throws SQLException {
        ApiToken token = ApiToken.lesen(tokens.get(name)).orElseThrow();
        String schema = schema(tokenMandant.get(name));
        assertThat(abfragen("select a.gemeldet from " + schema + ".alarm a join " + schema
                        + ".api_token_alarm t on t.schluessel = a.schluessel where t.token_id = ?", token.id()))
                .singleElement().satisfies(a -> assertThat(a.get("gemeldet")).isNull());
    }

    @Dann("für das Token «{word}» wurde {int} Alarm an «{word}» zugestellt")
    @Dann("für das Token «{word}» wurden {int} Alarme an «{word}» zugestellt")
    public void tokenAlarme(String name, int anzahl, String benutzer) throws SQLException {
        ueberwachung.pruefen();
        ApiToken token = ApiToken.lesen(tokens.get(name)).orElseThrow();
        String mandant = tokenMandant.get(name);
        String benutzerId = benutzer.equals("system-kommando") ? "system:kommando" : Testanmeldung.sub(benutzer);
        List<Map<String, String>> alarme = abfragen("select t.scope, t.benutzer, t.ablauf, a.erstmals, a.gemeldet "
                + "from " + schema(mandant) + ".api_token_alarm t join " + schema(mandant)
                + ".alarm a on t.schluessel = a.schluessel where t.token_id = ? order by a.erstmals", token.id());
        assertThat(alarme).hasSize(anzahl).allSatisfy(a -> {
            assertThat(a.get("scope")).isEqualTo("lesen");
            assertThat(a.get("benutzer")).isEqualTo(benutzerId);
            assertThat(a.get("ablauf")).isNotNull();
            assertThat(a.get("erstmals")).isNotNull();
            assertThat(a.get("gemeldet")).isNotNull();
        });
        String mailpit = "http://localhost:" + mailpitPort.orElseThrow();
        Response suche = given().baseUri(mailpit).queryParam("query", token.id()).get("/api/v1/search");
        assertThat(suche.statusCode()).isEqualTo(200);
        List<Map<String, Object>> nachrichten = suche.jsonPath().getList("messages");
        assertThat(nachrichten).hasSize(anzahl);
        for (Map<String, Object> nachricht : nachrichten) {
            Response mail = given().baseUri(mailpit).get("/api/v1/message/" + nachricht.get("ID"));
            assertThat(mail.jsonPath().<String>getString("Subject"))
                    .isEqualTo("UriNet Archiv: API-Token ausgestellt/geändert");
            assertThat(mail.jsonPath().<String>getList("To.Address")).containsExactly("inhaber@example.invalid");
            String text = mail.jsonPath().getString("Text");
            assertThat(text).contains("Mandant: " + mandant, "Token-ID: " + token.id(), "Scope: lesen",
                    "Ablauf: ", "Zeitpunkt: ", "Ausstellende Benutzer-ID: " + benutzerId)
                    .doesNotContain(token.geheimnis());
        }
    }

    @Dann("das Lese-Token «{word}» ist dem Inhaber «{word}» zugeordnet und nur als Prüfwert gespeichert")
    public void leseTokenGespeichert(String name, String inhaber) throws SQLException {
        ApiToken token = ApiToken.lesen(tokens.get(name)).orElseThrow();
        String halter = Testanmeldung.sub(inhaber);
        List<Map<String, String>> zeilen = abfragen("select mandant, scope, halter, geheimnis_hash from "
                + "public.api_client where id = ?", token.id());
        assertThat(zeilen).singleElement().satisfies(z -> {
            assertThat(z.get("mandant")).isEqualTo(tokenMandant.get(name));
            assertThat(z.get("scope")).isEqualTo("lesen");
            assertThat(z.get("halter")).isEqualTo(halter);
            assertThat(z.get("geheimnis_hash")).doesNotContain(token.geheimnis(), token.text());
        });
        assertThat(abfragen("select name from " + schema(tokenMandant.get(name))
                + ".benutzer_verzeichnis where benutzer = ? order by id desc limit 1", ApiToken.principal(token.id())))
                .singleElement().satisfies(z -> assertThat(z.get("name")).isEqualTo(inhaber));
    }

    @Dann("die Lese-Token-Liste enthält «{word}» mit Halter «{word}» und ohne Geheimnis")
    public void leseTokenInListe(String name, String inhaber) {
        ApiToken token = ApiToken.lesen(tokens.get(name)).orElseThrow();
        List<Map<String, Object>> liste = antwort.jsonPath().getList("");
        assertThat(liste).filteredOn(e -> token.id().equals(e.get("id"))).singleElement()
                .satisfies(e -> {
                    assertThat(e).containsEntry("halter", inhaber).containsEntry("scope", "lesen")
                            .containsEntry("aktiv", true);
                    assertThat(e.get("gueltigBis")).isNotNull();
                });
        assertThat(antwort.asString()).doesNotContain(token.text(), token.geheimnis());
    }

    @Dann("das Lese-Token «{word}» hat im Protokoll von «{word}» die Aktion «{word}» mit Halter und Ablauf")
    public void leseEreignis(String name, String mandant, String aktion) throws SQLException {
        ApiToken token = ApiToken.lesen(tokens.get(name)).orElseThrow();
        assertThat(abfragen("select benutzer, details from " + schema(mandant)
                + ".zugriff_protokoll where aktion = ? and details ->> 'tokenId' = ?", aktion, token.id()))
                .singleElement().satisfies(e -> {
                    assertThat(e.get("benutzer")).isNotBlank();
                    assertThat(e.get("details")).contains("halter", "gueltigBis", token.id())
                            .doesNotContain(token.text(), token.geheimnis());
                });
    }

    @Dann("Alarm und Protokoll «{word}» von Token «{word}» enthalten dieselbe Quelladresse")
    public void alarmUndProtokollHabenQuelladresse(String aktion, String name) throws SQLException {
        ApiToken token = ApiToken.lesen(tokens.get(name)).orElseThrow();
        String schema = schema(tokenMandant.get(name));
        assertThat(abfragen("select p.ip from " + schema + ".zugriff_protokoll p join " + schema
                        + ".api_token_alarm t on t.token_id = p.details ->> 'tokenId' "
                        + "and p.ip = t.ip::inet where p.aktion = ? and t.token_id = ?",
                aktion, token.id())).isNotEmpty();
    }

    @Wenn("«{word}» den Ablauf des Tokens «{word}» auf «{word}» setzt")
    public void ablaufSetzen(String benutzer, String name, String ablauf) {
        String id = ApiToken.lesen(tokens.get(name)).orElseThrow().id();
        antwort = given().auth().oauth2(Testanmeldung.passkeyToken(benutzer)).contentType(ContentType.JSON)
                .body(Map.of("gueltigBis", datum(ablauf).toString()))
                .when().put(VERWALTUNG + "/" + id + "/gueltig-bis");
    }

    @Wenn("«{word}» ohne Passkey-Stufe den Ablauf des Tokens «{word}» auf «{word}» setzt")
    public void ablaufOhnePasskeySetzen(String benutzer, String name, String ablauf) {
        String id = ApiToken.lesen(tokens.get(name)).orElseThrow().id();
        antwort = given().auth().oauth2(Testanmeldung.token("archiv-test-einfach", benutzer)).contentType(ContentType.JSON)
                .body(Map.of("gueltigBis", datum(ablauf).toString()))
                .when().put(VERWALTUNG + "/" + id + "/gueltig-bis");
    }

    @Wenn("«{word}» ohne Passkey-Stufe den Ablauf des Tokens «{word}» entfernt")
    public void ablaufOhnePasskeyEntfernen(String benutzer, String name) {
        String id = ApiToken.lesen(tokens.get(name)).orElseThrow().id();
        antwort = given().auth().oauth2(Testanmeldung.token("archiv-test-einfach", benutzer)).when()
                .delete(VERWALTUNG + "/" + id + "/gueltig-bis");
    }

    @Wenn("«{word}» den Ablauf des Tokens «{word}» ohne Datum setzt")
    public void ablaufOhneDatumSetzen(String benutzer, String name) {
        String id = ApiToken.lesen(tokens.get(name)).orElseThrow().id();
        antwort = given().auth().oauth2(Testanmeldung.passkeyToken(benutzer)).contentType(ContentType.JSON)
                .body(Map.of())
                .when().put(VERWALTUNG + "/" + id + "/gueltig-bis");
    }

    @Wenn("«{word}» den Ablauf des Tokens «{word}» entfernt")
    public void ablaufEntfernen(String benutzer, String name) {
        String id = ApiToken.lesen(tokens.get(name)).orElseThrow().id();
        antwort = given().auth().oauth2(Testanmeldung.passkeyToken(benutzer)).when()
                .delete(VERWALTUNG + "/" + id + "/gueltig-bis");
    }

    @Angenommen("der Stand des Zugriffsprotokolls von «{word}» ist für Ablaufänderungen gemerkt")
    public void ablaufStandMerken(String mandant) throws SQLException {
        standMerken(mandant);
    }

    @Wenn("«{word}» die Tokens auflistet")
    public void auflisten(String benutzer) {
        antwort = given().auth().oauth2(Testanmeldung.token(benutzer)).when().get(VERWALTUNG);
    }

    @Wenn("«{word}» das Token «{word}» widerruft")
    public void widerrufen(String benutzer, String name) {
        letzterBenutzer = benutzer;
        letzteUnbekannteId = UUID.randomUUID();
        antwort = given().auth().oauth2(Testanmeldung.token(benutzer)).when()
                .delete(VERWALTUNG + "/" + ApiToken.lesen(tokens.get(name)).orElseThrow().id());
    }

    @Wenn("«{word}» ein Token mit der ID «{word}» widerruft")
    public void widerrufenId(String benutzer, String id) {
        antwort = given().auth().oauth2(Testanmeldung.token(benutzer)).when().delete(VERWALTUNG + "/" + id);
    }

    @Wenn("das Token «{word}» die Tokens auflistet")
    public void tokenListet(String name) {
        antwort = mitToken(tokens.get(name)).when().get(VERWALTUNG);
    }

    @Wenn("das Token «{word}» ein Token anlegt")
    public void tokenLegtAn(String name) {
        antwort = mitToken(tokens.get(name)).contentType(ContentType.JSON)
                .body(Map.of("name", "Probe von Token", "scope", "import")).when().post(VERWALTUNG);
    }

    @Wenn("das Token «{word}» das Token «{word}» widerruft")
    public void tokenWiderruft(String name, String ziel) {
        antwort = mitToken(tokens.get(name)).when()
                .delete(VERWALTUNG + "/" + ApiToken.lesen(tokens.get(ziel)).orElseThrow().id());
    }

    @Wenn("«{word}» ein Token mit unbekannter gültiger ID widerruft")
    public void widerrufenUnbekannt(String benutzer) {
        widerrufenId(benutzer, ApiToken.neu(zufall).id());
    }

    @Wenn("das Kommando «token erstellen {word} {word} {word}» läuft")
    public void kommandoLaeuft(String mandant, String name, String scope) {
        ByteArrayOutputStream aus = new ByteArrayOutputStream();
        ByteArrayOutputStream fehler = new ByteArrayOutputStream();
        exitCode = kommando.ausfuehren(List.of("erstellen", mandant, name, scope),
                new PrintStream(aus, true, StandardCharsets.UTF_8), new PrintStream(fehler, true, StandardCharsets.UTF_8));
        assertThat(aus.toString(StandardCharsets.UTF_8)).as("kein Token auf stdout").isEmpty();
        kommandoFehler = fehler.toString(StandardCharsets.UTF_8);
    }

    @Dann("endet das Kommando mit Exit {int} und meldet «{word}»")
    public void kommandoEndet(int erwartet, String fehlercode) {
        assertThat(exitCode).as(kommandoFehler).isEqualTo(erwartet);
        assertThat(kommandoFehler).contains(fehlercode);
    }

    @Dann("antwortet das Archiv auf die Token-Anfrage mit Status {int}")
    public void status(int status) {
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(status);
    }

    @Dann("antwortet das Archiv auf die Token-Anfrage mit Status {int} und Fehlercode «{word}»")
    public void fehlercode(int status, String fehlercode) {
        assertThat(ProblemDetails.pruefen(antwort, status)).isEqualTo(fehlercode);
        geheimnisseFehlenIn(antwort.asString());
    }

    @Dann("ist die Token-Ablehnung wie bei einer unbekannten ID")
    public void unbekannteIdGegenprobe() {
        Response unbekannt = given().auth().oauth2(Testanmeldung.token(letzterBenutzer)).when()
                .delete(VERWALTUNG + "/" + letzteUnbekannteId);
        assertThat(unbekannt.statusCode()).isEqualTo(antwort.statusCode());
        assertThat(apiFehler(antwort)).isEqualTo(apiFehler(unbekannt));
    }

    @Dann("enthält die Antwort das Token «{word}» genau dieses eine Mal, nicht zwischenspeicherbar")
    public void tokenEinmal(String name) {
        assertThat(antwort.statusCode()).isEqualTo(201);
        assertThat(antwort.header("Cache-Control")).isEqualTo("no-store");
        String token = tokens.get(name);
        assertThat(ApiToken.lesen(token)).isPresent();
        assertThat(antwort.<String>path("id")).isEqualTo(ApiToken.lesen(token).orElseThrow().id());
        assertThat(antwort.<String>path("scope")).isNotBlank();
    }

    @Dann("enthält die Antwort das Ablaufdatum «{word}»")
    public void ablaufdatumInAntwort(String ablauf) {
        Instant erwartet = datum(ablauf).plusDays(1).atStartOfDay(ZEITZONE).toInstant();
        assertThat(Instant.parse(antwort.<String>path("gueltigBis"))).isEqualTo(erwartet);
    }

    @Dann("enthält die Liste das Token «{word}» mit aktiv {word}, ohne Geheimnis und ohne Hash")
    public void inListe(String name, String aktiv) {
        assertThat(antwort.statusCode()).isEqualTo(200);
        String id = ApiToken.lesen(tokens.get(name)).orElseThrow().id();
        List<Map<String, Object>> liste = antwort.jsonPath().getList("");
        Map<String, Object> eintrag = liste.stream().filter(e -> id.equals(e.get("id"))).findFirst().orElseThrow();
        assertThat(eintrag).containsOnlyKeys("id", "name", "scope", "aktiv", "erstellt", "zuletzt", "webseite",
                "hoechsteStufe", "gueltigBis", "absenderPruefen", "halter").containsEntry("name", "Probe " + name)
                .containsEntry("aktiv", Boolean.parseBoolean(aktiv)).containsEntry("webseite", null)
                .containsEntry("hoechsteStufe", null).containsEntry("gueltigBis", null)
                .containsEntry("absenderPruefen", false);
        assertThat(eintrag.get("erstellt")).isNotNull();
        assertThat(antwort.asString()).doesNotContain("hmac-sha256");
        geheimnisseFehlenIn(antwort.asString());
    }

    @Dann("hat das Token «{word}» in der Liste das Ablaufdatum «{word}»")
    public void ablaufdatumInListe(String name, String ablauf) {
        String id = ApiToken.lesen(tokens.get(name)).orElseThrow().id();
        List<Map<String, Object>> liste = antwort.jsonPath().getList("");
        Map<String, Object> eintrag = liste.stream().filter(e -> id.equals(e.get("id"))).findFirst().orElseThrow();
        Instant erwartet = datum(ablauf).plusDays(1).atStartOfDay(ZEITZONE).toInstant();
        assertThat(Instant.parse((String) eintrag.get("gueltigBis"))).isEqualTo(erwartet);
    }

    @Dann("hat das Token «{word}» in der Liste kein Ablaufdatum")
    public void keinAblaufdatumInListe(String name) {
        String id = ApiToken.lesen(tokens.get(name)).orElseThrow().id();
        List<Map<String, Object>> liste = antwort.jsonPath().getList("");
        Map<String, Object> eintrag = liste.stream().filter(e -> id.equals(e.get("id"))).findFirst().orElseThrow();
        assertThat(eintrag).containsEntry("gueltigBis", null);
    }

    @Dann("ist beim Token «{word}» die letzte Verwendung eingetragen")
    public void zuletzt(String name) {
        String id = ApiToken.lesen(tokens.get(name)).orElseThrow().id();
        List<Map<String, Object>> liste = antwort.jsonPath().getList("");
        assertThat(liste).filteredOn(e -> id.equals(e.get("id"))).singleElement()
                .satisfies(e -> assertThat(e.get("zuletzt")).isNotNull());
    }

    @Dann("enthält die Liste das Token «{word}» nicht")
    public void nichtInListe(String name) {
        assertThat(antwort.statusCode()).isEqualTo(200);
        assertThat(antwort.asString()).doesNotContain(ApiToken.lesen(tokens.get(name)).orElseThrow().id());
    }

    @Dann("das Zugriffsprotokoll von «{word}» hat für das Token «{word}» genau einen Eintrag «{word}» ohne Rolle")
    public void protokoll(String mandant, String name, String aktion) throws SQLException {
        String id = ApiToken.lesen(tokens.get(name)).orElseThrow().id();
        List<Map<String, String>> eintraege = abfragen("select benutzer, rolle, aktion from " + schema(mandant)
                + ".zugriff_protokoll where benutzer = ?", ApiToken.principal(id));
        assertThat(eintraege).singleElement().satisfies(e -> {
            assertThat(e.get("aktion")).isEqualTo(aktion);
            assertThat(e.get("rolle")).isNull();
        });
    }

    @Dann("das Zugriffsprotokoll von «{word}» hat seit dem gemerkten Stand keinen Eintrag eines Tokens")
    public void keinTokenEintrag(String mandant) throws SQLException {
        assertThat(abfragen("select benutzer from " + schema(mandant) + ".zugriff_protokoll where id > "
                + stand.get(mandant) + " and benutzer like 'token:%'")).isEmpty();
    }

    @Dann("das Zugriffsprotokoll von «{word}» enthält seit dem gemerkten Stand zwei Aktionen «AENDERN» ohne Geheimnis")
    public void ablaufAenderungenProtokolliert(String mandant) throws SQLException {
        List<Map<String, String>> eintraege = abfragen("select aktion, details from " + schema(mandant)
                + ".zugriff_protokoll where id > " + stand.get(mandant) + " and aktion = 'AENDERN'");
        assertThat(eintraege).hasSize(2);
        String verwaltet = ApiToken.lesen(tokens.get("verwaltet")).orElseThrow().id();
        for (Map<String, String> eintrag : eintraege) {
            assertThat(eintrag.get("details")).as("Details nennen das geänderte Token").contains(verwaltet);
            for (String token : tokens.values()) {
                if (eintrag.get("details") != null) {
                    assertThat(eintrag.get("details"))
                            .doesNotContain(ApiToken.lesen(token).orElseThrow().geheimnis());
                }
            }
        }
    }

    @Dann("das Zugriffsprotokoll von «{word}» hat für das Token «{word}» genau einen Eintrag «{word}» mit Schlüssel-ID ohne Geheimnis")
    public void schluesselereignis(String mandant, String name, String aktion) throws SQLException {
        ApiToken token = ApiToken.lesen(tokens.get(name)).orElseThrow();
        List<Map<String, String>> eintraege = abfragen("select aktion, details from " + schema(mandant)
                + ".zugriff_protokoll where aktion = ? and details ->> 'tokenId' = ?", aktion, token.id());
        assertThat(eintraege).singleElement().satisfies(e -> {
            assertThat(e.get("details")).contains(token.id()).doesNotContain(token.geheimnis(), token.text());
        });
    }

    /** Spec 15, Aufgabe 51.3: auch die Protokolleinsicht (Spec 01, 10.5) zeigt das Geheimnis nie. */
    @Dann("die Protokolleinsicht von «{word}» nennt das Lese-Token «{word}» ohne Geheimnis")
    public void protokollEinsichtOhneGeheimnis(String benutzer, String name) {
        ApiToken token = ApiToken.lesen(tokens.get(name)).orElseThrow();
        Response seite = given().auth().oauth2(Testanmeldung.token(benutzer)).queryParam("groesse", 100)
                .when().get("/api/v1/protokoll");
        assertThat(seite.statusCode()).as(seite.asString()).isEqualTo(200);
        assertThat(seite.header("Cache-Control")).contains("no-store");
        assertThat(seite.asString()).contains(token.id()).doesNotContain(token.text(), token.geheimnis());
    }

    @Dann("kein Logeintrag enthält das Geheimnis eines Tokens")
    public void logOhneGeheimnis() {
        assertThat(tokens).isNotEmpty();
        geheimnisseFehlenIn(mitschnitt.volltext());
    }

    @Dann("kein Logeintrag enthält einen gesendeten Token-Wert oder das Geheimnis eines Tokens")
    public void logOhneGesendeteWerte() {
        assertThat(gesendet).isNotEmpty();
        logOhneGeheimnis();
    }

    @After
    public void aufraeumen() {
        assertAll("API-Tokens zurücksetzen",
                () -> {
                    if (mitschnitt != null) mitschnitt.close();
                },
                () -> assertAll("Uploads entfernen", hochgeladen.entrySet().stream().<Executable>map(eintrag -> () -> {
                    Set<String> ordner = new HashSet<>(eintrag.getValue().stream().map(id -> "/" + id + "/").toList());
                    assertAll("Mandant zurücksetzen",
                            () -> ausfuehren("delete from public.auftrag where typ = 'VERARBEITEN' "
                                            + "and nutzlast->>'dokumentId' = any (string_to_array(?, ','))",
                                    String.join(",", eintrag.getValue().stream().map(UUID::toString).toList())),
                            () -> Testdokumente.loeschen(datenbank.get(), eintrag.getKey(), eintrag.getValue()),
                            () -> TestAblage.loeschen(eintrag.getKey(), "eingang/",
                                    s -> ordner.stream().anyMatch(s::contains)));
                })),
                () -> assertAll("Tokens entfernen", tokenIds.stream().<Executable>map(id -> () -> {
                    lesenTokenWiderrufen(id);
                    String name = tokens.entrySet().stream()
                            .filter(e -> ApiToken.lesen(e.getValue()).orElseThrow().id().equals(id))
                            .map(Map.Entry::getKey).findFirst().orElseThrow();
                    ausfuehren("delete from " + schema(tokenMandant.get(name))
                            + ".alarm where schluessel in (select schluessel from "
                            + schema(tokenMandant.get(name)) + ".api_token_alarm where token_id = ?)", id);
                    ausfuehren("delete from public.api_client where id = ?", id);
                })),
                () -> assertAll("Testmandanten entfernen", mandanten.stream().<Executable>map(code -> () ->
                        assertAll("Mandant entfernen",
                                () -> ausfuehren("delete from public.api_client where mandant = ?", code),
                                () -> ausfuehren("delete from public.mandant where code = ?", code)))));
    }

    private void merken(String name, String token) {
        tokens.put(name, token);
        tokenIds.add(ApiToken.lesen(token).orElseThrow().id());
    }

    private void lesenTokenWiderrufen(String id) {
        String name = tokens.entrySet().stream()
                .filter(e -> ApiToken.lesen(e.getValue()).map(t -> t.id().equals(id)).orElse(false))
                .map(Map.Entry::getKey).findFirst().orElseThrow();
        String mandant = tokenMandant.get(name);
        if (mandant == null) {
            throw new IllegalStateException("Mandant des Test-Tokens fehlt");
        }
        MandantCode code = new MandantCode(mandant);
        verwaltung.liste(code).stream()
                .filter(client -> client.id().equals(id))
                .filter(client -> client.scope() == ApiTokenScope.LESEN && client.aktiv())
                .findFirst()
                .ifPresent(client -> verwaltung.widerrufen(code, id, Optional.empty()));
    }

    private void geheimnisseFehlenIn(String text) {
        for (String token : tokens.values()) {
            assertThat(text).doesNotContain(ApiToken.lesen(token).orElseThrow().geheimnis());
        }
        for (String wert : gesendet) {
            assertThat(text).as("gesendeter Wert im Text").doesNotContain(wert);
            ApiToken.lesen(wert).ifPresent(t -> assertThat(text).doesNotContain(t.geheimnis()));
        }
    }

    private LocalDate datum(String ablauf) {
        LocalDate heute = LocalDate.now(uhr.withZone(ZEITZONE));
        return switch (ablauf) {
            case "gestern" -> heute.minusDays(1);
            case "morgen" -> heute.plusDays(1);
            case "in-einem-jahr" -> heute.plusYears(1);
            case "zu-spaet" -> heute.plusYears(1).plusDays(1);
            case "in-fuenf-jahren" -> heute.plusYears(5);
            case "fuenf-jahre-und-ein-tag" -> heute.plusYears(5).plusDays(1);
            case "in-sechs-jahren" -> heute.plusYears(6);
            default -> throw new IllegalArgumentException("Unbekanntes Ablaufdatum im Testszenario");
        };
    }

    /**
     * Upload und Generator bekommen eine frische synthetische PDF (multipart), der Generator dazu Metadaten mit der Art
     * aus {@code ?art=} (sonst {@code PROJEKTDOKUMENT}); die anderen Pfade eine leere Anfrage.
     */
    private static Response posten(RequestSpecification anfrage, String pfad) {
        if (uploadPfad(pfad)) {
            return anfrage.multiPart("dateien", "probe.pdf", Testdateien.pdf(), "application/pdf").when().post(pfad);
        }
        if (pfad.startsWith(GENERATOR)) {
            String art = pfad.contains("?art=") ? pfad.substring(pfad.indexOf("?art=") + 5) : "PROJEKTDOKUMENT";
            return anfrage.multiPart("datei", "probe.pdf", Testdateien.pdf(), "application/pdf")
                    .multiPart("metadaten", "{\"art\":\"" + art + "\",\"titel\":\"Probe\",\"projekt\":\"Probe\"}")
                    .when().post(GENERATOR);
        }
        return anfrage.when().post(pfad);
    }

    private static boolean uploadPfad(String pfad) {
        return UPLOAD.equals(pfad) || pfad.startsWith(UPLOAD + "?");
    }

    private RequestSpecification gesendet(String wert) {
        gesendet.add(wert);
        return mitToken(wert);
    }

    private static ApiFehler apiFehler(Response antwort) {
        return new ApiFehler(antwort.path("type"), antwort.path("title"), antwort.path("detail"),
                antwort.path("fehlercode"));
    }

    private static RequestSpecification mitToken(String token) {
        return given().header("Authorization", "Bearer " + token);
    }

    private static String schema(String mandant) {
        return new MandantCode(mandant).schema();
    }

    private void ausfuehren(String sql, String... werte) throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement befehl = verbindung.prepareStatement(sql)) {
            for (int i = 0; i < werte.length; i++) {
                befehl.setString(i + 1, werte[i]);
            }
            befehl.executeUpdate();
        }
    }

    private List<Map<String, String>> abfragen(String sql, String... werte) throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement befehl = verbindung.prepareStatement(sql)) {
            for (int i = 0; i < werte.length; i++) {
                befehl.setString(i + 1, werte[i]);
            }
            List<Map<String, String>> zeilen = new ArrayList<>();
            try (ResultSet zeile = befehl.executeQuery()) {
                int spalten = zeile.getMetaData().getColumnCount();
                while (zeile.next()) {
                    Map<String, String> werteDerZeile = new LinkedHashMap<>();
                    for (int s = 1; s <= spalten; s++) {
                        werteDerZeile.put(zeile.getMetaData().getColumnLabel(s), zeile.getString(s));
                    }
                    zeilen.add(werteDerZeile);
                }
            }
            return zeilen;
        }
    }
}
