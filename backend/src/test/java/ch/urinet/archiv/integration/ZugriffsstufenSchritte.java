package ch.urinet.archiv.integration;

import ch.urinet.archiv.dokument.Testdokumente;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.protokoll.domain.IpAdresse;
import ch.urinet.archiv.sicherheit.ProblemDetails;
import ch.urinet.archiv.sicherheit.application.WebseitenSchluesselVerwaltung;
import ch.urinet.archiv.sicherheit.domain.ApiToken;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.agroal.api.AgroalDataSource;
import io.cucumber.datatable.DataTable;
import io.cucumber.java.After;
import io.cucumber.java.de.Angenommen;
import io.cucumber.java.de.Dann;
import io.cucumber.java.de.Wenn;
import io.restassured.RestAssured;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import org.junit.jupiter.api.function.Executable;

import java.io.IOException;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertAll;

/**
 * Schritte zu den Zugriffsstufen der Webseiten-Schnittstelle (Spec 03, Aufgabe 11.1) gegen die Probe
 * {@code /public/v1/probe/stufe} und {@code /public/v1/probe/dokumente}. Schlüssel und Testdokumente (Titel
 * {@code stufentest-<name>}, nur synthetische Daten) entstehen zur Laufzeit und werden danach gelöscht.
 */
public class ZugriffsstufenSchritte {

    private static final String PROBE = "/public/v1/probe";
    private static final ObjectMapper JSON = new ObjectMapper();

    @Inject
    WebseitenSchluesselVerwaltung verwaltung;

    @Inject
    Instance<AgroalDataSource> datenbank;

    private final Map<String, String> schluessel = new HashMap<>();
    private final List<String> tokenIds = new ArrayList<>();
    private final Map<String, Dokument> dokumente = new LinkedHashMap<>();
    private long protokollStand;
    private Response antwort;
    private Response vergleich;
    private Integer roherStatus;
    private String roherAntwort;

    private record Dokument(String mandant, UUID id) {
    }

    @After
    public void aufraeumen() {
        Map<String, List<UUID>> jeMandant = new HashMap<>();
        dokumente.values().forEach(d -> jeMandant.computeIfAbsent(d.mandant(), m -> new ArrayList<>()).add(d.id()));
        assertAll("Webseiten-Zugriffsstufen zurücksetzen",
                () -> assertAll("Tokens entfernen", tokenIds.stream().<Executable>map(id -> () -> {
                    try (Connection verbindung = datenbank.get().getConnection();
                         PreparedStatement befehl = verbindung.prepareStatement("delete from public.api_client where id = ?")) {
                        befehl.setString(1, id);
                        befehl.executeUpdate();
                    }
                })),
                () -> assertAll("Dokumente entfernen", jeMandant.entrySet().stream().<Executable>map(e -> () ->
                        Testdokumente.loeschen(datenbank.get(), e.getKey(), e.getValue()))));
        dokumente.clear();
        tokenIds.clear();
        schluessel.clear();
        roherStatus = null;
        roherAntwort = null;
    }

    @Angenommen("der Lese-Schlüssel «{word}» der Webseite «{word}» im Mandanten «{word}» hat die höchste Stufe «{word}»")
    public void leseSchluessel(String name, String webseite, String mandant, String stufe) {
        String text = verwaltung.erstellen(mandant, webseite, "lesen", stufe, false).token().text();
        tokenIds.add(ApiToken.lesen(text).orElseThrow().id());
        schluessel.put(name, text);
    }

    /** Spalten: name, status, vertraulichkeit, zugriff, veroeffentlicht; «-» lässt das Feld weg. */
    @Angenommen("im Mandanten «{word}» liegen diese Stufentest-Dokumente:")
    public void dokumenteAnlegen(String mandant, DataTable tabelle) throws SQLException {
        for (Map<String, String> zeile : tabelle.asMaps()) {
            UUID id = Testdokumente.anlegen(datenbank.get(), new Testdokumente.Angaben(mandant, null,
                    zeile.get("vertraulichkeit"), true, "probe", null, zeile.get("status")));
            dokumente.put(zeile.get("name"), new Dokument(mandant, id));
            List<String> felder = new ArrayList<>();
            if (!"-".equals(zeile.get("zugriff"))) {
                // Bezeichner stehen als JSON-String, alles andere («1», «null», «["vorstand"]») roh
                String zugriff = zeile.get("zugriff");
                felder.add("\"zugriff\": " + (zugriff.matches("[a-z]+") && !"null".equals(zugriff)
                        ? "\"" + zugriff + "\"" : zugriff));
            }
            String veroeffentlicht = zeile.get("veroeffentlicht");
            if (!"-".equals(veroeffentlicht)) {
                // «"true"» (mit Anführungszeichen) steht für den JSON-String, «true» für den Wahrheitswert
                felder.add("\"veroeffentlicht\": " + veroeffentlicht);
            }
            try (Connection verbindung = datenbank.get().getConnection();
                 PreparedStatement befehl = verbindung.prepareStatement("update " + new MandantCode(mandant).schema()
                         + ".dokument set titel = ?, zusatz = ?::jsonb where id = ?")) {
                befehl.setString(1, "stufentest-" + zeile.get("name"));
                befehl.setString(2, "{" + String.join(", ", felder) + "}");
                befehl.setObject(3, id);
                befehl.executeUpdate();
            }
        }
    }

