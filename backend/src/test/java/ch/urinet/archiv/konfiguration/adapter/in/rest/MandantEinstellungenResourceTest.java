package ch.urinet.archiv.konfiguration.adapter.in.rest;

import ch.urinet.archiv.benutzer.application.VerwaltungGrenzen;
import ch.urinet.archiv.benutzer.application.StepUp;
import ch.urinet.archiv.benutzer.adapter.out.stepup.StepUpMitAuthTime;
import ch.urinet.archiv.benutzer.adapter.out.persistence.JdbcVerwaltungGrenzen;
import ch.urinet.archiv.gemeinsam.Testanmeldung;
import ch.urinet.archiv.gemeinsam.domain.ZuVieleAnfragen;
import ch.urinet.archiv.konfiguration.application.KonfigurationLesen;
import ch.urinet.archiv.mandant.application.MandantProvisionierung;
import ch.urinet.archiv.mandant.application.MandantEinstellungen;
import ch.urinet.archiv.mandant.application.MandantKontext;
import ch.urinet.archiv.mandant.domain.MandantCode;
import io.agroal.api.AgroalDataSource;
import io.micrometer.core.instrument.MeterRegistry;
import io.quarkus.arc.ClientProxy;
import io.quarkus.test.junit.QuarkusMock;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.RestAssured;
import io.restassured.response.Response;
import jakarta.inject.Inject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.Socket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

@QuarkusTest
class MandantEinstellungenResourceTest {
    private static final String PFAD = "/api/v1/mandant/einstellungen";

    @Inject MandantProvisionierung provisionierung;
    @Inject AgroalDataSource datenbank;
    @Inject VerwaltungGrenzen grenzen;
    @Inject MandantKontext kontext;
    @Inject MandantEinstellungen einstellungen;
    @Inject KonfigurationLesen konfiguration;
    @Inject StepUp stepUp;
    @Inject MeterRegistry registry;
    private VerwaltungGrenzen urspruenglicheGrenzen;

    @Test
    void stapelSchwelleGiltNurImEigenenMandantenUndIstImWorkerLesbar() throws Exception {
        for (String code : new String[] {"urinet", "vhf-gsk"}) {
            if (!imRegister(code)) {
                provisionierung.anlegen(code, null, null);
            }
        }
        String urinet = Testanmeldung.token("inhaber-urinet");
        Response vorher = given().auth().oauth2(urinet).get("/api/v1/konfiguration");
        String bisher = vorher.jsonPath().getString("einstellungen.stapel.leerSchwelleProzent");
        var andererVorher = CompletableFuture.supplyAsync(() -> kontext.mit(new MandantCode("vhf-gsk"),
                () -> konfiguration.aktuell().einstellungen().stapel().leerSchwelle())).join();
        String neuerWert = "0.125".equals(bisher) ? "0.75" : "0.125";
        Response gespeichert = patch(urinet, vorher.getHeader("ETag"),
                "{\"stapel\":{\"leerSchwelleProzent\":" + neuerWert + "}}");
        assertThat(gespeichert.statusCode()).as(gespeichert.asString()).isEqualTo(200);
        try {
            var eigener = CompletableFuture.supplyAsync(() -> kontext.mit(new MandantCode("urinet"),
                    () -> konfiguration.aktuell().einstellungen().stapel().leerSchwelle())).join();
            var anderer = CompletableFuture.supplyAsync(() -> kontext.mit(new MandantCode("vhf-gsk"),
                    () -> konfiguration.aktuell().einstellungen().stapel().leerSchwelle())).join();
            assertThat(eigener).isEqualByComparingTo(new java.math.BigDecimal(neuerWert).movePointLeft(2));
            assertThat(anderer).isEqualByComparingTo(andererVorher);
            Response ungueltig = patch(urinet, gespeichert.getHeader("ETag"),
                    "{\"stapel\":{\"leerSchwelleProzent\":0.0999}}");
            assertThat(ungueltig.statusCode()).as(ungueltig.asString()).isEqualTo(422);
        } finally {
            Response zurueck = patch(urinet, gespeichert.getHeader("ETag"),
                    "{\"stapel\":{\"leerSchwelleProzent\":" + (bisher == null ? "null" : bisher) + "}}");
            assertThat(zurueck.statusCode()).as(zurueck.asString()).isEqualTo(200);
        }
    }

