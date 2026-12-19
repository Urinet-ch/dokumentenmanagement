package ch.urinet.archiv.ki.chat;

import ch.urinet.archiv.gemeinsam.Testanmeldung;
import ch.urinet.archiv.gemeinsam.adapter.in.job.TaktThread;
import ch.urinet.archiv.ki.adapter.in.job.ChatAufraeumer;
import io.agroal.api.AgroalDataSource;
import io.cucumber.java.After;
import io.cucumber.java.Before;
import io.cucumber.java.de.Angenommen;
import io.cucumber.java.de.Dann;
import io.cucumber.java.de.Wenn;
import io.restassured.RestAssured;
import io.restassured.response.Response;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import org.junit.jupiter.api.function.Executable;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.Socket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertAll;

public class ChatBewertungSchritte {

    private static final String SCHEMA = "m_urinet";
    private static final String BEWERTUNGS_PFAD = "/api/v1/chat/nachrichten/";
    private static final long ID_BASIS = 8_000_000_000_000_000L;

    @Inject
    Instance<AgroalDataSource> datenbank;

    @Inject
    ChatAufraeumer aufraeumer;

    private final Map<String, Antwort> antworten = new HashMap<>();
    private final List<ChatGespraech> gespraeche = new ArrayList<>();
    private final List<RateVersuch> rateVersuche = new ArrayList<>();
    private Response letzteAntwort;
    private LetzteAnfrage letzteAnfrage;

    private record Antwort(long id, UUID gespraech, String mandant) {
    }

    private record ChatGespraech(UUID id, String mandant) {
    }

    private record RateVersuch(String benutzer, Instant zeit) {
    }

    private record LetzteAnfrage(String benutzer, String antwort, String methode, String body) {
    }

    private record ApiFehler(String type, String title, String detail, String fehlercode) {
    }

    @Before
    public void vorbereiten() {
        antworten.clear();
        gespraeche.clear();
        rateVersuche.clear();
        letzteAntwort = null;
        letzteAnfrage = null;
    }

    @After
    public void aufraeumen() {
        assertAll("Chat-Bewertungen zurücksetzen",
                () -> assertAll("Versuche entfernen", rateVersuche.stream().<Executable>map(versuch -> () -> {
                    try (Connection verbindung = datenbank.get().getConnection();
                         PreparedStatement befehl = verbindung.prepareStatement(
                        "delete from " + SCHEMA + ".chat_bewertung_versuch where benutzer = ? and zeit = ?")) {
                        befehl.setString(1, versuch.benutzer());
                        befehl.setTimestamp(2, Timestamp.from(versuch.zeit()));
                        befehl.executeUpdate();
                    }
                })),
                () -> assertAll("Gespräche entfernen", gespraeche.stream().<Executable>map(gespraech -> () -> {
                    try (Connection verbindung = datenbank.get().getConnection();
                         PreparedStatement befehl = verbindung.prepareStatement(
                        "delete from " + schema(gespraech.mandant()) + ".chat_gespraech where id = ?")) {
                        befehl.setObject(1, gespraech.id());
                        befehl.executeUpdate();
                    }
                })));
    }

