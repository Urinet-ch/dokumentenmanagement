package ch.urinet.archiv.steuer.application;

import ch.urinet.archiv.ablage.TestAblage;
import ch.urinet.archiv.ablage.domain.Pruefsumme;
import ch.urinet.archiv.dokument.Testdokumente;
import ch.urinet.archiv.dokumentart.domain.Vertraulichkeit;
import ch.urinet.archiv.gemeinsam.Testanmeldung;
import ch.urinet.archiv.konfiguration.adapter.out.configuration.SteuerkategorienAbfrageKonfiguration;
import ch.urinet.archiv.konfiguration.application.KonfigurationCache;
import ch.urinet.archiv.mandant.application.MandantKontext;
import ch.urinet.archiv.mandant.application.MandantProvisionierung;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.protokoll.domain.IpAdresse;
import ch.urinet.archiv.protokoll.domain.ProtokollAktion;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.steuer.domain.SteuerMappeGrenzen;
import ch.urinet.archiv.steuer.domain.SteuerBereich;
import ch.urinet.archiv.steuer.domain.SteuerKategorie;
import ch.urinet.archiv.verarbeitung.application.AuftragArbeiter;
import ch.urinet.archiv.verarbeitung.application.AuftragHandler;
import ch.urinet.archiv.verarbeitung.application.AuftragHandlerVerzeichnis;
import ch.urinet.archiv.verarbeitung.application.AuftragSchlange;
import ch.urinet.archiv.verarbeitung.domain.AuftragTyp;
import io.agroal.api.AgroalDataSource;
import io.quarkus.arc.ClientProxy;
import io.quarkus.test.junit.QuarkusMock;
import io.cucumber.datatable.DataTable;
import io.cucumber.java.After;
import io.cucumber.java.Before;
import io.cucumber.java.de.Angenommen;
import io.cucumber.java.de.Dann;
import io.cucumber.java.de.Und;
import io.cucumber.java.de.Wenn;
import io.restassured.response.Response;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.text.PDFTextStripper;
import org.eclipse.microprofile.config.Config;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.junit.jupiter.api.function.Executable;

import java.io.ByteArrayOutputStream;
import java.io.OutputStream;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertAll;

/** Ende-zu-Ende-Szenarien der asynchronen Mappe mit synthetischen PDF-Dateien. */
public class SteuerMappeSchritte {
    private static final String MANDANT = "urinet";
    private static final String MAPPE_WIEDERHOLUNGS_ENDPUNKT = "POST /api/v1/steuerjahre/{jahr}/mappen";
    private static final String MARKIERUNGS_WIEDERHOLUNGS_ENDPUNKT =
            "POST /api/v1/dokumente/{id}/steuer-markierungen";

    private record Wiederholungsschluessel(String mandant, String benutzer, String endpunkt, UUID schluessel) { }
    private record MappeEintrag(String mandant, UUID id) { }
    private record Problem(String type, String title, String detail, String fehlercode) { }

    @Inject
    Instance<AgroalDataSource> datenbank;

    @Inject
    AuftragSchlange auftraege;

    @Inject
    Instance<AuftragHandler> handler;

    @Inject
    Config config;

    @Inject
    MandantKontext mandanten;

    @Inject
    MandantProvisionierung provisionierung;

    @Inject
    SteuerMappeProtokoll mappeProtokoll;

    @Inject
    SteuerkategorienAbfrageKonfiguration kategorien;

    @Inject
    KonfigurationCache konfigurationCache;

    @ConfigProperty(name = "archiv.entwicklung.mailpit-port")
    Optional<Integer> mailpitPort;

    private final Map<String, UUID> dokumente = new HashMap<>();
    private final Map<UUID, Integer> dokumentjahre = new HashMap<>();
    private final List<UUID> markierungen = new ArrayList<>();
    private final List<MappeEintrag> mappen = new ArrayList<>();
    private final List<Wiederholungsschluessel> wiederholungsSchluessel = new ArrayList<>();
    private int steuerjahr;
    private boolean jahresfreigabeAktiv;
    private Integer weiteresFreigabejahr;
    private boolean weitereJahresfreigabeAktiv;
    private Integer privateKonfigurationsversion;
    private UUID mappeId;
    private UUID mappeVergleichId;
    private String letzterMappeMandant;
    private UUID markierungsDokument;
    private UUID weiteresMarkierungsDokument;
    private UUID ersteWiederholungsMarkierung;
    private String markierungsSchluessel;
    private String letzterMappeSchluessel;
    private List<Response> markierungsAntworten = List.of();
    private Long andererAuftrag;
    private Response antwort;
    private List<Response> treuhaenderMappeAntworten = List.of();
    private long verweigerungenVorher;
    private SteuerMappeGrenzen.Ueberschritten grenzfehler;
    private SteuerMappeProtokoll originalesProtokoll;
    private SteuerkategorienAbfrageKonfiguration originaleKategorien;