    @Test
    void gleichzeitigeAenderungenMitGleichemEtagWerdenSerialisiert() throws Exception {
        if (!imRegister("urinet")) {
            provisionierung.anlegen("urinet", null, null);
        }
        String inhaber = Testanmeldung.token("inhaber-urinet");
        Response vorher = given().auth().oauth2(inhaber).get(PFAD);
        assertThat(vorher.statusCode()).as(vorher.asString()).isEqualTo(200);
        float vorherigerWert = vorher.jsonPath().getFloat(
                "katalog.find { it.schluessel == 'stapel.leerSchwelleProzent' }.aktuellerWert");
        String neuerWert = vorherigerWert == 0.75f ? "0.5" : "0.75";
        String aenderung = "{\"stapel\":{\"leerSchwelleProzent\":" + neuerWert + "}}";
        try {
            try (Connection blocker = datenbank.getConnection()) {
                blocker.setAutoCommit(false);
                try (var schema = blocker.createStatement()) {
                    schema.execute("set local search_path to m_urinet");
                }
                try (var sperre = blocker.prepareStatement(
                        "select pg_advisory_xact_lock(hashtextextended(current_schema(), 0))");
                     var zeile = sperre.executeQuery()) {
                    assertThat(zeile.next()).isTrue();
                }
                try (ExecutorService threads = Executors.newFixedThreadPool(2)) {
                    try {
                        CountDownLatch gestartet = new CountDownLatch(2);
                        CompletableFuture<Response> erster = CompletableFuture.supplyAsync(() -> {
                            gestartet.countDown();
                            return patch(inhaber, vorher.getHeader("ETag"), aenderung);
                        }, threads);
                        CompletableFuture<Response> zweiter = CompletableFuture.supplyAsync(() -> {
                            gestartet.countDown();
                            return patch(inhaber, vorher.getHeader("ETag"), aenderung);
                        }, threads);
                        assertThat(gestartet.await(10, TimeUnit.SECONDS)).isTrue();
                        assertThat(wartenAufKonfigurationsSperrwartende(2)).isTrue();
                        blocker.commit();
                        blocker.setAutoCommit(true);
                        List<Integer> status = List.of(erster.get(20, TimeUnit.SECONDS).statusCode(),
                                zweiter.get(20, TimeUnit.SECONDS).statusCode());
                        assertThat(status).containsExactlyInAnyOrder(200, 412);
                    } finally {
                        if (!blocker.getAutoCommit()) {
                            blocker.rollback();
                            blocker.setAutoCommit(true);
                        }
                    }
                }
            }
        } finally {
            Response aktuell = given().auth().oauth2(inhaber).get(PFAD);
            Response wiederhergestellt = patch(inhaber, aktuell.getHeader("ETag"),
                    "{\"stapel\":{\"leerSchwelleProzent\":" + vorherigerWert + "}}");
            assertThat(wiederhergestellt.statusCode()).as(wiederhergestellt.asString()).isEqualTo(200);
        }
    }

