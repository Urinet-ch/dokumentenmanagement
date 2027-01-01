package ch.urinet.archiv.wissen;

import ch.urinet.archiv.gemeinsam.Testanmeldung;
import ch.urinet.archiv.mandant.application.MandantProvisionierung;
import ch.urinet.archiv.sicherheit.ProblemDetails;
import io.agroal.api.AgroalDataSource;
import io.cucumber.java.After;
import io.cucumber.java.Before;
import io.cucumber.java.de.Angenommen;
import io.cucumber.java.de.Dann;
import io.cucumber.java.de.Wenn;
import io.restassured.response.Response;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.hamcrest.Matchers.is;

public class WissenWiederholungSchritte {
    private static final String EXPORT_ENDPUNKT = "POST /api/v1/wissensbasis/exporte";
    private static final String ANALYSE_ENDPUNKT = "POST /api/v1/wissensentwuerfe/analyse";
    private static final String EXPORT_FEHLER_TRIGGER = "idempotenz_probe_export_fehler";

    private record Schluessel(String mandant, String person, String endpunkt, UUID wert) {
    }

    private record Export(String mandant, UUID id) {
    }

    @Inject
    Instance<AgroalDataSource> datenbank;

    @Inject
    MandantProvisionierung provisionierung;

    private final List<Schluessel> schluessel = new ArrayList<>();
    private final List<Export> exporte = new ArrayList<>();
    private final List<UUID> entwuerfe = new ArrayList<>();
    private final List<UUID> gespraeche = new ArrayList<>();
    private Response antwort;
    private UUID ersteId;
    private UUID letzteId;
    private long mitarbeiterNachricht;
    private long andereMitarbeiterNachricht;
    private long inhaberNachricht;

    @Before("@infra-wissen-wiederholung-testsetup")
    public void mandantenBereitstellen() throws SQLException {
        for (String code : List.of("urinet", "vhf-gsk")) {
            try (Connection c = datenbank.get().getConnection();
                 PreparedStatement sql = c.prepareStatement("select 1 from public.mandant where code = ?")) {
                sql.setString(1, code);
                try (ResultSet rs = sql.executeQuery()) {
                    if (!rs.next()) {
                        provisionierung.anlegen(code, null, null);
                    }
                }
            }
        }
    }

    @After("@infra-wissen-wiederholung-testaufraeumen")
    public void aufraeumen() {
        assertAll("Wiederholungsproben zurücksetzen",
                this::exporteLoeschen,
                this::entwuerfeLoeschen,
                this::gespraecheLoeschen,
                this::schluesselLoeschen,
                this::exportTriggerEntfernen);
    }

    @Wenn("«{word}» fordert im Mandanten «{word}» einen Wissensexport mit Idempotency-Key «{}» an")
    public void wissensexportAnfordern(String benutzer, String mandant, String key) {
        schluesselMerken(mandant, benutzer, EXPORT_ENDPUNKT, key);
        antwort = exportSenden(benutzer, key);
        if (antwort.statusCode() == 202) {
            exportMerken(mandant, antwort);
        }
    }

    @Wenn("«{word}» fordert einen Wissensexport mit ungültigem Idempotency-Key «{}» an")
    public void wissensexportMitUngueltigemSchluessel(String benutzer, String key) {
        antwort = exportSenden(benutzer, key);
    }

