package ch.urinet.archiv.dokument;

import ch.urinet.archiv.ablage.application.AblagePort;
import ch.urinet.archiv.ablage.domain.DateiRolle;
import ch.urinet.archiv.gemeinsam.Testanmeldung;
import ch.urinet.archiv.gemeinsam.domain.Normalisierer;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherheit.ProblemDetails;
import ch.urinet.archiv.sicherheit.application.ApiTokenVerwaltung;
import ch.urinet.archiv.sicherheit.domain.ApiToken;
import ch.urinet.archiv.verarbeitung.VerarbeitungTestHilfe;
import ch.urinet.archiv.verarbeitung.adapter.out.ocr.OcrTestdateien;
import io.agroal.api.AgroalDataSource;
import io.cucumber.java.After;
import io.cucumber.java.de.Angenommen;
import io.cucumber.java.de.Dann;
import io.cucumber.java.de.Wenn;
import io.restassured.RestAssured;
import io.restassured.builder.MultiPartSpecBuilder;
import io.restassured.config.HttpClientConfig;
import io.restassured.config.RestAssuredConfig;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import org.junit.jupiter.api.function.Executable;
import org.apache.http.entity.mime.HttpMultipartMode;

import java.io.IOException;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertAll;

/**
 * Schritte zu Aufgabe 4.7 (Req 11.1–11.11): {@code POST /api/v1/dokumente/generator} mit einem API-Token vom Scope
 * {@code generator}, Verarbeitung und Archivierung über den Worker; für Req 11.4, 11.5 und 11.9 ruft ein Python-Prozess
 * den echten Client {@code tools/archiv_client.py} gegen den Testserver auf. Jede PDF ist eine frische synthetische
 * Text-PDF (Req 16.15); dieselbe Bezeichnung im Szenario heisst dieselben Bytes.
 */
public class GeneratorSchritte {

    private static final String PFAD = "/api/v1/dokumente/generator";
    private static final ZoneId ZUERICH = ZoneId.of("Europe/Zurich");
    private static final Path TOOLS = Path.of("..", "tools").toAbsolutePath().normalize();
    /** Der Einzeiler, mit dem ein Skript ablegt (Req 11.4); gibt Zustand und ID aus. */
    private static final String EINZEILER = "import json, sys, archiv_client as a; "
            + "e = a.archivieren(sys.argv[1], json.loads(sys.argv[2])); print(e.zustand, e.id or '')";
    private static final String MIT_FEHLER = "import json, sys, archiv_client as a\n"
            + "try:\n    a.archivieren(sys.argv[1], json.loads(sys.argv[2]))\n"
            + "except a.ArchivFehler as f:\n    print('FEHLER', f.status, f.code)\n";

    private record Ort(String mandant, UUID id) {
    }

    private record TestQuelllauf(String mandant, String quelle, UUID id, UUID vorherigerLauf, UUID dokumentId,
                                 boolean quelleNeu) {
    }

    @Inject
    Instance<AgroalDataSource> datenbank;

    @Inject
    VerarbeitungTestHilfe verarbeitung;

    @Inject
    ApiTokenVerwaltung tokens;

    @Inject
    AblagePort ablage;

    private final Map<String, byte[]> pdfs = new HashMap<>();
    private final Map<String, Ort> dokumente = new LinkedHashMap<>();
    private final Map<String, String> tokenJeMandant = new HashMap<>();
    private final List<String> tokenIds = new ArrayList<>();
    private final List<Ort> kontakte = new ArrayList<>();
    private final List<TestQuelllauf> dublettenQuelllaeufe = new ArrayList<>();
    private final Set<String> clientPdfs = new LinkedHashSet<>();
    private String mandant;
    private Response antwort;
    private List<Response> paralleleAntworten = List.of();
    private Path skript;
    private String clientZustand;
    private String clientId;
    private String clientImportToken;
    private UUID generatorLauf;
    private JsonNode nachlaufAntwort;
    private String dublettenAlias;
    private String dublettenBelegnummer;
    private String fremdeDublettenArt;
    private String fremdeDublettenBelegnummer;
    private String dublettenAltName;
    private String dublettenNeuName;
    private String dublettenWechselName;
    private UUID dublettenId;
    private UUID bestaetigungsDokument;
    private String bestaetigungsStatus;
    private Map<String, Integer> dublettenVersionen;
    private String generatorKontaktProtokolleVorher;
    private String generatorNamenssperreName;

    @After
    public void aufraeumen() {
        assertAll("Generator zurücksetzen",
                () -> {
                    if (dublettenAlias != null && mandant != null) {
                        ausfuehren("delete from " + schema(mandant) + ".belegnummer_alias "
                                + "where art = 'AUSGANGSRECHNUNG' and alias = ?", dublettenAlias);
                    }
                },
                () -> {
                    if (dublettenAlias != null && fremdeDublettenBelegnummer != null) {
                        ausfuehren("delete from " + schema("vhf-gsk")
                                + ".belegnummer_alias where art = ? and alias = ?",
                                fremdeDublettenArt, dublettenAlias);
                    }
                },
                () -> {
                    if (bestaetigungsDokument != null && bestaetigungsStatus != null && mandant != null) {
                        ausfuehren("update " + schema(mandant) + ".dokument set status = ? where id = ?",
                                bestaetigungsStatus, bestaetigungsDokument);
                    }
                },
                () -> assertAll("Client-Dokumente ermitteln", clientPdfs.stream().<Executable>map(pdf -> () -> {
                    for (String id : dokumenteZurPdf(mandant, pdf)) {
                        dokumente.putIfAbsent("client " + id, new Ort(mandant, UUID.fromString(id)));
                    }
                })),
                () -> {
                    if (skript != null) {
                        try (Stream<Path> pfade = Files.walk(skript)) {
                            assertAll("Skriptdateien entfernen", pfade.sorted(Comparator.reverseOrder())
                                    .<Executable>map(pfad -> () -> Files.delete(pfad)));
                        }
                    }
                },
                () -> assertAll("Dubletten-Quellläufe entfernen",
                        dublettenQuelllaeufe.stream().<Executable>map(lauf -> () -> {
                            String schema = schema(lauf.mandant());
                            ausfuehren("update " + schema + ".dokument set quelle_lauf_id = null where id = ?",
                                    lauf.dokumentId());
                            ausfuehren("update " + schema + ".quelle set letzter_lauf = ? "
                                            + "where code = ? and letzter_lauf = ?",
                                    lauf.vorherigerLauf(), lauf.quelle(), lauf.id());
                            ausfuehren("delete from " + schema + ".quelle_lauf where id = ?", lauf.id());
                            if (lauf.quelleNeu()) {
                                ausfuehren("delete from " + schema + ".quelle where code = ?", lauf.quelle());
                            }
                        })),
                this::dokumenteAufraeumen,
                () -> {
                    if (generatorLauf != null) {
                        ausfuehren("update " + schema(mandant) + ".quelle set letzter_lauf = null where letzter_lauf = ?",
                                generatorLauf);
                    }
                },
                () -> {
                    if (generatorLauf != null) {
                        ausfuehren("delete from " + schema(mandant) + ".quelle_lauf where id = ?", generatorLauf);
                    }
                },
                () -> assertAll("Kontakte entfernen", kontakte.stream().<Executable>map(kontakt -> () ->
                        ausfuehren("delete from " + schema(kontakt.mandant()) + ".kontakt where id = ?", kontakt.id()))),
                () -> assertAll("Schlüssel entfernen", tokenIds.stream().<Executable>map(id -> () ->
                        ausfuehren("delete from public.api_client where id = ?", id))));
    }

    private void dokumenteAufraeumen() {
        Map<String, List<UUID>> jeMandant = new HashMap<>();
        dokumente.values().forEach(ort ->
                jeMandant.computeIfAbsent(ort.mandant(), m -> new ArrayList<>()).add(ort.id()));
        assertAll("Dokumente entfernen",
                () -> assertAll("Aufträge und Eingang entfernen", dokumente.values().stream().<Executable>map(ort ->
                        () -> assertAll("Dokument vorbereiten",
                                () -> ausfuehren("delete from public.auftrag where nutzlast ->> 'dokumentId' = ?",
                                        ort.id().toString()),
                                () -> {
                                    Map<String, Object> z = zeile(ort, "status, eingang");
                                    if (!z.isEmpty() && !"ARCHIVIERT".equals(z.get("status"))) {
                                        int jahr = ((Timestamp) z.get("eingang")).toInstant().atZone(ZUERICH).getYear();
                                        ablage.loeschenEingang(new MandantCode(ort.mandant()), jahr, ort.id());
                                    }
                                }))),
                () -> assertAll("Mandanten zurücksetzen", jeMandant.entrySet().stream().<Executable>map(e ->
                        () -> assertAll("Dokumentdaten entfernen",
                                () -> dokumentBeziehungenEntfernen(e),
                                () -> Testdokumente.loeschen(datenbank.get(), e.getKey(), e.getValue())))));
    }