    @Angenommen("der Erfassungs-Schlüssel «{word}» der Webseite «{word}» im Mandanten «{word}» ist angelegt")
    public void erfassungsSchluessel(String name, String webseite, String mandant) {
        String text = verwaltung.erstellen(mandant, webseite, "erfassung", null, false).token().text();
        tokenIds.add(ApiToken.lesen(text).orElseThrow().id());
        schluessel.put(name, text);
    }

    @Angenommen("der Stand des Zugriffsprotokolls von «{word}» ist für die Stufenprüfung gemerkt")
    public void protokollStand(String mandant) throws SQLException {
        protokollStand = hoechsteProtokollId(mandant);
    }

    @Dann("das Zugriffsprotokoll von «{word}» hat genau einen neuen Eintrag VERWEIGERT NICHT_ERLAUBT mit Quelladresse, ohne Dokument und Header-Werte")
    public void verweigerungProtokolliert(String mandant) throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection(); PreparedStatement abfrage = verbindung.prepareStatement(
                "select aktion, dokument_id::text, host(ip), details->>'fehlercode', details::text from "
                        + new MandantCode(mandant).schema() + ".zugriff_protokoll where id > ?")) {
            abfrage.setLong(1, protokollStand);
            try (ResultSet zeile = abfrage.executeQuery()) {
                assertThat(zeile.next()).as("ein neuer Eintrag").isTrue();
                assertThat(zeile.getString(1)).isEqualTo("VERWEIGERT");
                assertThat(zeile.getString(2)).as("Dokument").isNull();
                assertThat(IpAdresse.aus(zeile.getString(3))).as("gültige Quelladresse").isPresent();
                assertThat(zeile.getString(4)).isEqualTo("NICHT_ERLAUBT");
                assertThat(zeile.getString(5)).as("Einzelheiten ohne Header-Wert").doesNotContain("vorstand")
                        .doesNotContain("mitglieder").doesNotContain("192.0.2");
                assertThat(zeile.next()).as("genau ein neuer Eintrag").isFalse();
            }
        }
    }

    private long hoechsteProtokollId(String mandant) throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection(); Statement befehl = verbindung.createStatement();
             ResultSet zeile = befehl.executeQuery("select coalesce(max(id), 0) from "
                     + new MandantCode(mandant).schema() + ".zugriff_protokoll")) {
            zeile.next();
            return zeile.getLong(1);
        }
    }

    @Wenn("der Schlüssel «{word}» «{}» per POST mit den Headern X-Archiv-Zugriff «{}» und X-Archiv-Client «{}» aufruft")
    public void postMitLeseHeadern(String name, String pfad, String zugriff, String client) {
        antwort = anfrage(name).header("X-Archiv-Zugriff", zugriff).header("X-Archiv-Client", client).when().post(pfad);
    }

    @Wenn("der Schlüssel «{word}» «{}» ohne Stufen-Header aufruft")
    public void ohneHeader(String name, String pfad) {
        antwort = anfrage(name).when().get(pfad);
    }

    @Wenn("der Schlüssel «{word}» «{}» mit dem Header «{}» und dem Wert «{}» aufruft")
    public void mitHeader(String name, String pfad, String header, String wert) {
        antwort = anfrage(name).header(header, wert).when().get(pfad);
    }

    @Wenn("der Schlüssel «{word}» «{}» mit zwei Headern «{}» und den Werten «{}» und «{}» aufruft")
    public void mitZweiHeadern(String name, String pfad, String header, String eins, String zwei) {
        antwort = anfrage(name).header(header, eins).header(header, zwei).when().get(pfad);
    }

    @Wenn("der Schlüssel «{word}» «{}» mit unterschiedlich geschriebenen Headern «{}» und «{}» sowie den Werten «{}» und «{}» aufruft")
    public void mitUnterschiedlichGeschriebenenHeadern(String name, String pfad, String header1, String header2,
            String eins, String zwei) {
        int port = RestAssured.port;
        String anfrage = "GET " + pfad + " HTTP/1.1\r\n"
                + "Host: localhost:" + port + "\r\n"
                + "Authorization: Bearer " + schluessel.get(name) + "\r\n"
                + header1 + ": " + eins + "\r\n"
                + header2 + ": " + zwei + "\r\n"
                + "Accept: application/json\r\n"
                + "Connection: close\r\n\r\n";
        try (Socket socket = new Socket("127.0.0.1", port)) {
            socket.setSoTimeout(5_000);
            socket.getOutputStream().write(anfrage.getBytes(StandardCharsets.US_ASCII));
            byte[] roh = socket.getInputStream().readAllBytes();
            int trennung = trennung(roh);
            String kopf = new String(roh, 0, trennung, StandardCharsets.ISO_8859_1);
            roherStatus = Integer.parseInt(kopf.substring(0, kopf.indexOf("\r\n")).split(" ")[1]);
            roherAntwort = new String(roh, trennung + 4, roh.length - trennung - 4, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("Die Webseiten-Schnittstelle antwortete nicht auf die Header-Prüfung", e);
        }
    }

    private static int trennung(byte[] antwort) {
        for (int i = 0; i < antwort.length - 3; i++) {
            if (antwort[i] == '\r' && antwort[i + 1] == '\n' && antwort[i + 2] == '\r'
                    && antwort[i + 3] == '\n') {
                return i;
            }
        }
        throw new AssertionError("Die HTTP-Rohantwort enthält keinen Header-Abschluss");
    }

    @Wenn("der Schlüssel «{word}» das Dokument «{word}» mit der Stufe «{word}» abruft")
    public void dokumentAbrufen(String name, String dokument, String stufe) {
        antwort = anfrage(name).header("X-Archiv-Zugriff", stufe).when()
                .get(PROBE + "/dokumente/" + dokumente.get(dokument).id());
    }

    @Wenn("der Schlüssel «{word}» ein unbekanntes Dokument mit der Stufe «{word}» abruft")
    public void unbekanntesDokument(String name, String stufe) {
        vergleich = anfrage(name).header("X-Archiv-Zugriff", stufe).when()
                .get(PROBE + "/dokumente/" + UUID.randomUUID());
    }

    @Wenn("der Schlüssel «{word}» «{}» mit dem Herkunftskopf «{}» und der Methode {word} aufruft")
    public void mitHerkunft(String name, String pfad, String herkunft, String methode) {
        antwort = anfrage(name).header("Origin", herkunft)
                .header("Access-Control-Request-Method", "GET").when().request(methode, pfad);
    }

    @Dann("liefert das Archiv Status {int}")
    public void status(int status) {
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(status);
    }

    @Dann("liefert das Archiv Status {int} und Fehlercode «{word}»")
    public void statusUndCode(int status, String code) {
        if (roherStatus != null) {
            assertThat(roherStatus).isEqualTo(status);
            try {
                assertThat(JSON.readTree(roherAntwort).path("fehlercode").asText()).isEqualTo(code);
            } catch (JsonProcessingException e) {
                throw new AssertionError("Die Rohantwort ist kein gültiges Problem Details", e);
            } finally {
                roherStatus = null;
                roherAntwort = null;
            }
            return;
        }
        assertThat(ProblemDetails.pruefen(antwort, status)).isEqualTo(code);
    }

    @Dann("steht in der Antwort weder «{}» noch «{}»")
    public void nennt(String eins, String zwei) {
        assertThat(antwort.asString()).doesNotContain(eins).doesNotContain(zwei);
    }

    @Dann("nennt die Probe die gemeldete Stufe «{word}», die wirksame Stufe «{word}» und die Stufen «{}»")
    public void stufe(String gemeldet, String wirksam, String stufen) {
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(200);
        assertThat(antwort.<String>path("gemeldet")).isEqualTo(gemeldet);
        assertThat(antwort.<String>path("wirksam")).isEqualTo(wirksam);
        assertThat(antwort.<List<String>>path("stufen")).containsExactlyElementsOf(List.of(stufen.split(",")));
    }

    @Dann("nennt die Probe den Client-Hash «{word}»")
    public void clientHash(String hash) {
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(200);
        assertThat(antwort.<String>path("clientHash")).isEqualTo(hash);
    }

    @Dann("liefert der feste Filter genau die Dokumente «{}»")
    public void genau(String namen) {
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(200);
        List<String> erwartet = namen.isEmpty() ? List.of()
                : java.util.Arrays.stream(namen.split(",")).map(n -> "stufentest-" + n).toList();
        assertThat(antwort.<List<String>>path("$")).containsExactlyElementsOf(erwartet);
    }

    @Dann("ist die Antwort für das Dokument gleich der für ein unbekanntes Dokument")
    public void gleichWieUnbekannt() {
        assertThat(ProblemDetails.pruefen(antwort, 404)).isEqualTo("NICHT_GEFUNDEN");
        assertThat(ProblemDetails.pruefen(vergleich, 404)).isEqualTo("NICHT_GEFUNDEN");
        assertThat(antwort.asString().replaceAll("\"instance\":\"[^\"]*\"", "").replaceAll("\"[a-zA-Z]*[Ii]d\":\"[^\"]*\"", ""))
                .isEqualTo(vergleich.asString().replaceAll("\"instance\":\"[^\"]*\"", "")
                        .replaceAll("\"[a-zA-Z]*[Ii]d\":\"[^\"]*\"", ""));
    }

    @Dann("enthält die Antwort das Dokument «{word}» mit dem Titel «{}»")
    public void dokumentTitel(String name, String titel) {
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(200);
        assertThat(antwort.<String>path("titel")).isEqualTo(titel);
    }

    @Dann("trägt die Antwort keinen Header «{}»")
    public void keinHeader(String header) {
        assertThat(antwort.headers().hasHeaderWithName(header)).as(antwort.headers().toString()).isFalse();
    }

    private RequestSpecification anfrage(String name) {
        return given().header("Authorization", "Bearer " + schluessel.get(name)).urlEncodingEnabled(false);
    }
}