    @Wenn("«{word}» fordert denselben Wissensexport zweimal gleichzeitig mit Idempotency-Key «{}» an")
    public void wissensexportGleichzeitigAnfordern(String benutzer, String key) throws Exception {
        schluesselMerken("urinet", benutzer, EXPORT_ENDPUNKT, key);
        CountDownLatch start = new CountDownLatch(1);
        String token = Testanmeldung.token(benutzer);
        CompletableFuture<Response> erster = CompletableFuture.supplyAsync(() -> exportSenden(token, key, start));
        CompletableFuture<Response> zweiter = CompletableFuture.supplyAsync(() -> exportSenden(token, key, start));
        start.countDown();
        Response ersteAntwort = erster.get(30, TimeUnit.SECONDS);
        Response zweiteAntwort = zweiter.get(30, TimeUnit.SECONDS);
        assertThat(ersteAntwort.statusCode()).isEqualTo(202);
        assertThat(zweiteAntwort.statusCode()).isEqualTo(202);
        exportMerken("urinet", ersteAntwort);
        exportMerken("urinet", zweiteAntwort);
        ersteId = UUID.fromString(ersteAntwort.path("id"));
        letzteId = UUID.fromString(zweiteAntwort.path("id"));
        antwort = zweiteAntwort;
    }

    @Angenommen("der Export-Erstversuch in «urinet» schlägt vorübergehend fehl")
    public void exportFehlerAusloesen() throws SQLException {
        String schema = schema("urinet");
        ausfuehren("create or replace function " + schema + "." + EXPORT_FEHLER_TRIGGER
                + "() returns trigger language plpgsql as $$ begin raise exception 'Probe'; end $$");
        ausfuehren("create trigger " + EXPORT_FEHLER_TRIGGER + " before insert on " + schema
                + ".wissens_export for each row execute function " + schema + "." + EXPORT_FEHLER_TRIGGER + "()");
    }

    @Wenn("die vorübergehende Exportstörung in «urinet» entfernt wird")
    public void exportStoerungEntfernen() throws SQLException {
        String schema = schema("urinet");
        ausfuehren("drop trigger if exists " + EXPORT_FEHLER_TRIGGER + " on " + schema + ".wissens_export");
        ausfuehren("drop function if exists " + schema + "." + EXPORT_FEHLER_TRIGGER + "()");
    }

    @Dann("die Wissensexportantwort hat Status {int}")
    public void wissensexportStatus(int status) {
        antwort.then().statusCode(status);
    }

    @Dann("die Wissensexportantwort hat Status {int} und Fehlercode «{}»")
    public void wissensexportFehler(int status, String code) {
        assertThat(ProblemDetails.pruefen(antwort, status)).isEqualTo(code);
    }

    @Dann("die letzte Exportantwort hat dieselbe ID wie die erste")
    public void exportIdUnveraendert() {
        assertThat(letzteId).isEqualTo(ersteId);
    }

    @Dann("die letzte Exportantwort hat eine andere ID als die erste")
    public void exportIdNeu() {
        assertThat(letzteId).isNotEqualTo(ersteId);
    }

    @Dann("für den Export gibt es genau einen Eintrag und einen Auftrag")
    public void genauEinExportUndAuftrag() throws SQLException {
        assertThat(letzteId).isNotNull();
        assertThat(anzahl("select count(*) from m_urinet.wissens_export where id = ?", letzteId))
                .isEqualTo(1);
        assertThat(anzahlAuftraege(letzteId)).isEqualTo(1);
    }

    @Dann("für alle Export-IDs gibt es je einen Eintrag und Auftrag")
    public void jeEinExportUndAuftrag() throws SQLException {
        assertThat(ersteId).isNotNull();
        assertThat(letzteId).isNotNull();
        assertThat(exporte.stream().map(Export::id).distinct().count()).isEqualTo(exporte.size());
        for (Export export : exporte) {
            assertThat(anzahl("select count(*) from " + schema(export.mandant()) + ".wissens_export where id = ?",
                    export.id())).isEqualTo(1);
            assertThat(anzahlAuftraege(export.id())).isEqualTo(1);
        }
    }

    @Dann("für den fehlgeschlagenen Schlüssel ist kein Wiederholungseintrag gespeichert")
    public void keinSchluesselNachFehler() throws SQLException {
        Schluessel letzter = schluessel.getLast();
        assertThat(anzahlSchluessel(letzter)).isZero();
    }