    @Test
    void aufbewahrungIstImWorkerKontextAusDerAktuellenVersionLesbar() throws Exception {
        for (String code : new String[] {"urinet", "vhf-gsk"}) {
            if (!imRegister(code)) {
                provisionierung.anlegen(code, null, null);
            }
        }
        String urinet = Testanmeldung.token("inhaber-urinet");
        Response vorher = given().auth().oauth2(urinet).get("/api/v1/konfiguration");
        Response gespeichert = patch(urinet, vorher.getHeader("ETag"),
                "{\"chat\":{\"aufbewahrungMonate\":60},\"webseitenChat\":{\"aufbewahrungTage\":365}}");
        assertThat(gespeichert.statusCode()).as(gespeichert.asString()).isEqualTo(200);
        StepUp original = ClientProxy.unwrap(stepUp);
        QuarkusMock.installMockForType(new StepUpMitAuthTime(null, Duration.ofMinutes(5)) {
            @Override
            public void pruefen() { }
        }, StepUp.class);
        try {
            var geaendert = CompletableFuture.supplyAsync(() ->
                    kontext.mit(new MandantCode("urinet"), einstellungen::aufbewahrung)).join();
            var anderer = CompletableFuture.supplyAsync(() ->
                    kontext.mit(new MandantCode("vhf-gsk"), einstellungen::aufbewahrung)).join();
            assertThat(geaendert.chatMonate()).isEqualTo(60);
            assertThat(geaendert.webseitenChatTage()).isEqualTo(365);
            Response vhf = given().auth().oauth2(Testanmeldung.token("inhaber-vhf-gsk")).get("/api/v1/konfiguration");
            assertThat(anderer.chatMonate()).isEqualTo(
                    vhf.jsonPath().<Integer>get("einstellungen.chat.aufbewahrungMonate"));
            assertThat(anderer.webseitenChatTage()).isEqualTo(
                    vhf.jsonPath().<Integer>get("einstellungen.webseitenChat.aufbewahrungTage"));
        } finally {
            try {
                Response zurueck = given().auth().oauth2(urinet).header("If-Match", gespeichert.getHeader("ETag"))
                        .queryParam("bestaetigt", "chat.aufbewahrungMonate,webseitenChat.aufbewahrungTage")
                        .contentType("application/json")
                        .body("{\"version\":" + vorher.jsonPath().getInt("basisVersion") + "}")
                        .post(PFAD + "/zuruecksetzen");
                assertThat(zurueck.statusCode()).as(zurueck.asString()).isEqualTo(200);
            } finally {
                QuarkusMock.installMockForType(original, StepUp.class);
            }
        }
    }

    @BeforeEach
    void grenzenIsolieren() {
        urspruenglicheGrenzen = ClientProxy.unwrap(grenzen);
        QuarkusMock.installMockForType(new JdbcVerwaltungGrenzen(null, null, 1, 1, 1, 1) {
            @Override
            public void pruefen(String akteur, Art art, UUID ziel) { }
        }, VerwaltungGrenzen.class);
    }

    @AfterEach
    void grenzenWiederherstellen() {
        QuarkusMock.installMockForType(urspruenglicheGrenzen, VerwaltungGrenzen.class);
    }

    @Test
    void klassenspezifischerMapperZaehltAblehnungEinmal() throws Exception {
        if (!imRegister("urinet")) {
            provisionierung.anlegen("urinet", null, null);
        }
        String inhaber = Testanmeldung.token("inhaber-urinet");
        Response vorher = given().auth().oauth2(inhaber).get(PFAD);
        assertThat(vorher.statusCode()).isEqualTo(200);
        float aktuell = vorher.jsonPath().getFloat(
                "katalog.find { it.schluessel == 'stapel.leerSchwelleProzent' }.aktuellerWert");
        String neuerWert = aktuell == 0.75f ? "0.5" : "0.75";
        QuarkusMock.installMockForType(new JdbcVerwaltungGrenzen(null, null, 1, 1, 1, 1) {
            @Override
            public void pruefen(String akteur, Art art, UUID ziel) {
                throw new ZuVieleAnfragen(ZuVieleAnfragen.Grund.VERWALTUNG, 5);
            }
        }, VerwaltungGrenzen.class);
        var zaehler = registry.get("archiv.anfragelimit.abgelehnt").tag("grund", "VERWALTUNG").counter();
        double stand = zaehler.count();
        Response antwort = patch(inhaber, vorher.getHeader("ETag"),
                "{\"stapel\":{\"leerSchwelleProzent\":" + neuerWert + "}}");
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(429);
        assertThat(antwort.jsonPath().getString("grund")).isEqualTo("VERWALTUNG");
        assertThat(antwort.getHeader("ETag")).isEqualTo(vorher.getHeader("ETag"));
        assertThat(zaehler.count()).isEqualTo(stand + 1);
    }

