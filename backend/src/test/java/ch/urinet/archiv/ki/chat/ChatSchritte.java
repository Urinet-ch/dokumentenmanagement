package ch.urinet.archiv.ki.chat;

import ch.urinet.archiv.dokument.Testdokumente;
import ch.urinet.archiv.gemeinsam.LogMitschnitt;
import ch.urinet.archiv.gemeinsam.Testanmeldung;
import ch.urinet.archiv.gemeinsam.adapter.in.job.TaktThread;
import ch.urinet.archiv.ki.adapter.in.job.ChatAufraeumer;
import ch.urinet.archiv.ki.adapter.out.langchain4j.FinanzWerkzeugTesthilfe;
import ch.urinet.archiv.ki.application.chat.ChatFragen;
import ch.urinet.archiv.ki.application.chat.ChatGrenzen;
import ch.urinet.archiv.ki.application.chat.ChatVerlauf;
import ch.urinet.archiv.ki.domain.chat.ChatEreignis;
import ch.urinet.archiv.ki.domain.chat.ChatRolle;
import ch.urinet.archiv.ki.domain.chat.VerlaufEintrag;
import ch.urinet.archiv.mandant.domain.MandantCode;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.agroal.api.AgroalDataSource;
import io.cucumber.datatable.DataTable;
import io.cucumber.java.After;
import io.cucumber.java.Before;
import io.cucumber.java.de.Angenommen;
import io.cucumber.java.de.Dann;
import io.cucumber.java.de.Und;
import io.cucumber.java.de.Wenn;
import io.restassured.RestAssured;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import org.junit.jupiter.api.function.Executable;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertAll;

/**
 * Schritte zu Spec 02, Aufgabe 7.3 (Req 3.8, 4.1, 5.4, 5.5): {@code POST /api/v1/chat} als Server-Sent Events gegen
 * den {@link TestChatAgent}, gelesen mit dem HTTP-Client des JDK, Ereignis für Ereignis. Zeiten für Rate-Limit und
 * Aufräumer setzen die Schritte direkt in {@code chat_nachricht.zeit}.
 */
public class ChatSchritte {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final List<String> MANDANTEN = List.of("urinet", "vhf-gsk");
    private static final Duration GEDULD = Duration.ofSeconds(20);

    @Inject
    Instance<AgroalDataSource> datenbank;

    @Inject
    TestChatAgent agent;

    @Inject
    ChatGrenzen grenzen;

    @Inject
    ChatAufraeumer aufraeumer;

    /** SSE-Ereignis: Name und JSON aus {@code data:}. */
    record Ereignis(String name, JsonNode daten) {
    }

    /** Antwort auf eine Frage: Status, Kopfzeilen, Rumpf (bei Fehlern) und Ereignisse. */
    record Antwort(int status, HttpResponse<?> roh, String rumpf, List<Ereignis> ereignisse) {
    }

    private record ApiFehler(String type, String title, String detail, String fehlercode, int status) {
    }