    @Angenommen("eine eigene synthetische Chatantwort für die Wiederholungsprobe ist vorhanden")
    public void mitarbeiterChatantwortAnlegen() throws SQLException {
        mitarbeiterNachricht = chatAntwortAnlegen("mitarbeiter-urinet", "Probe Chatantwort eins");
    }

    @Angenommen("zwei eigene synthetische Chatantworten für die Wiederholungsprobe sind vorhanden")
    public void zweiMitarbeiterChatantwortenAnlegen() throws SQLException {
        mitarbeiterNachricht = chatAntwortAnlegen("mitarbeiter-urinet", "Probe Chatantwort eins");
        andereMitarbeiterNachricht = chatAntwortAnlegen("mitarbeiter-urinet", "Probe Chatantwort zwei");
    }

    @Angenommen("eine synthetische Chatantwort des Inhabers für die Wiederholungsprobe ist vorhanden")
    public void inhaberChatantwortAnlegen() throws SQLException {
        inhaberNachricht = chatAntwortAnlegen("inhaber-urinet", "Probe Chatantwort Inhaber");
    }

    @Wenn("der Mitarbeiter schlägt seine Chatantwort mit Idempotency-Key «{}» als Analyse vor")
    public void mitarbeiterAnalyseVorschlagen(String key) {
        schluesselMerken("urinet", "mitarbeiter-urinet", ANALYSE_ENDPUNKT, key);
        antwort = analyseSenden("mitarbeiter-urinet", mitarbeiterNachricht, key);
        analyseMerken(antwort);
    }

    @Wenn("der Mitarbeiter sendet seine Chatantwort mit ungültigem Idempotency-Key «{}» als Analysevorschlag")
    public void mitarbeiterAnalyseMitUngueltigemSchluessel(String key) {
        antwort = analyseSenden("mitarbeiter-urinet", mitarbeiterNachricht, key);
    }

    @Wenn("der Mitarbeiter schlägt dieselbe Chatantwort zweimal gleichzeitig mit Idempotency-Key «{}» vor")
    public void mitarbeiterAnalyseGleichzeitigVorschlagen(String key) throws Exception {
        schluesselMerken("urinet", "mitarbeiter-urinet", ANALYSE_ENDPUNKT, key);
        CountDownLatch start = new CountDownLatch(1);
        String token = Testanmeldung.token("mitarbeiter-urinet");
        CompletableFuture<Response> erster = CompletableFuture.supplyAsync(
                () -> analyseSenden(token, mitarbeiterNachricht, key, start));
        CompletableFuture<Response> zweiter = CompletableFuture.supplyAsync(
                () -> analyseSenden(token, mitarbeiterNachricht, key, start));
        start.countDown();
        Response ersteAntwort = erster.get(30, TimeUnit.SECONDS);
        Response zweiteAntwort = zweiter.get(30, TimeUnit.SECONDS);
        assertThat(ersteAntwort.statusCode()).isEqualTo(201);
        assertThat(zweiteAntwort.statusCode()).isEqualTo(201);
        analyseMerken(ersteAntwort);
        analyseMerken(zweiteAntwort);
        ersteId = UUID.fromString(ersteAntwort.path("id"));
        letzteId = UUID.fromString(zweiteAntwort.path("id"));
        antwort = zweiteAntwort;
    }

    @Wenn("der Mitarbeiter schlägt die andere Chatantwort mit demselben Idempotency-Key «{}» vor")
    public void andereChatantwortVorschlagen(String key) {
        schluesselMerken("urinet", "mitarbeiter-urinet", ANALYSE_ENDPUNKT, key);
        antwort = analyseSenden("mitarbeiter-urinet", andereMitarbeiterNachricht, key);
    }

    @Wenn("der Inhaber versucht, die Mitarbeiterantwort mit Idempotency-Key «{}» als Analyse vorzuschlagen")
    public void fremdeChatantwortVorschlagen(String key) {
        schluesselMerken("urinet", "inhaber-urinet", ANALYSE_ENDPUNKT, key);
        antwort = analyseSenden("inhaber-urinet", mitarbeiterNachricht, key);
    }