    @Test
    void katalogUndBetriebsbudgetSindMandantenbezogenUndNurFuerBerechtigteLesbar() throws Exception {
        for (String code : new String[] {"urinet", "vhf-gsk"}) {
            if (!imRegister(code)) {
                provisionierung.anlegen(code, null, null);
            }
        }
        Response urinet = given().auth().oauth2(Testanmeldung.token("inhaber-urinet")).get(PFAD);
        Response vhf = given().auth().oauth2(Testanmeldung.token("inhaber-vhf-gsk")).get(PFAD);
        assertThat(urinet.statusCode()).as(urinet.asString()).isEqualTo(200);
        assertThat(vhf.statusCode()).as(vhf.asString()).isEqualTo(200);
        assertThat(urinet.getHeader("ETag")).isEqualTo("\"" + urinet.jsonPath().getInt("version") + "\"");
        assertThat(urinet.jsonPath().getList("katalog")).hasSize(14);
        String stapel = "katalog.find { it.schluessel == 'stapel.leerSchwelleProzent' }";
        assertThat(urinet.jsonPath().getFloat(stapel + ".minimumDezimal")).isEqualTo(0.1f);
        assertThat(urinet.jsonPath().getFloat(stapel + ".maximumDezimal")).isEqualTo(3f);
        assertThat(urinet.jsonPath().getFloat(stapel + ".aktuellerWert")).isEqualTo(0.5f);
        assertThat(urinet.jsonPath().getString("katalog.find { it.schluessel == 'branding.name' }.standard"))
                .isEqualTo("UriNet Archiv");
        assertThat(vhf.jsonPath().getString("katalog.find { it.schluessel == 'branding.name' }.standard"))
                .isEqualTo("VHF/GSK Archiv");
        assertThat(urinet.jsonPath().getLong("betrieb.oeffentlicherChat.budgetTokens")).isEqualTo(2_000_000L);
        assertThat(urinet.jsonPath().getLong("betrieb.wissenMonatsbudgetTokens")).isEqualTo(1_000_000L);
        assertThat(urinet.asString()).doesNotContain("alarmEmpfaenger", "secret", "passwort");
        assertThat(given().auth().oauth2(Testanmeldung.token("mitarbeiter-urinet")).get(PFAD).statusCode())
                .isEqualTo(403);
    }

    @Test
    void rechteVersionRisikoUndValidierungWerdenInDieserReihenfolgeGeprueft() throws Exception {
        if (!imRegister("urinet")) {
            provisionierung.anlegen("urinet", null, null);
        }
        String inhaber = Testanmeldung.token("inhaber-urinet");
        String mitarbeiter = Testanmeldung.token("mitarbeiter-urinet");
        Response export = given().auth().oauth2(inhaber).get("/api/v1/konfiguration");
        assertThat(export.statusCode()).as(export.asString()).isEqualTo(200);
        String etag = export.getHeader("ETag");
        String ungültigUndRiskant = "{\"chat\":{\"aufbewahrungMonate\":0}}";

        Response anonym = given().contentType("application/merge-patch+json").body(ungültigUndRiskant).patch(PFAD);
        assertThat(anonym.statusCode()).isEqualTo(401);
        assertThat(anonym.getHeader("ETag")).isNull();
        Response verboten = given().auth().oauth2(mitarbeiter).contentType("application/merge-patch+json")
                .body(ungültigUndRiskant).patch(PFAD);
        assertThat(verboten.statusCode()).isEqualTo(403);
        assertThat(verboten.getHeader("ETag")).isNull();
        Response fehlendeVersion = patch(inhaber, null, "{");
        assertThat(fehlendeVersion.statusCode()).isEqualTo(428);
        assertThat(fehlendeVersion.getHeader("ETag")).isEqualTo(etag);
        Response veralteteVersion = patch(inhaber, "\"0\"", ungültigUndRiskant);
        assertThat(veralteteVersion.statusCode()).isEqualTo(412);
        assertThat(veralteteVersion.getHeader("ETag")).isEqualTo(etag);
        Response riskant = patch(inhaber, etag, ungültigUndRiskant);
        assertThat(riskant.statusCode()).as(riskant.asString()).isEqualTo(409);
        assertThat(riskant.path("fehlercode").toString()).isEqualTo("BESTAETIGUNG_NOETIG");
        assertThat(riskant.getHeader("ETag")).isEqualTo(etag);
        Response bestaetigt = given().auth().oauth2(inhaber).header("If-Match", etag)
                .queryParam("bestaetigt", "chat.aufbewahrungMonate").contentType("application/merge-patch+json")
                .body(ungültigUndRiskant).patch(PFAD);
        assertThat(bestaetigt.statusCode()).as(bestaetigt.asString()).isEqualTo(401);
        assertThat(bestaetigt.path("fehlercode").toString()).isEqualTo("STEP_UP_NOETIG");
        assertThat(bestaetigt.getHeader("ETag")).isEqualTo(etag);
        Response ungueltigerName = patch(inhaber, etag, "{\"branding\":{\"name\":42}}");
        assertThat(ungueltigerName.statusCode()).as(ungueltigerName.asString()).isEqualTo(422);
        assertThat(ungueltigerName.getHeader("ETag")).isEqualTo(etag);
        assertThat(given().auth().oauth2(inhaber).get("/api/v1/konfiguration").getHeader("ETag"))
                .isEqualTo(etag);
    }