    private void dokumentBeziehungenEntfernen(Map.Entry<String, List<UUID>> e) throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection()) {
            verbindung.setAutoCommit(false);
            try (var befehl = verbindung.createStatement()) {
                befehl.execute("set local session_replication_role = replica");
                try (PreparedStatement beziehungen = verbindung.prepareStatement(
                        "delete from " + schema(e.getKey())
                                + ".dokument_beziehung where von_id = any (?) or zu_id = any (?)");
                     PreparedStatement dubletten = verbindung.prepareStatement(
                             "delete from " + schema(e.getKey())
                                     + ".dublette where dokument_id = any (?) or kandidat_id = any (?)")) {
                    var ids = verbindung.createArrayOf("uuid", e.getValue().toArray());
                    for (PreparedStatement abfrage : List.of(beziehungen, dubletten)) {
                        abfrage.setArray(1, ids);
                        abfrage.setArray(2, ids);
                        abfrage.executeUpdate();
                    }
                }
                verbindung.commit();
            } catch (SQLException fehler) {
                verbindung.rollback();
                throw fehler;
            }
        }
    }

    @Angenommen("der Generator ist bereit")
    public void bereit() throws Exception {
        verarbeitung.vorbereiten();
        ausfuehren("delete from public.auftrag where typ = 'ARCHIVIEREN'");
    }

    @Angenommen("der Generator von «{word}» hat ein API-Token")
    public void token(String code) {
        ApiTokenVerwaltung.Erstellt erstellt = tokens.erstellen(code, "Probe Generator", "generator");
        tokenJeMandant.put(code, erstellt.token().text());
        tokenIds.add(erstellt.token().id());
        mandant = code;
    }

    @Angenommen("der Dublettentest hat einen Alias zu einer synthetischen Rechnungsnummer")
    public void dublettenAliasAnlegen() {
        dublettenBelegnummer = "2026-" + (100 + java.util.concurrent.ThreadLocalRandom.current().nextInt(900));
        dublettenAlias = "ALT-" + UUID.randomUUID().toString().substring(0, 8);
        Response antwort = given().auth().oauth2(Testanmeldung.token("inhaber-" + mandant))
                .contentType(ContentType.JSON)
                .body(Map.of("art", "AUSGANGSRECHNUNG", "alias", dublettenAlias,
                        "belegnummer", dublettenBelegnummer))
                .when().put("/api/v1/dokumente/belegnummer-aliase");
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(204);
        Response aliases = given().auth().oauth2(Testanmeldung.token("inhaber-" + mandant))
                .queryParam("art", "AUSGANGSRECHNUNG").when().get("/api/v1/dokumente/belegnummer-aliase");
        assertThat(aliases.statusCode()).as(aliases.asString()).isEqualTo(200);
        assertThat(aliases.jsonPath().getList("alias", String.class)).contains(dublettenAlias);
    }

    @Dann("lehnt das Archiv einen Alias vom bisherigen Ziel zu einer weiteren Nummer ab")
    public void aliasKetteAbgelehnt() {
        Response antwort = given().auth().oauth2(Testanmeldung.token("inhaber-" + mandant))
                .contentType(ContentType.JSON)
                .body(Map.of("art", "AUSGANGSRECHNUNG", "alias", dublettenBelegnummer,
                        "belegnummer", "SYN-" + UUID.randomUUID()))
                .when().put("/api/v1/dokumente/belegnummer-aliase");
        assertThat(ProblemDetails.pruefen(antwort, 400)).as(antwort.asString()).isEqualTo("ANFRAGE_UNGUELTIG");
    }

    @Wenn("der Mitarbeiter den Alias zu löschen versucht")
    public void mitarbeiterLoeschtAlias() {
        antwort = given().auth().oauth2(Testanmeldung.token("mitarbeiter-" + mandant))
                .when().delete("/api/v1/dokumente/belegnummer-aliase/AUSGANGSRECHNUNG/" + dublettenAlias);
    }

    @Dann("wird das Löschen des Alias mit 403 abgelehnt")
    public void mitarbeiterLoeschenAbgelehnt() {
        assertThat(antwort.statusCode()).isEqualTo(403);
    }

    @Wenn("der Inhaber den unveränderten Alias löscht")
    public void inhaberLoeschtAlias() {
        String pfad = "/api/v1/dokumente/belegnummer-aliase/AUSGANGSRECHNUNG/" + dublettenAlias;
        String token = Testanmeldung.token("inhaber-" + mandant);
        Response aliases = given().auth().oauth2(token).queryParam("art", "AUSGANGSRECHNUNG")
                .when().get("/api/v1/dokumente/belegnummer-aliase");
        assertThat(aliases.statusCode()).isEqualTo(200);
        assertThat(aliases.jsonPath().getList("alias", String.class)).contains(dublettenAlias);
        antwort = given().auth().oauth2(token).when().delete(pfad);
    }

    @Dann("ist der Alias gelöscht")
    public void aliasIstGeloescht() {
        assertThat(antwort.statusCode()).isEqualTo(204);
        String token = Testanmeldung.token("inhaber-" + mandant);
        String pfad = "/api/v1/dokumente/belegnummer-aliase/AUSGANGSRECHNUNG/" + dublettenAlias;
        Response danach = given().auth().oauth2(token).queryParam("art", "AUSGANGSRECHNUNG")
                .when().get("/api/v1/dokumente/belegnummer-aliase");
        assertThat(danach.statusCode()).isEqualTo(200);
        assertThat(danach.jsonPath().getList("alias", String.class)).doesNotContain(dublettenAlias);
        Response erneut = given().auth().oauth2(token).when().delete(pfad);
        assertThat(ProblemDetails.pruefen(erneut, 404)).isEqualTo("NICHT_GEFUNDEN");
    }

    @Wenn("der Inhaber des anderen Mandanten denselben Alias anders zuordnet")
    public void andererMandantOrdnetAliasAndersZu() {
        fremdeDublettenArt = "BULLETIN";
        fremdeDublettenBelegnummer = "SYN-" + UUID.randomUUID();
        antwort = given().auth().oauth2(Testanmeldung.token("inhaber-vhf-gsk"))
                .contentType(ContentType.JSON)
                .body(Map.of("art", fremdeDublettenArt, "alias", dublettenAlias,
                        "belegnummer", fremdeDublettenBelegnummer))
                .when().put("/api/v1/dokumente/belegnummer-aliase");
    }

    @Dann("bleibt die Alias-Zuordnung je Mandant getrennt")
    public void aliasZuordnungJeMandantGetrennt() {
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(204);
        Response urinetAliasse = given().auth().oauth2(Testanmeldung.token("inhaber-" + mandant))
                .when().get("/api/v1/dokumente/belegnummer-aliase");
        assertThat(urinetAliasse.statusCode()).as(urinetAliasse.asString()).isEqualTo(200);
        assertThat(urinetAliasse.jsonPath().getList("alias", String.class)).contains(dublettenAlias);
        assertThat(urinetAliasse.jsonPath().getList("belegnummer", String.class)).contains(dublettenBelegnummer)
                .doesNotContain(fremdeDublettenBelegnummer);
        Response vhfAliasse = given().auth().oauth2(Testanmeldung.token("inhaber-vhf-gsk"))
                .when().get("/api/v1/dokumente/belegnummer-aliase");
        assertThat(vhfAliasse.statusCode()).as(vhfAliasse.asString()).isEqualTo(200);
        assertThat(vhfAliasse.jsonPath().getList("alias", String.class)).contains(dublettenAlias);
        assertThat(vhfAliasse.jsonPath().getList("belegnummer", String.class))
                .contains(fremdeDublettenBelegnummer).doesNotContain(dublettenBelegnummer);
    }

    @Wenn("der Generator legt beide Dublettenkandidaten ab")
    public void dublettenAnlegen() throws Exception {
        dublettenAltName = "dublette-alt-" + UUID.randomUUID();
        dublettenNeuName = "dublette-neu-" + UUID.randomUUID();
        String alt = metadatenFuerBeleg(dublettenAlias);
        String neu = metadatenFuerBeleg(dublettenBelegnummer);
        antwort = senden(given().header("Authorization", "Bearer " + tokenJeMandant.get(mandant)),
                dublettenAltName, alt);
        neu(dublettenAltName);
        Ort altOrt = ort(dublettenAltName);
        verarbeitung.abarbeiten();
        ausfuehren("update " + schema(mandant) + ".dokument set quelle = 'SCAN' where id = ?", altOrt.id());
        antwort = senden(given().header("Authorization", "Bearer " + tokenJeMandant.get(mandant)),
                dublettenNeuName, neu);
        neu(dublettenNeuName);
    }

    @Angenommen("die Quellläufe der Dubletten sind vorbereitet")
    public void dublettenQuelllaeufeVorbereiten() throws SQLException {
        quelllaufAnlegen(mandant, "drive", ort(dublettenAltName).id(), false, true);
        Ort fremdesDokument = new Ort("vhf-gsk",
                verarbeitung.anlegen("vhf-gsk", "UPLOAD", "ARCHIVIERT", List.of()));
        dokumente.put("Quelllauf anderes Mandat", fremdesDokument);
        quelllaufAnlegen("vhf-gsk", "test-dublette", fremdesDokument.id(), true, false);
    }

    @Dann("zeigt der Quelllauf des alten Dublettenkandidaten {int} fachliche Dubletten")
    public void dublettenZaehlerPruefen(int erwartet) {
        assertThat(zaehlerFachlich(mandant, "drive", dublettenQuelllaeufe.getFirst().id()))
                .isEqualTo(erwartet);
    }

    @Dann("zeigt der Quelllauf des anderen Mandanten {int} fachliche Dubletten")
    public void fremderDublettenZaehlerPruefen(int erwartet) {
        TestQuelllauf fremderLauf = dublettenQuelllaeufe.getLast();
        assertThat(zaehlerFachlich(fremderLauf.mandant(), fremderLauf.quelle(), fremderLauf.id()))
                .isEqualTo(erwartet);
    }

    @Dann("bleibt der Zähler nach einem wiederholten Entscheid bei 1")
    public void wiederholterEntscheidZaehlerPruefen() {
        zweiterEntscheidAbgelehnt();
        assertThat(zaehlerFachlich(mandant, "drive", dublettenQuelllaeufe.getFirst().id())).isEqualTo(1);
    }

    @Wenn("der Inhaber die Hauptfassung zum Quelllauf-Dokument zurückwechselt")
    public void hauptfassungZumQuelllaufDokumentZurueckwechseln() throws SQLException {
        dublettenWechselName = "dubletten-hauptfassung-wechsel-" + UUID.randomUUID();
        UUID wechselDokument = verarbeitung.anlegen(mandant, "UPLOAD", "ARCHIVIERT", List.of());
        dokumente.put(dublettenWechselName, new Ort(mandant, wechselDokument));
        dublettenId = UUID.randomUUID();
        ausfuehren("insert into " + schema(mandant)
                        + ".dublette (id, dokument_id, kandidat_id, stufe, regel) "
                        + "values (?, ?, ?, 'SICHER', 'TEST')",
                dublettenId, ort(dublettenAltName).id(), wechselDokument);
        Response antwort = given().auth().oauth2(Testanmeldung.token("inhaber-" + mandant))
                .contentType(ContentType.JSON)
                .body(Map.of("aktion", "HAUPTFASSUNG_WECHSELN", "grund", "Synthetischer Dublettentest"))
                .when().post("/api/v1/dubletten/" + dublettenId + "/entscheiden");
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(204);
    }

    @Dann("bleibt die Nebenfassung ohne Quelllauf ungezählt")
    public void nebenfassungOhneQuelllaufUngezaehlt() throws SQLException {
        Map<String, Object> nebenfassung = zeile(ort(dublettenWechselName), "quelle_lauf_id, hauptfassung");
        assertThat(nebenfassung.get("quelle_lauf_id")).isNull();
        assertThat(nebenfassung.get("hauptfassung")).isEqualTo(false);
        assertThat(zaehlerFachlich(mandant, "drive", dublettenQuelllaeufe.getFirst().id())).isZero();
    }

    @Dann("wird ein sicherer Dublettentreffer mit Hauptfassungswechsel vorgeschlagen")
    public void dublettenTrefferPruefen() throws SQLException {
        Ort neu = ort(dublettenNeuName);
        Ort alt = ort(dublettenAltName);
        ausfuehren("update " + schema(mandant)
                + ".dokument set vertraulichkeit = 'NORMAL' where id in (?, ?)", alt.id(), neu.id());
        Response antwort = given().auth().oauth2(Testanmeldung.token("inhaber-" + mandant))
                .queryParam("dokumentId", neu.id()).when().get("/api/v1/dubletten");
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(200);
        assertThat(antwort.jsonPath().getList("id")).hasSize(1);
        assertThat(antwort.jsonPath().getString("[0].stufe")).isEqualTo("SICHER");
        assertThat(antwort.jsonPath().getString("[0].dokumentId")).isEqualTo(neu.id().toString());
        assertThat(antwort.jsonPath().getString("[0].kandidatId")).isEqualTo(alt.id().toString());
        assertThat(antwort.jsonPath().getString("[0].entscheidDokumentId")).isEqualTo(neu.id().toString());
        assertThat(antwort.jsonPath().getString("[0].entscheidKandidatId")).isEqualTo(alt.id().toString());
        assertThat(antwort.jsonPath().getString("[0].vorschlag")).isEqualTo("HAUPTFASSUNG_WECHSELN");
        Response umgekehrt = given().auth().oauth2(Testanmeldung.token("inhaber-" + mandant))
                .queryParam("dokumentId", alt.id()).when().get("/api/v1/dubletten");
        assertThat(umgekehrt.statusCode()).as(umgekehrt.asString()).isEqualTo(200);
        assertThat(umgekehrt.jsonPath().getString("[0].dokumentId")).isEqualTo(alt.id().toString());
        assertThat(umgekehrt.jsonPath().getString("[0].kandidatId")).isEqualTo(neu.id().toString());
        assertThat(umgekehrt.jsonPath().getString("[0].entscheidDokumentId")).isEqualTo(neu.id().toString());
        assertThat(umgekehrt.jsonPath().getString("[0].entscheidKandidatId")).isEqualTo(alt.id().toString());
        dublettenId = UUID.fromString(antwort.jsonPath().getString("[0].id"));
        dublettenVersionen = Map.of(dublettenAltName, ((Number) zeile(alt, "version").get("version")).intValue(),
                dublettenNeuName, ((Number) zeile(neu, "version").get("version")).intValue());
    }

    @Dann("sind Alias und Dublettenentscheid vom anderen Mandanten getrennt")
    public void fremdeDublettenUndAliasseNichtErreichbar() {
        String fremderToken = Testanmeldung.token("inhaber-vhf-gsk");
        Response alias = given().auth().oauth2(fremderToken)
                .when().delete("/api/v1/dokumente/belegnummer-aliase/AUSGANGSRECHNUNG/" + dublettenAlias);
        Response unbekannterAlias = given().auth().oauth2(fremderToken)
                .when().delete("/api/v1/dokumente/belegnummer-aliase/AUSGANGSRECHNUNG/" + UUID.randomUUID());
        assertThat(ProblemDetails.pruefen(alias, 404)).as(alias.asString())
                .isEqualTo(ProblemDetails.pruefen(unbekannterAlias, 404)).isEqualTo("NICHT_GEFUNDEN");
        Response entscheid = given().auth().oauth2(fremderToken)
                .contentType(ContentType.JSON).body(Map.of("aktion", "KEIN_DUPLIKAT"))
                .when().post("/api/v1/dubletten/" + dublettenId + "/entscheiden");
        Response unbekannterEntscheid = given().auth().oauth2(fremderToken)
                .contentType(ContentType.JSON).body(Map.of("aktion", "KEIN_DUPLIKAT"))
                .when().post("/api/v1/dubletten/" + UUID.randomUUID() + "/entscheiden");
        assertThat(ProblemDetails.pruefen(entscheid, 404)).as(entscheid.asString())
                .isEqualTo(ProblemDetails.pruefen(unbekannterEntscheid, 404)).isEqualTo("NICHT_GEFUNDEN");
        Response vorhanden = given().auth().oauth2(Testanmeldung.token("inhaber-" + mandant))
                .queryParam("art", "AUSGANGSRECHNUNG").when().get("/api/v1/dokumente/belegnummer-aliase");
        assertThat(vorhanden.statusCode()).as(vorhanden.asString()).isEqualTo(200);
        assertThat(vorhanden.jsonPath().getList("alias", String.class)).contains(dublettenAlias);
    }

    @Dann("weist das Archiv unerlaubte A7- und A9-Entscheide ab")
    public void rechteFuerDublettenEntscheidePruefen() {
        for (String aktion : List.of("KEIN_DUPLIKAT", "VERWERFEN")) {
            Map<String, String> angaben = aktion.equals("VERWERFEN")
                    ? Map.of("aktion", aktion, "grund", "Synthetischer Rechte-Test")
                    : Map.of("aktion", aktion);
            Response antwort = given().auth().oauth2(Testanmeldung.token("mitarbeiter-" + mandant))
                    .contentType(ContentType.JSON).body(angaben)
                    .when().post("/api/v1/dubletten/" + dublettenId + "/entscheiden");
            assertThat(ProblemDetails.pruefen(antwort, 403)).as(antwort.asString()).isEqualTo("NICHT_ERLAUBT");
        }
    }

    @Dann("zeigt das Archiv unsichtbare Dubletten ohne Gegenstück-ID")
    public void sichtbarkeitFuerDublettenPruefen() throws SQLException {
        Ort kandidat = ort(dublettenAltName);
        Ort dokument = ort(dublettenNeuName);
        ausfuehren("update " + schema(mandant)
                        + ".dokument set vertraulichkeit = 'PERSONAL', person_benutzer = ? where id = ?",
                Testanmeldung.sub("inhaber-" + mandant), kandidat.id());
        Response antwort = given().auth().oauth2(Testanmeldung.token("mitarbeiter-" + mandant))
                .queryParam("dokumentId", dokument.id()).when().get("/api/v1/dubletten");
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(200);
        assertThat(antwort.jsonPath().getList("id")).hasSize(1);
        assertThat(antwort.jsonPath().getString("[0].id")).isNull();
        assertThat(antwort.jsonPath().getString("[0].kandidatId")).isNull();
        assertThat(antwort.jsonPath().getString("[0].entscheidDokumentId")).isNull();
        assertThat(antwort.jsonPath().getString("[0].entscheidKandidatId")).isNull();
        assertThat(antwort.jsonPath().getString("[0].hinweis"))
                .isEqualTo("Dublette eines Dokuments, das du nicht sehen darfst");

        Response entscheid = given().auth().oauth2(Testanmeldung.token("mitarbeiter-" + mandant))
                .contentType(ContentType.JSON).body(Map.of("aktion", "KEIN_DUPLIKAT"))
                .when().post("/api/v1/dubletten/" + dublettenId + "/entscheiden");
        assertThat(ProblemDetails.pruefen(entscheid, 404)).as(entscheid.asString()).isEqualTo("NICHT_GEFUNDEN");
    }

    @Dann("verweigert das Archiv die Bestätigung mit DUBLETTE_OFFEN")
    public void sichereDubletteBlockiertBestaetigung() throws SQLException {
        Ort dokument = ort(dublettenNeuName);
        bestaetigungsDokument = dokument.id();
        bestaetigungsStatus = String.valueOf(zeile(dokument, "status").get("status"));
        int version = ((Number) zeile(dokument, "version").get("version")).intValue();
        ausfuehren("update " + schema(mandant) + ".dokument set status = 'EINGANGSKORB' where id = ?",
                dokument.id());
        Response antwort = given().auth().oauth2(Testanmeldung.token("inhaber-" + mandant))
                .header("If-Match", "\"" + version + "\"").contentType(ContentType.JSON).body(Map.of())
                .when().post("/api/v1/dokumente/" + dokument.id() + "/bestaetigen");
        assertThat(ProblemDetails.pruefen(antwort, 409)).as(antwort.asString()).isEqualTo("DUBLETTE_OFFEN");
        ausfuehren("update " + schema(mandant) + ".dokument set status = ? where id = ?",
                bestaetigungsStatus, dokument.id());
        bestaetigungsDokument = null;
        bestaetigungsStatus = null;
    }

    @Wenn("der Inhaber den Hauptfassungswechsel entscheidet")
    public void hauptfassungWechseln() {
        Response antwort = given().auth().oauth2(Testanmeldung.token("inhaber-" + mandant))
                .contentType(ContentType.JSON)
                .body(Map.of("aktion", "HAUPTFASSUNG_WECHSELN", "grund", "Synthetischer Dublettentest"))
                .when().post("/api/v1/dubletten/" + dublettenId + "/entscheiden");
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(204);
    }

    @Dann("sind die Hauptfassungen und Metadatenversionen korrekt gespeichert")
    public void hauptfassungenPruefen() throws SQLException {
        Ort alt = ort(dublettenAltName);
        Ort neu = ort(dublettenNeuName);
        assertThat(zeile(alt, "hauptfassung").get("hauptfassung")).isEqualTo(false);
        assertThat(zeile(neu, "hauptfassung").get("hauptfassung")).isEqualTo(true);
        assertThat(((Number) zeile(alt, "version").get("version")).intValue())
                .isEqualTo(dublettenVersionen.get(dublettenAltName) + 1);
        assertThat(((Number) zeile(neu, "version").get("version")).intValue())
                .isEqualTo(dublettenVersionen.get(dublettenNeuName) + 1);
        assertThat(abfragen("select typ from " + schema(mandant)
                + ".dokument_beziehung where von_id = ? and zu_id = ?", alt.id(), neu.id()))
                .containsExactly("FASSUNG");
        assertThat(abfragen("select count(*) from " + schema(mandant)
                + ".dokument_version where dokument_id in (?, ?) and grund = ?",
                alt.id(), neu.id(), "Synthetischer Dublettentest")).containsExactly("2");
        assertThat(abfragen("select status from " + schema(mandant) + ".dublette where id = ?", dublettenId))
                .containsExactly("ENTSCHIEDEN");
        Response beziehungen = given().auth().oauth2(Testanmeldung.token("inhaber-" + mandant))
                .queryParam("dokumentId", neu.id()).when().get("/api/v1/dubletten/beziehungen");
        assertThat(beziehungen.statusCode()).as(beziehungen.asString()).isEqualTo(200);
        assertThat(beziehungen.jsonPath().getList("typ", String.class)).containsExactly("FASSUNG");
        assertThat(beziehungen.jsonPath().getString("[0].vonId")).isEqualTo(alt.id().toString());
        assertThat(beziehungen.jsonPath().getString("[0].zuId")).isEqualTo(neu.id().toString());
        Response unsichtbar = given().auth().oauth2(Testanmeldung.token("mitarbeiter-" + mandant))
                .queryParam("dokumentId", neu.id()).when().get("/api/v1/dubletten/beziehungen");
        assertThat(unsichtbar.statusCode()).as(unsichtbar.asString()).isEqualTo(200);
        assertThat(unsichtbar.jsonPath().getList("$")).isEmpty();
        Response fremd = given().auth().oauth2(Testanmeldung.token("inhaber-vhf-gsk"))
                .queryParam("dokumentId", neu.id()).when().get("/api/v1/dubletten/beziehungen");
        assertThat(ProblemDetails.pruefen(fremd, 404)).as(fremd.asString()).isEqualTo("NICHT_GEFUNDEN");
    }

    @Angenommen("ein verwerfbarer synthetischer Dublettentreffer liegt vor")
    public void verwerfbarenDublettentrefferAnlegen() throws Exception {
        dublettenAltName = "entscheid-haupt";
        dublettenNeuName = "entscheid-neben";
        UUID alt = verarbeitung.anlegen(mandant, "UPLOAD", "ARCHIVIERT", List.of());
        UUID neu = verarbeitung.anlegen(mandant, "UPLOAD", "EINGANGSKORB", List.of(
                new VerarbeitungTestHilfe.Quelle(DateiRolle.ORIGINAL, 1, "pdf", "application/pdf",
                        OcrTestdateien.textPdf("Synthetischer Dublettentest", UUID.randomUUID().toString()))));
        dokumente.put(dublettenAltName, new Ort(mandant, alt));
        dokumente.put(dublettenNeuName, new Ort(mandant, neu));
        ausfuehren("update " + schema(mandant)
                + ".dokument set art = 'OFFERTE', vertraulichkeit = 'NORMAL', bestaetigt = now() where id in (?, ?)",
                alt, neu);
        dublettenId = UUID.randomUUID();
        ausfuehren("insert into " + schema(mandant)
                        + ".dublette (id, dokument_id, kandidat_id, stufe, regel) values (?, ?, ?, 'SICHER', 'TEST')",
                dublettenId, neu, alt);
        dublettenVersionen = Map.of(dublettenNeuName,
                ((Number) zeile(ort(dublettenNeuName), "version").get("version")).intValue());
    }

    @Wenn("der Inhaber den Dublettentreffer als «{word}» entscheidet")
    public void dubletteEntscheiden(String aktion) {
        Response antwort = given().auth().oauth2(Testanmeldung.token("inhaber-" + mandant))
                .contentType(ContentType.JSON)
                .body(Map.of("aktion", aktion, "grund", "Synthetischer Dublettentest"))
                .when().post("/api/v1/dubletten/" + dublettenId + "/entscheiden");
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(204);
    }

    @Dann("ist die Verknüpfung «{word}» mit Grund und Nebenfassung gespeichert")
    public void verknuepfungPruefen(String aktion) throws SQLException {
        Ort neu = ort(dublettenNeuName);
        Ort alt = ort(dublettenAltName);
        assertThat(zeile(neu, "hauptfassung").get("hauptfassung")).isEqualTo(false);
        assertThat(zeile(alt, "hauptfassung").get("hauptfassung")).isEqualTo(true);
        assertThat(((Number) zeile(neu, "version").get("version")).intValue())
                .isEqualTo(dublettenVersionen.get(dublettenNeuName) + 1);
        assertThat(abfragen("select typ from " + schema(mandant)
                + ".dokument_beziehung where von_id = ? and zu_id = ?", neu.id(), alt.id()))
                .containsExactly(aktion);
        assertThat(abfragen("select grund from " + schema(mandant)
                + ".dokument_version where dokument_id = ? and grund = ?",
                neu.id(), "Synthetischer Dublettentest")).containsExactly("Synthetischer Dublettentest");
    }

    @Dann("ist das Dokument mit Grund verworfen und die Dublettenbeziehung gespeichert")
    public void dubletteVerworfenPruefen() throws SQLException {
        Ort neu = ort(dublettenNeuName);
        Ort alt = ort(dublettenAltName);
        assertThat(zeile(neu, "status, status_grund").get("status")).isEqualTo("VERWORFEN");
        assertThat(zeile(neu, "status, status_grund").get("status_grund")).isEqualTo("Synthetischer Dublettentest");
        assertThat(abfragen("select typ from " + schema(mandant)
                + ".dokument_beziehung where von_id = ? and zu_id = ?", neu.id(), alt.id()))
                .containsExactly("DUBLETTE_VERWORFEN");
        assertThat(abfragen("select status from " + schema(mandant)
                + ".dokument_datei where dokument_id = ?", neu.id())).containsExactly("VERWORFEN");
    }

    @Dann("ein zweiter Dublettenentscheid ergibt DUBLETTE_STATUS")
    public void zweiterEntscheidAbgelehnt() {
        Response antwort = given().auth().oauth2(Testanmeldung.token("inhaber-" + mandant))
                .contentType(ContentType.JSON).body(Map.of("aktion", "KEIN_DUPLIKAT"))
                .when().post("/api/v1/dubletten/" + dublettenId + "/entscheiden");
        assertThat(ProblemDetails.pruefen(antwort, 409)).as(antwort.asString()).isEqualTo("DUBLETTE_STATUS");
    }

    private static String metadatenFuerBeleg(String belegnummer) {
        return """
                {"art":"AUSGANGSRECHNUNG","titel":"Synthetische Dublettenrechnung",
                 "partner":{"crmId":"K-SYNTH-DUBLETTE-295"},
                 "datum":"2026-03-10","finanz":{"belegnummer":"%s","richtung":"EINNAHME",
                 "betrag":"100.00","waehrung":"CHF"}}
                """.formatted(belegnummer);
    }

    private static String paralleleMetadaten(String partnerName, String belegnummer) throws IOException {
        String jsonName = new ObjectMapper().writeValueAsString(partnerName);
        return """
                {"art":"AUSGANGSRECHNUNG","titel":"Synthetische Generatorrechnung",
                 "partner":{"name":%s},"datum":"2026-03-10",
                 "finanz":{"belegnummer":"%s","richtung":"EINNAHME","betrag":"50.00","waehrung":"CHF"}}
                """.formatted(jsonName, belegnummer);
    }

    @Angenommen("im Mandanten «{word}» gibt es den CRM-Kontakt «{}» mit der crmId «{word}»")
    public void kontakt(String code, String name, String crmId) throws SQLException {
        UUID id = UUID.randomUUID();
        ausfuehren("delete from " + schema(code) + ".kontakt where crm_id = ?", crmId);
        ausfuehren("insert into " + schema(code) + ".kontakt (id, typ, name, name_normalisiert, quelle, crm_id) "
                + "values (?, 'ORGANISATION', ?, ?, 'TEST', ?)", id, name, Normalisierer.name(name), crmId);
        kontakte.add(new Ort(code, id));
    }

    @Angenommen("im Mandanten «{word}» gibt es den Kontakt «{}» mit UID «{}» und IBAN «{}»")
    public void partnerAnlegen(String code, String name, String uid, String iban) {
        Map<String, String> angaben = new LinkedHashMap<>();
        angaben.put("typ", "ORGANISATION");
        angaben.put("name", name);
        angaben.put("uid", uid);
        angaben.put("iban", iban);
        Response erstellt = given().auth().oauth2(Testanmeldung.token("inhaber-" + code))
                .contentType(ContentType.JSON).body(angaben).when().post("/api/v1/kontakte");
        assertThat(erstellt.statusCode()).as(erstellt.asString()).isEqualTo(201);
        kontakte.add(new Ort(code, UUID.fromString(erstellt.jsonPath().getString("id"))));
    }

    @Angenommen("im Mandanten «{word}» gibt es eine Person mit Vorname «{}» und Name «{}»")
    public void personAnlegen(String code, String vorname, String name) {
        Response erstellt = given().auth().oauth2(Testanmeldung.token("inhaber-" + code))
                .contentType(ContentType.JSON)
                .body(Map.of("typ", "PERSON", "vorname", vorname, "name", name))
                .when().post("/api/v1/kontakte");
        assertThat(erstellt.statusCode()).as(erstellt.asString()).isEqualTo(201);
        kontakte.add(new Ort(code, UUID.fromString(erstellt.jsonPath().getString("id"))));
    }

    @Dann("hat das Generator-Dokument «{word}» einen Kontakt aus Quelle «{word}»")
    public void kontaktQuelle(String dokument, String quelle) throws SQLException {
        Ort ort = ort(dokument);
        UUID partner = (UUID) zeile(ort, "partner_id").get("partner_id");
        assertThat(partner).isNotNull();
        kontakte.add(new Ort(ort.mandant(), partner));
        assertThat(abfragen("select quelle from " + schema(ort.mandant()) + ".kontakt where id = ?", partner))
                .containsExactly(quelle);
        assertThat(abfragen("select count(*) from " + schema(ort.mandant())
                + ".zugriff_protokoll where aktion = 'ERFASSEN' and dokument_id is null "
                + "and details ->> 'kontakt' = ?", partner.toString()))
                .containsExactly("1");
    }

    @Dann("ist das Generator-Dokument «{word}» mit dem Personenkontakt Vorname «{}» Name «{}» verknüpft")
    public void personVerknuepft(String dokument, String vorname, String name) throws SQLException {
        Ort ort = ort(dokument);
        assertThat(abfragen("select count(*) from " + schema(ort.mandant()) + ".dokument d join "
                + schema(ort.mandant()) + ".kontakt k on k.id = d.partner_id "
                + "where d.id = ? and k.typ = 'PERSON' and k.vorname = ? and k.name = ?",
                ort.id(), vorname, name)).containsExactly("1");
    }

    @Dann("ist das Generator-Dokument «{word}» mit dem angelegten Kontakt «{}» verknüpft")
    public void angelegterKontaktVerknuepft(String dokument, String name) throws SQLException {
        Ort ort = ort(dokument);
        List<String> ids = abfragen("select k.id::text from " + schema(ort.mandant()) + ".dokument d join "
                + schema(ort.mandant()) + ".kontakt k on k.id = d.partner_id "
                + "where d.id = ? and k.name = ?", ort.id(), name);
        assertThat(ids).hasSize(1);
        assertThat(kontakte).contains(new Ort(ort.mandant(), UUID.fromString(ids.getFirst())));
    }

    @Dann("gibt es im Mandanten «{word}» genau {int} Kontakte")
    public void kontaktAnzahl(String code, int erwartet) throws SQLException {
        assertThat(abfragen("select count(*) from " + schema(code) + ".kontakt")).containsExactly(
                Integer.toString(erwartet));
    }

    @Dann("ist die Zahl der Kontakte in «{word}» genau {int}")
    public void kontaktAnzahlUnveraendert(String code, int erwartet) throws SQLException {
        kontaktAnzahl(code, erwartet);
    }

    @Dann("wurde für die gehaltene Generator-Namenssperre kein Kontakt angelegt")
    public void keinKontaktZurNamenssperre() throws SQLException {
        assertThat(abfragen("select id from " + schema(mandant) + ".kontakt where name = ?",
                generatorNamenssperreName)).isEmpty();
    }

    @Angenommen("die Zahl der Kontaktprotokolle zur Generator-Anlage in «{word}» wird gespeichert")
    public void generatorKontaktProtokolleSpeichern(String code) throws SQLException {
        generatorKontaktProtokolleVorher = abfragen("select count(*) from " + schema(code)
                + ".zugriff_protokoll where aktion = 'ERFASSEN' and dokument_id is null "
                + "and details ->> 'kontakt' is not null").getFirst();
    }

    @Dann("ist die Zahl der Kontaktprotokolle zur Generator-Anlage in «{word}» unverändert")
    public void generatorKontaktProtokolleUnveraendert(String code) throws SQLException {
        assertThat(generatorKontaktProtokolleVorher).isNotNull();
        assertThat(abfragen("select count(*) from " + schema(code)
                + ".zugriff_protokoll where aktion = 'ERFASSEN' and dokument_id is null "
                + "and details ->> 'kontakt' is not null")).containsExactly(generatorKontaktProtokolleVorher);
    }

    @Angenommen("es gibt einen offenen Generator-Quelllauf")
    public void generatorQuelllauf() {
        ApiTokenVerwaltung.Erstellt erstellt = tokens.erstellen(mandant, "Probe Generator Quelllauf", "import");
        tokenIds.add(erstellt.token().id());
        Response laufAntwort = given().header("Authorization", "Bearer " + erstellt.token().text())
                .contentType(ContentType.JSON).body(Map.of("art", "ECHT")).when()
                .post("/api/v1/quellen/generatoren/laeufe");
        assertThat(laufAntwort.statusCode()).as(laufAntwort.asString()).isEqualTo(201);
        generatorLauf = UUID.fromString(laufAntwort.jsonPath().getString("id"));
    }

    @Angenommen("das Skript hat ein API-Token vom Scope «import»")
    public void importToken() {
        ApiTokenVerwaltung.Erstellt erstellt = tokens.erstellen(mandant, "Probe Nachlauf Trockenlauf", "import");
        tokenIds.add(erstellt.token().id());
        clientImportToken = erstellt.token().text();
    }

    @Angenommen("der Nachlaufordner enthält die synthetische PDF «{word}»")
    public void nachlaufOrdner(String pdf) throws Exception {
        nachlaufEintrag(pdf, "{\"art\":\"PROJEKTDOKUMENT\",\"titel\":\"Synthetischer Nachlauf\","
                + "\"projekt\":\"Probe\"}");
    }

    @Angenommen("der Nachlaufordner enthält die PDF «{word}» mit diesen Metadaten:")
    public void nachlaufRechnung(String pdf, String metadaten) throws Exception {
        nachlaufEintrag(pdf, metadaten);
    }

    @Wenn("der Python-Nachlauf den Ausgabeordner mit dem offenen Quelllauf sendet")
    public void pythonNachlaufMitQuelllauf() throws Exception {
        nachlaufAufrufen(false, tokenJeMandant.get(mandant), true);
    }

    @Wenn("der Python-Nachlauf die Dateien «{}» mit diesen Metadaten sendet:")
    public void pythonNachlauf(String dateien, String metadaten) throws Exception {
        for (String datei : dateien.split(",\\s*")) {
            nachlaufEintrag(datei, metadaten);
        }
        nachlaufAufrufen(false, tokenJeMandant.get(mandant), true);
    }

    @Wenn("der Python-Nachlauf den Ordner im Trockenlauf prüft")
    public void pythonNachlaufTrocken() throws Exception {
        nachlaufAufrufen(true, clientImportToken, false);
    }

    @Dann("meldet der Nachlauf {int} neue und {int} schon vorhandene Dokumente")
    public void nachlaufZaehler(int neu, int schonVorhanden) {
        assertThat(nachlaufAntwort.path("anzahl").path("neu").asInt()).isEqualTo(neu);
        assertThat(nachlaufAntwort.path("anzahl").path("schonVorhanden").asInt()).isEqualTo(schonVorhanden);
    }

    @Dann("bleibt die PDF «{word}» im Nachlaufordner und nicht in archiv-konflikt")
    public void nachlaufDateiBleibt(String name) {
        assertThat(skript.resolve("rechnung-gen").resolve(name + ".pdf")).isRegularFile();
        assertThat(skript.resolve("archiv-konflikt")).doesNotExist();
    }

    @Dann("ist die neue Nachlauf-PDF dem offenen Generator-Quelllauf zugeordnet")
    public void nachlaufQuelllaufZuordnung() throws Exception {
        String sha256 = VerarbeitungTestHilfe.sha256(pdfs.get("nachlauf-neu"));
        assertThat(abfragen("select quelle_lauf_id::text || ':' || quelle from " + schema(mandant)
                        + ".dokument where id in (select dokument_id from " + schema(mandant)
                        + ".dokument_datei where sha256 = ? and rolle = 'ORIGINAL')", sha256))
                .containsExactly(generatorLauf + ":GENERATOR");
    }

    @Dann("meldet der Trockenlauf die Datei als «{word}» ohne Upload")
    public void nachlaufTrockenErgebnis(String status) throws Exception {
        assertThat(nachlaufAntwort.path("ergebnisse").get(0).path("status").asText()).isEqualTo(status);
        assertThat(nachlaufAntwort.path("anzahl").path("neu").asInt())
                .isEqualTo("WIRD_GESENDET".equals(status) ? 1 : 0);
        assertThat(nachlaufAntwort.path("anzahl").path("schonVorhanden").asInt())
                .isEqualTo("SCHON_VORHANDEN".equals(status) ? 1 : 0);
        assertThat(dokumenteZurPdf(mandant, "nachlauf-trocken")).isEmpty();
    }

    @Wenn("der Generator die PDF «{word}» mit diesen Metadaten sendet:")
    public void senden(String pdf, String metadaten) {
        antwort = senden(given().header("Authorization", "Bearer " + tokenJeMandant.get(mandant)), pdf, metadaten);
    }

    @Wenn("der Generator die PDFs «{word}» und «{word}» gleichzeitig mit dem neuen Partner «{}» sendet")
    public void gleichzeitigSenden(String pdfA, String pdfB, String partnerName) throws Exception {
        String token = tokenJeMandant.get(mandant);
        String metadatenA = paralleleMetadaten(partnerName, "2026-936");
        String metadatenB = paralleleMetadaten(partnerName, "2026-937");
        pdf(pdfA);
        pdf(pdfB);
        clientPdfs.add(pdfA);
        clientPdfs.add(pdfB);
        CyclicBarrier start = new CyclicBarrier(2);
        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            Future<Response> aufrufA = pool.submit(() -> {
                start.await(30, TimeUnit.SECONDS);
                return senden(given().header("Authorization", "Bearer " + token), pdfA, metadatenA);
            });
            Future<Response> aufrufB = pool.submit(() -> {
                start.await(30, TimeUnit.SECONDS);
                return senden(given().header("Authorization", "Bearer " + token), pdfB, metadatenB);
            });
            paralleleAntworten = List.of(aufrufA.get(60, TimeUnit.SECONDS), aufrufB.get(60, TimeUnit.SECONDS));
        }
    }

    @Wenn("der Generator unter gehaltener Namenssperre für «{}» die PDF «{word}» sendet")
    public void namenSperreGehalten(String name, String pdfName) throws Exception {
        CountDownLatch gesperrt = new CountDownLatch(1);
        CountDownLatch freigeben = new CountDownLatch(1);
        generatorNamenssperreName = name + " " + UUID.randomUUID();
        String nameNormalisiert = Normalisierer.exakterName(generatorNamenssperreName);
        try (ExecutorService pool = Executors.newSingleThreadExecutor()) {
            Future<?> sperre = pool.submit(() -> {
                try (Connection verbindung = datenbank.get().getConnection()) {
                    verbindung.setAutoCommit(false);
                    try (PreparedStatement anfrage = verbindung.prepareStatement(
                            "select pg_advisory_xact_lock(1906, hashtext(? || ':' || ?))")) {
                        anfrage.setString(1, mandant);
                        anfrage.setString(2, nameNormalisiert);
                        anfrage.execute();
                    }
                    gesperrt.countDown();
                    if (!freigeben.await(30, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("Die Test-Namenssperre wurde nicht freigegeben");
                    }
                    verbindung.commit();
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            });
            try {
                assertThat(gesperrt.await(10, TimeUnit.SECONDS)).isTrue();
                String metadaten = paralleleMetadaten(generatorNamenssperreName, "2026-938");
                pdf(pdfName);
                clientPdfs.add(pdfName);
                antwort = senden(given().header("Authorization", "Bearer " + tokenJeMandant.get(mandant)),
                        pdfName, metadaten);
            } finally {
                freigeben.countDown();
                sperre.get(15, TimeUnit.SECONDS);
            }
        }
    }

    @Dann("antwortet der Generator mit Status 503 und «Retry-After»")
    public void namenssperreUeberlastet() {
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(503);
        assertThat(ProblemDetails.pruefen(antwort, 503)).isEqualTo("UEBERLASTET");
        assertThat(antwort.header("Retry-After")).isEqualTo("1");
    }

    @Dann("antworten beide Generator-Aufrufe mit 202 und verknüpfen denselben Kontakt für die PDFs «{word}» und «{word}»")
    public void paralleleAntwortenPruefen(String pdfA, String pdfB) throws SQLException {
        assertThat(paralleleAntworten).hasSize(2);
        UUID gemeinsamerKontakt = null;
        List<String> namen = List.of(pdfA, pdfB);
        for (int i = 0; i < paralleleAntworten.size(); i++) {
            Response ergebnis = paralleleAntworten.get(i);
            assertThat(ergebnis.statusCode()).as(ergebnis.asString()).isEqualTo(202);
            UUID dokumentId = UUID.fromString(ergebnis.jsonPath().getString("id"));
            Ort dokument = new Ort(mandant, dokumentId);
            dokumente.put(namen.get(i), dokument);
            Object wert = zeile(dokument, "partner_id").get("partner_id");
            UUID kontaktId = wert instanceof UUID id ? id : null;
            assertThat(kontaktId).isNotNull();
            if (gemeinsamerKontakt == null) {
                gemeinsamerKontakt = kontaktId;
            } else {
                assertThat(kontaktId).isEqualTo(gemeinsamerKontakt);
            }
        }
        assertThat(gemeinsamerKontakt).isNotNull();
        kontakte.add(new Ort(mandant, gemeinsamerKontakt));
    }

    @Wenn("der Generator sendet Partnerangaben mit Feld «{word}» und {int} Zeichen für PDF «{word}»")
    public void partnerLaenge(String feld, int laenge, String pdf) {
        assertThat(Set.of("name", "uid", "iban", "strasse", "plz", "ort", "email")).contains(feld);
        String metadaten = """
                {"art":"AUSGANGSRECHNUNG","titel":"Probe-Partnerlaenge","datum":"2026-03-10",
                 "partner":{"%s":"%s"},
                 "finanz":{"belegnummer":"2026-918","richtung":"EINNAHME","betrag":"50.00","waehrung":"CHF"}}
                """.formatted(feld, "x".repeat(laenge));
        senden(pdf, metadaten);
    }

    /**
     * Sendet die PDF unter einem eigenen Dateinamen (Req 11.12); «{ohne}» sendet den Teil ohne Namen, Platzhalter wie
     * im Upload ({@code {U+XXXX}}, {@code {n×z}}).
     */
    @Wenn("der Generator die PDF «{word}» unter dem Namen «{}» mit diesen Metadaten sendet:")
    public void sendenMitNamen(String pdf, String name, String metadaten) {
        MultiPartSpecBuilder teil = new MultiPartSpecBuilder(pdf(pdf)).controlName("datei").mimeType("application/pdf");
        if ("{ohne}".equals(name)) {
            teil.emptyFileName();
        } else {
            teil.fileName(UploadSchritte.name(name));
        }
        antwort = given().config(RestAssuredConfig.config().httpClient(HttpClientConfig.httpClientConfig()
                        .httpMultipartMode(HttpMultipartMode.RFC6532)))
                .header("Authorization", "Bearer " + tokenJeMandant.get(mandant))
                .multiPart(teil.build()).multiPart("metadaten", metadaten).when().post(PFAD);
    }

    @Wenn("«{word}» die PDF «{word}» mit diesen Metadaten an den Generator sendet:")
    public void sendenAlsBenutzer(String benutzer, String pdf, String metadaten) {
        antwort = senden(given().auth().oauth2(Testanmeldung.token(benutzer)), pdf, metadaten);
    }

    @Angenommen("die Verarbeitung des Generator-Dokuments «{word}» ist gescheitert")
    public void gescheitert(String name) throws SQLException {
        Ort ort = ort(name);
        ausfuehren("delete from public.auftrag where nutzlast ->> 'dokumentId' = ?", ort.id().toString());
        ausfuehren("update " + schema(ort.mandant()) + ".dokument set status = 'FEHLER', "
                + "fehler = 'Probe: Verarbeitung gescheitert' where id = ?", ort.id());
    }

    @Wenn("«{word}» das Generator-Dokument «{word}» verwirft")
    public void verwerfen(String benutzer, String name) throws SQLException {
        Ort ort = ort(name);
        antwort = given().auth().oauth2(Testanmeldung.token(benutzer))
                .header("If-Match", "\"" + zeile(ort, "version").get("version") + "\"")
                .contentType(ContentType.JSON).body(Map.of("grund", "Probe: falscher Betrag"))
                .when().post("/api/v1/dokumente/" + ort.id() + "/verwerfen");
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(204);
    }

    @Wenn("der Worker die Generator-Aufträge abarbeitet")
    public void abarbeiten() throws Exception {
        verarbeitung.abarbeiten();
    }

    @Dann("antwortet der Generator mit 202 und dem neuen Dokument «{word}»")
    public void neu(String name) {
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(202);
        assertThat(antwort.<String>path("status")).isEqualTo("NEU");
        UUID id = UUID.fromString(antwort.path("id"));
        assertThat(antwort.header("Location")).endsWith("/api/v1/dokumente/" + id);
        assertThat(dokumente.values()).extracting(Ort::id).doesNotContain(id);
        dokumente.put(name, new Ort(mandant, id));
    }

    @Dann("antwortet der Generator mit 200 und dem vorhandenen Dokument «{word}» im Status «{word}»")
    public void vorhanden(String name, String status) {
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(200);
        assertThat(antwort.<String>path("id")).isEqualTo(ort(name).id().toString());
        assertThat(antwort.<String>path("status")).isEqualTo(status);
        assertThat(antwort.header("Location")).isNull();
    }

    @Dann("antwortet der Generator mit Status {int} und Fehlercode «{word}»")
    public void fehler(int status, String code) {
        String erweiterung = switch (code) {
            case "KLASSIFIKATION_UNGUELTIG" -> "klassifikationen";
            case "REGEL_VERLETZT" -> "regeln";
            default -> "felder";
        };
        assertThat(ProblemDetails.pruefen(antwort, status, erweiterung)).as(antwort.asString()).isEqualTo(code);
    }

    @Dann("nennt der Generator die verletzte Regel «{word}»")
    public void regelVerletzt(String regel) {
        assertThat(antwort.jsonPath().<String>getList("regeln.code")).as(antwort.asString()).containsExactly(regel);
    }

    @Dann("enthält die Generator-Antwort die Warnung «{word}»")
    public void warnung(String code) {
        assertThat(antwort.jsonPath().<String>getList("warnungen.code")).as(antwort.asString()).contains(code);
    }

    @Dann("nennt der Generator die ungültige Klassifikation «{word}»")
    public void klassifikationUngueltig(String klassifikation) {
        assertThat(antwort.jsonPath().<String>getList("klassifikationen")).containsExactly(klassifikation);
    }

    @Dann("nennt die Generator-Antwort die fehlenden Felder {string}")
    public void felder(String felder) {
        assertThat(antwort.jsonPath().<String>getList("felder"))
                .containsExactlyInAnyOrderElementsOf(Arrays.asList(felder.split(",\\s*")));
    }

    @Dann("gibt es im Mandanten «{word}» kein Dokument zur PDF «{word}»")
    public void keinDokument(String code, String pdf) throws Exception {
        assertThat(dokumenteZurPdf(code, pdf)).isEmpty();
    }

    @Dann("gibt es im Mandanten «{word}» genau ein Dokument zur PDF «{word}»")
    public void einDokument(String code, String pdf) throws Exception {
        assertThat(dokumenteZurPdf(code, pdf)).hasSize(1);
    }

    /** Spalten von {@code dokument} als Text; {@code null} heisst leer, {@code TOKEN} der Principal des Tokens. */
    @Dann("hat das Generator-Dokument «{word}» diese Werte:")
    public void werte(String name, Map<String, String> erwartet) throws SQLException {
        Ort ort = ort(name);
        String principal = ApiToken.principal(ApiToken.lesen(tokenJeMandant.get(ort.mandant())).orElseThrow().id());
        for (Map.Entry<String, String> e : erwartet.entrySet()) {
            String wert = "TOKEN".equals(e.getValue()) ? principal : e.getValue() == null ? "null" : e.getValue();
            assertThat(String.valueOf(zeile(ort, e.getKey()).get(e.getKey()))).as(e.getKey()).isEqualTo(wert);
        }
    }

    @Dann("hat das Generator-Dokument «{word}» die Klassifikation «{word}» mit dem Wert «{word}»")
    public void klassifikation(String name, String code, String wert) throws SQLException {
        Ort ort = ort(name);
        assertThat(abfragen("select wert from " + schema(ort.mandant())
                + ".dokument_klassifikation where dokument_id = ? and klassifikation = ?",
                ort.id(), code)).containsExactly(wert);
    }

    /**
     * Req 10.2: {@code ERFASSEN} einmal je Anfrage, mit dem Principal des Tokens; ohne Dokument-ID, weil der Eintrag vor
     * der Aktion entsteht (design.md «Protokoll und Manifest»), ohne Rolle wie jeder Token-Eintrag (Check 002).
     */
    @Dann("steht im Zugriffsprotokoll von «{word}» {int} Mal «{word}» vom Generator, ohne Rolle und Dokument-ID")
    public void protokolliert(String mandant, int anzahl, String aktion) throws SQLException {
        String principal = ApiToken.principal(ApiToken.lesen(tokenJeMandant.get(mandant)).orElseThrow().id());
        assertThat(abfragen("select count(*) from " + schema(mandant) + ".zugriff_protokoll where benutzer = ? "
                + "and aktion = ? and rolle is null and dokument_id is null", principal, aktion))
                .containsExactly(String.valueOf(anzahl));
        assertThat(abfragen("select count(*) from " + schema(mandant) + ".zugriff_protokoll where benutzer = ? "
                + "and aktion = ?", principal, aktion)).containsExactly(String.valueOf(anzahl));
    }

    @Dann("hat das Generator-Dokument «{word}» im Zusatzfeld «{word}» die Zahl {word}")
    public void zusatzZahl(String name, String feld, String zahl) throws SQLException {
        Ort ort = ort(name);
        Testdokumente.zusatzZahlPruefen(datenbank.get(), ort.mandant(), ort.id(), feld, zahl);
    }

    @Dann("ist für das Generator-Dokument «{word}» ein Auftrag «VERARBEITEN» ohne KI eingereiht")
    public void ohneKiEingereiht(String name) throws SQLException {
        assertThat(abfragen("select nutzlast ->> 'ohneKi' as ohne_ki from public.auftrag where typ = 'VERARBEITEN' "
                + "and status = 'OFFEN' and nutzlast ->> 'dokumentId' = ?", ort(name).id().toString()))
                .singleElement().isEqualTo("true");
    }

    @Dann("ist das Generator-Dokument «{word}» archiviert, ohne KI-Vorschlag")
    public void archiviert(String name) throws SQLException {
        Ort ort = ort(name);
        Map<String, Object> z = zeile(ort, "status, archiviert, s3_pdfa, sperre_bis, eingang");
        assertThat(z.get("status")).isEqualTo("ARCHIVIERT");
        assertThat(z.get("archiviert")).isNotNull();
        assertThat(z.get("s3_pdfa")).asString().startsWith("archiv/");
        assertThat(z.get("sperre_bis")).isNotNull();
        assertThat(verarbeitung.auftraege("KI_VORSCHLAG", ort.id())).isEmpty();
        int jahr = ((Timestamp) z.get("eingang")).toInstant().atZone(ZUERICH).getYear();
        assertThat(verarbeitung.objektversionen(ort.mandant(), "archiv/" + jahr + "/" + ort.id() + "/")).isNotEmpty();
    }

    @Dann("ist das Generator-Dokument «{word}» im Status «{word}»")
    public void status(String name, String status) throws SQLException {
        assertThat(zeile(ort(name), "status").get("status")).isEqualTo(status);
    }

    @Wenn("das Skript die PDF «{word}» mit dem Python-Client und diesen Metadaten ablegt:")
    public void client(String pdf, String metadaten) throws Exception {
        clientAufrufen(pdf, metadaten, "http://localhost:" + RestAssured.port, EINZEILER);
    }

    @Wenn("das Skript die PDF «{word}» mit dem Python-Client und diesen unvollständigen Metadaten ablegt:")
    public void clientMitFehler(String pdf, String metadaten) throws Exception {
        clientAufrufen(pdf, metadaten, "http://localhost:" + RestAssured.port, MIT_FEHLER);
    }

    @Wenn("das Skript bei nicht erreichbarem Archiv die PDF «{word}» mit dem Python-Client und diesen Metadaten ablegt:")
    public void clientOhneArchiv(String pdf, String metadaten) throws Exception {
        int port;
        try (ServerSocket frei = new ServerSocket(0)) {
            port = frei.getLocalPort();
        }
        clientAufrufen(pdf, metadaten, "http://127.0.0.1:" + port, EINZEILER);
    }

    @Dann("meldet der Python-Client «{word}»")
    public void clientMeldet(String zustand) {
        assertThat(clientZustand).isEqualTo(zustand);
    }

    @Dann("meldet der Python-Client den Fehler {int} «{word}»")
    public void clientFehler(int status, String fehlercode) {
        assertThat(clientZustand + " " + clientId).isEqualTo("FEHLER " + status + " " + fehlercode);
    }

    @Dann("meldet der Python-Client «{word}» für das Dokument «{word}»")
    public void clientMeldetDokument(String zustand, String name) {
        clientMeldet(zustand);
        dokumente.put(name, new Ort(mandant, UUID.fromString(clientId)));
    }

    @Dann("liegt die PDF «{word}» im Ordner «archiv-ausstehend» des Skripts")
    public void ausstehend(String pdf) throws IOException {
        assertThat(Files.readAllBytes(skript.resolve("archiv-ausstehend").resolve(pdf + ".pdf"))).isEqualTo(pdfs.get(pdf));
        assertThat(skript.resolve("archiv-ausstehend").resolve(pdf + ".json")).isRegularFile();
    }

    @Dann("liegt im Ordner «archiv-ausstehend» des Skripts keine PDF mehr")
    public void nichtsAusstehend() throws IOException {
        try (Stream<Path> pfade = Files.list(skript.resolve("archiv-ausstehend"))) {
            assertThat(pfade.toList()).isEmpty();
        }
    }

    @Dann("liegt die PDF «{word}» im Ordner «archiv-konflikt» des Skripts und nicht mehr neben dem Skript")
    public void konflikt(String pdf) throws IOException {
        assertThat(Files.readAllBytes(skript.resolve("archiv-konflikt").resolve(pdf + ".pdf"))).isEqualTo(pdfs.get(pdf));
        assertThat(skript.resolve(pdf + ".pdf")).doesNotExist();
        assertThat(skript.resolve("archiv-ausstehend")).doesNotExist();
    }

    private void clientAufrufen(String pdf, String metadaten, String url, String python) throws Exception {
        if (skript == null) {
            skript = Files.createTempDirectory("generator-skript");
        }
        Path tokenDatei = skript.resolve(".token");
        if (!Files.exists(tokenDatei)) {
            Files.createFile(tokenDatei, PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")));
            Files.writeString(tokenDatei, tokenJeMandant.get(mandant));
        }
        Path datei = skript.resolve(pdf + ".pdf");
        Files.write(datei, pdf(pdf));
        clientPdfs.add(pdf);
        Path fehler = skript.resolve(".fehler");
        ProcessBuilder aufruf = new ProcessBuilder("python3", "-c", python, datei.toString(), metadaten)
                .redirectError(fehler.toFile());
        Map<String, String> umgebung = aufruf.environment();
        umgebung.put("PYTHONPATH", TOOLS.toString());
        umgebung.put("PYTHONDONTWRITEBYTECODE", "1");
        umgebung.put("ARCHIV_URL", url);
        umgebung.put("ARCHIV_TOKEN_DATEI", tokenDatei.toString());
        umgebung.put("NO_PROXY", "localhost,127.0.0.1");
        umgebung.put("no_proxy", "localhost,127.0.0.1");
        Process prozess = aufruf.start();
        String ausgabe = new String(prozess.getInputStream().readAllBytes(), StandardCharsets.UTF_8).strip();
        assertThat(prozess.waitFor(60, TimeUnit.SECONDS)).as("Python-Client beendet").isTrue();
        assertThat(prozess.exitValue()).as("Exit-Code des Python-Clients: " + Files.readString(fehler)).isZero();
        String[] teile = ausgabe.split(" ", 2);
        clientZustand = teile[0];
        clientId = teile.length > 1 ? teile[1].strip() : "";
    }

    private void nachlaufEintrag(String name, String metadaten) throws Exception {
        if (skript == null) {
            skript = Files.createTempDirectory("generator-nachlauf");
        }
        Path ordner = skript.resolve("rechnung-gen");
        Files.createDirectories(ordner);
        Path pdfDatei = ordner.resolve(name + ".pdf");
        Files.write(pdfDatei, pdf(name));
        clientPdfs.add(name);
        ObjectMapper mapper = new ObjectMapper();
        JsonNode jsonMetadaten = mapper.readTree(metadaten);
        Files.writeString(ordner.resolve(name + ".json"),
                mapper.writeValueAsString(Map.of("pdf", pdfDatei.getFileName().toString(),
                        "metadaten", jsonMetadaten)), StandardCharsets.UTF_8);
    }

    private void nachlaufAufrufen(boolean trocken, String apiToken, boolean mitQuelllauf) throws Exception {
        Path tokenDatei = skript.resolve(trocken ? ".token-import" : ".token");
        if (!Files.exists(tokenDatei)) {
            Files.createFile(tokenDatei,
                    PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")));
        }
        Files.writeString(tokenDatei, apiToken, StandardCharsets.UTF_8);
        Path fehler = skript.resolve(".fehler-nachlauf");
        List<String> befehl = new ArrayList<>(List.of("python3", TOOLS.resolve("archiv_client.py").toString(),
                "nachlauf", "--rechnungen", skript.resolve("rechnung-gen").toString()));
        if (trocken) {
            befehl.add("--trocken");
        }
        if (mitQuelllauf) {
            befehl.add("--quelllauf");
            befehl.add(generatorLauf.toString());
        }
        ProcessBuilder aufruf = new ProcessBuilder(befehl).redirectError(fehler.toFile());
        Map<String, String> umgebung = aufruf.environment();
        umgebung.put("PYTHONPATH", TOOLS.toString());
        umgebung.put("PYTHONDONTWRITEBYTECODE", "1");
        umgebung.put("ARCHIV_URL", "http://localhost:" + RestAssured.port);
        umgebung.put("ARCHIV_TOKEN_DATEI", tokenDatei.toString());
        umgebung.put("NO_PROXY", "localhost,127.0.0.1");
        umgebung.put("no_proxy", "localhost,127.0.0.1");
        Process prozess = aufruf.start();
        String ausgabe = new String(prozess.getInputStream().readAllBytes(), StandardCharsets.UTF_8).strip();
        assertThat(prozess.waitFor(60, TimeUnit.SECONDS)).as("Python-Nachlauf beendet").isTrue();
        assertThat(prozess.exitValue()).as("Exit-Code des Python-Nachlaufs: " + Files.readString(fehler)
                + ", Ausgabe: " + ausgabe).isZero();
        nachlaufAntwort = new ObjectMapper().readTree(ausgabe);
    }

    private byte[] pdf(String pdf) {
        return pdfs.computeIfAbsent(pdf, n -> OcrTestdateien.textPdf("Synthetischer Generator-Beleg " + n,
                "Kennung " + UUID.randomUUID()));
    }

    private Response senden(RequestSpecification anfrage, String pdf, String metadaten) {
        byte[] inhalt = pdf(pdf);
        return anfrage.multiPart("datei", pdf + ".pdf", inhalt, "application/pdf")
                .multiPart("metadaten", metadaten).when().post(PFAD);
    }

    private List<String> dokumenteZurPdf(String code, String pdf) throws Exception {
        String sha = VerarbeitungTestHilfe.sha256(pdfs.get(pdf));
        return abfragen("select dokument_id::text from " + schema(code) + ".dokument_datei where sha256 = ? "
                + "and rolle = 'ORIGINAL'", sha);
    }

    private void quelllaufAnlegen(String code, String quelle, UUID dokumentId, boolean quelleNeu,
                                  boolean hauptfassung) throws SQLException {
        String schema = schema(code);
        List<String> vorhandenerLauf = abfragen("select letzter_lauf::text from " + schema
                + ".quelle where code = ?", quelle);
        UUID vorherigerLauf = vorhandenerLauf.isEmpty() || vorhandenerLauf.getFirst() == null
                ? null : UUID.fromString(vorhandenerLauf.getFirst());
        if (quelleNeu) {
            ausfuehren("insert into " + schema + ".quelle (id, code, name, typ) values (?, ?, ?, 'DRIVE')",
                    UUID.randomUUID(), quelle, "Synthetische Quelle " + quelle);
        }
        UUID quelleId = UUID.fromString(abfragen("select id::text from " + schema
                + ".quelle where code = ?", quelle).getFirst());
        UUID laufId = UUID.randomUUID();
        ausfuehren("insert into " + schema + ".quelle_lauf "
                        + "(id, quelle_id, art, status, gefunden, neu, gestartet, beendet) "
                        + "values (?, ?, 'ECHT', 'FERTIG', 1, 1, clock_timestamp(), clock_timestamp())",
                laufId, quelleId);
        ausfuehren("update " + schema + ".dokument set quelle_lauf_id = ?, hauptfassung = ? where id = ?",
                laufId, hauptfassung, dokumentId);
        ausfuehren("update " + schema + ".quelle set letzter_lauf = ? where id = ?", laufId, quelleId);
        dublettenQuelllaeufe.add(new TestQuelllauf(code, quelle, laufId, vorherigerLauf, dokumentId, quelleNeu));
    }

    private int zaehlerFachlich(String mandantCode, String quelle, UUID laufId) {
        Response antwort = given().auth().oauth2(Testanmeldung.token("inhaber-" + mandantCode))
                .when().get("/api/v1/quellen/" + quelle + "/laeufe");
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(200);
        List<String> ids = antwort.jsonPath().getList("id", String.class);
        int index = ids.indexOf(laufId.toString());
        assertThat(index).as("Der vorbereitete Quelllauf ist im Register sichtbar").isNotNegative();
        return antwort.jsonPath().getInt("[" + index + "].zaehler.dubletteFachlich");
    }

    private Ort ort(String name) {
        Ort ort = dokumente.get(name);
        if (ort == null) {
            throw new IllegalArgumentException("Unbekanntes Generator-Dokument: " + name);
        }
        return ort;
    }

    private Map<String, Object> zeile(Ort ort, String spalten) throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(
                     "select " + spalten + " from " + schema(ort.mandant()) + ".dokument where id = ?")) {
            abfrage.setObject(1, ort.id());
            try (ResultSet z = abfrage.executeQuery()) {
                Map<String, Object> zeile = new HashMap<>();
                if (z.next()) {
                    for (int i = 1; i <= z.getMetaData().getColumnCount(); i++) {
                        zeile.put(z.getMetaData().getColumnLabel(i), z.getObject(i));
                    }
                }
                return zeile;
            }
        }
    }

    private List<String> abfragen(String sql, Object... werte) throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(sql)) {
            for (int i = 0; i < werte.length; i++) {
                abfrage.setObject(i + 1, werte[i]);
            }
            List<String> ergebnis = new ArrayList<>();
            try (ResultSet z = abfrage.executeQuery()) {
                while (z.next()) {
                    ergebnis.add(z.getString(1));
                }
            }
            return ergebnis;
        }
    }

    private void ausfuehren(String sql, Object... werte) throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement befehl = verbindung.prepareStatement(sql)) {
            for (int i = 0; i < werte.length; i++) {
                befehl.setObject(i + 1, werte[i]);
            }
            befehl.executeUpdate();
        }
    }

    private static String schema(String code) {
        return new MandantCode(code).schema();
    }
}