    @Wenn("der Inhaber schlägt seine Antwort mit Idempotency-Key «{}» als Analyse vor")
    public void inhaberAnalyseVorschlagen(String key) {
        schluesselMerken("urinet", "inhaber-urinet", ANALYSE_ENDPUNKT, key);
        antwort = analyseSenden("inhaber-urinet", inhaberNachricht, key);
        analyseMerken(antwort);
    }

    @Wenn("der letzte Analyseentwurf ist inzwischen verworfen und dieselbe Anfrage wird wiederholt")
    public void analyseVerwerfenUndWiederholen() throws SQLException {
        try (Connection c = datenbank.get().getConnection();
             PreparedStatement sql = c.prepareStatement(
                     "update m_urinet.wissens_entwurf set status = 'ABGELEHNT', abgeschlossen = now() where id = ?")) {
            sql.setObject(1, letzteId);
            assertThat(sql.executeUpdate()).isEqualTo(1);
        }
        Schluessel letzter = schluessel.getLast();
        antwort = analyseSenden("inhaber-urinet", inhaberNachricht, letzter.wert().toString());
        analyseMerken(antwort);
    }

    @Dann("die Analyseantwort hat Status {int}")
    public void analyseStatus(int status) {
        antwort.then().statusCode(status);
    }

    @Dann("die Analyseantwort hat Status {int} und Fehlercode «{}»")
    public void analyseFehler(int status, String code) {
        assertThat(ProblemDetails.pruefen(antwort, status)).isEqualTo(code);
    }

    @Dann("die letzte Analyseantwort hat dieselbe ID wie die erste")
    public void analyseIdUnveraendert() {
        assertThat(letzteId).isEqualTo(ersteId);
    }

    @Dann("die letzte Analyseantwort hat eine andere ID als die erste")
    public void analyseIdNeu() {
        assertThat(letzteId).isNotEqualTo(ersteId);
    }

    @Dann("es gibt genau eine Wissensänderung für diesen Analyseentwurf")
    public void genauEineAenderung() throws SQLException {
        assertThat(anzahl("select count(*) from m_urinet.wissens_aenderung where entwurf_id = ?", letzteId))
                .isEqualTo(1);
    }

    @Dann("der verworfene Analyseentwurf bleibt mit seinem heutigen Stand erhalten")
    public void verworfenerEntwurfBleibtBestehen() {
        antwort.then().statusCode(201).body("id", is(letzteId.toString()));
        given().auth().oauth2(Testanmeldung.token("inhaber-urinet"))
                .when().get("/api/v1/wissensentwuerfe/" + letzteId).then().statusCode(200)
                .body("entwurf.status", is("ABGELEHNT"));
    }

    @Dann("die fremde Chatantwort wird als nicht sichtbar abgelehnt")
    public void fremdeAntwortNichtSichtbar() {
        assertThat(ProblemDetails.pruefen(antwort, 404)).isEqualTo("NICHT_GEFUNDEN");
    }

    private Response exportSenden(String benutzer, String key) {
        return exportSenden(Testanmeldung.token(benutzer), key, null);
    }

    private Response exportSenden(String token, String key, CountDownLatch start) {
        if (start != null) {
            try {
                start.await();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Gleichzeitige Exportanfrage unterbrochen", e);
            }
        }
        return given().auth().oauth2(token).header("Idempotency-Key", key)
                .when().post("/api/v1/wissensbasis/exporte");
    }

    private Response analyseSenden(String benutzer, long nachricht, String key) {
        return analyseSenden(Testanmeldung.token(benutzer), nachricht, key, null);
    }