    @Test
    void vorschauAenderungUndRuecksetzungBeruehrenKeinenAnderenMandanten() throws Exception {
        for (String code : new String[] {"urinet", "vhf-gsk"}) {
            if (!imRegister(code)) {
                provisionierung.anlegen(code, null, null);
            }
        }
        String urinet = Testanmeldung.token("inhaber-urinet");
        String vhf = Testanmeldung.token("inhaber-vhf-gsk");
        Response vorher = given().auth().oauth2(urinet).get("/api/v1/konfiguration");
        Response andererMandant = given().auth().oauth2(vhf).get("/api/v1/konfiguration");
        assertThat(vorher.statusCode()).as(vorher.asString()).isEqualTo(200);
        assertThat(andererMandant.statusCode()).as(andererMandant.asString()).isEqualTo(200);
        String bisher = vorher.jsonPath().getString("einstellungen.branding.name");
        Response brandingVorher = given().queryParam("domain", "urinet.test.invalid").get("/api/v1/branding");
        Response anderesBranding = given().queryParam("domain", "vhf-gsk.test.invalid").get("/api/v1/branding");
        assertThat(brandingVorher.statusCode()).isEqualTo(200);
        assertThat(anderesBranding.statusCode()).isEqualTo(200);
        String neu = "Testarchiv".equals(bisher) ? "Probe Archiv" : "Testarchiv";
        String body = "{\"branding\":{\"name\":\"" + neu + "\"}}";
        Response vorschau = given().auth().oauth2(urinet).header("If-Match", vorher.getHeader("ETag"))
                .contentType("application/merge-patch+json").body(body).post(PFAD + "/vorschau");
        assertThat(vorschau.statusCode()).as(vorschau.asString()).isEqualTo(200);
        assertThat(given().auth().oauth2(urinet).get("/api/v1/konfiguration").getHeader("ETag"))
                .isEqualTo(vorher.getHeader("ETag"));
        Response gespeichert = patch(urinet, vorher.getHeader("ETag"), body);
        assertThat(gespeichert.statusCode()).as(gespeichert.asString()).isEqualTo(200);
        try {
            assertThat(gespeichert.getHeader("ETag")).isNotEqualTo(vorher.getHeader("ETag"));
            assertThat(given().auth().oauth2(urinet).get("/api/v1/konfiguration")
                    .jsonPath().getString("einstellungen.branding.name")).isEqualTo(neu);
            assertThat(given().queryParam("domain", "urinet.test.invalid").get("/api/v1/branding")
                    .jsonPath().getString("name")).isEqualTo(neu);
            assertThat(given().queryParam("domain", "vhf-gsk.test.invalid").get("/api/v1/branding").asString())
                    .isEqualTo(anderesBranding.asString());
            Response vhfNachher = given().auth().oauth2(vhf).get("/api/v1/konfiguration");
            assertThat(vhfNachher.getHeader("ETag")).isEqualTo(andererMandant.getHeader("ETag"));
            assertThat(vhfNachher.asString()).isEqualTo(andererMandant.asString());
        } finally {
            Response zurueck = given().auth().oauth2(urinet).header("If-Match", gespeichert.getHeader("ETag"))
                    .contentType("application/json")
                    .body("{\"version\":" + vorher.jsonPath().getInt("basisVersion") + "}")
                    .post(PFAD + "/zuruecksetzen");
            assertThat(zurueck.statusCode()).as(zurueck.asString()).isEqualTo(200);
        }
        assertThat(given().auth().oauth2(urinet).get("/api/v1/konfiguration")
                .jsonPath().getString("einstellungen.branding.name")).isEqualTo(bisher);
        assertThat(given().queryParam("domain", "urinet.test.invalid").get("/api/v1/branding").asString())
                .isEqualTo(brandingVorher.asString());
    }