    @Angenommen("für «{word}» existiert im Mandanten «{word}» die Chat-Antwort «{word}»")
    public void antwortAnlegen(String benutzer, String mandant, String bezeichnung) throws SQLException {
        String schema = schema(mandant);
        UUID gespraech = UUID.randomUUID();
        Instant jetzt = Instant.now();
        String sub = Testanmeldung.sub(benutzer);
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement einfuegen = verbindung.prepareStatement("insert into " + schema
                     + ".chat_gespraech (id, benutzer, titel, erstellt, geaendert) values (?, ?, ?, ?, ?)")) {
            einfuegen.setObject(1, gespraech);
            einfuegen.setString(2, sub);
            einfuegen.setString(3, "Synthetisches Testgespräch");
            einfuegen.setTimestamp(4, Timestamp.from(jetzt));
            einfuegen.setTimestamp(5, Timestamp.from(jetzt));
            einfuegen.executeUpdate();
        }
        gespraeche.add(new ChatGespraech(gespraech, mandant));
        long id = ID_BASIS + Math.floorMod(UUID.randomUUID().getLeastSignificantBits(), 1_000_000_000_000L);
        try (Connection verbindung = datenbank.get().getConnection()) {
            try (PreparedStatement frage = verbindung.prepareStatement("insert into " + schema
                    + ".chat_nachricht (gespraech_id, rolle, inhalt, zeit) values (?, 'BENUTZER', ?, ?)")) {
                frage.setObject(1, gespraech);
                frage.setString(2, "Synthetische Testfrage");
                frage.setTimestamp(3, Timestamp.from(jetzt));
                frage.executeUpdate();
            }
            try (PreparedStatement antwort = verbindung.prepareStatement("insert into " + schema
                    + ".chat_nachricht (id, gespraech_id, rolle, inhalt, status, quellen, zeit) "
                    + "values (?, ?, 'ASSISTENT', ?, 'OK', '[]'::jsonb, ?) returning id")) {
                antwort.setLong(1, id);
                antwort.setObject(2, gespraech);
                antwort.setString(3, "Synthetische Testantwort");
                antwort.setTimestamp(4, Timestamp.from(jetzt));
                try (ResultSet zeile = antwort.executeQuery()) {
                    zeile.next();
                    id = zeile.getLong(1);
                }
            }
        }
        antworten.put(bezeichnung, new Antwort(id, gespraech, mandant));
    }

    @Wenn("«{word}» bewertet «{word}» mit dem Körper «{}»")
    public void bewerten(String benutzer, String antwort, String body) {
        letzteAntwort = anfrage(benutzer, antworten.get(antwort).id(), "PUT", body);
        letzteAnfrage = new LetzteAnfrage(benutzer, antwort, "PUT", body);
    }

    @Wenn("«{word}» ruft die Bewertung von «{word}» ab")
    public void lesen(String benutzer, String antwort) {
        letzteAntwort = anfrage(benutzer, antworten.get(antwort).id(), "GET", null);
        letzteAnfrage = new LetzteAnfrage(benutzer, antwort, "GET", null);
    }

    @Wenn("«{word}» löscht die Bewertung von «{word}»")
    public void loeschen(String benutzer, String antwort) {
        letzteAntwort = anfrage(benutzer, antworten.get(antwort).id(), "DELETE", null);
        letzteAnfrage = new LetzteAnfrage(benutzer, antwort, "DELETE", null);
    }

    @Dann("ist die fremde Bewertungsanfrage wie eine unbekannte ID abgelehnt")
    public void fremdeBewertungWieUnbekannt() throws SQLException {
        assertThat(letzteAnfrage).isNotNull();
        Antwort antwort = antworten.get(letzteAnfrage.antwort());
        long unbekannteId = unbekannteNachrichtId(antwort.id());
        Response unbekannt = anfrage(letzteAnfrage.benutzer(), unbekannteId,
                letzteAnfrage.methode(), letzteAnfrage.body());
        assertThat(letzteAntwort.statusCode()).isEqualTo(404);
        assertThat(unbekannt.statusCode()).isEqualTo(404);
        assertThat(apiFehler(letzteAntwort)).isEqualTo(apiFehler(unbekannt));
        assertThat(letzteAntwort.asString()).doesNotContain(Long.toString(antwort.id()),
                antwort.gespraech().toString(), "Synthetische Testantwort");
    }

    @Dann("wird eine unvollständige Chunked-Bewertung von «{word}» für «{word}» vor ihrem Ende mit 413 abgelehnt")
    public void chunkedZuGross(String benutzer, String antwort) throws Exception {
        String basis = BEWERTUNGS_PFAD + antworten.get(antwort).id() + "/";
        chunkedPfadPruefen(benutzer, basis + "bewertung");
        chunkedPfadPruefen(benutzer, basis + "%62ewertung");
        chunkedPfadPruefen(benutzer, basis + "bewertung/");
    }

    private void chunkedPfadPruefen(String benutzer, String pfad) throws Exception {
        try (Socket socket = new Socket("127.0.0.1", RestAssured.port)) {
            socket.setSoTimeout(10_000);
            String kopf = "PUT " + pfad + " HTTP/1.1\r\nHost: localhost\r\n"
                    + "Authorization: Bearer " + Testanmeldung.token(benutzer) + "\r\n"
                    + "Content-Type: application/json\r\nTransfer-Encoding: chunked\r\nConnection: close\r\n\r\n";
            var aus = socket.getOutputStream();
            aus.write(kopf.getBytes(StandardCharsets.US_ASCII));
            aus.write("2000\r\n".getBytes(StandardCharsets.US_ASCII));
            aus.write(" ".repeat(8192).getBytes(StandardCharsets.US_ASCII));
            aus.write("\r\n".getBytes(StandardCharsets.US_ASCII));
            aus.flush();
            BufferedReader leser = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
            assertThat(leser.readLine()).contains(" 413 ");
            StringBuilder antwortstext = new StringBuilder();
            for (String zeile; (zeile = leser.readLine()) != null; ) {
                antwortstext.append(zeile);
            }
            assertThat(antwortstext.toString()).contains("application/problem+json", "DATEI_ZU_GROSS");
        }
    }

    @Wenn("«{word}» sendet eine Chunked-Bewertung für «{word}» knapp unter der Grenze")
    public void chunkedKnappDarunter(String benutzer, String antwort) throws Exception {
        String pfad = BEWERTUNGS_PFAD + antworten.get(antwort).id() + "/bewertung";
        HttpURLConnection verbindung = (HttpURLConnection) URI.create("http://127.0.0.1:" + RestAssured.port + pfad)
                .toURL().openConnection();
        verbindung.setRequestMethod("PUT");
        verbindung.setDoOutput(true);
        verbindung.setChunkedStreamingMode(1024);
        verbindung.setRequestProperty("Authorization", "Bearer " + Testanmeldung.token(benutzer));
        verbindung.setRequestProperty("Content-Type", "application/json");
        String body = "{\"sterne\":5}" + " ".repeat(8191 - "{\"sterne\":5}".length());
        try (var aus = verbindung.getOutputStream()) {
            aus.write(body.getBytes(StandardCharsets.UTF_8));
        }
        assertThat(verbindung.getResponseCode()).isEqualTo(200);
        verbindung.disconnect();
        letzteAntwort = anfrage(benutzer, antworten.get(antwort).id(), "GET", null);
    }

    @Wenn("«{word}» bewertet «{word}» in einem anderen Mandanten")
    public void fremderMandant(String benutzer, String antwort) {
        letzteAntwort = anfrage(benutzer, antworten.get(antwort).id(), "GET", null);
    }

    @Angenommen("«{word}» hat bereits {int} Bewertungsversuche innerhalb der letzten Stunde")
    public void bewertungsversuche(String benutzer, int anzahl) throws SQLException {
        String sub = Testanmeldung.sub(benutzer);
        Instant zeit = Instant.now().minusSeconds(30);
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement einfuegen = verbindung.prepareStatement(
                     "insert into " + SCHEMA + ".chat_bewertung_versuch (benutzer, zeit) values (?, ?)")) {
            for (int i = 0; i < anzahl; i++) {
                einfuegen.setString(1, sub);
                einfuegen.setTimestamp(2, Timestamp.from(zeit));
                einfuegen.executeUpdate();
                rateVersuche.add(new RateVersuch(sub, zeit));
            }
        }
    }

    @Wenn("die Chat-Antwort «{word}» älter als 12 Monate wird")
    public void antwortWirdAlt(String bezeichnung) throws SQLException {
        Antwort antwort = antworten.get(bezeichnung);
        Instant alt = Instant.now().minusSeconds(400L * 24 * 60 * 60);
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement befehl = verbindung.prepareStatement("update " + schema(antwort.mandant())
                     + ".chat_nachricht set zeit = ? where gespraech_id = ?")) {
            befehl.setTimestamp(1, Timestamp.from(alt));
            befehl.setObject(2, antwort.gespraech());
            befehl.executeUpdate();
        }
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement befehl = verbindung.prepareStatement("update " + schema(antwort.mandant())
                     + ".chat_gespraech set geaendert = ? where id = ?")) {
            befehl.setTimestamp(1, Timestamp.from(alt));
            befehl.setObject(2, antwort.gespraech());
            befehl.executeUpdate();
        }
        TaktThread.ausfuehren("chat-bewertungen-test", aufraeumer::alleAufraeumen);
    }

    @Dann("ist die Bewertungsanfrage mit Status {int} beantwortet")
    public void status(int status) {
        assertThat(letzteAntwort.statusCode()).isEqualTo(status);
    }

    @Dann("enthält die Antwort die Bewertung mit {int} Sternen und dem Freitext «{}»")
    public void bewertungInhalt(int sterne, String freitext) {
        assertThat(letzteAntwort.jsonPath().getInt("sterne")).isEqualTo(sterne);
        assertThat(letzteAntwort.jsonPath().getString("freitext")).isEqualTo(freitext);
    }

    @Dann("enthält die Antwort den gespeicherten Freitext «{}»")
    public void gespeicherterFreitext(String freitext) {
        assertThat(letzteAntwort.jsonPath().getString("freitext")).isEqualTo(freitext);
    }

    @Dann("enthält die Antwort den Fehlercode «{word}»")
    public void fehlercode(String fehlercode) {
        assertThat(letzteAntwort.jsonPath().getString("fehlercode")).isEqualTo(fehlercode);
    }

    @Dann("ist die Bewertung von «{word}» nicht mehr gespeichert")
    public void nichtMehrGespeichert(String bezeichnung) throws SQLException {
        Antwort antwort = antworten.get(bezeichnung);
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement("select count(*) from " + schema(antwort.mandant())
                     + ".chat_bewertung where nachricht_id = ?")) {
            abfrage.setLong(1, antwort.id());
            try (ResultSet zeile = abfrage.executeQuery()) {
                zeile.next();
                assertThat(zeile.getLong(1)).isZero();
            }
        }
    }

    private Response anfrage(String benutzer, long nachrichtId, String methode, String body) {
        var spezifikation = given().auth().oauth2(Testanmeldung.token(benutzer));
        if (body != null) {
            spezifikation.contentType("application/json").body(body);
        }
        String pfad = BEWERTUNGS_PFAD + nachrichtId + "/bewertung";
        return switch (methode) {
            case "PUT" -> spezifikation.when().put(pfad);
            case "GET" -> spezifikation.when().get(pfad);
            case "DELETE" -> spezifikation.when().delete(pfad);
            default -> throw new IllegalArgumentException("Unbekannte Bewertungsoperation");
        };
    }

    private long unbekannteNachrichtId(long fremdeId) throws SQLException {
        long id;
        try (Connection verbindung = datenbank.get().getConnection()) {
            do {
                id = ID_BASIS + Math.floorMod(UUID.randomUUID().getLeastSignificantBits(), 1_000_000_000_000L);
                try (PreparedStatement abfrage = verbindung.prepareStatement(
                        "select exists (select 1 from m_urinet.chat_nachricht where id = ?) "
                                + "or exists (select 1 from m_vhf_gsk.chat_nachricht where id = ?)")) {
                    abfrage.setLong(1, id);
                    abfrage.setLong(2, id);
                    try (ResultSet zeile = abfrage.executeQuery()) {
                        zeile.next();
                        if (!zeile.getBoolean(1) && id != fremdeId) {
                            return id;
                        }
                    }
                }
            } while (true);
        }
    }

    private static ApiFehler apiFehler(Response antwort) {
        return new ApiFehler(antwort.path("type"), antwort.path("title"), antwort.path("detail"),
                antwort.path("fehlercode"));
    }

    private static String schema(String mandant) {
        return switch (mandant) {
            case "urinet" -> "m_urinet";
            case "vhf-gsk" -> "m_vhf_gsk";
            default -> throw new IllegalArgumentException("Unbekannter Testmandant");
        };
    }
}