    // HTTP/1.1: Schliessen des Rumpfs schliesst die Verbindung (Abmeldung des Abonnenten)
    private final HttpClient client = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1)
            .connectTimeout(Duration.ofSeconds(10)).build();
    private final Map<String, UUID> dokumente = new HashMap<>();
    private final Map<String, String> testDokumentMandanten = new HashMap<>();
    private final Map<String, UUID> gespraeche = new LinkedHashMap<>();
    private final Map<String, String[]> gespraechOrt = new HashMap<>();
    private final Map<String, UUID> letztesGespraech = new HashMap<>();
    private final List<UUID> steuerLaeufe = new ArrayList<>();
    private Antwort antwort;
    private io.restassured.response.Response steuerBewertungAntwort;
    private String letzterKoerper;
    private String letzterBenutzer;
    private String letzteFrage;
    private CompletableFuture<Antwort> offen;
    private LogMitschnitt mitschnitt;
    private JsonNode abgerufen;
    private boolean benutzt;
    private long antwortVorSteuer;
    private Instant steuerBewertungZeit;
    private String steuerBewertungXmin;
    private List<Map<String, Object>> echteBewertungsversuche;
    private Instant versucheSeit;
    private String testVersuchBenutzer;
    private UUID alterSteuerlauf;
    private UUID steuerlaufZeitzone;
    private UUID frischerSteuerlauf;
    private UUID alterNormalerLauf;
    private UUID frischerNormalerLauf;
    private long wissensentwuerfeVorher;
    private io.restassured.response.Response analyseAntwort;
    private final Map<String, UUID> idempotenzSchluessel = new HashMap<>();
    private String idempotenzKopf;
    private Antwort gemerkteAntwort;

    @Before
    public void vorbereiten() {
        idempotenzSchluessel.clear();
        idempotenzKopf = null;
        gemerkteAntwort = null;
        agent.zuruecksetzen();
        dokumente.clear();
        testDokumentMandanten.clear();
        steuerLaeufe.clear();
        steuerBewertungAntwort = null;
        testVersuchBenutzer = null;
    }

    @After
    public void aufraeumen() {
        assertAll("Chat zurücksetzen",
                () -> agent.freigeben(),
                () -> {
                    if (offen != null) offen.cancel(true);
                },
                () -> {
                    if (mitschnitt != null) mitschnitt.close();
                },
                () -> {
                    if (benutzt && testVersuchBenutzer != null) {
                        ausfuehren("delete from m_urinet.chat_bewertung_versuch where benutzer = ?", testVersuchBenutzer);
                    }
                },
                () -> {
                    if (benutzt) {
                        assertAll("Steuerläufe entfernen", MANDANTEN.stream().<Executable>map(mandant -> () ->
                                assertAll("Mandant zurücksetzen", steuerLaeufe.stream().<Executable>map(lauf -> () ->
                                        assertAll("Lauf zurücksetzen",
                                                () -> ausfuehren("delete from " + schema(mandant)
                                                        + ".chat_steuer_bewertung where lauf_id = ?", lauf),
                                                () -> ausfuehren("delete from " + schema(mandant)
                                                        + ".chat_frage_limit where lauf_id = ?", lauf))))));
                    }
                },
                () -> {
                    if (!idempotenzSchluessel.isEmpty()) {
                        assertAll("Idempotenzschlüssel entfernen", MANDANTEN.stream().<Executable>map(mandant -> () ->
                                ausfuehren("delete from " + schema(mandant)
                                        + ".wiederholungs_schutz where endpunkt = 'POST /api/v1/chat'")));
                    }
                },
                () -> {
                    if (benutzt) {
                        assertAll("Gespräche entfernen", MANDANTEN.stream().<Executable>map(mandant -> () ->
                                ausfuehren("delete from " + schema(mandant) + ".chat_gespraech")));
                    }
                },
                () -> {
                    for (Map.Entry<String, String> eintrag : testDokumentMandanten.entrySet()) {
                        Testdokumente.loeschen(datenbank.get(), eintrag.getValue(),
                                List.of(dokumente.get(eintrag.getKey())));
                    }
                    testDokumentMandanten.clear();
                },
                () -> agent.zuruecksetzen());
    }

    // ---- Testagent

    @Angenommen("der Testagent wartet nach dem ersten Text, bis der Client ihn erhalten hat")
    public void ersterTextWartet() {
        agent.verhalten(TestChatAgent.Verhalten.ERSTER_TEXT_WARTET, "Erster Teil.");
    }

    @Angenommen("der Testagent hält die Antwort nach dem ersten Text an")
    public void angehalten() {
        agent.verhalten(TestChatAgent.Verhalten.ANGEHALTEN, "Läuft noch.");
    }

    @Angenommen("der Testagent wartet nach dem Text «{}» auf den Abbruch")
    public void wartetAufAbbruch(String text) {
        agent.verhalten(TestChatAgent.Verhalten.WARTET_AUF_ABBRUCH, text);
    }

    @Angenommen("der Testagent ist der Adapter ohne Agenten")
    public void ohneAgent() {
        agent.verhalten(TestChatAgent.Verhalten.NICHT_VERFUEGBAR, "");
    }

    @Angenommen("der Testagent antwortet anhand des Kontexts")
    public void antwortAusKontext() {
        agent.verhalten(TestChatAgent.Verhalten.KONTEXT, "");
    }

    @Angenommen("der Testagent fällt nach dem Text «{}» aus")
    public void ausfallNachText(String text) {
        agent.folge(List.of(new ChatEreignis.Text(text), new ChatEreignis.Ausfall("TestAusfall")));
    }

    /**
     * Spalten {@code art} (werkzeug, ergebnis, text, ende, ausfall), {@code name}, {@code dokumente} (Namen, mit Komma),
     * {@code belege} (Datenstand), {@code parameter} ({@code a=b; c=d}) und {@code wert} (Text, «ein/aus» oder Grund).
     */
    @Angenommen("der Testagent liefert diese Folge:")
    public void folge(DataTable tabelle) {
        List<ChatEreignis> folge = new ArrayList<>();
        for (Map<String, String> z : tabelle.asMaps()) {
            String wert = Optional.ofNullable(z.get("wert")).orElse("");
            folge.add(switch (z.get("art")) {
                case "werkzeug" -> new ChatEreignis.WerkzeugStart(z.get("name"));
                case "ergebnis" -> new ChatEreignis.WerkzeugErgebnis(z.get("name"), parameter(z.get("parameter")),
                        liste(z.get("dokumente")).stream().map(n -> new ChatEreignis.QuellDokument(dokument(n),
                                "Titel " + n)).toList(),
                        leer(z.get("belege")) ? Optional.empty() : Optional.of(new ChatEreignis.Datenstand(
                                Instant.parse("2026-11-14T08:00:00Z"), Integer.parseInt(z.get("belege")))));
                case "text" -> new ChatEreignis.Text(wert);
                case "ende" -> new ChatEreignis.Ende(Integer.parseInt(wert.split("/")[0]),
                        Integer.parseInt(wert.split("/")[1]));
                case "ausfall" -> new ChatEreignis.Ausfall(wert);
                default -> throw new IllegalArgumentException(z.get("art"));
            });
        }
        agent.folge(folge);
    }

    @Angenommen("im Mandanten «{word}» liegt das für «{word}» sichtbare Chat-Dokument «{word}»")
    public void sichtbaresChatDokument(String mandant, String benutzer, String name) throws SQLException {
        UUID id = Testdokumente.anlegen(datenbank.get(), new Testdokumente.Angaben(mandant, "KORRESPONDENZ",
                "NORMAL", true, Testanmeldung.sub(benutzer), null, "ARCHIVIERT"));
        dokumente.put(name, id);
        testDokumentMandanten.put(name, mandant);
    }

    @Angenommen("das Chat-Dokument «{word}» ist eine synthetische Ausgangsrechnung")
    public void rechnung(String name) throws SQLException {
        String schema = schema(testDokumentMandanten.get(name));
        ausfuehren("update " + schema + ".dokument set art = 'AUSGANGSRECHNUNG', datum = date '2026-11-01' "
                + "where id = ?", dokumente.get(name));
        ausfuehren("insert into " + schema + ".dokument_finanz "
                + "(dokument_id, belegnummer, richtung, betrag, waehrung, faelligkeit, zahlstatus) "
                + "values (?, '2026-001', 'EINNAHME', 100.00, 'CHF', date '2026-11-14', 'UNBEKANNT')",
                dokumente.get(name));
    }

    @Wenn("das Chat-Dokument «{word}» auf INTERN umgestuft wird")
    public void dokumentIntern(String name) throws SQLException {
        String mandant = testDokumentMandanten.get(name);
        ausfuehren("update " + schema(mandant) + ".dokument set vertraulichkeit = 'INTERN' where id = ?",
                dokumente.get(name));
    }

    @Angenommen("das Chat-Dokument «{word}» ist PERSONAL für «{word}»")
    public void dokumentPersonal(String name, String benutzer) throws SQLException {
        String mandant = testDokumentMandanten.get(name);
        ausfuehren("update " + schema(mandant)
                        + ".dokument set vertraulichkeit = 'PERSONAL', person_benutzer = ? where id = ?",
                Testanmeldung.sub(benutzer), dokumente.get(name));
    }

    @Wenn("das PERSONAL-Chat-Dokument «{word}» nun «{word}» zugeordnet ist")
    public void personalDokumentUebertragen(String name, String benutzer) throws SQLException {
        String mandant = testDokumentMandanten.get(name);
        ausfuehren("update " + schema(mandant) + ".dokument set person_benutzer = ? where id = ?",
                Testanmeldung.sub(benutzer), dokumente.get(name));
    }

    @Angenommen("der Testagent liefert das echte Abbild des Werkzeugs «{word}» für Chat-Dokument «{word}»")
    public void finanzWerkzeug(String werkzeug, String name) throws Exception {
        agent.folge(List.of(new ChatEreignis.WerkzeugStart(werkzeug),
                FinanzWerkzeugTesthilfe.ergebnis(werkzeug, dokumente.get(name)),
                new ChatEreignis.Text("Antwort zwei"), new ChatEreignis.Ende(10, 2)));
    }

    @Angenommen("der Testagent liefert eine Wissensseite mit den Chat-Dokumenten «{word}» und «{word}»")
    public void wissensseite(String erstes, String zweites) {
        var dokumenteDerSeite = List.of(new ChatEreignis.QuellDokument(dokumente.get(erstes), "Titel " + erstes),
                new ChatEreignis.QuellDokument(dokumente.get(zweites), "Titel " + zweites));
        var quelle = new ChatEreignis.QuellWissen("konzepte/test", "Testseite", Instant.parse("2026-11-14T08:00:00Z"),
                dokumenteDerSeite);
        agent.folge(List.of(new ChatEreignis.WerkzeugStart("wissen_seite_zeigen"),
                new ChatEreignis.WerkzeugErgebnis("wissen_seite_zeigen", Map.of(), List.of(), Optional.empty(),
                        Optional.of(quelle)), new ChatEreignis.Text("Wissensantwort"), new ChatEreignis.Ende(10, 2)));
    }

    @Dann("zeigt der Verlauf die Wissensquelle nur mit dem sichtbaren Chat-Dokument «{word}»")
    public void wissensquelleTeilweiseSichtbar(String name) {
        JsonNode nachricht = abgerufen.path("nachrichten").get(1);
        assertThat(nachricht.path("inhalt").asText()).isEqualTo(ChatVerlauf.ANTWORT_AUSGEBLENDET);
        JsonNode quelle = nachricht.path("quellen").get(0);
        assertThat(quelle.path("wissen").hasNonNull("titel")).isFalse();
        assertThat(quelle.path("wissen").hasNonNull("link")).isFalse();
        assertThat(quelle.path("dokumente")).hasSize(1);
        assertThat(quelle.path("dokumente").get(0).path("titel").asText()).isEqualTo("Titel " + name);
        assertThat(quelle.path("dokumente").get(0).path("link").asText())
                .isEqualTo("/dokument/" + dokumente.get(name));
    }

    // ---- Fragen

    @Wenn("«{word}» die Frage «{}» stellt")
    public void fragen(String benutzer, String frage) throws Exception {
        antwort = fragenMit(benutzer, koerper(frage, null));
    }

    @Wenn("«{word}» im eigenen Gespräch die Frage «{}» stellt")
    public void imEigenen(String benutzer, String frage) throws Exception {
        antwort = fragenMit(benutzer, koerper(frage, letztesGespraech.get(benutzer)));
    }

    @Wenn("«{word}» stellt {int} Folgefragen")
    public void folgefragen(String benutzer, int anzahl) throws Exception {
        for (int i = 0; i < anzahl; i++) {
            imEigenen(benutzer, "Folgefrage " + (i + 1));
            streamText("Folge Alpha");
        }
    }

    @Angenommen("die letzte normale Chatantwort wird für den Analysevorschlag vorgemerkt")
    public void normaleAntwortVormerken() {
        antwortVorSteuer = Long.parseLong(ereignis("fertig").daten().path("nachrichtId").asText());
    }

    @Angenommen("die Zahl der Wissensentwürfe im Mandanten wird festgehalten")
    public void wissensentwuerfeFesthalten() throws SQLException {
        wissensentwuerfeVorher = zahl("select count(*) from m_urinet.wissens_entwurf");
    }

    @Angenommen("der Inhaber bewertet die normale Antwort")
    public void normaleAntwortBewerten() {
        io.restassured.RestAssured.given().auth().oauth2(Testanmeldung.token("inhaber-urinet"))
                .contentType("application/json").body(Map.of("sterne", 4))
                .when().put("/api/v1/chat/nachrichten/" + antwortVorSteuer + "/bewertung")
                .then().statusCode(200);
    }

    @Wenn("«{word}» bewertet die nicht persistierte Steuerantwort mit dem Körper «{}»")
    public void steuerAntwortBewerten(String benutzer, String body) throws SQLException {
        UUID lauf = UUID.fromString(ereignis("fertig").daten().path("laufId").asText());
        String sub = Testanmeldung.sub(benutzer);
        String versuche = "select (select count(*) from m_urinet.chat_bewertung_versuch where benutzer = ?) + "
                + "(select count(*) from m_vhf_gsk.chat_bewertung_versuch where benutzer = ?)";
        long versucheVorher = zahl(versuche, sub, sub);
        steuerBewertungAntwort = io.restassured.RestAssured.given().auth().oauth2(Testanmeldung.token(benutzer))
                .contentType("application/json").body(body)
                .when().put("/api/v1/chat/laeufe/" + lauf + "/bewertung");
        if (steuerBewertungAntwort.statusCode() == 400 || steuerBewertungAntwort.statusCode() == 413) {
            assertThat(zahl(versuche, sub, sub)).isEqualTo(versucheVorher);
        }
    }

    @Wenn("«{word}» bewertet die nicht persistierte Steuerantwort mit einem Körper von 8 KiB plus 1 Byte")
    public void steuerAntwortBewertenZuGross(String benutzer) throws SQLException {
        steuerAntwortBewerten(benutzer, "{\"sterne\":2}" + " ".repeat(8193 - "{\"sterne\":2}".length()));
    }

    @Dann("ist die Steuerbewertungsanfrage mit Status {int} beantwortet")
    public void steuerBewertungStatus(int status) {
        assertThat(steuerBewertungAntwort.statusCode()).isEqualTo(status);
    }

    @Dann("ist nur die Steuerbewertung ohne Chat-Inhalte gespeichert")
    public void steuerBewertungOhneInhalte() throws SQLException {
        JsonNode fertig = ereignis("fertig").daten();
        assertThat(fertig.has("nachrichtId")).isFalse();
        assertThat(fertig.path("laufId").asText()).isNotBlank();
        UUID lauf = UUID.fromString(fertig.path("laufId").asText());
        assertThat(zahl("select count(*) from m_urinet.chat_steuer_bewertung where lauf_id = ?", lauf)).isEqualTo(1);
        assertThat(zeilen("select rolle, kennzeichen, sterne, freitext from m_urinet.chat_steuer_bewertung "
                + "where lauf_id = ?", lauf)).singleElement().satisfies(zeile -> {
            assertThat(zeile).containsEntry("rolle", "INHABER").containsEntry("kennzeichen", "STEUERANTWORT")
                    .containsEntry("freitext", null);
            assertThat(zeile.get("sterne")).isInstanceOf(Number.class);
            assertThat(((Number) zeile.get("sterne")).intValue()).isEqualTo(2);
        });
        assertThat(texte("select column_name from information_schema.columns where table_schema = 'm_urinet' "
                + "and table_name = 'chat_steuer_bewertung'")).containsExactlyInAnyOrder(
                "lauf_id", "rolle", "kennzeichen", "sterne", "grund", "freitext", "zeit");
        assertThat(zahl("select count(*) from m_urinet.chat_nachricht where inhalt like '%SYNTH-STEUER%'")).isZero();
    }

    @Angenommen("der ursprüngliche Bewertungszeitpunkt wird festgehalten")
    public void steuerBewertungZeitFesthalten() throws SQLException {
        UUID lauf = UUID.fromString(ereignis("fertig").daten().path("laufId").asText());
        steuerBewertungZeit = ((Timestamp) zeilen("select zeit from m_urinet.chat_steuer_bewertung where lauf_id = ?",
                lauf).getFirst().get("zeit")).toInstant();
        ZoneId zone = ZoneId.of("Europe/Zurich");
        assertThat(steuerBewertungZeit).isEqualTo(
                steuerBewertungZeit.atZone(zone).toLocalDate().atStartOfDay(zone).toInstant());
    }

    @Angenommen("die bestehende Bewertung stammt vom vorigen Tag")
    public void steuerBewertungVortag() throws SQLException {
        UUID lauf = UUID.fromString(ereignis("fertig").daten().path("laufId").asText());
        ZoneId zone = ZoneId.of("Europe/Zurich");
        steuerBewertungZeit = Instant.now().atZone(zone).toLocalDate().minusDays(1).atStartOfDay(zone).toInstant();
        ausfuehren("update m_urinet.chat_steuer_bewertung set zeit = ? where lauf_id = ?",
                Timestamp.from(steuerBewertungZeit), lauf);
    }

    @Dann("ist genau eine Steuerbewertung mit {int} Sternen ohne Freitext gespeichert")
    public void steuerBewertungUpsert(int sterne) throws SQLException {
        UUID lauf = UUID.fromString(ereignis("fertig").daten().path("laufId").asText());
        assertThat(zahl("select count(*) from m_urinet.chat_steuer_bewertung where lauf_id = ?", lauf)).isEqualTo(1);
        assertThat(zeilen("select sterne, freitext from m_urinet.chat_steuer_bewertung where lauf_id = ?", lauf))
                .singleElement().satisfies(zeile -> assertThat(zeile).containsEntry("sterne", sterne)
                        .containsEntry("freitext", null));
    }

    @Dann("ist keine Steuerbewertung gespeichert")
    public void keineSteuerbewertung() throws SQLException {
        UUID lauf = UUID.fromString(ereignis("fertig").daten().path("laufId").asText());
        assertThat(zahl("select count(*) from m_urinet.chat_steuer_bewertung where lauf_id = ?", lauf)).isZero();
    }

    @Dann("enthält die Steuerbewertungsanfrage den Fehlercode «{word}»")
    public void steuerBewertungFehlercode(String fehlercode) {
        assertThat(steuerBewertungAntwort.jsonPath().getString("fehlercode")).isEqualTo(fehlercode);
    }

    @Dann("ist der ursprüngliche Bewertungszeitpunkt erhalten")
    public void steuerBewertungZeitErhalten() throws SQLException {
        UUID lauf = UUID.fromString(ereignis("fertig").daten().path("laufId").asText());
        assertThat(zeilen("select zeit from m_urinet.chat_steuer_bewertung where lauf_id = ?", lauf))
                .singleElement().satisfies(zeile ->
                        assertThat(zeile).containsEntry("zeit", Timestamp.from(steuerBewertungZeit)));
    }

    @Wenn("die Steuerlaufkennung älter als eine Stunde wird")
    public void steuerlaufLimitAblaufen() throws SQLException {
        UUID lauf = UUID.fromString(ereignis("fertig").daten().path("laufId").asText());
        ausfuehren("update m_urinet.chat_frage_limit set zeit = ? where lauf_id = ?",
                Timestamp.from(Instant.now().minus(61, ChronoUnit.MINUTES)), lauf);
        TaktThread.ausfuehren("chat-steuerlauf-limits-aufraeumen-test", aufraeumer::alleSteuerlaufLimitsAufraeumen);
    }

    @Angenommen("weitere alte und frische Limitzeilen sowie eine alte präzise Steuerbewertung existieren")
    public void weitereLimitzeilen() throws SQLException {
        UUID bewerteterLauf = UUID.fromString(ereignis("fertig").daten().path("laufId").asText());
        steuerBewertungXmin = (String) zeilen("select xmin::text as version from m_urinet.chat_steuer_bewertung "
                + "where lauf_id = ?", bewerteterLauf).getFirst().get("version");
        testVersuchBenutzer = "SYNTH-" + UUID.randomUUID();
        Instant jetzt = Instant.now();
        versucheSeit = jetzt.minus(55, ChronoUnit.MINUTES);
        echteBewertungsversuche = zeilen("select zeit from m_urinet.chat_bewertung_versuch "
                + "where benutzer = ? and zeit > ? order by id",
                Testanmeldung.sub("inhaber-urinet"), Timestamp.from(versucheSeit));
        assertThat(echteBewertungsversuche.size()).isGreaterThanOrEqualTo(2);
        Instant alt = jetzt.minus(61, ChronoUnit.MINUTES);
        alterSteuerlauf = UUID.randomUUID();
        steuerlaufZeitzone = UUID.randomUUID();
        frischerSteuerlauf = UUID.randomUUID();
        alterNormalerLauf = UUID.randomUUID();
        frischerNormalerLauf = UUID.randomUUID();
        steuerLaeufe.addAll(List.of(alterSteuerlauf, steuerlaufZeitzone, frischerSteuerlauf, alterNormalerLauf,
                frischerNormalerLauf));
        for (UUID lauf : List.of(alterSteuerlauf, frischerSteuerlauf, alterNormalerLauf, frischerNormalerLauf)) {
            boolean steuer = lauf.equals(alterSteuerlauf) || lauf.equals(frischerSteuerlauf);
            boolean abgelaufen = lauf.equals(alterSteuerlauf) || lauf.equals(alterNormalerLauf);
            ausfuehren("insert into m_urinet.chat_frage_limit (lauf_id, benutzer, zeit, steuerantwort) "
                    + "values (?, ?, ?, ?)", lauf, testVersuchBenutzer, Timestamp.from(abgelaufen ? alt : jetzt), steuer);
        }
        ausfuehren("insert into m_urinet.chat_bewertung_versuch (benutzer, zeit) values (?, ?), (?, ?)",
                testVersuchBenutzer, Timestamp.from(alt), testVersuchBenutzer, Timestamp.from(jetzt));
        ausfuehren("insert into m_urinet.chat_steuer_bewertung "
                + "(lauf_id, rolle, kennzeichen, sterne, zeit) values (?, 'INHABER', 'STEUERANTWORT', 3, ?)",
                alterSteuerlauf, Timestamp.from(jetzt));
        ausfuehren("insert into m_urinet.chat_steuer_bewertung "
                + "(lauf_id, rolle, kennzeichen, sterne, zeit) values (?, 'INHABER', 'STEUERANTWORT', 3, ?)",
                steuerlaufZeitzone, Timestamp.from(Instant.parse("2026-07-01T22:30:45Z")));
    }

    @Wenn("der kurzlebige Chat-Aufräumer läuft")
    public void kurzlebigeLimitsAufraeumen() {
        TaktThread.ausfuehren("chat-steuerlauf-limits-aufraeumen-test", aufraeumer::alleSteuerlaufLimitsAufraeumen);
    }

    @Dann("bleiben nur die zulässigen Limitzeilen und die Steuerbewertungen sind zeitlich entkoppelt")
    public void limitsUndEntkopplung() throws SQLException {
        UUID lauf = UUID.fromString(ereignis("fertig").daten().path("laufId").asText());
        assertThat(zahl("select count(*) from m_urinet.chat_frage_limit where lauf_id = ?", alterSteuerlauf)).isZero();
        for (UUID erhalten : List.of(frischerSteuerlauf, alterNormalerLauf, frischerNormalerLauf)) {
            assertThat(zahl("select count(*) from m_urinet.chat_frage_limit where lauf_id = ?", erhalten)).isEqualTo(1);
        }
        assertThat(zahl("select count(*) from m_urinet.chat_bewertung_versuch where benutzer = ?",
                testVersuchBenutzer)).isEqualTo(1);
        assertThat(zeilen("select zeit from m_urinet.chat_bewertung_versuch "
                        + "where benutzer = ? and zeit > ? order by id",
                Testanmeldung.sub("inhaber-urinet"), Timestamp.from(versucheSeit)))
                .isEqualTo(echteBewertungsversuche);
        assertThat(zahl("select count(*) from m_urinet.chat_steuer_bewertung b "
                + "join m_urinet.chat_frage_limit l on b.lauf_id = l.lauf_id where b.lauf_id = ?", lauf)).isZero();
        assertThat(zahl("select count(*) from m_urinet.chat_steuer_bewertung b "
                + "join m_urinet.chat_bewertung_versuch v on b.zeit = v.zeit where b.lauf_id in (?, ?)",
                lauf, alterSteuerlauf)).isZero();
        assertThat(zahl("select count(*) from m_urinet.chat_steuer_bewertung "
                + "where lauf_id = ? and zeit = date_trunc('day', zeit, 'Europe/Zurich')",
                alterSteuerlauf)).isEqualTo(1);
        assertThat(zeilen("select zeit from m_urinet.chat_steuer_bewertung where lauf_id = ?", steuerlaufZeitzone))
                .singleElement().satisfies(zeile ->
                        assertThat(zeile).containsEntry("zeit", Timestamp.from(Instant.parse("2026-07-01T22:00:00Z"))));
        assertThat(zeilen("select xmin::text as version from m_urinet.chat_steuer_bewertung where lauf_id = ?", lauf))
                .singleElement().satisfies(zeile -> assertThat(zeile).containsEntry("version", steuerBewertungXmin));
        var bereinigteVersion = zeilen("select xmin::text as version from m_urinet.chat_steuer_bewertung "
                + "where lauf_id = ?", steuerlaufZeitzone);
        kurzlebigeLimitsAufraeumen();
        assertThat(zeilen("select xmin::text as version from m_urinet.chat_steuer_bewertung "
                + "where lauf_id = ?", steuerlaufZeitzone)).isEqualTo(bereinigteVersion);
    }

    @Dann("zählt der frische Steuerlauf bis zum Ende des Stundenfensters für das Fragenlimit")
    public void steuerlaufZaehlt() throws Exception {
        UUID lauf = UUID.fromString(ereignis("fertig").daten().path("laufId").asText());
        fragenGestellt("inhaber-urinet", "urinet", 99, 59);
        kurzlebigeLimitsAufraeumen();
        Antwort begrenzt = fragenMit("inhaber-urinet", koerper("SYNTH-GRENZE", null));
        assertThat(begrenzt.status()).isEqualTo(429);
        ausfuehren("update m_urinet.chat_frage_limit set zeit = ? where lauf_id = ?",
                Timestamp.from(Instant.now().minus(61, ChronoUnit.MINUTES)), lauf);
        kurzlebigeLimitsAufraeumen();
        Antwort zugelassen = fragenMit("inhaber-urinet", koerper("SYNTH-NACH-ABLAUF", null));
        assertThat(zugelassen.status()).isEqualTo(200);
        assertThat(zugelassen.ereignisse()).extracting(Ereignis::name).contains("fertig");
    }

    @Dann("bleibt die taggenaue Steuerbewertung bis zum Ablauf der Aufbewahrung erhalten")
    public void steuerBewertungAufbewahrungGrenze() throws SQLException {
        benutzt = true;
        ZoneId zone = ZoneId.of("Europe/Zurich");
        var grenzTag = Instant.now().atOffset(ZoneOffset.UTC).minusMonths(12).atZoneSameInstant(zone).toLocalDate();
        UUID amGrenzTag = UUID.randomUUID();
        UUID davor = UUID.randomUUID();
        steuerLaeufe.addAll(List.of(amGrenzTag, davor));
        for (UUID lauf : List.of(amGrenzTag, davor)) {
            Instant zeit = (lauf.equals(davor) ? grenzTag.minusDays(1) : grenzTag).atStartOfDay(zone).toInstant();
            ausfuehren("insert into m_urinet.chat_steuer_bewertung "
                    + "(lauf_id, rolle, kennzeichen, sterne, zeit) values (?, 'INHABER', 'STEUERANTWORT', 3, ?)",
                    lauf, Timestamp.from(zeit));
        }
        TaktThread.ausfuehren("chat-steuer-bewertung-aufraeumen-test", aufraeumer::alleAufraeumen);
        assertThat(zahl("select count(*) from m_urinet.chat_steuer_bewertung where lauf_id = ?", amGrenzTag))
                .isEqualTo(1);
        assertThat(zahl("select count(*) from m_urinet.chat_steuer_bewertung where lauf_id = ?", davor)).isZero();
    }

    @Dann("ist die Steuerlaufkennung entfernt, die Bewertung bleibt gespeichert")
    public void steuerlaufLimitEntfernt() throws SQLException {
        UUID lauf = UUID.fromString(ereignis("fertig").daten().path("laufId").asText());
        assertThat(zahl("select count(*) from m_urinet.chat_frage_limit where lauf_id = ?", lauf)).isZero();
        assertThat(zahl("select count(*) from m_urinet.chat_steuer_bewertung where lauf_id = ?", lauf)).isEqualTo(1);
    }

    @Dann("ist die Steuerantwort-Bewertung im anderen Mandanten nicht erreichbar")
    public void steuerBewertungFremderMandant() {
        UUID lauf = UUID.fromString(ereignis("fertig").daten().path("laufId").asText());
        var fremd = io.restassured.RestAssured.given().auth().oauth2(Testanmeldung.token("inhaber-vhf-gsk"))
                .contentType("application/json").body("{\"sterne\":1}")
                .when().put("/api/v1/chat/laeufe/" + lauf + "/bewertung");
        assertThat(fremd.statusCode()).isEqualTo(404);
    }

    @Angenommen("eine nicht-steuerliche Laufkennung für eine persistierte Antwort existiert")
    public void normaleLaufkennung() throws SQLException {
        benutzt = true;
        UUID lauf = UUID.randomUUID();
        steuerLaeufe.add(lauf);
        ausfuehren("insert into m_urinet.chat_frage_limit (lauf_id, benutzer, zeit, steuerantwort) "
                        + "values (?, ?, ?, false)",
                lauf, Testanmeldung.sub("inhaber-urinet"), Timestamp.from(Instant.now()));
    }

    @Wenn("«{word}» die Laufkennung der nicht-steuerlichen Antwort bewertet")
    public void nichtSteuerlaufBewerten(String benutzer) {
        UUID lauf = steuerLaeufe.getLast();
        steuerBewertungAntwort = RestAssured.given().auth().oauth2(Testanmeldung.token(benutzer))
                .contentType("application/json").body("{\"sterne\":1}")
                .when().put("/api/v1/chat/laeufe/" + lauf + "/bewertung");
    }

    @Dann("hat die persistierte normale Antwort keine Laufkennung")
    public void normaleAntwortOhneLaufkennung() {
        JsonNode fertig = ereignis("fertig").daten();
        assertThat(fertig.hasNonNull("nachrichtId")).isTrue();
        assertThat(fertig.has("laufId")).isFalse();
    }

    @Wenn("die Steuerbewertung älter als 12 Monate wird")
    public void steuerBewertungAblaufen() throws SQLException {
        UUID lauf = UUID.fromString(ereignis("fertig").daten().path("laufId").asText());
        ausfuehren("update m_urinet.chat_steuer_bewertung set zeit = ? where lauf_id = ?",
                Timestamp.from(Instant.now().minus(400, ChronoUnit.DAYS)), lauf);
        TaktThread.ausfuehren("chat-steuer-bewertung-aufraeumen-test", aufraeumer::alleAufraeumen);
    }

    @Dann("ist die Steuerbewertung nicht mehr gespeichert")
    public void steuerBewertungAbgelaufen() throws SQLException {
        UUID lauf = UUID.fromString(ereignis("fertig").daten().path("laufId").asText());
        assertThat(zahl("select count(*) from m_urinet.chat_steuer_bewertung where lauf_id = ?", lauf)).isZero();
    }

    @Dann("ist der Steuerdurchgang weder gespeichert noch bewertbar")
    public void steuerNichtGespeichert() throws SQLException {
        UUID id = gespraechAusDb();
        assertThat(ereignis("fertig").daten().has("nachrichtId")).isFalse();
        assertThat(zahl("select count(*) from m_urinet.chat_nachricht where gespraech_id = ?", id)).isEqualTo(2);
        assertThat(texte("select inhalt from m_urinet.chat_nachricht where gespraech_id = ? order by id", id))
                .doesNotContain("SYNTH-STEUERFRAGE-34", "SYNTH-STEUERANTWORT-34");
        assertThat(texte("select titel from m_urinet.chat_gespraech where id = ?", id))
                .containsExactly("Normale Frage");
    }

    @Dann("bleibt das neue Steuergespräch ohne Titelinhalt und Nachrichten")
    public void neuesSteuergespraechLeer() throws SQLException {
        UUID id = gespraechAusDb();
        assertThat(ereignis("fertig").daten().has("nachrichtId")).isFalse();
        assertThat(zahl("select count(*) from m_urinet.chat_nachricht where gespraech_id = ?", id)).isZero();
        assertThat(zahl("select count(*) from m_urinet.chat_gespraech "
                + "where id = ? and not verlauf_vollstaendig", id)).isEqualTo(1);
        assertThat(texte("select titel from m_urinet.chat_gespraech where id = ?", id))
                .containsExactly("Neues Gespräch");
    }

    @Dann("enthält der Verlauf weder Steuerfrage noch Steuerantwort")
    public void steuerVerlaufLeer() {
        assertThat(antwort.status()).isEqualTo(200);
        assertThat(abgerufen.path("titel").asText()).isEqualTo("Neues Gespräch");
        assertThat(abgerufen.path("nachrichten").isArray()).isTrue();
        assertThat(abgerufen.path("nachrichten")).isEmpty();
        assertThat(abgerufen.toString()).doesNotContain("SYNTH-STEUERFRAGE-34", "SYNTH-STEUERANTWORT-34");
    }

    @Wenn("der Inhaber die vorherige Antwort als Analyse vorschlägt")
    public void vorherigeAntwortVorschlagen() {
        analyseAntwort = io.restassured.RestAssured.given().auth().oauth2(Testanmeldung.token("inhaber-urinet"))
                .contentType("application/json").body(Map.of("nachrichtId", Long.toString(antwortVorSteuer)))
                .when().post("/api/v1/wissensentwuerfe/analyse");
    }

    @Dann("wird der frühere Analysevorschlag mit 422 ANALYSE_NICHT_MOEGLICH abgelehnt")
    public void steuerAnalyseAbgelehnt() {
        assertThat(analyseAntwort.statusCode()).isEqualTo(422);
        assertThat(analyseAntwort.jsonPath().getString("fehlercode")).isEqualTo("ANALYSE_NICHT_MOEGLICH");
    }

    @Dann("enthält der Analysefehler keine Steuerdaten und entsteht kein Wissensentwurf")
    public void steuerDatenAusFehlerUndEntwurf() throws SQLException {
        assertThat(analyseAntwort.jsonPath().getString("detail"))
                .isEqualTo("Aus diesem Gespräch kann kein Analyse-Vorschlag entstehen.")
                .doesNotContain("SYNTH-STEUER", "steuer_uebersicht");
        assertThat(zahl("select count(*) from m_urinet.wissens_entwurf")).isEqualTo(wissensentwuerfeVorher);
    }

    @Wenn("«{word}» im Gespräch von «{word}» die Frage «{}» stellt")
    public void imFremden(String benutzer, String besitzer, String frage) throws Exception {
        letzterBenutzer = benutzer;
        letzteFrage = frage;
        antwort = fragenMit(benutzer, koerper(frage, letztesGespraech.get(besitzer)));
    }

    @Wenn("«{word}» in einem unbekannten Gespräch die Frage «{}» stellt")
    public void imUnbekannten(String benutzer, String frage) throws Exception {
        antwort = fragenMit(benutzer, koerper(frage, UUID.randomUUID()));
    }

    @Wenn("«{word}» in einem gelöschten Gespräch «{word}» die Frage «{}» stellt")
    public void imGeloeschten(String benutzer, String name, String frage) throws Exception {
        letzterBenutzer = benutzer;
        letzteFrage = frage;
        antwort = fragenMit(benutzer, koerper(frage, gespraeche.get(name)));
    }

    @Wenn("«{word}» den Chat mit dem Körper «{}» aufruft")
    public void mitKoerper(String benutzer, String koerper) throws Exception {
        letzterKoerper = koerper;
        antwort = fragenMit(benutzer, koerper);
    }

    @Wenn("«{word}» eine Frage mit {int} Zeichen stellt")
    public void mitLaenge(String benutzer, int zeichen) throws Exception {
        String frage = "Lang".repeat(zeichen / 4 + 1).substring(0, zeichen);
        letzterKoerper = frage;
        antwort = fragenMit(benutzer, koerper(frage, null));
    }

    @Wenn("«{word}» die Frage «{}» stellt, ohne das Ende abzuwarten")
    public void ohneEnde(String benutzer, String frage) throws Exception {
        CompletableFuture<Void> textDa = new CompletableFuture<>();
        offen = CompletableFuture.supplyAsync(() -> {
            try {
                return lesen(benutzer, koerper(frage, null), e -> {
                    if ("text".equals(e.name())) {
                        textDa.complete(null);
                    }
                    return true;
                });
            } catch (Exception e) {
                textDa.completeExceptionally(e);
                throw new IllegalStateException(e);
            }
        });
        textDa.get(GEDULD.toSeconds(), TimeUnit.SECONDS);
    }

    @Wenn("«{word}» die Frage «{}» stellt und den Stream nach dem ersten «text» schliesst")
    public void schliessen(String benutzer, String frage) throws Exception {
        antwort = lesen(benutzer, koerper(frage, null), e -> !"text".equals(e.name()));
    }

    @Wenn("der Testagent die Antwort freigibt")
    public void freigeben() {
        agent.freigeben();
    }

    @Dann("endet der offene Stream mit «fertig»")
    public void offenerFertig() throws Exception {
        Antwort erste = offen.get(GEDULD.toSeconds(), TimeUnit.SECONDS);
        offen = null;
        assertThat(erste.ereignisse()).extracting(Ereignis::name).last().isEqualTo("fertig");
    }

    // ---- Stream

    @Dann("hat der Client das erste «text»-Ereignis erhalten, bevor der Testagent sein Ende lieferte")
    public void ersterTextVorEnde() {
        assertThat(agent.laeufe()).singleElement().satisfies(l -> assertThat(l.ersterTextVorEnde()).isTrue());
        assertThat(antwort.ereignisse()).extracting(Ereignis::name).first().isEqualTo("text");
    }

    @Dann("zeigt der Stream die Ereignisse «{}»")
    public void ereignisse(String namen) {
        assertThat(antwort.status()).isEqualTo(200);
        assertThat(antwort.roh().headers().firstValue("content-type")).hasValueSatisfying(
                t -> assertThat(t).startsWith("text/event-stream"));
        assertThat(antwort.ereignisse()).extracting(Ereignis::name).containsExactlyElementsOf(liste(namen));
    }

    @Dann("endet der Stream mit «quellen» und «fertig»")
    public void endetMitQuellenUndFertig() {
        List<String> namen = antwort.ereignisse().stream().map(Ereignis::name).toList();
        assertThat(namen.subList(namen.size() - 2, namen.size())).containsExactly("quellen", "fertig");
    }

    @Dann("endet der Stream mit «fertig»")
    public void endetMitFertig() {
        assertThat(antwort.status()).isEqualTo(200);
        assertThat(antwort.ereignisse()).extracting(Ereignis::name).last().isEqualTo("fertig");
        JsonNode fertig = antwort.ereignisse().getLast().daten();
        assertThat(fertig.path("gespraechId").asText()).isNotBlank();
        assertThat(fertig.path("tokens").has("ein")).isTrue();
    }

    @Dann("kommt «quellen» genau einmal unmittelbar vor «fertig»")
    public void quellenVorFertig() {
        List<String> namen = antwort.ereignisse().stream().map(Ereignis::name).toList();
        assertThat(namen.stream().filter("quellen"::equals).count()).isEqualTo(1);
        assertThat(namen.indexOf("quellen")).isEqualTo(namen.indexOf("fertig") - 1);
        assertThat(namen.getLast()).isEqualTo("fertig");
    }

    @Dann("nennt «quellen» genau das Dokument «{word}» und den Datenstand von «{word}» mit {int} Belegen")
    public void quellenInhalt(String dok, String werkzeug, int belege) {
        JsonNode quellen = ereignis("quellen").daten();
        assertThat(quellen).hasSize(2);
        List<JsonNode> dokumenteDa = new ArrayList<>();
        List<JsonNode> staende = new ArrayList<>();
        quellen.forEach(q -> (q.has("link") ? dokumenteDa : staende).add(q));
        assertThat(dokumenteDa).singleElement().satisfies(q -> {
            assertThat(q.path("id").asText()).isEqualTo(dokument(dok).toString());
            assertThat(q.path("titel").asText()).isEqualTo("Titel " + dok);
            assertThat(q.path("link").asText()).isEqualTo("/dokument/" + dokument(dok));
        });
        assertThat(staende).singleElement().satisfies(q -> {
            assertThat(q.path("werkzeug").asText()).isEqualTo(werkzeug);
            assertThat(q.path("belege").asInt()).isEqualTo(belege);
            assertThat(q.path("datenstand").asText()).isEqualTo("2026-11-14T08:00:00Z");
        });
    }

    @Dann("beginnt jeder Link in «quellen» mit «{}»")
    public void links(String anfang) {
        List<String> links = new ArrayList<>();
        ereignis("quellen").daten().forEach(q -> {
            if (q.has("link")) {
                links.add(q.path("link").asText());
            }
        });
        assertThat(links).isNotEmpty().allSatisfy(l -> assertThat(l).startsWith(anfang));
        assertThat(links).allSatisfy(l -> assertThat(l).isEqualTo(anfang + l.substring(anfang.length())));
    }

    @Dann("meldet «fehler» «{}» mit der ID des Gesprächs")
    public void fehlerMeldung(String meldung) {
        JsonNode fehler = ereignis("fehler").daten();
        assertThat(fehler.path("meldung").asText()).isEqualTo(meldung);
        assertThat(fehler.path("gespraechId").asText()).isEqualTo(einzigesGespraech().toString());
        assertThat(antwort.ereignisse()).extracting(Ereignis::name).doesNotContain("fertig", "quellen");
    }

    // ---- Fehler vor dem Stream

    @Dann("lehnt das Archiv die Anfrage mit {int} «{word}» ab")
    public void abgelehnt(int status, String fehlercode) throws IOException {
        assertThat(antwort.status()).isEqualTo(status);
        assertThat(antwort.roh().headers().firstValue("content-type")).hasValueSatisfying(
                t -> assertThat(t).startsWith("application/problem+json"));
        JsonNode problem = JSON.readTree(antwort.rumpf());
        assertThat(problem.path("fehlercode").asText()).isEqualTo(fehlercode);
        assertThat(problem.path("status").asInt()).isEqualTo(status);
        if (letzterKoerper != null) {
            assertThat(antwort.rumpf()).doesNotContain(letzterKoerper.length() > 3 ? letzterKoerper : "\u0000");
        }
    }

    @Dann("ist die Chat-Ablehnung wie bei einer unbekannten Gesprächs-ID")
    public void chatFehlerGegenprobe() throws Exception {
        Antwort unbekannt = fragenMit(letzterBenutzer, koerper(letzteFrage, UUID.randomUUID()));
        assertThat(apiFehler(antwort)).isEqualTo(apiFehler(unbekannt));
    }

    @Dann("ist die Verlaufsablehnung wie bei einer unbekannten Gesprächs-ID")
    public void verlaufFehlerGegenprobe() throws Exception {
        HttpResponse<String> r = get(letzterBenutzer, "/api/v1/chat/gespraeche/" + UUID.randomUUID());
        Antwort unbekannt = new Antwort(r.statusCode(), r, r.body(), List.of());
        assertThat(apiFehler(antwort)).isEqualTo(apiFehler(unbekannt));
    }

    @Dann("nennt die Ablehnung Retry-After von {int} bis {int} Sekunden")
    public void retryAfter(int von, int bis) {
        assertThat(antwort.roh().headers().firstValue("retry-after")).hasValueSatisfying(
                w -> assertThat(Integer.parseInt(w)).isBetween(von, bis));
    }

    @Dann("nennt die Ablehnung den Grund «{word}»")
    public void grund(String grund) throws IOException {
        assertThat(JSON.readTree(antwort.rumpf()).path("grund").asText()).isEqualTo(grund);
    }

    @Dann("im Mandanten «{word}» hat «{word}» kein Gespräch")
    public void keinGespraech(String mandant, String benutzer) throws SQLException {
        assertThat(zahl("select count(*) from " + schema(mandant) + ".chat_gespraech where benutzer = ?",
                Testanmeldung.sub(benutzer))).isZero();
    }

    // ---- Rate-Limit

    @Angenommen("«{word}» hat im Mandanten «{word}» in den letzten 60 Minuten {int} Fragen gestellt, die älteste vor {int} Minuten")
    public void fragenGestellt(String benutzer, String mandant, int anzahl, int minuten) throws SQLException {
        benutzt = true;
        String s = schema(mandant);
        UUID id = UUID.randomUUID();
        Instant jetzt = Instant.now();
        Instant aelteste = jetzt.minus(minuten, ChronoUnit.MINUTES);
        ausfuehren("insert into " + s + ".chat_gespraech (id, benutzer, titel, erstellt, geaendert) values (?, ?, "
                + "'Viele Fragen', ?, ?)", id, Testanmeldung.sub(benutzer), Timestamp.from(aelteste), Timestamp.from(jetzt));
        long schritt = Duration.between(aelteste, jetzt.minusSeconds(60)).toMillis() / Math.max(1, anzahl - 1);
        for (int i = 0; i < anzahl; i++) {
            ausfuehren("insert into " + s + ".chat_nachricht (gespraech_id, rolle, inhalt, zeit) values (?, 'BENUTZER', "
                    + "?, ?)", id, "Frage " + i, Timestamp.from(aelteste.plusMillis(schritt * i)));
        }
    }

    @Wenn("die Fragen von «{word}» im Mandanten «{word}» {int} Minuten älter werden")
    public void aelter(String benutzer, String mandant, int minuten) throws SQLException {
        String s = schema(mandant);
        ausfuehren("update " + s + ".chat_nachricht n set zeit = zeit - make_interval(mins => ?) from " + s
                + ".chat_gespraech g where g.id = n.gespraech_id and g.benutzer = ?", minuten, Testanmeldung.sub(benutzer));
    }

    @Dann("hat «{word}» im Mandanten «{word}» {int} Fragen in der letzten Stunde")
    public void fragenInDerStunde(String benutzer, String mandant, int anzahl) throws SQLException {
        String s = schema(mandant);
        assertThat(zahl("select count(*) from " + s + ".chat_nachricht n join " + s + ".chat_gespraech g on g.id = "
                + "n.gespraech_id where g.benutzer = ? and n.rolle = 'BENUTZER' and n.zeit > ?",
                Testanmeldung.sub(benutzer), Timestamp.from(Instant.now().minus(Duration.ofHours(1)))))
                .isEqualTo(anzahl);
    }

    // ---- Speicherung

    @Dann("ist im Mandanten «{word}» für «{word}» das Gespräch mit dem Titel «{}» gespeichert")
    public void gespeichert(String mandant, String benutzer, String titel) throws SQLException {
        assertThat(texte("select titel from " + schema(mandant) + ".chat_gespraech where benutzer = ?",
                Testanmeldung.sub(benutzer))).containsExactly(titel);
    }

    @Dann("ist das Gespräch im Mandanten «{word}» für «{word}» gespeichert")
    public void gespraechGespeichert(String mandant, String benutzer) throws SQLException {
        assertThat(zahl("select count(*) from " + schema(mandant) + ".chat_gespraech where benutzer = ?",
                Testanmeldung.sub(benutzer))).isEqualTo(1);
        for (String anderer : MANDANTEN) {
            if (!anderer.equals(mandant)) {
                assertThat(zahl("select count(*) from " + schema(anderer) + ".chat_gespraech where benutzer = ?",
                        Testanmeldung.sub(benutzer))).as(anderer).isZero();
            }
        }
    }

    @Dann("hat das Gespräch im Mandanten «{word}» die Frage «{}» und eine Antwort mit Status «{word}», {int} Tokens ein und {int} Tokens aus")
    public void fragenUndAntwort(String mandant, String frage, String status, int ein, int aus) throws SQLException {
        UUID id = gespraechAusDb();
        List<Map<String, Object>> zeilen = zeilen("select rolle, inhalt, status, tokens_ein, tokens_aus, werkzeuge, "
                + "quellen from " + schema(mandant) + ".chat_nachricht where gespraech_id = ? order by id", id);
        assertThat(zeilen).hasSize(2);
        assertThat(zeilen.get(0)).containsEntry("rolle", "BENUTZER").containsEntry("inhalt", frage)
                .containsEntry("status", null).containsEntry("werkzeuge", null);
        assertThat(zeilen.get(1)).containsEntry("rolle", "ASSISTENT").containsEntry("status", status)
                .containsEntry("tokens_ein", ein).containsEntry("tokens_aus", aus);
    }

    @Dann("nennt die gespeicherte Antwort den Werkzeugaufruf «{word}» mit dem Parameter «{word}» = «{}» und der ID von «{word}» ohne Titel")
    public void werkzeugGespeichert(String name, String parameter, String wert, String dok) throws Exception {
        String json = antwortSpalte("werkzeuge");
        JsonNode aufrufe = JSON.readTree(json);
        assertThat(aufrufe).hasSize(1);
        assertThat(aufrufe.get(0).path("name").asText()).isEqualTo(name);
        assertThat(aufrufe.get(0).path("parameter").path(parameter).asText()).isEqualTo(wert);
        assertThat(aufrufe.get(0).path("dokumentIds").get(0).asText()).isEqualTo(dokument(dok).toString());
        assertThat(json).doesNotContain("Titel " + dok);
    }

    @Dann("nennt die gespeicherte Antwort die Quelle «{word}» mit Link")
    public void quelleGespeichert(String dok) throws Exception {
        JsonNode quellen = JSON.readTree(antwortSpalte("quellen"));
        assertThat(quellen).hasSize(1);
        assertThat(quellen.get(0).path("link").asText()).isEqualTo("/dokument/" + dokument(dok));
    }

    @Dann("ist die Antwort im Mandanten «{word}» mit Status «{word}» und dem Inhalt «{}» gespeichert")
    public void antwortMitInhalt(String mandant, String status, String inhalt) throws Exception {
        Map<String, Object> zeile = antwortZeile(mandant);
        assertThat(zeile).containsEntry("status", status).containsEntry("inhalt", inhalt);
    }

    @Dann("ist die Antwort im Mandanten «{word}» mit Status «{word}» gespeichert")
    public void antwortMitStatus(String mandant, String status) throws Exception {
        assertThat(antwortZeile(mandant)).containsEntry("status", status);
    }

    @Dann("bemerkt der Testagent den Abbruch")
    public void abbruchBemerkt() throws InterruptedException {
        long ende = System.nanoTime() + GEDULD.toNanos();
        while (agent.laeufe().isEmpty() && System.nanoTime() < ende) {
            Thread.sleep(50);
        }
        assertThat(agent.laeufe()).singleElement().satisfies(l -> assertThat(l.abbruchGesehen()).isTrue());
    }

    // ---- Aufräumer

    @Angenommen("im Mandanten «{word}» hat «{word}» das Gespräch «{word}» mit Nachrichten vor {}")
    public void altesGespraech(String mandant, String benutzer, String name, String alter) throws SQLException {
        benutzt = true;
        String s = schema(mandant);
        UUID id = UUID.randomUUID();
        gespraeche.put(name, id);
        gespraechOrt.put(name, new String[]{mandant});
        List<Instant> zeiten = new ArrayList<>();
        for (String teil : alter.split(" und vor ")) {
            int monate = Integer.parseInt(teil.replace(" Monaten", "").trim());
            zeiten.add(Instant.now().atOffset(java.time.ZoneOffset.UTC).minusMonths(monate).toInstant());
        }
        Instant neueste = zeiten.stream().max(Instant::compareTo).orElseThrow();
        ausfuehren("insert into " + s + ".chat_gespraech (id, benutzer, titel, erstellt, geaendert) values (?, ?, ?, ?, ?)",
                id, Testanmeldung.sub(benutzer), name, Timestamp.from(zeiten.getFirst()), Timestamp.from(neueste));
        for (Instant zeit : zeiten) {
            ausfuehren("insert into " + s + ".chat_nachricht (gespraech_id, rolle, inhalt, zeit) values (?, 'BENUTZER', "
                    + "'Frage', ?)", id, Timestamp.from(zeit));
            ausfuehren("insert into " + s + ".chat_nachricht (gespraech_id, rolle, inhalt, status, quellen, zeit) "
                    + "values (?, 'ASSISTENT', 'Antwort', 'OK', '[]'::jsonb, ?)", id, Timestamp.from(zeit));
        }
    }

    @Wenn("der Chat-Aufräumer läuft")
    public void aufraeumerLaeuft() {
        TaktThread.ausfuehren("chat-aufraeumen-test", aufraeumer::alleAufraeumen);
    }

    @Dann("gibt es das Gespräch «{word}» nicht mehr")
    public void nichtMehr(String name) throws SQLException {
        String s = schema(gespraechOrt.get(name)[0]);
        assertThat(zahl("select count(*) from " + s + ".chat_gespraech where id = ?", gespraeche.get(name))).isZero();
        assertThat(zahl("select count(*) from " + s + ".chat_nachricht where gespraech_id = ?", gespraeche.get(name)))
                .isZero();
    }

    @Dann("hat das Gespräch «{word}» nur noch die {int} Nachrichten vor {int} Monaten")
    public void nurNoch(String name, int anzahl, int monate) throws SQLException {
        String s = schema(gespraechOrt.get(name)[0]);
        Instant grenze = Instant.now().atOffset(java.time.ZoneOffset.UTC).minusMonths(monate).plusDays(1).toInstant();
        assertThat(zahl("select count(*) from " + s + ".chat_nachricht where gespraech_id = ?", gespraeche.get(name)))
                .isEqualTo(anzahl);
        assertThat(zahl("select count(*) from " + s + ".chat_nachricht where gespraech_id = ? and zeit < ?",
                gespraeche.get(name), Timestamp.from(grenze))).isEqualTo(anzahl);
    }

    // ---- Gesprächsliste und Verlauf

    @Angenommen("im Mandanten «{word}» hat «{word}» {int} Gespräche")
    public void vieleGespraeche(String mandant, String benutzer, int anzahl) throws SQLException {
        benutzt = true;
        String s = schema(mandant);
        Instant jetzt = Instant.now();
        for (int i = 1; i <= anzahl; i++) {
            UUID id = UUID.randomUUID();
            gespraeche.put(benutzer + "#" + i, id);
            Instant zeit = jetzt.minus(i, ChronoUnit.MINUTES);
            ausfuehren("insert into " + s + ".chat_gespraech (id, benutzer, titel, erstellt, geaendert) values (?, ?, ?, "
                    + "?, ?)", id, Testanmeldung.sub(benutzer), "Gespräch " + i, Timestamp.from(zeit), Timestamp.from(zeit));
            ausfuehren("insert into " + s + ".chat_nachricht (gespraech_id, rolle, inhalt, zeit) values (?, 'BENUTZER', "
                    + "'Frage', ?)", id, Timestamp.from(zeit));
        }
    }

    @Wenn("«{word}» die Gesprächsliste abruft")
    public void listeAbrufen(String benutzer) throws Exception {
        HttpResponse<String> r = get(benutzer, "/api/v1/chat/gespraeche");
        assertThat(r.statusCode()).isEqualTo(200);
        abgerufen = JSON.readTree(r.body());
    }

    @Dann("enthält die Liste die {int} neuesten Gespräche von «{word}», neueste zuerst")
    public void listeNeueste(int anzahl, String benutzer) {
        assertThat(abgerufen).hasSize(anzahl);
        List<String> ids = new ArrayList<>();
        abgerufen.forEach(g -> ids.add(g.path("id").asText()));
        List<String> erwartet = new ArrayList<>();
        for (int i = 1; i <= anzahl; i++) {
            erwartet.add(gespraeche.get(benutzer + "#" + i).toString());
        }
        assertThat(ids).containsExactlyElementsOf(erwartet);
        assertThat(abgerufen.get(0).path("titel").asText()).isEqualTo("Gespräch 1");
        assertThat(abgerufen.get(0).has("geaendert")).isTrue();
    }

    @Dann("enthält die Liste {int} Gespräche")
    public void listeAnzahl(int anzahl) {
        assertThat(abgerufen).hasSize(anzahl);
    }

    @Wenn("«{word}» den Verlauf des Gesprächs von «{word}» abruft")
    public void verlaufAbrufen(String benutzer, String besitzer) throws Exception {
        letzterBenutzer = benutzer;
        HttpResponse<String> r = get(benutzer, "/api/v1/chat/gespraeche/" + letztesGespraech.get(besitzer));
        antwort = new Antwort(r.statusCode(), r, r.body(), List.of());
        abgerufen = r.statusCode() == 200 ? JSON.readTree(r.body()) : null;
    }

    @Dann("zeigt der Verlauf mit dem Titel «{}» diese Nachrichten:")
    public void verlaufZeigt(String titel, DataTable tabelle) {
        assertThat(antwort.status()).isEqualTo(200);
        assertThat(abgerufen.path("titel").asText()).isEqualTo(titel);
        List<Map<String, String>> erwartet = tabelle.asMaps();
        JsonNode nachrichten = abgerufen.path("nachrichten");
        assertThat(nachrichten).hasSize(erwartet.size());
        for (int i = 0; i < erwartet.size(); i++) {
            JsonNode n = nachrichten.get(i);
            Map<String, String> e = erwartet.get(i);
            assertThat(n.path("rolle").asText()).isEqualTo(e.get("rolle"));
            assertThat(n.path("inhalt").asText()).isEqualTo(e.get("inhalt"));
            assertThat(n.path("status").isNull() ? "" : n.path("status").asText())
                    .isEqualTo(e.get("status") == null ? "" : e.get("status"));
            List<String> quellen = new ArrayList<>();
            n.path("quellen").forEach(q -> quellen.add(q.path("link").asText()));
            List<String> soll = liste(e.get("quellen")).stream().map(d -> "/dokument/" + dokument(d)).toList();
            assertThat(quellen).containsExactlyElementsOf(soll);
            assertThat(n.path("zeit").asText()).isNotBlank();
        }
    }

    @Dann("erhielt der Testagent zur letzten Frage diesen Verlauf:")
    public void verlaufAnAgent(DataTable tabelle) {
        List<VerlaufEintrag> erwartet = tabelle.asMaps().stream()
                .map(z -> new VerlaufEintrag(ChatRolle.valueOf(z.get("rolle")), z.get("inhalt"))).toList();
        assertThat(agent.laeufe().getLast().anfrage().verlauf()).containsExactlyElementsOf(erwartet);
    }

    @Dann("enthält der Stream den Text «{}»")
    public void streamText(String text) {
        assertThat(ereignis("text").daten().path("delta").asText()).isEqualTo(text);
    }

    @Dann("zeigt der Verlauf diese Texte:")
    public void verlaufTexte(DataTable tabelle) {
        List<String> inhalte = new ArrayList<>();
        abgerufen.path("nachrichten").forEach(n -> inhalte.add(n.path("inhalt").asText()));
        assertThat(inhalte).containsExactlyElementsOf(tabelle.asList());
    }

    @Dann("nennt die letzte Verlaufsantwort das Dokument «{word}»")
    public void letzteVerlaufsquelle(String name) {
        JsonNode nachrichten = abgerufen.path("nachrichten");
        JsonNode letzte = nachrichten.get(nachrichten.size() - 1);
        assertThat(letzte.path("quellen").get(0).path("link").asText())
                .isEqualTo("/dokument/" + dokument(name));
    }

    @Dann("hat der letzte Agentenlauf keine unsichtbaren Dokument-IDs zur Auswahl")
    public void agentOhneUnsichtbareDokumentIds() {
        assertThat(agent.laeufe().getLast().anfrage().geseheneDokumente()).isEmpty();
        assertThat(agent.laeufe().getLast().anfrage().nummerierteTreffer()).isEmpty();
    }

    @Dann("blendet der Verlauf Antworten und Quellen aus")
    public void verlaufBlendetAus() {
        List<JsonNode> antworten = new ArrayList<>();
        abgerufen.path("nachrichten").forEach(n -> {
            if ("ASSISTENT".equals(n.path("rolle").asText())) {
                antworten.add(n);
            }
        });
        assertThat(antworten).hasSize(3);
        for (JsonNode n : antworten.subList(0, 2)) {
            assertThat(n.path("inhalt").asText()).isEqualTo(ChatVerlauf.ANTWORT_AUSGEBLENDET);
        }
        JsonNode quelle = antworten.get(0).path("quellen").get(0);
        assertThat(quelle.hasNonNull("id")).isFalse();
        assertThat(quelle.path("titel").asText("")).isEmpty();
        assertThat(quelle.path("link").asText("")).isEmpty();
        assertThat(antworten.get(1).path("quellen")).isEmpty();
        assertThat(antworten.get(2).path("inhalt").asText()).isEqualTo("Antwort drei");
    }

    @Dann("ist die zweite Antwort im Verlauf noch sichtbar")
    public void zweiteAntwortSichtbar() {
        assertThat(abgerufen.path("nachrichten").get(3).path("inhalt").asText()).isEqualTo("Antwort zwei");
    }

    @Dann("ist die erste Antwort im Verlauf noch sichtbar")
    public void ersteAntwortSichtbar() {
        assertThat(abgerufen.path("nachrichten").get(1).path("inhalt").asText()).isEqualTo("Antwort eins");
    }

    @Dann("ist die erste Antwort im Verlauf samt Dokumentquelle ausgeblendet")
    public void ersteAntwortAusgeblendet() {
        JsonNode nachricht = abgerufen.path("nachrichten").get(1);
        assertThat(nachricht.path("inhalt").asText()).isEqualTo(ChatVerlauf.ANTWORT_AUSGEBLENDET);
        JsonNode quelle = nachricht.path("quellen").get(0);
        assertThat(quelle.hasNonNull("id")).isFalse();
        assertThat(quelle.hasNonNull("titel")).isFalse();
        assertThat(quelle.hasNonNull("link")).isFalse();
    }

    // ---- Mandanten und Threads

    @Dann("lief der Testagent für «{word}» im Mandanten-Kontext «{word}» mit dessen Schema, ohne Transaktion, auf einem Chat-Thread")
    public void laufImMandanten(String benutzer, String mandant) {
        String sub = Testanmeldung.sub(benutzer);
        assertThat(agent.laeufe()).filteredOn(l -> l.anfrage().benutzer().id().equals(sub)).singleElement()
                .satisfies(l -> {
                    assertThat(l.kontext()).contains(new MandantCode(mandant));
                    assertThat(l.anfrage().mandant()).isEqualTo(new MandantCode(mandant));
                    assertThat(l.schema()).isEqualTo(schema(mandant));
                    assertThat(l.transaktion()).isFalse();
                    assertThat(l.thread()).startsWith("chat-");
                });
    }

    @Dann("ist das Gespräch «{}» nur im Mandanten «{word}» gespeichert")
    public void nurImMandanten(String titel, String mandant) throws SQLException {
        for (String m : MANDANTEN) {
            assertThat(zahl("select count(*) from " + schema(m) + ".chat_gespraech g join " + schema(m)
                    + ".chat_nachricht n on n.gespraech_id = g.id where g.titel = ? and n.rolle = 'ASSISTENT'", titel))
                    .as(m).isEqualTo(m.equals(mandant) ? 1 : 0);
        }
    }

    @Dann("sind alle Plätze für laufende Fragen wieder frei")
    public void plaetzeFrei() throws InterruptedException {
        long ende = System.nanoTime() + GEDULD.toNanos();
        while (grenzen.belegt() > 0 && System.nanoTime() < ende) {
            Thread.sleep(20);
        }
        assertThat(grenzen.belegt()).isZero();
    }

    // ---- Log

    @Angenommen("das Log des Chats wird mitgeschnitten")
    public void logMitschneiden() {
        mitschnitt = LogMitschnitt.starten();
    }

    @Dann("enthält das mitgeschnittene Log weder «{}» noch «{}» noch «{}»")
    public void logOhne(String a, String b, String c) {
        String log = mitschnitt.volltext();
        assertThat(log).contains(einzigesGespraech().toString());
        assertThat(log).doesNotContain(a, b, c);
    }

    // ---- Wiederholungsschutz (Spec 01, Req 17.18)

    @Wenn("die nächsten Chat-Fragen den Idempotenzschlüssel «{word}» tragen")
    public void mitSchluessel(String name) {
        idempotenzKopf = idempotenzSchluessel.computeIfAbsent(name, n -> UUID.randomUUID()).toString();
    }

    @Wenn("die nächsten Chat-Fragen den ungültigen Idempotency-Key «{}» tragen")
    public void mitUngueltigemSchluessel(String wert) {
        idempotenzKopf = wert;
    }

    @Dann("lief der Testagent insgesamt {int} Mal")
    public void anzahlLaeufe(int anzahl) {
        assertThat(agent.laeufe()).hasSize(anzahl);
    }

    @Dann("sind im Mandanten «{word}» für «{word}» {int} Chat-Nachrichten gespeichert")
    public void anzahlNachrichten(String mandant, String benutzer, int anzahl) throws SQLException {
        String s = schema(mandant);
        assertThat(zahl("select count(*) from " + s + ".chat_nachricht n join " + s + ".chat_gespraech g "
                + "on g.id = n.gespraech_id where g.benutzer = ?", Testanmeldung.sub(benutzer))).isEqualTo(anzahl);
    }

    @Dann("wird die Chat-Antwort für den Vergleich gemerkt")
    public void antwortMerken() {
        gemerkteAntwort = antwort;
    }

    @Dann("entspricht die Chat-Antwort der gemerkten")
    public void wieGemerkt() {
        assertThat(antwort.status()).isEqualTo(200);
        assertThat(streamTexte(antwort)).isEqualTo(streamTexte(gemerkteAntwort)).isNotEmpty();
        for (String name : List.of("quellen", "fertig")) {
            List<JsonNode> erste = daten(gemerkteAntwort, name);
            assertThat(erste).hasSize(1);
            assertThat(daten(antwort, name)).isEqualTo(erste);
        }
    }

    @Dann("enthält die Chat-Antwort nur den Hinweis auf die ausgeblendete Antwort und keine Dokumentquelle")
    public void wiederholungAusgeblendet() {
        assertThat(streamTexte(antwort)).isEqualTo(ChatVerlauf.ANTWORT_AUSGEBLENDET);
        assertThat(ereignis("quellen").daten()).isEmpty();
    }

    @Dann("endet die Chat-Antwort nach dem Text «{}» mit dem Hinweis auf den Abbruch")
    public void wiederholungAbgebrochen(String text) {
        assertThat(streamTexte(antwort)).isEqualTo(text);
        assertThat(ereignis("fehler").daten().path("meldung").asText()).isEqualTo(ChatFragen.ABGEBROCHEN);
    }

    @Dann("bleiben zum Idempotenzschlüssel «{word}» im Mandanten «{word}» weder Prüfsumme noch Lauf-ID gespeichert")
    public void schluesselOhneInhalt(String name, String mandant) throws SQLException {
        List<Map<String, Object>> eintraege = zeilen("select inhalt_sha256, ergebnis_id from " + schema(mandant)
                + ".wiederholungs_schutz where schluessel = ?", idempotenzSchluessel.get(name));
        assertThat(steuerLaeufe).isNotEmpty();
        assertThat(eintraege).singleElement().satisfies(e -> {
            assertThat(e).containsEntry("inhalt_sha256", "0".repeat(64));
            assertThat(steuerLaeufe).doesNotContain((UUID) e.get("ergebnis_id"));
        });
    }

    private static String streamTexte(Antwort antwort) {
        return daten(antwort, "text").stream().map(d -> d.path("delta").asText())
                .collect(java.util.stream.Collectors.joining());
    }

    private static List<JsonNode> daten(Antwort antwort, String name) {
        return antwort.ereignisse().stream().filter(e -> e.name().equals(name)).map(Ereignis::daten).toList();
    }

    // ---- Hilfen

    private Antwort fragenMit(String benutzer, String koerper) throws Exception {
        return lesen(benutzer, koerper, e -> true);
    }

    /**
     * Sendet die Frage und liest die Ereignisse, bis der Stream endet oder {@code weiter} {@code false} liefert (dann
     * schliesst der Client die Verbindung). Meldet dem Testagenten den ersten Text.
     */
    private Antwort lesen(String benutzer, String koerper, java.util.function.Predicate<Ereignis> weiter)
            throws Exception {
        benutzt = true;
        HttpRequest.Builder anfrage = HttpRequest.newBuilder(URI.create("http://localhost:" + RestAssured.port + "/api/v1/chat"))
                .header("Authorization", "Bearer " + Testanmeldung.token(benutzer))
                .header("Content-Type", "application/json").header("Accept", "text/event-stream")
                .timeout(GEDULD).POST(HttpRequest.BodyPublishers.ofString(koerper, StandardCharsets.UTF_8));
        if (idempotenzKopf != null) {
            anfrage.header("Idempotency-Key", idempotenzKopf);
        }
        HttpResponse<InputStream> r = client.send(anfrage.build(), HttpResponse.BodyHandlers.ofInputStream());
        List<Ereignis> ereignisse = new ArrayList<>();
        if (r.statusCode() != 200) {
            try (InputStream rumpf = r.body()) {
                return new Antwort(r.statusCode(), r, new String(rumpf.readAllBytes(), StandardCharsets.UTF_8), List.of());
            }
        }
        InputStream rumpf = r.body();
        try {
            BufferedReader zeilen = new BufferedReader(new InputStreamReader(rumpf, StandardCharsets.UTF_8));
            String name = null;
            StringBuilder daten = new StringBuilder();
            String zeile;
            while ((zeile = zeilen.readLine()) != null) {
                if (zeile.isEmpty()) {
                    if (name != null) {
                        Ereignis e = new Ereignis(name, JSON.readTree(daten.toString()));
                        ereignisse.add(e);
                        if ("text".equals(name)) {
                            agent.ersterTextErhalten();
                        }
                        if ("fertig".equals(name) || "fehler".equals(name)) {
                            erinnern(benutzer, e);
                            if (e.daten().hasNonNull("laufId")) {
                                steuerLaeufe.add(UUID.fromString(e.daten().path("laufId").asText()));
                            }
                        }
                        if (!weiter.test(e)) {
                            break;
                        }
                    }
                    name = null;
                    daten.setLength(0);
                } else if (zeile.startsWith("event:")) {
                    name = zeile.substring("event:".length()).strip();
                } else if (zeile.startsWith("data:")) {
                    daten.append(zeile.substring("data:".length()).strip());
                }
            }
        } finally {
            rumpf.close();
        }
        return new Antwort(r.statusCode(), r, null, ereignisse);
    }

    private void erinnern(String benutzer, Ereignis e) {
        String id = e.daten().path("gespraechId").asText();
        if (!id.isEmpty()) {
            letztesGespraech.put(benutzer, UUID.fromString(id));
        }
    }

    private HttpResponse<String> get(String benutzer, String pfad) throws Exception {
        benutzt = true;
        return client.send(HttpRequest.newBuilder(URI.create("http://localhost:" + RestAssured.port + pfad))
                .header("Authorization", "Bearer " + Testanmeldung.token(benutzer)).timeout(GEDULD).GET().build(),
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private static ApiFehler apiFehler(Antwort antwort) throws IOException {
        JsonNode problem = JSON.readTree(antwort.rumpf());
        return new ApiFehler(problem.path("type").asText(), problem.path("title").asText(),
                problem.path("detail").asText(), problem.path("fehlercode").asText(),
                problem.path("status").asInt());
    }

    private static String koerper(String frage, UUID gespraech) throws IOException {
        Map<String, Object> werte = new LinkedHashMap<>();
        werte.put("frage", frage);
        if (gespraech != null) {
            werte.put("gespraechId", gespraech.toString());
        }
        return JSON.writeValueAsString(werte);
    }

    private Ereignis ereignis(String name) {
        List<Ereignis> treffer = antwort.ereignisse().stream().filter(e -> e.name().equals(name)).toList();
        assertThat(treffer).as(name).hasSize(1);
        return treffer.getFirst();
    }

    /** Gespräch der letzten Antwort: aus {@code fertig} bzw. {@code fehler}, sonst das einzige in der Datenbank. */
    private UUID gespraechAusDb() {
        for (Ereignis e : antwort.ereignisse()) {
            if (e.daten().has("gespraechId")) {
                return UUID.fromString(e.daten().path("gespraechId").asText());
            }
        }
        return einzigesGespraech();
    }

    /** Das einzige Gespräch in beiden Mandanten. */
    private UUID einzigesGespraech() {
        try {
            List<String> ids = new ArrayList<>();
            for (String m : MANDANTEN) {
                ids.addAll(texte("select id::text from " + schema(m) + ".chat_gespraech"));
            }
            assertThat(ids).hasSize(1);
            return UUID.fromString(ids.getFirst());
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    private String antwortSpalte(String spalte) throws SQLException {
        UUID id = gespraechAusDb();
        for (String m : MANDANTEN) {
            List<String> werte = texte("select " + spalte + "::text from " + schema(m) + ".chat_nachricht "
                    + "where gespraech_id = ? and rolle = 'ASSISTENT'", id);
            if (!werte.isEmpty()) {
                return werte.getFirst();
            }
        }
        throw new AssertionError("keine Antwort gespeichert");
    }

    /** Wartet, bis die Antwort gespeichert ist (beim Abbruch geschieht das nach dem Ende des Streams). */
    private Map<String, Object> antwortZeile(String mandant) throws Exception {
        UUID id = gespraechAusDb();
        long ende = System.nanoTime() + GEDULD.toNanos();
        while (true) {
            List<Map<String, Object>> zeilen = zeilen("select inhalt, status from " + schema(mandant)
                    + ".chat_nachricht where gespraech_id = ? and rolle = 'ASSISTENT'", id);
            if (!zeilen.isEmpty()) {
                return zeilen.getFirst();
            }
            assertThat(System.nanoTime()).as("Antwort gespeichert").isLessThan(ende);
            Thread.sleep(50);
        }
    }

    private UUID dokument(String name) {
        return dokumente.computeIfAbsent(name, n -> UUID.randomUUID());
    }

    private static boolean leer(String wert) {
        return wert == null || wert.isBlank();
    }

    private static List<String> liste(String wert) {
        return leer(wert) ? List.of() : Arrays.stream(wert.split(",")).map(String::strip).toList();
    }

    private static Map<String, Object> parameter(String wert) {
        Map<String, Object> werte = new LinkedHashMap<>();
        if (!leer(wert)) {
            for (String paar : wert.split(";")) {
                String[] teile = paar.split("=", 2);
                werte.put(teile[0].strip(), teile[1].strip());
            }
        }
        return werte;
    }

    private static String schema(String mandant) {
        return new MandantCode(mandant).schema();
    }

    private void ausfuehren(String sql, Object... werte) throws SQLException {
        try (Connection v = datenbank.get().getConnection(); PreparedStatement p = v.prepareStatement(sql)) {
            setzen(p, werte);
            p.executeUpdate();
        }
    }

    private long zahl(String sql, Object... werte) throws SQLException {
        try (Connection v = datenbank.get().getConnection(); PreparedStatement p = v.prepareStatement(sql)) {
            setzen(p, werte);
            try (ResultSet z = p.executeQuery()) {
                z.next();
                return z.getLong(1);
            }
        }
    }

    private List<String> texte(String sql, Object... werte) throws SQLException {
        List<String> liste = new ArrayList<>();
        for (Map<String, Object> zeile : zeilen(sql, werte)) {
            liste.add((String) zeile.values().iterator().next());
        }
        return liste;
    }

    private List<Map<String, Object>> zeilen(String sql, Object... werte) throws SQLException {
        try (Connection v = datenbank.get().getConnection(); PreparedStatement p = v.prepareStatement(sql)) {
            setzen(p, werte);
            List<Map<String, Object>> liste = new ArrayList<>();
            try (ResultSet z = p.executeQuery()) {
                int spalten = z.getMetaData().getColumnCount();
                while (z.next()) {
                    Map<String, Object> zeile = new LinkedHashMap<>();
                    for (int i = 1; i <= spalten; i++) {
                        Object wert = z.getObject(i);
                        zeile.put(z.getMetaData().getColumnLabel(i), wert instanceof org.postgresql.util.PGobject pg
                                ? pg.getValue() : wert);
                    }
                    liste.add(zeile);
                }
            }
            return liste;
        }
    }

    private static void setzen(PreparedStatement p, Object... werte) throws SQLException {
        for (int i = 0; i < werte.length; i++) {
            if (werte[i] instanceof UUID uuid) {
                p.setObject(i + 1, uuid, java.sql.Types.OTHER);
            } else {
                p.setObject(i + 1, werte[i]);
            }
        }
    }

    /** Für {@link ChatFragen#NICHT_VERFUEGBAR} im Feature unverändert. */
    static final String NICHT_VERFUEGBAR = ChatFragen.NICHT_VERFUEGBAR;
}