    @Before("@infra-steuermappe-testsetup")
    public void vorbereiten() throws SQLException {
        dokumente.clear();
        dokumentjahre.clear();
        markierungen.clear();
        mappen.clear();
        wiederholungsSchluessel.clear();
        steuerjahr = 0;
        jahresfreigabeAktiv = false;
        weiteresFreigabejahr = null;
        weitereJahresfreigabeAktiv = false;
        privateKonfigurationsversion = null;
        mappeId = null;
        mappeVergleichId = null;
        letzterMappeMandant = MANDANT;
        markierungsDokument = null;
        weiteresMarkierungsDokument = null;
        ersteWiederholungsMarkierung = null;
        markierungsSchluessel = null;
        letzterMappeSchluessel = null;
        markierungsAntworten = List.of();
        andererAuftrag = null;
        antwort = null;
        treuhaenderMappeAntworten = List.of();
        verweigerungenVorher = 0;
        grenzfehler = null;
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(
                     "select 1 from public.mandant where code = ?")) {
            for (String code : List.of(MANDANT, "vhf-gsk")) {
                abfrage.setString(1, code);
                try (var treffer = abfrage.executeQuery()) {
                    if (!treffer.next()) {
                        provisionierung.anlegen(code, null, null);
                    }
                }
            }
        }
    }

    @Angenommen("der Inhaber hat dem Treuhänder das isolierte Steuerjahr freigegeben")
    public void treuhaenderJahresfreigabeErteilen() {
        jahresfreigabeErteilen();
    }

    @Angenommen("der Inhaber hat die Jahresfreigabe für das isolierte Steuerjahr widerrufen")
    public void treuhaenderJahresfreigabeWiderrufen() {
        jahresfreigabeErteilen();
        given().auth().oauth2(Testanmeldung.token("inhaber-urinet"))
                .when().post("/api/v1/steuer/jahresfreigaben/" + steuerjahr + "/"
                        + Testanmeldung.sub("treuhaender-urinet") + "/widerrufen")
                .then().statusCode(204);
        jahresfreigabeAktiv = false;
    }

    @Wenn("der Treuhänder die Mappe mit A34 für das isolierte Steuerjahr nutzt")
    public void treuhaenderMappeFreigegeben() throws SQLException {
        verweigerungenVorher = a34Verweigerungen();
        String token = Testanmeldung.token("treuhaender-urinet");
        Response anforderung = given().auth().oauth2(token)
                .when().post("/api/v1/steuerjahre/" + steuerjahr + "/mappen");
        mappeMerken(MANDANT, anforderung);
        int anderesJahr = steuerjahr < 9999 ? steuerjahr + 1 : steuerjahr - 1;
        treuhaenderMappeAntworten = List.of(anforderung,
                given().auth().oauth2(token).when().get("/api/v1/steuerjahre/" + steuerjahr + "/mappen/" + mappeId),
                given().auth().oauth2(token).when().get("/api/v1/steuer-mappen/" + mappeId),
                given().auth().oauth2(token).when().get(downloadPfad(mappeId, steuerjahr)),
                given().auth().oauth2(token).when().post("/api/v1/steuerjahre/" + anderesJahr + "/mappen"));
    }

    @Dann("ist die Mappe nur für das freigegebene Jahr erreichbar")
    public void mappeNurFreigegebenesJahr() throws SQLException {
        assertThat(treuhaenderMappeAntworten).hasSize(5);
        assertThat(treuhaenderMappeAntworten.get(0).statusCode()).isEqualTo(202);
        assertThat(treuhaenderMappeAntworten.get(1).statusCode()).isEqualTo(200);
        assertThat(treuhaenderMappeAntworten.get(2).statusCode()).isEqualTo(200);
        assertThat(treuhaenderMappeAntworten.get(3).statusCode()).isEqualTo(200);
        assertThat(treuhaenderMappeAntworten.get(3).getContentType()).contains("application/pdf");
        Response anderesJahr = treuhaenderMappeAntworten.get(4);
        assertThat(anderesJahr.statusCode()).isEqualTo(403);
        assertThat(anderesJahr.asString()).doesNotContain(mappeId.toString(), "Synthetischer Partner",
                "Synthetische Kategorie", "1.00");
        assertThat(a34Verweigerungen() - verweigerungenVorher).isEqualTo(1);
    }

    @Wenn("der Treuhänder ohne gültige Jahresfreigabe die Mappe anfordert und abfragt")
    public void treuhaenderMappeOhneFreigabe() throws SQLException {
        verweigerungenVorher = a34Verweigerungen();
        String token = Testanmeldung.token("treuhaender-urinet");
        String pfad = "/api/v1/steuerjahre/" + steuerjahr + "/mappen";
        treuhaenderMappeAntworten = List.of(
                given().auth().oauth2(token).when().post(pfad),
                given().auth().oauth2(token).when().get(pfad + "/" + mappeId),
                given().auth().oauth2(token).when().get("/api/v1/steuer-mappen/" + mappeId),
                given().auth().oauth2(token).when().get(downloadPfad(mappeId, steuerjahr)));
    }

    @Dann("werden alle Mappe-Zugriffe mit VERWEIGERT abgewiesen")
    public void mappeZugriffeVerweigert() throws SQLException {
        assertThat(treuhaenderMappeAntworten).hasSize(4);
        assertThat(treuhaenderMappeAntworten.stream().map(Response::statusCode)).containsExactly(403, 404, 404, 404);
        treuhaenderMappeAntworten.forEach(antwort -> {
            assertThat(antwort.asString()).doesNotContain(mappeId.toString(), "Synthetischer Partner",
                    "Synthetische Kategorie", "1.00");
        });
        assertThat(a34Verweigerungen() - verweigerungenVorher).isEqualTo(treuhaenderMappeAntworten.size());
        Response unbekannt = given().auth().oauth2(Testanmeldung.token("treuhaender-urinet"))
                .when().get("/api/v1/steuer-mappen/" + UUID.randomUUID());
        assertNichtGefundenWieUnbekannt(treuhaenderMappeAntworten.get(2), unbekannt, mappeId);
        UUID unbekannteId = UUID.randomUUID();
        Response unbekannterStatus = status("treuhaender-urinet", unbekannteId, steuerjahr);
        Response unbekannterDownload = given().auth().oauth2(Testanmeldung.token("treuhaender-urinet"))
                .when().get(downloadPfad(unbekannteId, steuerjahr));
        assertNichtGefundenWieUnbekannt(treuhaenderMappeAntworten.get(1), unbekannterStatus, mappeId);
        assertNichtGefundenWieUnbekannt(treuhaenderMappeAntworten.get(3), unbekannterDownload, mappeId);
    }

    private void jahresfreigabeErteilen() {
        jahresfreigabeErteilen(steuerjahr);
        jahresfreigabeAktiv = true;
    }

    private void jahresfreigabeErteilen(int jahr) {
        given().auth().oauth2(Testanmeldung.token("inhaber-urinet"))
                .contentType(io.restassured.http.ContentType.JSON)
                .body(Map.of("jahr", jahr, "treuhaenderId", Testanmeldung.sub("treuhaender-urinet")))
                .when().post("/api/v1/steuer/jahresfreigaben").then().statusCode(204);
    }

    private void jahresfreigabeWiderrufen(int jahr) {
        given().auth().oauth2(Testanmeldung.token("inhaber-urinet"))
                .when().post("/api/v1/steuer/jahresfreigaben/" + jahr + "/"
                        + Testanmeldung.sub("treuhaender-urinet") + "/widerrufen").then().statusCode(204);
    }

    private long a34Verweigerungen() throws SQLException {
        return a34Verweigerungen(MANDANT, "treuhaender-urinet");
    }

    private long a34Verweigerungen(String mandant, String benutzer) throws SQLException {
        String schema = new MandantCode(mandant).schema();
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(
                     "select count(*) from " + schema + ".zugriff_protokoll "
                             + "where benutzer = ? and aktion = 'VERWEIGERT' and details->>'grund' = 'A34'")) {
            abfrage.setString(1, Testanmeldung.sub(benutzer));
            try (var ergebnis = abfrage.executeQuery()) {
                assertThat(ergebnis.next()).isTrue();
                return ergebnis.getLong(1);
            }
        }
    }

    @Before("@infra-steuermappe-freigabe-test")
    public void steuerfunktionAktivieren() {
        originaleKategorien = ClientProxy.unwrap(kategorien);
        QuarkusMock.installMockForType(new SteuerkategorienAbfrageKonfiguration(null) {
            @Override
            public boolean steuerfunktionAktiv() {
                return true;
            }

            @Override
            public Optional<SteuerKategorie> aktiveKategorie(String code) {
                return "WIEDERHOLUNG_TEST".equals(code)
                        ? Optional.of(new SteuerKategorie(code, "Wiederholungsprobe", SteuerBereich.PRIVAT,
                                "synthetic-v1"))
                        : Optional.empty();
            }

            @Override
            public Optional<Vertraulichkeit> mindestVertraulichkeit(String code) {
                return Set.of("A", "A1", "B", "C", "D", "FREMD", "PERSONAL_TEST", "Z").contains(code)
                        ? Optional.of(Vertraulichkeit.NORMAL) : Optional.empty();
            }
        }, SteuerkategorienAbfrageKonfiguration.class);
    }

    @Angenommen("zwei freie Dokumente für Markierungs-Wiederholungen liegen vor")
    public void markierungsDokumenteAnlegen() throws Exception {
        steuerjahr = freiesSteuerjahr();
        markierungsDokument = dokumentAnlegen("wiederholung-markierung-eins", "ARCHIVIERT",
                LocalDate.of(steuerjahr, 3, 1), steuerjahr);
        weiteresMarkierungsDokument = dokumentAnlegen("wiederholung-markierung-zwei", "ARCHIVIERT",
                LocalDate.of(steuerjahr, 3, 2), steuerjahr);
    }

    @Wenn("«{word}» die Markierung am ersten Dokument zweimal mit Idempotency-Key «{}» anlegt")
    public void markierungZweimal(String benutzer, String schluessel) {
        markierungsSchluessel = schluessel;
        merkeSchluessel(MANDANT, benutzer, MARKIERUNGS_WIEDERHOLUNGS_ENDPUNKT, schluessel);
        Response erste = markierungAnfordern(benutzer, markierungsDokument, schluessel, "12.34");
        markierungMerken(erste);
        ersteWiederholungsMarkierung = UUID.fromString(erste.jsonPath().getString("id"));
        Response zweite = markierungAnfordern(benutzer, markierungsDokument, schluessel, "12.34");
        markierungMerken(zweite);
        markierungsAntworten = List.of(erste, zweite);
    }

    @Wenn("«{word}» die Markierung am ersten Dokument zweimal gleichzeitig mit Idempotency-Key «{}» anlegt")
    public void markierungGleichzeitig(String benutzer, String schluessel) throws Exception {
        markierungsSchluessel = schluessel;
        merkeSchluessel(MANDANT, benutzer, MARKIERUNGS_WIEDERHOLUNGS_ENDPUNKT, schluessel);
        CountDownLatch start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            CompletableFuture<Response> erste = CompletableFuture.supplyAsync(
                    () -> markierungNachStart(start, benutzer, schluessel), pool);
            CompletableFuture<Response> zweite = CompletableFuture.supplyAsync(
                    () -> markierungNachStart(start, benutzer, schluessel), pool);
            start.countDown();
            Response ersteAntwort = erste.get(30, TimeUnit.SECONDS);
            Response zweiteAntwort = zweite.get(30, TimeUnit.SECONDS);
            markierungMerken(ersteAntwort);
            markierungMerken(zweiteAntwort);
            markierungsAntworten = List.of(ersteAntwort, zweiteAntwort);
            ersteWiederholungsMarkierung = UUID.fromString(ersteAntwort.jsonPath().getString("id"));
        }
    }

    @Dann("liefern beide Markierungsanfragen dieselbe ID und es gibt genau eine Markierung")
    public void markierungWiederholt() throws SQLException {
        assertThat(markierungsAntworten).hasSize(2).allSatisfy(r -> assertThat(r.statusCode()).isEqualTo(201));
        assertThat(markierungsAntworten.get(0).jsonPath().getString("id"))
                .isEqualTo(markierungsAntworten.get(1).jsonPath().getString("id"));
        assertThat(anzahl("select count(*) from m_urinet.steuer_markierung where dokument_id = ?",
                markierungsDokument)).isEqualTo(1);
    }

    @Wenn("«{word}» dieselbe Markierung mit geändertem Inhalt und demselben Schlüssel anlegt")
    public void markierungGeaenderterInhalt(String benutzer) {
        markierungsAntworten = List.of(markierungAnfordern(benutzer, markierungsDokument, markierungsSchluessel,
                "13.34"));
    }

    @Wenn("«{word}» dieselbe Markierung am zweiten Dokument mit demselben Schlüssel anlegt")
    public void markierungAnderesDokument(String benutzer) {
        markierungsAntworten = List.of(markierungAnfordern(benutzer, weiteresMarkierungsDokument,
                markierungsSchluessel, "12.34"));
    }

    @Wenn("«{word}» eine Markierung am ersten Dokument mit Idempotency-Key «{}» anlegt")
    public void markierungMitUngueltigemSchluessel(String benutzer, String schluessel) {
        antwort = markierungAnfordern(benutzer, markierungsDokument, schluessel, "12.34");
    }

    @Dann("antwortet die Markierungsanfrage mit 409 und Fehlercode «{word}»")
    public void markierungKonflikt(String fehlercode) {
        assertThat(markierungsAntworten).singleElement().satisfies(r -> {
            assertThat(r.statusCode()).isEqualTo(409);
            assertThat(r.jsonPath().getString("fehlercode")).isEqualTo(fehlercode);
        });
    }

    @Wenn("«{word}» dieselbe Markierung mit einem neuen Idempotency-Key «{}» anlegt")
    public void markierungNeuerSchluessel(String benutzer, String schluessel) {
        markierungsSchluessel = schluessel;
        merkeSchluessel(MANDANT, benutzer, MARKIERUNGS_WIEDERHOLUNGS_ENDPUNKT, schluessel);
        Response antwort = markierungAnfordern(benutzer, markierungsDokument, schluessel, "12.34");
        markierungMerken(antwort);
        markierungsAntworten = List.of(antwort);
    }

    @Dann("entsteht eine zweite Markierung")
    public void zweiteMarkierung() throws SQLException {
        assertThat(markierungsAntworten).singleElement().satisfies(r -> assertThat(r.statusCode()).isEqualTo(201));
        assertThat(markierungsAntworten.getFirst().jsonPath().getString("id"))
                .isNotEqualTo(ersteWiederholungsMarkierung.toString());
        assertThat(anzahl("select count(*) from m_urinet.steuer_markierung where dokument_id = ?",
                markierungsDokument)).isEqualTo(2);
    }

    @Angenommen("ein freies Steuerjahr für Mappen-Wiederholungen liegt vor")
    public void mappeWiederholungsjahr() throws SQLException {
        steuerjahr = freiesSteuerjahr();
    }

    @Wenn("«{word}» eine Mappe ohne Idempotency-Key anfordert")
    public void mappeOhneSchluessel(String benutzer) {
        antwort = mappeAnfordern(benutzer, null);
    }

    @Wenn("«{word}» eine Mappe mit Idempotency-Key «{}» anfordert")
    public void mappeMitUngueltigemSchluessel(String benutzer, String schluessel) {
        antwort = mappeAnfordern(benutzer, schluessel);
    }

    @Wenn("«{word}» mit Idempotency-Key «{}» eine Mappe für dieses Jahr anfordert")
    public void mappeMitSchluessel(String benutzer, String schluessel) {
        merkeSchluessel(MANDANT, benutzer, MAPPE_WIEDERHOLUNGS_ENDPUNKT, schluessel);
        letzterMappeSchluessel = schluessel;
        letzterMappeMandant = MANDANT;
        antwort = mappeAnfordern(benutzer, schluessel);
    }

    @Wenn("«{word}» mit Idempotency-Key «{}» zweimal gleichzeitig eine Mappe für dieses Jahr anfordert")
    public void mappeGleichzeitig(String benutzer, String schluessel) throws Exception {
        merkeSchluessel(MANDANT, benutzer, MAPPE_WIEDERHOLUNGS_ENDPUNKT, schluessel);
        letzterMappeSchluessel = schluessel;
        CountDownLatch start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            List<CompletableFuture<Response>> laufend = List.of(1, 2).stream()
                    .map(i -> CompletableFuture.supplyAsync(() -> {
                        try {
                            assertThat(start.await(10, TimeUnit.SECONDS)).isTrue();
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                            throw new IllegalStateException("Parallele Mappenanfrage unterbrochen", e);
                        }
                        return mappeAnfordern(benutzer, schluessel);
                    }, pool)).toList();
            start.countDown();
            for (CompletableFuture<Response> anfrage : laufend) {
                antwort = anfrage.get(30, TimeUnit.SECONDS);
                mappeMerken(MANDANT, antwort);
                assertThat(antwort.statusCode()).isEqualTo(202);
                UUID id = UUID.fromString(antwort.jsonPath().getString("id"));
                assertThat(mappeId == null || mappeId.equals(id)).isTrue();
                mappeId = id;
            }
        }
    }

    @Wenn("«{word}» mit demselben Idempotency-Key erneut eine Mappe für dieses Jahr anfordert")
    public void mappeMitGleichemSchluesselErneut(String benutzer) {
        antwort = mappeAnfordern(benutzer, letzterMappeSchluessel);
    }

    @Wenn("«{word}» mit demselben Idempotency-Key eine Mappe für ein anderes Jahr anfordert")
    public void mappeAnderesJahr(String benutzer) {
        antwort = given().auth().oauth2(Testanmeldung.token(benutzer)).header("Idempotency-Key", letzterMappeSchluessel)
                .post("/api/v1/steuerjahre/" + (steuerjahr < 9999 ? steuerjahr + 1 : steuerjahr - 1) + "/mappen");
        mappeMerken(MANDANT, antwort);
    }

    @Dann("wird die Mappe mit Status {int} angelegt")
    public void mappeAngelegt(int status) {
        assertThat(antwort.statusCode()).isEqualTo(status);
        if (status == 202) {
            mappeId = UUID.fromString(antwort.jsonPath().getString("id"));
            mappeMerken(letzterMappeMandant, antwort);
        }
    }

    @Dann("antwortet die Mappenanfrage mit Status 409 und der Schlüssel bleibt ungespeichert")
    public void mappeKonfliktOhneSchluessel() throws SQLException {
        assertThat(antwort.statusCode()).isEqualTo(409);
        assertThat(wiederholungsEintragAnzahl(MANDANT, "inhaber-urinet", MAPPE_WIEDERHOLUNGS_ENDPUNKT,
                UUID.fromString(letzterMappeSchluessel))).isZero();
    }

    @Wenn("die offene Mappe für dieses Jahr fehlschlägt")
    public void offeneMappeFehlschlaegt() throws SQLException {
        mappeFehlschlagen(mappeId);
    }

    @Wenn("die angelegte Mappe fehlschlägt")
    public void angelegteMappeFehlschlaegt() throws SQLException {
        mappeFehlschlagen(mappeId);
    }

    @Wenn("die angelegte Mappe abgeschlossen ist")
    public void angelegteMappeAbschliessen() throws SQLException {
        assertThat(ausfuehren("update " + new MandantCode(MANDANT).schema()
                        + ".steuer_mappe set status = 'FERTIG', fertig = clock_timestamp(), "
                        + "gueltig_bis = clock_timestamp() + interval '1 day', s3_schluessel = 'synthetisch', "
                        + "s3_version = 'synthetisch', sha256 = repeat('a', 64), groesse = 0, fehlermeldung = null "
                        + "where id = ?", mappeId))
                .isEqualTo(1);
    }

    @Wenn("«{word}» dieselbe Mappe mit demselben Idempotency-Key wiederholt anfordert")
    public void mappeWiederholen(String benutzer) {
        UUID erwarteteId = mappeId;
        antwort = mappeAnfordern(benutzer, letzterMappeSchluessel);
        if (antwort.statusCode() == 202) {
            assertThat(antwort.jsonPath().getString("id")).isEqualTo(erwarteteId.toString());
        }
    }

    @Wenn("«{word}» im Mandanten «{word}» dieselbe Mappe mit Idempotency-Key «{}» anfordert")
    public void mappeMitGrenzueberschreitendemSchluessel(String benutzer, String mandant, String schluessel) {
        mappeVergleichId = mappeId;
        letzterMappeMandant = mandant;
        letzterMappeSchluessel = schluessel;
        merkeSchluessel(mandant, benutzer, MAPPE_WIEDERHOLUNGS_ENDPUNKT, schluessel);
        antwort = mappeAnfordern(benutzer, schluessel);
    }

    @Dann("erhält eine andere Person eine neue Mappe mit demselben Schlüssel")
    public void mappeAnderePerson() throws SQLException {
        neueMappeAnGrenzePruefen();
        assertThat(wiederholungsEintragAnzahl(MANDANT, "inhaber-urinet", MAPPE_WIEDERHOLUNGS_ENDPUNKT,
                UUID.fromString(letzterMappeSchluessel))).isEqualTo(1);
        assertThat(wiederholungsEintragAnzahl(MANDANT, "treuhaender-urinet", MAPPE_WIEDERHOLUNGS_ENDPUNKT,
                UUID.fromString(letzterMappeSchluessel))).isEqualTo(1);
    }

    @Dann("erhält ein anderer Mandant eine neue Mappe mit demselben Schlüssel")
    public void mappeAndererMandant() throws SQLException {
        neueMappeAnGrenzePruefen();
        assertThat(wiederholungsEintragAnzahl("vhf-gsk", "inhaber-vhf-gsk", MAPPE_WIEDERHOLUNGS_ENDPUNKT,
                UUID.fromString(letzterMappeSchluessel))).isEqualTo(1);
    }

    private void neueMappeAnGrenzePruefen() throws SQLException {
        assertThat(antwort.statusCode()).isEqualTo(202);
        UUID neueId = UUID.fromString(antwort.jsonPath().getString("id"));
        assertThat(neueId).isNotEqualTo(mappeVergleichId);
        mappeId = neueId;
        mappeMerken(letzterMappeMandant, antwort);
    }

    @Dann("bleibt die Mappe dieselbe und es gibt genau einen Mappenauftrag")
    public void mappeEinAuftrag() throws SQLException {
        assertThat(antwort.statusCode()).isEqualTo(202);
        assertThat(antwort.jsonPath().getString("id")).isEqualTo(mappeId.toString());
        assertThat(anzahl("select count(*) from public.auftrag where mandant = ? and typ = 'STEUER_MAPPE' "
                        + "and nutzlast->>'mappeId' = ?", MANDANT, mappeId.toString()))
                .isEqualTo(1);
    }

    @Angenommen("der Inhaber gibt dieses Jahr dem Treuhänder frei")
    public void treuhaenderWiederholungsfreigabe() {
        jahresfreigabeErteilen();
    }

    @Wenn("der Inhaber die Testfreigabe für diese Wiederholungsprobe widerruft")
    public void treuhaenderWiederholungsfreigabeWiderrufen() {
        jahresfreigabeWiderrufen(steuerjahr);
        jahresfreigabeAktiv = false;
    }

    @Dann("antwortet die Mappenanfrage mit Status 403")
    public void mappeNichtFreigegeben() {
        assertThat(antwort.statusCode()).isEqualTo(403);
    }

    @Dann("antwortet die Anfrage mit Status {int} und Fehlercode «{word}»")
    public void steuerAnfrageFehler(int status, String fehlercode) {
        assertThat(antwort.statusCode()).isEqualTo(status);
        assertThat(antwort.jsonPath().getString("fehlercode")).isEqualTo(fehlercode);
    }

    @After("@infra-steuermappe-freigabe-test")
    public void aufraeumen() {
        String schema = new MandantCode(MANDANT).schema();
        assertAll("Steuermappe zurücksetzen",
                () -> {
                    if (jahresfreigabeAktiv) {
                        jahresfreigabeWiderrufen(steuerjahr);
                        jahresfreigabeAktiv = false;
                    }
                },
                () -> {
                    if (weitereJahresfreigabeAktiv) {
                        jahresfreigabeWiderrufen(weiteresFreigabejahr);
                        weitereJahresfreigabeAktiv = false;
                    }
                },
                () -> {
                    if (originalesProtokoll != null) {
                        QuarkusMock.installMockForType(originalesProtokoll, SteuerMappeProtokoll.class);
                        originalesProtokoll = null;
                    }
                },
                () -> {
                    if (originaleKategorien != null) {
                        QuarkusMock.installMockForType(originaleKategorien, SteuerkategorienAbfrageKonfiguration.class);
                        originaleKategorien = null;
                    }
                },
                () -> assertAll("Mappen entfernen", mappen.stream()
                        .<Executable>map(mappe -> () ->
                                assertAll("Mappe entfernen",
                                        () -> ausfuehren("delete from public.auftrag where typ = 'STEUER_MAPPE'"
                                                + " and nutzlast->>'mappeId' = ?", mappe.id().toString()),
                                        () -> ausfuehren("delete from "
                                                        + new MandantCode(mappe.mandant()).schema()
                                                        + ".steuer_mappe where id = ?", mappe.id()),
                                        () -> TestAblage.loeschen(mappe.mandant(),
                                                "steuer-mappen/" + mappe.id() + ".pdf", k -> true)))),
                () -> assertAll("Wiederholungsschlüssel entfernen", wiederholungsSchluessel.stream()
                        .<Executable>map(eintrag -> () -> ausfuehren("delete from "
                                        + new MandantCode(eintrag.mandant()).schema()
                                        + ".wiederholungs_schutz where person = ? and endpunkt = ? and schluessel = ?",
                                Testanmeldung.sub(eintrag.benutzer()), eintrag.endpunkt(), eintrag.schluessel()))),
                () -> {
                    if (andererAuftrag != null) {
                        ausfuehren("delete from public.auftrag where id = ?", andererAuftrag);
                    }
                },
                () -> { if (!dokumente.isEmpty()) markierungenEntfernen(schema); },
                () -> assertAll("Archivdateien entfernen", dokumente.values().stream()
                        .<Executable>map(id -> () ->
                                TestAblage.loeschen(MANDANT, "archiv/" + dokumentjahre.get(id) + "/" + id + "/",
                                        k -> true))),
                () -> {
                    if (!dokumente.isEmpty()) {
                        Testdokumente.loeschen(datenbank.get(), MANDANT, dokumente.values());
                    }
                },
                () -> {
                    if (privateKonfigurationsversion != null) {
                        try (Connection verbindung = datenbank.get().getConnection()) {
                            verbindung.setAutoCommit(false);
                            try (Statement befehl = verbindung.createStatement();
                                 PreparedStatement loeschen = verbindung.prepareStatement(
                                         "delete from m_urinet.konfiguration_version where version = ?")) {
                                befehl.execute("set local session_replication_role = replica");
                                loeschen.setInt(1, privateKonfigurationsversion);
                                assertThat(loeschen.executeUpdate()).isEqualTo(1);
                                verbindung.commit();
                            } catch (SQLException e) {
                                verbindung.rollback();
                                throw e;
                            }
                        } finally {
                            konfigurationCache.invalidieren(new MandantCode(MANDANT));
                        }
                    }
                });
    }

    private void markierungenEntfernen(String schema) throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection()) {
            verbindung.setAutoCommit(false);
            try (Statement befehl = verbindung.createStatement()) {
                befehl.execute("set local session_replication_role = replica");
                try (PreparedStatement loeschen = verbindung.prepareStatement(
                        "delete from " + schema + ".steuer_markierung_version where markierung_id = any (?)")) {
                    loeschen.setArray(1, verbindung.createArrayOf("uuid", markierungen.toArray()));
                    loeschen.executeUpdate();
                }
                try (PreparedStatement loeschen = verbindung.prepareStatement(
                        "delete from " + schema + ".steuer_markierung where id = any (?)")) {
                    loeschen.setArray(1, verbindung.createArrayOf("uuid", markierungen.toArray()));
                    loeschen.executeUpdate();
                }
                verbindung.commit();
            } catch (SQLException e) {
                verbindung.rollback();
                throw e;
            }
        }
    }

    @Angenommen("ein anderer bestätigter Beleg für {int} existiert")
    public void fremderBeleg(int jahr) throws Exception {
        UUID id = dokumentAnlegen("anderer-beleg", "ARCHIVIERT", LocalDate.of(jahr, 1, 1), jahr);
        markierungAnlegen(id, "FREMD", "Andere Kategorie", new java.math.BigDecimal("9.00"), "BESTAETIGT", jahr);
    }

    @Angenommen("folgende synthetische Belege sind vorhanden:")
    public void belegeAnlegen(DataTable tabelle) throws Exception {
        steuerjahr = freiesSteuerjahr();
        for (Map<String, String> zeile : tabelle.asMaps()) {
            String name = zeile.get("dokument");
            UUID dokumentId = dokumente.get(name);
            if (dokumentId == null) {
                dokumentId = dokumentAnlegen(name, zeile.get("dokumentstatus"),
                        LocalDate.parse(zeile.get("datum")), steuerjahr);
            }
            String versatz = zeile.get("steuerjahrversatz");
            int markierungsjahr = steuerjahr + (versatz == null || versatz.isBlank() ? 0
                    : Integer.parseInt(versatz));
            markierungAnlegen(dokumentId, zeile.get("code"), zeile.get("kategorie"),
                    new java.math.BigDecimal(zeile.get("betrag")), zeile.get("markierungsstatus"), markierungsjahr);
        }
    }

    @Angenommen("ein bestätigtes PERSONAL-Dokument mit Steuermarkierung liegt vor")
    public void personalDokumentAnlegen() throws Exception {
        steuerjahr = freiesSteuerjahr();
        UUID dokumentId = dokumentAnlegen("personal-map-pe", "ARCHIVIERT", LocalDate.of(steuerjahr, 3, 1),
                steuerjahr, "PERSONAL", Testanmeldung.sub("mitarbeiter-urinet"));
        markierungAnlegen(dokumentId, "PERSONAL_TEST", "Persönliche synthetische Kategorie",
                new java.math.BigDecimal("7.00"), "BESTAETIGT", steuerjahr);
    }

    @Angenommen("eine fertige PDF-Mappe für das isolierte Testjahr existiert")
    public void fertigeMappe() throws Exception {
        steuerjahr = freiesSteuerjahr();
        UUID dokumentId = dokumentAnlegen("synthetische-map-pe", "ARCHIVIERT",
                LocalDate.of(steuerjahr, 3, 1), steuerjahr);
        markierungAnlegen(dokumentId, "A", "Synthetische Kategorie", new java.math.BigDecimal("1.00"),
                "BESTAETIGT", steuerjahr);
        mappeAnfordernUndVerarbeiten(steuerjahr);
    }

    @Und("die Bestätigung eines Dokuments der fertigen Mappe wird zurückgesetzt")
    public void mappeQuelleBestaetigungZuruecksetzen() throws SQLException {
        UUID dokumentId = dokumente.get("synthetische-map-pe");
        assertThat(ausfuehren("update m_urinet.dokument set bestaetigt = null, version = version + 1 where id = ?",
                dokumentId)).isEqualTo(1);
        markierungZuruecksetzen();
    }

    @Und("die Steuermarkierung der fertigen Mappe wird geändert und abgelehnt")
    public void mappeMarkierungAendernUndAblehnen() throws SQLException {
        UUID markierungId = markierungen.getFirst();
        int geaendert = ausfuehren("""
                insert into m_urinet.steuer_markierung_version
                    (markierung_id, version, steuerjahr, kategorie_code, kategorie_name, kategorie_bereich,
                     status, status_vorher, betrag_uebernommen, waehrung, betrag_quelle, teilbetrag,
                     begruendung, konfigurationsversion, geaendert_von, zeit_utc)
                select markierung_id, version + 1, steuerjahr, kategorie_code, 'Geänderte synthetische Kategorie',
                       kategorie_bereich, status, status, 2.00, waehrung, betrag_quelle, teilbetrag,
                       begruendung, konfigurationsversion, 'inhaber-urinet', clock_timestamp()
                from m_urinet.steuer_markierung_version
                where markierung_id = ?
                order by version desc
                limit 1
                """, markierungId);
        assertThat(geaendert).isEqualTo(1);
        int abgelehnt = ausfuehren("""
                insert into m_urinet.steuer_markierung_version
                    (markierung_id, version, steuerjahr, kategorie_code, kategorie_name, kategorie_bereich,
                     status, status_vorher, betrag_uebernommen, waehrung, betrag_quelle, teilbetrag,
                     begruendung, konfigurationsversion, geaendert_von, zeit_utc)
                select markierung_id, version + 1, steuerjahr, kategorie_code, kategorie_name, kategorie_bereich,
                       'ABGELEHNT', status, betrag_uebernommen, waehrung, betrag_quelle, teilbetrag,
                       begruendung, konfigurationsversion, 'inhaber-urinet', clock_timestamp()
                from m_urinet.steuer_markierung_version
                where markierung_id = ?
                order by version desc
                limit 1
                """, markierungId);
        assertThat(abgelehnt).isEqualTo(1);
    }

    private void markierungZuruecksetzen() throws SQLException {
        UUID markierungId = markierungen.getFirst();
        int angehaengt = ausfuehren("""
                insert into m_urinet.steuer_markierung_version
                    (markierung_id, version, steuerjahr, kategorie_code, kategorie_name, kategorie_bereich,
                     status, status_vorher, betrag_uebernommen, waehrung, betrag_quelle, teilbetrag,
                     begruendung, konfigurationsversion, geaendert_von, zeit_utc)
                select markierung_id, version + 1, steuerjahr, kategorie_code, kategorie_name, kategorie_bereich,
                       'VORGESCHLAGEN', status, betrag_uebernommen, waehrung, betrag_quelle, teilbetrag,
                       begruendung, konfigurationsversion, 'inhaber-urinet', clock_timestamp()
                from m_urinet.steuer_markierung_version
                where markierung_id = ?
                order by version desc
                limit 1
                """, markierungId);
        assertThat(angehaengt).isEqualTo(1);
    }

    @Angenommen("der Mandant ist für die Mappenprüfung privat konfiguriert")
    public void privatKonfigurieren() throws SQLException {
        String sql = """
                with aktuell as (
                    select quelle, inhalt from m_urinet.konfiguration_version order by version desc limit 1
                ), geaendert as (
                    select quelle, jsonb_set(inhalt, '{steuer,mandantenart}', '"PRIVAT"'::jsonb, true) as inhalt
                    from aktuell
                )
                insert into m_urinet.konfiguration_version (version, wer, grund, quelle, inhalt, sha256)
                select (select max(version) + 1 from m_urinet.konfiguration_version), 'synthetischer-test',
                       'Mappen-Sichtprüfung', quelle, inhalt,
                       encode(sha256(convert_to(inhalt::text, 'UTF8')), 'hex')
                from geaendert returning version
                """;
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(sql);
             var ergebnis = abfrage.executeQuery()) {
            assertThat(ergebnis.next()).isTrue();
            privateKonfigurationsversion = ergebnis.getInt(1);
        }
        konfigurationCache.invalidieren(new MandantCode(MANDANT));
    }

    @Und("die bestätigte Mappenquelle ist nur noch einem anderen freigegebenen Jahr zugeordnet")
    public void quelleAnderemJahrZuordnen() throws SQLException {
        weiteresFreigabejahr = freiesSteuerjahr();
        markierungZuruecksetzen();
        markierungAnlegen(dokumente.get("synthetische-map-pe"), "A", "Synthetische Kategorie",
                java.math.BigDecimal.ONE, "BESTAETIGT", weiteresFreigabejahr);
        jahresfreigabeErteilen();
        jahresfreigabeErteilen(weiteresFreigabejahr);
        weitereJahresfreigabeAktiv = true;
    }

    @Und("der Treuhänder kann Status und Download der fertigen Mappe nutzen")
    public void treuhaenderKannMappeNutzen() {
        assertThat(status("treuhaender-urinet", mappeId, steuerjahr).statusCode()).isEqualTo(200);
        assertThat(given().auth().oauth2(Testanmeldung.token("treuhaender-urinet"))
                .when().get("/api/v1/steuer-mappen/" + mappeId).statusCode()).isEqualTo(200);
        assertThat(given().auth().oauth2(Testanmeldung.token("treuhaender-urinet"))
                .when().get(downloadPfad(mappeId, steuerjahr)).statusCode()).isEqualTo(200);
    }

    @Wenn("der Inhaber die Freigabe des anderen Jahres widerruft")
    public void anderesJahrWiderrufen() {
        jahresfreigabeWiderrufen(weiteresFreigabejahr);
        weitereJahresfreigabeAktiv = false;
    }

    @Angenommen("ein anderer Testauftrag wartet in der Auftragsschlange")
    public void andererAuftragWartet() throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement befehl = verbindung.prepareStatement(
                     "insert into public.auftrag (mandant, typ, nutzlast) "
                             + "values (?, 'TEST_HAENGT', '{}'::jsonb) returning id")) {
            befehl.setString(1, MANDANT);
            try (var ergebnis = befehl.executeQuery()) {
                assertThat(ergebnis.next()).isTrue();
                andererAuftrag = ergebnis.getLong(1);
            }
        }
    }

    @Dann("ist der andere Testauftrag unverändert offen")
    public void andererAuftragUnveraendert() throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement befehl = verbindung.prepareStatement(
                     "select status, versuche from public.auftrag where id = ?")) {
            befehl.setLong(1, andererAuftrag);
            try (var ergebnis = befehl.executeQuery()) {
                assertThat(ergebnis.next()).isTrue();
                assertThat(ergebnis.getString("status")).isEqualTo("OFFEN");
                assertThat(ergebnis.getInt("versuche")).isZero();
            }
        }
    }

    @Wenn("der Inhaber die PDF-Mappe für das isolierte Testjahr anfordert und der Worker sie verarbeitet")
    public void mappeAnfordern() throws Exception {
        mappeAnfordernUndVerarbeiten(steuerjahr);
    }

    @Und("die Mappe gehört trotz fremdem Header zum Mandanten des Tokens")
    public void mappeMandantAusToken() throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(
                     "select exists(select 1 from m_urinet.steuer_mappe where id = ?), "
                             + "exists(select 1 from m_vhf_gsk.steuer_mappe where id = ?)")) {
            abfrage.setObject(1, mappeId);
            abfrage.setObject(2, mappeId);
            try (var ergebnis = abfrage.executeQuery()) {
                assertThat(ergebnis.next()).isTrue();
                assertThat(ergebnis.getBoolean(1)).isTrue();
                assertThat(ergebnis.getBoolean(2)).isFalse();
            }
        }
    }

    @Dann("enthält die fertige Mappe {int} Dokumente und {int} Seiten")
    public void fertigeMappeInhalt(int dokumenteErwartet, int seitenErwartet) throws Exception {
        assertThat(antwort.statusCode()).isEqualTo(200);
        try (var pdf = Loader.loadPDF(antwort.asByteArray())) {
            String text = new PDFTextStripper().getText(pdf);
            assertThat(kategorieZeilen(text)).containsExactly(
                    "Kategorie: Kategorie A (A1)",
                    "Kategorie: Kategorie A später (A1)",
                    "Kategorie: Kategorie B (B)",
                    "Kategorie: Kategorie Z (Z)");
            assertThat(text).contains("Seiten: 2- 2", "Seiten: 3- 3", "Seiten: 4- 4");
        }
        assertThat(antwort.getHeader("Content-Disposition")).contains("steuer-mappe-" + steuerjahr);
        Response status = status("inhaber-urinet", mappeId, steuerjahr);
        assertThat(status.jsonPath().getInt("anzahlDokumente")).isEqualTo(dokumenteErwartet);
        assertThat(status.jsonPath().getInt("seiten")).isEqualTo(seitenErwartet);
        Response idStatus = given().auth().oauth2(Testanmeldung.token("inhaber-urinet"))
                .when().get("/api/v1/steuer-mappen/" + mappeId);
        assertThat(idStatus.statusCode()).isEqualTo(200);
        assertThat(idStatus.jsonPath().getInt("steuerjahr")).isEqualTo(steuerjahr);
        assertThat(idStatus.jsonPath().getString("status")).isEqualTo("FERTIG");
    }

    @Und("das Inhaltsverzeichnis ist nach Kategorie sortiert und zeigt beide Markierungen")
    public void sortierungUndMarkierungen() throws Exception {
        try (var pdf = Loader.loadPDF(antwort.asByteArray())) {
            String text = new PDFTextStripper().getText(pdf);
            assertThat(kategorieZeilen(text)).containsExactly(
                    "Kategorie: Kategorie A (A1)",
                    "Kategorie: Kategorie A später (A1)",
                    "Kategorie: Kategorie B (B)",
                    "Kategorie: Kategorie Z (Z)");
        }
    }

    private static List<String> kategorieZeilen(String text) {
        return text.lines().filter(zeile -> zeile.startsWith("Kategorie: ")).toList();
    }

    @Und("nicht bestätigte und nicht archivierte Belege fehlen")
    public void nichtSichtbareBelegeFehlen() throws Exception {
        try (var pdf = Loader.loadPDF(antwort.asByteArray())) {
            String text = new PDFTextStripper().getText(pdf);
            assertThat(text).doesNotContain("Nicht bestätigte Kategorie", "Nicht archivierte Kategorie",
                    "Andere Kategorie");
        }
    }

    @Und("die Benachrichtigung enthält nur Export-ID und Link")
    public void mailOhneDokumentinhalte() {
        String mailpit = "http://localhost:" + mailpitPort.orElseThrow();
        Response nachrichten = given().baseUri(mailpit).queryParam("query", "subject:\"" + mappeId + "\"")
                .when().get("/api/v1/search");
        assertThat(nachrichten.statusCode()).isEqualTo(200);
        List<String> ids = nachrichten.jsonPath().getList("messages.ID");
        assertThat(ids).as(nachrichten.asString()).hasSize(1);
        Response mail = given().baseUri(mailpit).when().get("/api/v1/message/" + ids.getFirst());
        assertThat(mail.jsonPath().<String>getList("To.Address")).containsExactly("inhaber@example.invalid");
        assertThat(mail.jsonPath().getString("Subject"))
                .isEqualTo("UriNet Archiv: Steuer-Mappe " + mappeId + " bereit");
        String text = mail.jsonPath().getString("Text");
        assertThat(text).isEqualToNormalizingNewlines("Die Steuer-Mappe " + mappeId + " ist bereit.\n\n"
                + "Melden Sie sich im UriNet Archiv an und öffnen Sie die Steuerübersicht:\n"
                + "http://localhost:8080/steuer?mappe=" + mappeId + "\n");
        assertThat(text).doesNotContain("Synthetischer Partner", "Kategorie", "Betrag", "PDF");
        assertThat(mail.jsonPath().getList("Attachments")).isEmpty();
    }

    @Wenn("der Inhaber des Mandanten «{word}» die Mappe abfragt")
    public void fremderMandant(String mandant) {
        antwort = status("inhaber-" + mandant, mappeId, steuerjahr);
    }

    @Dann("wird die Mappe mit 404 verborgen")
    public void mappeVerborgen() {
        UUID unbekannteId = UUID.randomUUID();
        Response unbekannterStatus = status("inhaber-vhf-gsk", unbekannteId, steuerjahr);
        assertNichtGefundenWieUnbekannt(antwort, unbekannterStatus, mappeId);

        Response download = given().auth().oauth2(Testanmeldung.token("inhaber-vhf-gsk"))
                .when().get(downloadPfad(mappeId, steuerjahr));
        Response unbekannterDownload = given().auth().oauth2(Testanmeldung.token("inhaber-vhf-gsk"))
                .when().get(downloadPfad(unbekannteId, steuerjahr));
        assertNichtGefundenWieUnbekannt(download, unbekannterDownload, mappeId);
        assertThat(download.asString()).doesNotContain(mappeId.toString(), "Synthetischer Partner",
                "Synthetische Kategorie", "1.00");

        Response idStatus = given().auth().oauth2(Testanmeldung.token("inhaber-vhf-gsk"))
                .when().get("/api/v1/steuer-mappen/" + mappeId);
        Response unbekannterIdStatus = given().auth().oauth2(Testanmeldung.token("inhaber-vhf-gsk"))
                .when().get("/api/v1/steuer-mappen/" + unbekannteId);
        assertNichtGefundenWieUnbekannt(idStatus, unbekannterIdStatus, mappeId);
        assertThat(idStatus.asString()).doesNotContain(mappeId.toString(), "Synthetischer Partner",
                "Synthetische Kategorie", "1.00");
    }

    private void assertNichtGefundenWieUnbekannt(Response fremd, Response unbekannt, UUID fremdeId) {
        assertThat(fremd.statusCode()).isEqualTo(404);
        assertThat(unbekannt.statusCode()).isEqualTo(404);
        assertThat(problem(fremd)).isEqualTo(problem(unbekannt));
        assertThat(fremd.asString()).doesNotContain(fremdeId.toString(),
                "Synthetischer Partner", "Synthetische Kategorie", "1.00");
    }

    private Problem problem(Response antwort) {
        return new Problem(antwort.jsonPath().getString("type"), antwort.jsonPath().getString("title"),
                antwort.jsonPath().getString("detail"), antwort.jsonPath().getString("fehlercode"));
    }

    @Und("die Abruffrist der Mappe ist abgelaufen")
    public void abrufAbgelaufen() throws SQLException {
        ausfuehren("update " + new MandantCode(MANDANT).schema()
                + ".steuer_mappe set gueltig_bis = clock_timestamp() - interval '1 second' where id = ?", mappeId);
    }

    @Dann("ist der Status «{word}» und der Download mit 404 gesperrt")
    public void abgelaufeneMappe(String status) {
        Response statusAntwort = status("inhaber-urinet", mappeId, steuerjahr);
        assertThat(statusAntwort.statusCode()).isEqualTo(200);
        assertThat(statusAntwort.jsonPath().getString("status")).isEqualTo(status);
        Response download = given().auth().oauth2(Testanmeldung.token("inhaber-urinet"))
                .when().get(downloadPfad(mappeId, steuerjahr));
        assertThat(download.statusCode()).isEqualTo(404);
    }

    @Und("ein weiterer bestätigter Beleg wird nach der Erstellung hinzugefügt")
    public void weitererBeleg() throws Exception {
        UUID id = dokumentAnlegen("nachtraeglicher-beleg", "ARCHIVIERT",
                LocalDate.of(steuerjahr, 4, 1), steuerjahr);
        markierungAnlegen(id, "B", "Weitere synthetische Kategorie", java.math.BigDecimal.ONE,
                "BESTAETIGT", steuerjahr);
    }

    @Wenn("der Inhaber die fertige Mappe erneut herunterlädt")
    public void erneutHerunterladen() {
        antwort = given().auth().oauth2(Testanmeldung.token("inhaber-urinet"))
                .when().get(downloadPfad(mappeId, steuerjahr));
        assertThat(antwort.statusCode()).isEqualTo(200);
    }

    @Dann("sind Auftrag und Download mit den ursprünglichen Quellen protokolliert")
    public void protokollEnthaeltUrspruenglicheQuellen() throws SQLException {
        String sql = """
                select aktion, dokument_id, details->>'steuerMarkierungId', details->>'grund', benutzer, zeit,
                       details::text
                from m_urinet.zugriff_protokoll
                where details->>'grund' like ?
                order by zeit
                """;
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(sql)) {
            abfrage.setString(1, "%;mappe=" + mappeId + ";%");
            try (var zeilen = abfrage.executeQuery()) {
                List<String> vorkommen = new ArrayList<>();
                while (zeilen.next()) {
                    String aktion = zeilen.getString(1);
                    UUID dokument = zeilen.getObject(2, UUID.class);
                    String markierung = zeilen.getString(3);
                    String grund = zeilen.getString(4);
                    assertThat(zeilen.getString(5)).isEqualTo(Testanmeldung.sub("inhaber-urinet"));
                    assertThat(zeilen.getTimestamp(6)).isNotNull();
                    assertThat(zeilen.getString(7)).doesNotContain("Synthetischer Partner",
                            "Synthetische Kategorie", "1.00");
                    if (grund.endsWith("ANGEFORDERT")) {
                        assertThat(aktion).isEqualTo("EXPORTIEREN");
                        assertThat(dokument).isNull();
                        assertThat(markierung).isNull();
                        vorkommen.add("ANGEFORDERT");
                    } else {
                        assertThat(dokument).isEqualTo(dokumente.get("synthetische-map-pe"));
                        assertThat(markierung).isEqualTo(markierungen.getFirst().toString());
                        if (grund.endsWith("QUELLEN")) {
                            assertThat(aktion).isEqualTo("EXPORTIEREN");
                            vorkommen.add("QUELLEN");
                        } else {
                            assertThat(grund).endsWith("DOWNLOAD");
                            assertThat(aktion).isEqualTo("HERUNTERLADEN");
                            vorkommen.add("DOWNLOAD");
                        }
                    }
                }
                assertThat(vorkommen).containsExactly("ANGEFORDERT", "QUELLEN", "DOWNLOAD", "DOWNLOAD");
            }
        }
    }

    @Und("das Zugriffsprotokoll ist nicht schreibbar")
    public void protokollNichtSchreibbar() {
        originalesProtokoll = ClientProxy.unwrap(mappeProtokoll);
        QuarkusMock.installMockForType(new SteuerMappeProtokoll(null) {
            @Override
            public void schreiben(Benutzer benutzer, int jahr, UUID mappe, ProtokollAktion aktion, String vorgang,
                                  List<SteuerMappeRepository.Quelle> quellen, Optional<IpAdresse> ip) {
                throw new IllegalStateException("synthetischer Protokollfehler");
            }
        }, SteuerMappeProtokoll.class);
    }

    @Und("die Quellenliste der Mappe fehlt")
    public void quellenlisteFehlt() throws SQLException {
        assertThat(ausfuehren("delete from m_urinet.steuer_mappe_quelle where mappe_id = ?", mappeId))
                .isPositive();
    }

    @Wenn("der Inhaber die fertige Mappe herunterzuladen versucht")
    public void downloadVersuchen() {
        antwort = given().auth().oauth2(Testanmeldung.token("inhaber-urinet"))
                .when().get(downloadPfad(mappeId, steuerjahr));
    }

    @Wenn("der Treuhänder die fertige Mappe herunterzuladen versucht")
    public void treuhaenderDownloadVersuchen() {
        antwort = given().auth().oauth2(Testanmeldung.token("treuhaender-urinet"))
                .when().get(downloadPfad(mappeId, steuerjahr));
    }

    @Wenn("der Treuhänder die fertige Mappe herunterlädt")
    public void treuhaenderMappeHerunterladen() {
        antwort = given().auth().oauth2(Testanmeldung.token("treuhaender-urinet"))
                .when().get(downloadPfad(mappeId, steuerjahr));
    }

    @Dann("ist die Mappe für den Treuhänder mit Jahresfreigabe weiterhin abrufbar")
    public void mappeMitJahresfreigabeWeiterhinAbrufbar() {
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(200);
        assertThat(antwort.header("Content-Type")).startsWith("application/pdf");
    }

    @Dann("wird die Mappe für den Treuhänder ohne PDF verweigert")
    public void treuhaenderDownloadVerweigert() {
        Response unbekannt = given().auth().oauth2(Testanmeldung.token("treuhaender-urinet"))
                .when().get(downloadPfad(UUID.randomUUID(), steuerjahr));
        assertNichtGefundenWieUnbekannt(antwort, unbekannt, mappeId);
        assertThat(antwort.getContentType()).doesNotContain("application/pdf");
        assertThat(antwort.asString()).doesNotContain("Synthetischer Partner", "Synthetische Kategorie", "1.00");
    }

    @Und("beide Statusabfragen verweigern dem Treuhänder die Mappe ohne Kennzahlen")
    public void treuhaenderStatusVerweigert() {
        String token = Testanmeldung.token("treuhaender-urinet");
        List<Response> statusAntworten = List.of(status("treuhaender-urinet", mappeId, steuerjahr),
                given().auth().oauth2(token).when().get("/api/v1/steuer-mappen/" + mappeId));
        assertThat(statusAntworten.stream().map(Response::statusCode)).containsExactly(404, 404);
        for (Response status : statusAntworten) {
            assertThat(status.asString()).doesNotContain("anzahlDokumente", "fortschrittDokumente", "seiten", "groesse");
        }
        Response unbekannt = given().auth().oauth2(token)
                .when().get("/api/v1/steuer-mappen/" + UUID.randomUUID());
        assertNichtGefundenWieUnbekannt(statusAntworten.get(1), unbekannt, mappeId);
        assertNichtGefundenWieUnbekannt(statusAntworten.get(0),
                status("treuhaender-urinet", UUID.randomUUID(), steuerjahr), mappeId);
    }

    @Wenn("der Inhaber die fertige Mappe herunterlädt")
    public void inhaberDownloadNachUmstufung() {
        antwort = given().auth().oauth2(Testanmeldung.token("inhaber-urinet"))
                .when().get(downloadPfad(mappeId, steuerjahr));
    }

    @Dann("erhält der Inhaber die Mappe mit der Quelle")
    public void inhaberErhaeltUmgestufteQuelle() throws Exception {
        assertThat(antwort.statusCode()).isEqualTo(200);
        assertThat(antwort.getContentType()).contains("application/pdf");
        try (var pdf = Loader.loadPDF(antwort.asByteArray())) {
            assertThat(new PDFTextStripper().getText(pdf))
                    .contains("Synthetische Kategorie (A)");
        }
    }

    @Dann("wird der Download ohne PDF mit {int} abgewiesen")
    public void downloadAbgewiesen(int status) {
        assertThat(antwort.statusCode()).isEqualTo(status);
        assertThat(antwort.getContentType()).doesNotContain("application/pdf");
    }

    @Dann("sind Anforderung, Status und Download für die anderen Rollen verboten")
    public void andereRollenVerboten() throws SQLException {
        String pfad = "/api/v1/steuerjahre/" + steuerjahr + "/mappen";
        for (String rolle : List.of("mitarbeiter-urinet", "geschaeftsstelle-vhf-gsk")) {
            var status = given().auth().oauth2(Testanmeldung.token(rolle))
                    .when().get("/api/v1/steuer-mappen/" + mappeId);
            assertThat(status.statusCode()).as(rolle)
                    .isEqualTo(403);
            String token = Testanmeldung.token(rolle);
            Response unbekannt = given().auth().oauth2(token)
                    .when().get("/api/v1/steuer-mappen/" + UUID.randomUUID());
            assertThat(unbekannt.statusCode()).isEqualTo(403);
            assertThat(problem(status)).isEqualTo(problem(unbekannt));
            String mandant = rolle.equals("mitarbeiter-urinet") ? "urinet" : "vhf-gsk";
            for (String ungueltigerPfad : List.of("/api/v1/steuer-mappen/ungueltig",
                    pfad + "/ungueltig", pfad + "/ungueltig/download")) {
                long vorher = a34Verweigerungen(mandant, rolle);
                Response ungueltig = given().auth().oauth2(token).when().get(ungueltigerPfad);
                assertThat(ungueltig.statusCode()).isEqualTo(403);
                assertThat(a34Verweigerungen(mandant, rolle) - vorher).isEqualTo(1);
            }
            given().auth().oauth2(token).when().post(pfad).then().statusCode(403);
            for (String endung : List.of("", "/download")) {
                Response bekannt = given().auth().oauth2(token).when().get(pfad + "/" + mappeId + endung);
                Response unbekannteMappe = given().auth().oauth2(token)
                        .when().get(pfad + "/" + UUID.randomUUID() + endung);
                assertThat(bekannt.statusCode()).isEqualTo(403);
                assertThat(unbekannteMappe.statusCode()).isEqualTo(403);
                assertThat(problem(bekannt)).isEqualTo(problem(unbekannteMappe));
            }
        }
    }

    @Dann("enthält die fertige Mappe die PERSONAL-Unterlage des berechtigten Inhabers")
    public void personalUnterlageInMappe() throws Exception {
        assertThat(antwort.statusCode()).isEqualTo(200);
        try (var pdf = Loader.loadPDF(antwort.asByteArray())) {
            assertThat(new PDFTextStripper().getText(pdf))
                    .contains("Persönliche synthetische Kategorie (PERSONAL_TEST)");
        }
        Response status = status("inhaber-urinet", mappeId, steuerjahr);
        assertThat(status.jsonPath().getInt("anzahlDokumente")).isEqualTo(1);
        assertThat(status.jsonPath().getInt("seiten")).isEqualTo(2);
    }

    @Und("Mitarbeiter und Geschäftsstelle erhalten keinen Mappen- oder Summenzugriff")
    public void steuerzugriffFuerAndereRollenVerweigert() {
        String mappenPfad = "/api/v1/steuerjahre/" + steuerjahr + "/mappen";
        String statusPfad = "/api/v1/steuerjahre/" + steuerjahr + "/mappen/" + mappeId;
        String mappeDownloadPfad = downloadPfad(mappeId, steuerjahr);
        String uebersichtPfad = "/api/v1/steuer/uebersicht/" + steuerjahr;
        for (String benutzer : List.of("mitarbeiter-urinet", "geschaeftsstelle-vhf-gsk")) {
            String token = Testanmeldung.token(benutzer);
            List<Response> antworten = List.of(
                    given().auth().oauth2(token).when().post(mappenPfad),
                    given().auth().oauth2(token).when().get(statusPfad),
                    given().auth().oauth2(token).when().get(mappeDownloadPfad),
                    given().auth().oauth2(token).when().get(uebersichtPfad));
            for (Response antwort : antworten) {
                assertThat(antwort.statusCode()).isEqualTo(403);
                assertThat(antwort.asString()).doesNotContain(mappeId.toString(), "Synthetischer Partner",
                        "Persönliche synthetische Kategorie", "7.00");
            }
        }
    }

    @Und("der Zugriff auf die PERSONAL-Datei folgt dem Dokumentrecht")
    public void personalDateiRechte() {
        String pfad = "/api/v1/dokumente/" + dokumente.get("personal-map-pe");
        for (String benutzer : List.of("inhaber-urinet", "mitarbeiter-urinet")) {
            String token = Testanmeldung.token(benutzer);
            given().auth().oauth2(token).when().get(pfad).then().statusCode(200);
            given().redirects().follow(false).auth().oauth2(token)
                    .when().get(pfad + "/datei").then().statusCode(302);
        }
        Response fremderAbruf = given().redirects().follow(false)
                .auth().oauth2(Testanmeldung.token("geschaeftsstelle-vhf-gsk"))
                .when().get(pfad + "/datei");
        assertThat(fremderAbruf.statusCode()).isEqualTo(404);
        assertThat(fremderAbruf.asString()).doesNotContain(dokumente.get("personal-map-pe").toString(),
                "Synthetischer Partner", "Persönliche synthetische Kategorie", "7.00");
    }

    @Wenn("die Grenze «{word}» überschritten wird")
    public void grenzeUeberschritten(String grenze) throws Exception {
        try {
            switch (grenze) {
                case "DOKUMENTE" ->
                        SteuerMappeGrenzen.STANDARD.dokumente(SteuerMappeGrenzen.STANDARD_DOKUMENTE + 1L);
                case "SEITEN" ->
                        SteuerMappeGrenzen.STANDARD.seiten(SteuerMappeGrenzen.STANDARD_SEITEN + 1);
                case "EINGABEDATEI" ->
                        SteuerMappeGrenzen.STANDARD.eingabedatei(
                                SteuerMappeGrenzen.STANDARD_EINGABEDATEI + 1);
                case "EINGABEN" ->
                        SteuerMappeGrenzen.STANDARD.eingaben(SteuerMappeGrenzen.STANDARD_EINGABEN + 1);
                case "AUSGABE" -> ausgabeUeberschreiten();
                default -> throw new IllegalArgumentException("Unbekannte Grenze: " + grenze);
            }
        } catch (SteuerMappeGrenzen.Ueberschritten e) {
            grenzfehler = e;
        }
    }

    @Dann("wird der Auftrag kontrolliert mit «{word}» abgebrochen")
    public void kontrollierterAbbruch(String grund) {
        assertThat(grenzfehler).isNotNull();
        assertThat(grenzfehler.grund().name()).isEqualTo(grund);
        assertThat(grenzfehler.getMessage()).isNotBlank();
    }

    private void mappeAnfordernUndVerarbeiten(int jahr) throws Exception {
        Response anforderung = given().auth().oauth2(Testanmeldung.token("inhaber-urinet"))
                .header("X-Mandant", "vhf-gsk")
                .when().post("/api/v1/steuerjahre/" + jahr + "/mappen");
        assertThat(anforderung.statusCode()).isEqualTo(202);
        mappeId = UUID.fromString(anforderung.jsonPath().getString("id"));
        mappeMerken("vhf-gsk", anforderung);
        AuftragHandlerVerzeichnis verzeichnis = new AuftragHandlerVerzeichnis(handler, config) {
            @Override
            public Set<AuftragTyp> typen() {
                return Set.of(SteuerMappeHandler.TYP);
            }
        };
        AuftragArbeiter arbeiter = new AuftragArbeiter(auftraege, verzeichnis, mandanten, 1,
                Duration.ofMillis(200), Duration.ofSeconds(2), "B");
        try {
            var laeufe = arbeiter.abholen();
            assertThat(laeufe).hasSize(1);
            laeufe.getFirst().get(30, TimeUnit.SECONDS);
        } finally {
            arbeiter.herunterfahren();
        }
        Response status = status("inhaber-urinet", mappeId, jahr);
        assertThat(status.statusCode()).isEqualTo(200);
        assertThat(status.jsonPath().getString("status")).isEqualTo("FERTIG");
        Instant fertig = Instant.parse(status.jsonPath().getString("fertig"));
        Instant gueltigBis = Instant.parse(status.jsonPath().getString("gueltigBis"));
        assertThat(Duration.between(fertig, gueltigBis)).isEqualTo(Duration.ofHours(24));
        antwort = given().auth().oauth2(Testanmeldung.token("inhaber-urinet"))
                .when().get(downloadPfad(mappeId, jahr));
    }

    private int freiesSteuerjahr() throws SQLException {
        String schema = new MandantCode(MANDANT).schema();
        String sql = "select jahre.jahr from generate_series(2026, 9999) as jahre(jahr) "
                + "where not exists (select 1 from " + schema + ".steuer_markierung_version v "
                + "where v.steuerjahr = jahre.jahr) and not exists (select 1 from " + schema
                + ".steuer_jahresfreigabe f where f.jahr = jahre.jahr) and not exists (select 1 from " + schema
                + ".steuer_mappe m where m.steuerjahr = jahre.jahr) and not exists (select 1 from m_vhf_gsk"
                + ".steuer_mappe m where m.steuerjahr = jahre.jahr) order by jahre.jahr limit 1";
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(sql);
             var ergebnis = abfrage.executeQuery()) {
            if (!ergebnis.next()) {
                throw new IllegalStateException("Kein freies Steuerjahr für den Mappe-Test vorhanden");
            }
            return ergebnis.getInt(1);
        }
    }

    private UUID dokumentAnlegen(String name, String dokumentstatus, LocalDate datum, int jahr) throws Exception {
        return dokumentAnlegen(name, dokumentstatus, datum, jahr, "NORMAL", null);
    }

    private UUID dokumentAnlegen(String name, String dokumentstatus, LocalDate datum, int jahr, String vertraulichkeit,
                                 String personBenutzer) throws Exception {
        UUID id = Testdokumente.anlegen(datenbank.get(), new Testdokumente.Angaben(MANDANT, "QUITTUNG",
                vertraulichkeit, true, Testanmeldung.sub("inhaber-urinet"), personBenutzer, dokumentstatus));
        dokumente.put(name, id);
        dokumentjahre.put(id, jahr);
        byte[] pdf = synthetischesPdf();
        String schluessel = "archiv/" + jahr + "/" + id + "/pdfa.pdf";
        String version = TestAblage.ablegen(MANDANT, schluessel, pdf);
        String sha256 = Pruefsumme.von(pdf);
        boolean archiviert = "ARCHIVIERT".equals(dokumentstatus);
        ausfuehren("update " + new MandantCode(MANDANT).schema()
                        + ".dokument set datum = ?, geschaeftsjahr = ?, partner_name = ?, pdfa_fehlt = false, "
                        + "archiviert = ?, s3_pdfa = ?, s3_version_pdfa = ?, sha256_pdfa = ?, seiten = 1 where id = ?",
                datum, jahr, "Synthetischer Partner " + name,
                archiviert ? OffsetDateTime.now() : null, schluessel, version, sha256, id);
        return id;
    }

    private void markierungAnlegen(UUID dokumentId, String code, String kategorie, java.math.BigDecimal betrag,
                                    String status, int jahr) throws SQLException {
        UUID id = UUID.randomUUID();
        String schema = new MandantCode(MANDANT).schema();
        ausfuehren("insert into " + schema + ".steuer_markierung (id, dokument_id, erstellt_von, erstellt_am) "
                + "values (?, ?, 'inhaber-urinet', clock_timestamp())", id, dokumentId);
        markierungen.add(id);
        ausfuehren("insert into " + schema + ".steuer_markierung_version "
                        + "(markierung_id, version, steuerjahr, kategorie_code, kategorie_name, kategorie_bereich, "
                        + "status, status_vorher, betrag_uebernommen, waehrung, betrag_quelle, teilbetrag, "
                        + "konfigurationsversion, geaendert_von, zeit_utc) "
                        + "values (?, 1, ?, ?, ?, 'PRIVAT', ?, null, ?, 'CHF', 'DOKUMENT', false, "
                        + "'synthetic-v1', 'inhaber-urinet', clock_timestamp())",
                id, jahr, code, kategorie, status, betrag);
    }

    private Response status(String benutzer, UUID id, int jahr) {
        return given().auth().oauth2(Testanmeldung.token(benutzer))
                .when().get("/api/v1/steuerjahre/" + jahr + "/mappen/" + id);
    }

    private static String downloadPfad(UUID id, int jahr) {
        return "/api/v1/steuerjahre/" + jahr + "/mappen/" + id + "/download";
    }

    private Response markierungAnfordern(String benutzer, UUID dokumentId, String schluessel, String betrag) {
        var anfrage = given().auth().oauth2(Testanmeldung.token(benutzer))
                .contentType(io.restassured.http.ContentType.JSON)
                .body(Map.of("steuerjahr", steuerjahr, "kategorieCode", "WIEDERHOLUNG_TEST",
                        "betrag", new java.math.BigDecimal(betrag), "waehrung", "CHF",
                        "betragQuelle", "MANUELL", "teilbetrag", false, "begruendung", "Wiederholungsprobe"));
        if (schluessel != null) {
            anfrage.header("Idempotency-Key", schluessel);
        }
        return anfrage.post("/api/v1/dokumente/" + dokumentId + "/steuer-markierungen");
    }

    private Response markierungNachStart(CountDownLatch start, String benutzer, String schluessel) {
        try {
            if (!start.await(10, TimeUnit.SECONDS)) {
                throw new IllegalStateException("Start der parallelen Markierungsanfragen abgelaufen");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Parallele Markierungsanfrage unterbrochen", e);
        }
        return markierungAnfordern(benutzer, markierungsDokument, schluessel, "12.34");
    }

    private void markierungMerken(Response ergebnis) {
        if (ergebnis.statusCode() == 201) {
            UUID id = UUID.fromString(ergebnis.jsonPath().getString("id"));
            if (!markierungen.contains(id)) markierungen.add(id);
        }
    }

    private Response mappeAnfordern(String benutzer, String schluessel) {
        var anfrage = given().auth().oauth2(Testanmeldung.token(benutzer));
        if (schluessel != null) {
            anfrage.header("Idempotency-Key", schluessel);
        }
        return anfrage.post("/api/v1/steuerjahre/" + steuerjahr + "/mappen");
    }

    private void mappeMerken(String mandant, Response ergebnis) {
        if (ergebnis.statusCode() == 202) {
            MappeEintrag eintrag = new MappeEintrag(mandant, UUID.fromString(ergebnis.jsonPath().getString("id")));
            if (!mappen.contains(eintrag)) mappen.add(eintrag);
        }
    }

    private void mappeFehlschlagen(UUID id) throws SQLException {
        assertThat(ausfuehren("update " + new MandantCode(MANDANT).schema()
                        + ".steuer_mappe set status = 'FEHLER', fehlermeldung = 'Probe fehlgeschlagen' where id = ?", id))
                .isEqualTo(1);
    }

    private void merkeSchluessel(String mandant, String benutzer, String endpunkt, String wert) {
        wiederholungsSchluessel.add(new Wiederholungsschluessel(mandant, benutzer, endpunkt, UUID.fromString(wert)));
    }

    private long wiederholungsEintragAnzahl(String mandant, String benutzer, String endpunkt, UUID schluessel)
            throws SQLException {
        return anzahl("select count(*) from " + new MandantCode(mandant).schema()
                        + ".wiederholungs_schutz where person = ? and endpunkt = ? and schluessel = ?",
                Testanmeldung.sub(benutzer), endpunkt, schluessel);
    }

    private long anzahl(String sql, Object... parameter) throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(sql)) {
            for (int i = 0; i < parameter.length; i++) {
                abfrage.setObject(i + 1, parameter[i]);
            }
            try (var ergebnis = abfrage.executeQuery()) {
                assertThat(ergebnis.next()).isTrue();
                return ergebnis.getLong(1);
            }
        }
    }

    private void ausgabeUeberschreiten() throws Exception {
        OutputStream ziel = new SteuerMappeHandler.AusgabeBegrenzer(OutputStream.nullOutputStream(),
                SteuerMappeGrenzen.STANDARD.maxAusgabe());
        byte[] block = new byte[8 * 1024 * 1024];
        long geschrieben = 0;
        while (geschrieben < SteuerMappeGrenzen.STANDARD.maxAusgabe()) {
            int laenge = (int) Math.min(block.length, SteuerMappeGrenzen.STANDARD.maxAusgabe() - geschrieben);
            ziel.write(block, 0, laenge);
            geschrieben += laenge;
        }
        ziel.write(1);
    }

    private static byte[] synthetischesPdf() throws Exception {
        try (PDDocument dokument = new PDDocument(); ByteArrayOutputStream bytes = new ByteArrayOutputStream()) {
            dokument.addPage(new PDPage());
            dokument.save(bytes);
            return bytes.toByteArray();
        }
    }

    private int ausfuehren(String sql, Object... werte) throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement befehl = verbindung.prepareStatement(sql)) {
            for (int i = 0; i < werte.length; i++) {
                befehl.setObject(i + 1, werte[i]);
            }
            return befehl.executeUpdate();
        }
    }
}