    private Response analyseSenden(String token, long nachricht, String key, CountDownLatch start) {
        if (start != null) {
            try {
                start.await();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Gleichzeitige Analyseanfrage unterbrochen", e);
            }
        }
        return given().auth().oauth2(token).contentType("application/json")
                .header("Idempotency-Key", key).body(Map.of("nachrichtId", Long.toString(nachricht)))
                .when().post("/api/v1/wissensentwuerfe/analyse");
    }

    private long chatAntwortAnlegen(String benutzer, String inhalt) throws SQLException {
        UUID gespraech = UUID.randomUUID();
        gespraeche.add(gespraech);
        try (Connection c = datenbank.get().getConnection();
             PreparedStatement gespraechAnlegen = c.prepareStatement("""
                     insert into m_urinet.chat_gespraech
                     (id, benutzer, titel, erstellt, geaendert, verlauf_vollstaendig)
                     values (?, ?, 'Probe', now(), now(), true)
                     """);
             PreparedStatement nachrichtAnlegen = c.prepareStatement("""
                     insert into m_urinet.chat_nachricht
                     (gespraech_id, rolle, inhalt, werkzeuge, quellen, status, zeit, kontext_vollstaendig,
                      kontext_dokumente)
                     values (?, 'ASSISTENT', ?, jsonb_build_array(jsonb_build_object(
                     'name', 'wissen_index', 'kontextstufe', 'INTERN', 'dokumentIds', jsonb_build_array(),
                     'parameter', jsonb_build_object())), '[]'::jsonb, 'OK', now(), true, '[]'::jsonb)
                     returning id
                     """)) {
            gespraechAnlegen.setObject(1, gespraech);
            gespraechAnlegen.setString(2, Testanmeldung.sub(benutzer));
            gespraechAnlegen.executeUpdate();
            nachrichtAnlegen.setObject(1, gespraech);
            nachrichtAnlegen.setString(2, inhalt);
            try (ResultSet rs = nachrichtAnlegen.executeQuery()) {
                assertThat(rs.next()).isTrue();
                return rs.getLong(1);
            }
        }
    }

    private void schluesselMerken(String mandant, String benutzer, String endpunkt, String wert) {
        schluessel.add(new Schluessel(mandant, Testanmeldung.sub(benutzer), endpunkt, UUID.fromString(wert)));
    }

    private void exportMerken(String mandant, Response ergebnis) {
        UUID id = UUID.fromString(ergebnis.path("id"));
        exporte.add(new Export(mandant, id));
        if (ersteId == null) {
            ersteId = id;
        }
        letzteId = id;
    }

    private void analyseMerken(Response ergebnis) {
        if (ergebnis.statusCode() == 201) {
            letzteId = UUID.fromString(ergebnis.path("id"));
            if (ersteId == null) {
                ersteId = letzteId;
            }
            entwuerfe.add(letzteId);
        }
    }

    private void exporteLoeschen() throws SQLException {
        for (Export export : exporte) {
            String schema = schema(export.mandant());
            try (Connection c = datenbank.get().getConnection();
                 PreparedStatement auftrag = c.prepareStatement(
                         "delete from public.auftrag where typ = 'WISSEN_EXPORT' and nutzlast->>'exportId' = ?");
                 PreparedStatement datensatz = c.prepareStatement(
                         "delete from " + schema + ".wissens_export where id = ?")) {
                auftrag.setString(1, export.id().toString());
                auftrag.executeUpdate();
                datensatz.setObject(1, export.id());
                datensatz.executeUpdate();
            }
            try (Connection c = datenbank.get().getConnection()) {
                c.setAutoCommit(false);
                try {
                    c.createStatement().execute("set local session_replication_role = replica");
                    try (PreparedStatement protokoll = c.prepareStatement(
                            "delete from " + schema + ".zugriff_protokoll where dokument_id = ?")) {
                        protokoll.setObject(1, export.id());
                        protokoll.executeUpdate();
                    }
                    c.commit();
                } catch (SQLException | RuntimeException | Error e) {
                    c.rollback();
                    throw e;
                }
            }
        }
    }