    @Test
    void wissenWirdVersioniertUndVonBeidenSchnittstellenVerwendet() throws Exception {
        for (String code : new String[] {"urinet", "vhf-gsk"}) {
            if (!imRegister(code)) {
                provisionierung.anlegen(code, null, null);
            }
        }
        String urinet = Testanmeldung.token("inhaber-urinet");
        String vhf = Testanmeldung.token("inhaber-vhf-gsk");
        String andererMandant = given().auth().oauth2(vhf).get(PFAD).asString();
        String wissenPfad = "/api/v1/wissensbasis/einstellungen";
        Response vorher = given().auth().oauth2(urinet).get(wissenPfad);
        assertThat(vorher.statusCode()).as(vorher.asString()).isEqualTo(200);
        try {
            String body = "{\"budgetTokens\":123456,\"lintBudgetTokens\":234567,"
                    + "\"lintZeitplan\":\"0 0 23 ? * MON\",\"monatsbudgetTokens\":345678}";
            Response gespeichert = given().auth().oauth2(urinet).header("If-Match", vorher.getHeader("ETag"))
                    .contentType("application/json").body(body).put(wissenPfad);
            assertThat(gespeichert.statusCode()).as(gespeichert.asString()).isEqualTo(200);
            assertThat(gespeichert.getHeader("ETag")).isNotEqualTo(vorher.getHeader("ETag"));
            Response katalog = given().auth().oauth2(urinet).get(PFAD);
            assertThat(katalog.statusCode()).as(katalog.asString()).isEqualTo(200);
            String budget = "katalog.find { it.schluessel == 'wissen.budgetTokens' }";
            assertThat(katalog.jsonPath().getInt(budget + ".standard")).isEqualTo(600000);
            assertThat(katalog.jsonPath().getInt(budget + ".aktuellerWert")).isEqualTo(123456);
            assertThat(katalog.jsonPath().getBoolean(budget + ".eigenerWert")).isTrue();
            String plan = "katalog.find { it.schluessel == 'wissen.lintZeitplan.wochentag' }";
            assertThat(katalog.jsonPath().getString(plan + ".standard")).isEqualTo("SUNDAY");
            assertThat(katalog.jsonPath().getString(plan + ".aktuellerWert")).isEqualTo("MONDAY");
            assertThat(katalog.jsonPath().getBoolean(plan + ".eigenerWert")).isTrue();
            assertThat(katalog.jsonPath().getLong("betrieb.wissenMonatsbudgetTokens")).isEqualTo(345678);
            String etag = katalog.getHeader("ETag");
            assertThat(given().auth().oauth2(urinet).contentType("application/json").body(body)
                    .put(wissenPfad).statusCode()).isEqualTo(428);
            assertThat(given().auth().oauth2(urinet).header("If-Match", vorher.getHeader("ETag"))
                    .contentType("application/json").body(body).put(wissenPfad).statusCode()).isEqualTo(412);
            assertThat(given().auth().oauth2(urinet).header("If-Match", etag).contentType("application/json")
                    .body("{\"monatsbudgetTokens\":2000001}").put(wissenPfad).statusCode()).isEqualTo(409);
            assertThat(given().auth().oauth2(urinet).header("If-Match", etag).contentType("application/json")
                    .body("{\"lintZeitplan\":\"0 0/15 * * * ?\"}").put(wissenPfad).statusCode()).isEqualTo(422);
            Response aenderung = patch(urinet, etag, "{\"wissen\":{\"budgetTokens\":234567}}");
            assertThat(aenderung.statusCode()).as(aenderung.asString()).isEqualTo(200);
            Response live = given().auth().oauth2(urinet).get(wissenPfad);
            assertThat(live.jsonPath().getInt("budgetTokens")).isEqualTo(234567);
            assertThat(live.getHeader("ETag")).isEqualTo(aenderung.getHeader("ETag"));
            try (Connection c = datenbank.getConnection(); PreparedStatement sql = c.prepareStatement(
                    "select budget_tokens from m_urinet.wissens_einstellung where id = 1"); ResultSet rs = sql.executeQuery()) {
                assertThat(rs.next()).isTrue();
                assertThat(rs.getInt(1)).isEqualTo(234567);
            }
            assertThat(given().auth().oauth2(vhf).get(PFAD).asString()).isEqualTo(andererMandant);
        } finally {
            String etag = given().auth().oauth2(urinet).get(wissenPfad).getHeader("ETag");
            Response wiederhergestellt = given().auth().oauth2(urinet).header("If-Match", etag)
                    .contentType("application/json").body(vorher.asString()).put(wissenPfad);
            assertThat(wiederhergestellt.statusCode()).as(wiederhergestellt.asString()).isEqualTo(200);
        }
    }