    private void entwuerfeLoeschen() throws SQLException {
        for (UUID id : entwuerfe) {
            try (Connection c = datenbank.get().getConnection();
                 PreparedStatement aenderungen = c.prepareStatement(
                         "delete from m_urinet.wissens_aenderung where entwurf_id = ?");
                 PreparedStatement entwurf = c.prepareStatement("delete from m_urinet.wissens_entwurf where id = ?")) {
                aenderungen.setObject(1, id);
                aenderungen.executeUpdate();
                entwurf.setObject(1, id);
                entwurf.executeUpdate();
            }
        }
    }

    private void gespraecheLoeschen() throws SQLException {
        for (UUID id : gespraeche) {
            try (Connection c = datenbank.get().getConnection();
                 PreparedStatement sql = c.prepareStatement("delete from m_urinet.chat_gespraech where id = ?")) {
                sql.setObject(1, id);
                sql.executeUpdate();
            }
        }
    }

    private void schluesselLoeschen() throws SQLException {
        for (Schluessel eintrag : schluessel) {
            try (Connection c = datenbank.get().getConnection();
                 PreparedStatement sql = c.prepareStatement("delete from " + schema(eintrag.mandant())
                         + ".wiederholungs_schutz where person = ? and endpunkt = ? and schluessel = ?")) {
                sql.setString(1, eintrag.person());
                sql.setString(2, eintrag.endpunkt());
                sql.setObject(3, eintrag.wert());
                sql.executeUpdate();
            }
        }
    }

    private void exportTriggerEntfernen() throws SQLException {
        String schema = schema("urinet");
        ausfuehren("drop trigger if exists " + EXPORT_FEHLER_TRIGGER + " on " + schema + ".wissens_export");
        ausfuehren("drop function if exists " + schema + "." + EXPORT_FEHLER_TRIGGER + "()");
    }

    private int anzahl(String sql, UUID id) throws SQLException {
        try (Connection c = datenbank.get().getConnection(); PreparedStatement abfrage = c.prepareStatement(sql)) {
            abfrage.setObject(1, id);
            try (ResultSet rs = abfrage.executeQuery()) {
                assertThat(rs.next()).isTrue();
                return rs.getInt(1);
            }
        }
    }

    private int anzahlAuftraege(UUID exportId) throws SQLException {
        try (Connection c = datenbank.get().getConnection();
             PreparedStatement abfrage = c.prepareStatement("""
                     select count(*) from public.auftrag
                     where typ = 'WISSEN_EXPORT' and nutzlast->>'exportId' = ?
                     """)) {
            abfrage.setString(1, exportId.toString());
            try (ResultSet rs = abfrage.executeQuery()) {
                assertThat(rs.next()).isTrue();
                return rs.getInt(1);
            }
        }
    }

    private int anzahlSchluessel(Schluessel schluessel) throws SQLException {
        try (Connection c = datenbank.get().getConnection();
             PreparedStatement abfrage = c.prepareStatement("select count(*) from " + schema(schluessel.mandant())
                     + ".wiederholungs_schutz where person = ? and endpunkt = ? and schluessel = ?")) {
            abfrage.setString(1, schluessel.person());
            abfrage.setString(2, schluessel.endpunkt());
            abfrage.setObject(3, schluessel.wert());
            try (ResultSet rs = abfrage.executeQuery()) {
                assertThat(rs.next()).isTrue();
                return rs.getInt(1);
            }
        }
    }

    private String schema(String mandant) {
        return switch (mandant) {
            case "urinet" -> "m_urinet";
            case "vhf-gsk" -> "m_vhf_gsk";
            default -> throw new IllegalArgumentException("Unbekannter Testmandant");
        };
    }

    private void ausfuehren(String sql) throws SQLException {
        try (Connection c = datenbank.get().getConnection(); var befehl = c.createStatement()) {
            befehl.execute(sql);
        }
    }
}