    @Test
    void wissenPutBehaeltTeilweiseGeerbtenZeitplan() throws Exception {
        if (!imRegister("urinet")) {
            provisionierung.anlegen("urinet", null, null);
        }
        String token = Testanmeldung.token("inhaber-urinet");
        Response vorher = given().auth().oauth2(token).get("/api/v1/konfiguration");
        try {
            Response teilplan = patch(token, vorher.getHeader("ETag"),
                    "{\"wissen\":{\"lintZeitplan\":{\"wochentag\":\"MONDAY\",\"stunde\":null}}}");
            assertThat(teilplan.statusCode()).as(teilplan.asString()).isEqualTo(200);
            Response wissen = given().auth().oauth2(token).get("/api/v1/wissensbasis/einstellungen");
            assertThat(wissen.jsonPath().getString("lintZeitplan")).isEqualTo("0 0 4 ? * MON");
            Response gespeichert = given().auth().oauth2(token).header("If-Match", wissen.getHeader("ETag"))
                    .contentType("application/json").body(wissen.asString()).put("/api/v1/wissensbasis/einstellungen");
            assertThat(gespeichert.statusCode()).as(gespeichert.asString()).isEqualTo(200);
            Response aktuell = given().auth().oauth2(token).get("/api/v1/konfiguration");
            assertThat(aktuell.jsonPath().getString("einstellungen.wissen.lintZeitplan.wochentag")).isEqualTo("MONDAY");
            assertThat(aktuell.jsonPath().getString("einstellungen.wissen.lintZeitplan.stunde")).isNull();
        } finally {
            String etag = given().auth().oauth2(token).get("/api/v1/konfiguration").getHeader("ETag");
            Response zurueck = given().auth().oauth2(token).header("If-Match", etag).contentType("application/json")
                    .body("{\"version\":" + vorher.jsonPath().getInt("basisVersion") + "}")
                    .post(PFAD + "/zuruecksetzen");
            assertThat(zurueck.statusCode()).as(zurueck.asString()).isEqualTo(200);
        }
    }

    @Test
    void chunkedAnfragenWerdenBeimEmpfangBegrenzt() throws Exception {
        if (!imRegister("urinet")) {
            provisionierung.anlegen("urinet", null, null);
        }
        String token = Testanmeldung.token("inhaber-urinet");
        for (String[] anfrage : new String[][] {
                {"PATCH", PFAD}, {"PATCH", "/api/v1/mandant/%65instellungen/"},
                {"POST", PFAD + "/vorschau"}, {"POST", PFAD + "/zuruecksetzen"},
                {"PUT", "/api/v1/wissensbasis/einstellungen"},
                {"PUT", "/api/v1/wissensbasis/%65instellungen/"}
        }) {
            try (Socket socket = new Socket("127.0.0.1", RestAssured.port)) {
                socket.setSoTimeout(10_000);
                String kopf = anfrage[0] + " " + anfrage[1] + " HTTP/1.1\r\nHost: localhost\r\n"
                        + "Authorization: Bearer " + token + "\r\n"
                        + "Content-Type: application/json\r\nTransfer-Encoding: chunked\r\nConnection: close\r\n\r\n";
                var aus = socket.getOutputStream();
                aus.write(kopf.getBytes(StandardCharsets.US_ASCII));
                aus.write("4001\r\n".getBytes(StandardCharsets.US_ASCII));
                aus.write(" ".repeat(16 * 1024 + 1).getBytes(StandardCharsets.US_ASCII));
                aus.write("\r\n".getBytes(StandardCharsets.US_ASCII));
                aus.flush();
                BufferedReader leser = new BufferedReader(
                        new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
                assertThat(leser.readLine()).as(anfrage[1]).contains(" 413 ");
            }
        }
        String etag = given().auth().oauth2(token).get("/api/v1/konfiguration").getHeader("ETag");
        HttpURLConnection verbindung = (HttpURLConnection) URI.create("http://127.0.0.1:" + RestAssured.port
                + PFAD + "/vorschau").toURL().openConnection();
        verbindung.setRequestMethod("POST");
        verbindung.setDoOutput(true);
        verbindung.setChunkedStreamingMode(1024);
        verbindung.setRequestProperty("Authorization", "Bearer " + token);
        verbindung.setRequestProperty("Content-Type", "application/json");
        verbindung.setRequestProperty("If-Match", etag);
        try (var aus = verbindung.getOutputStream()) {
            aus.write(("{}" + " ".repeat(16 * 1024 - 2)).getBytes(StandardCharsets.US_ASCII));
        }
        assertThat(verbindung.getResponseCode()).isEqualTo(200);
        verbindung.disconnect();

        verbindung = (HttpURLConnection) URI.create("http://127.0.0.1:" + RestAssured.port
                + "/api/v1/wissensbasis/einstellungen").toURL().openConnection();
        verbindung.setRequestMethod("PUT");
        verbindung.setDoOutput(true);
        verbindung.setChunkedStreamingMode(1024);
        verbindung.setRequestProperty("Authorization", "Bearer " + token);
        verbindung.setRequestProperty("Content-Type", "application/json");
        verbindung.setRequestProperty("If-Match", etag);
        String ungueltig = "{\"unbekannt\":true}";
        try (var aus = verbindung.getOutputStream()) {
            aus.write((ungueltig + " ".repeat(16 * 1024 - ungueltig.length())).getBytes(StandardCharsets.US_ASCII));
        }
        assertThat(verbindung.getResponseCode()).isEqualTo(422);
        verbindung.disconnect();
    }

    private static Response patch(String token, String etag, String body) {
        var anfrage = given().auth().oauth2(token).contentType("application/merge-patch+json").body(body);
        if (etag != null) {
            anfrage.header("If-Match", etag);
        }
        return anfrage.patch(PFAD);
    }

    private boolean wartenAufKonfigurationsSperrwartende(int anzahl) throws Exception {
        long ende = System.nanoTime() + Duration.ofSeconds(10).toNanos();
        do {
            try (Connection verbindung = datenbank.getConnection();
                 var abfrage = verbindung.prepareStatement("""
                         select count(*) from pg_stat_activity
                         where pid <> pg_backend_pid() and state = 'active' and wait_event_type = 'Lock'
                           and wait_event = 'advisory' and query ilike '%pg_advisory_xact_lock%'
                         """);
                 var zeile = abfrage.executeQuery()) {
                zeile.next();
                if (zeile.getInt(1) >= anzahl) {
                    return true;
                }
            }
            TimeUnit.MILLISECONDS.sleep(20);
        } while (System.nanoTime() < ende);
        return false;
    }

    private boolean imRegister(String code) throws Exception {
        try (Connection verbindung = datenbank.getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement("select 1 from public.mandant where code = ?")) {
            abfrage.setString(1, code);
            try (ResultSet zeile = abfrage.executeQuery()) {
                return zeile.next();
            }
        }
    }
}
