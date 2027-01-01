package ch.urinet.archiv.benutzer.adapter.out.keycloak;

import ch.urinet.archiv.benutzer.application.IdentitaetsDienst;
import ch.urinet.archiv.benutzer.application.IdentitaetsDienst.AnlageException;
import ch.urinet.archiv.benutzer.application.IdentitaetsDienst.Aenderung;
import ch.urinet.archiv.benutzer.application.IdentitaetsDienst.KonfliktException;
import ch.urinet.archiv.benutzer.application.IdentitaetsDienst.Neuanlage;
import ch.urinet.archiv.benutzer.application.IdentitaetsDienst.ErforderlicheAktion;
import ch.urinet.archiv.benutzer.application.AbgleichIdentitaet.RealmBenutzer;
import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.gemeinsam.LogMitschnitt;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.tomakehurst.wiremock.WireMockServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.absent;
import static com.github.tomakehurst.wiremock.client.WireMock.delete;
import static com.github.tomakehurst.wiremock.client.WireMock.deleteRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.equalToJson;
import static com.github.tomakehurst.wiremock.client.WireMock.put;
import static com.github.tomakehurst.wiremock.client.WireMock.putRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.matchingJsonPath;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.stubbing.Scenario.STARTED;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathMatching;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class KeycloakAdminAdapterTest {

    private static final String TOKEN = "/realms/urinet-archiv/protocol/openid-connect/token";
    private static final String REALM = "/admin/realms/urinet-archiv";
    private static final String USERS = "/admin/realms/urinet-archiv/users";

    private WireMockServer server;
    private LogMitschnitt log;
    private final List<Integer> dienstkontoAlarme = new CopyOnWriteArrayList<>();

    @BeforeEach
    void starten() {
        server = new WireMockServer(options().dynamicPort());
        server.start();
        log = LogMitschnitt.starten();
    }

    @AfterEach
    void stoppen() {
        log.close();
        server.stop();
    }

    @Test
    void fehlendeVerbindungsdatenMeldenDienstAlsNichtErreichbar() {
        KeycloakAdminAdapter ohneAdresse = new KeycloakAdminAdapter(new ObjectMapper(), null, "urinet-archiv",
                "archiv-verwaltung", "synthetic-client-secret", "archiv-pwa", "", Duration.ofSeconds(2),
                Duration.ofSeconds(1), Clock.systemUTC(), dienstkontoAlarme::add);
        KeycloakAdminAdapter ohneSecret = new KeycloakAdminAdapter(new ObjectMapper(), server.baseUrl(),
                "urinet-archiv", "archiv-verwaltung", "", "archiv-pwa", "", Duration.ofSeconds(2),
                Duration.ofSeconds(1), Clock.systemUTC(), dienstkontoAlarme::add);

        assertThatThrownBy(ohneAdresse::verbindungPruefen)
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.IDENTITAETSDIENST_NICHT_ERREICHBAR));
        assertThatThrownBy(ohneSecret::verbindungPruefen)
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.IDENTITAETSDIENST_NICHT_ERREICHBAR));
        server.verify(0, postRequestedFor(urlPathEqualTo(TOKEN)));
    }

    @Test
    void emailAenderungSetztBestaetigungZurueckOhneMandantZuAendern() {
        tokenAntwort();
        server.stubFor(get(urlPathEqualTo(USERS + "/benutzer-1"))
                .willReturn(okJson("""
                        {"id":"benutzer-1","email":"alt@example.invalid","emailVerified":true,
                         "attributes":{"mandant":["urinet"]}}
                        """)));
        server.stubFor(put(urlPathEqualTo(USERS + "/benutzer-1"))
                .willReturn(aResponse().withStatus(204)));

        adapter(Duration.ofSeconds(2), Duration.ofSeconds(1))
                .aktualisieren("urinet", "benutzer-1", new Aenderung("neu@example.invalid", null, null));

        server.verify(putRequestedFor(urlPathEqualTo(USERS + "/benutzer-1"))
                .withRequestBody(equalToJson("""
                        {"id":"benutzer-1","email":"neu@example.invalid","emailVerified":false,
                         "attributes":{"mandant":["urinet"]}}
                        """)));
        assertThat(log.volltext()).doesNotContain("alt@example.invalid", "neu@example.invalid");
    }

    @Test
    void anlegenNormalisiertRandLeerzeichenVorDemKeycloakKonflikt() {
        tokenAntwort();
        server.stubFor(post(urlPathEqualTo(USERS)).willReturn(aResponse().withStatus(409)));
        var adapter = adapter(Duration.ofSeconds(2), Duration.ofSeconds(1));
        String email = "belegt@example.invalid";

        for (String variante : List.of(email, email.toUpperCase(java.util.Locale.ROOT), " " + email + " ")) {
            assertThatThrownBy(() -> adapter.anlegen("urinet",
                    new Neuanlage("synthetic-user", variante, "Ada", "Muster"), Rolle.MITARBEITER))
                    .isInstanceOf(KonfliktException.class);
        }
        server.verify(2, postRequestedFor(urlPathEqualTo(USERS))
                .withRequestBody(matchingJsonPath("$.email", equalTo(email))));
        server.verify(1, postRequestedFor(urlPathEqualTo(USERS))
                .withRequestBody(matchingJsonPath("$.email", equalTo(email.toUpperCase(java.util.Locale.ROOT)))));
        server.verify(0, putRequestedFor(urlPathEqualTo(USERS + "/benutzer-1/execute-actions-email")));
    }

    @Test
    void emailAendernNormalisiertRandLeerzeichenVorDemKeycloakKonflikt() {
        tokenAntwort();
        server.stubFor(get(urlPathEqualTo(USERS + "/benutzer-1"))
                .willReturn(okJson("""
                        {"id":"benutzer-1","email":"alt@example.invalid",
                         "attributes":{"mandant":["urinet"]}}
                        """)));
        server.stubFor(put(urlPathEqualTo(USERS + "/benutzer-1")).willReturn(aResponse().withStatus(409)));
        var adapter = adapter(Duration.ofSeconds(2), Duration.ofSeconds(1));
        String email = "belegt@example.invalid";

        for (String variante : List.of(email, email.toUpperCase(java.util.Locale.ROOT), " " + email + " ")) {
            assertThatThrownBy(() -> adapter.aktualisieren("urinet", "benutzer-1",
                    new Aenderung(variante, null, null))).isInstanceOf(KonfliktException.class);
        }
        server.verify(2, putRequestedFor(urlPathEqualTo(USERS + "/benutzer-1"))
                .withRequestBody(matchingJsonPath("$.email", equalTo(email))));
        server.verify(1, putRequestedFor(urlPathEqualTo(USERS + "/benutzer-1"))
                .withRequestBody(matchingJsonPath("$.email", equalTo(email.toUpperCase(java.util.Locale.ROOT)))));
    }

    @Test
    void anmeldesperreWirdMandantengeprueftUndOhneIpVerarbeitet() {
        tokenAntwort();
        server.stubFor(get(urlPathEqualTo(USERS + "/benutzer-1"))
                .willReturn(okJson("{\"id\":\"benutzer-1\",\"attributes\":{\"mandant\":[\"urinet\"]}}")));
        String sperre = "/admin/realms/urinet-archiv/attack-detection/brute-force/users/benutzer-1";
        server.stubFor(get(urlPathEqualTo(sperre))
                .willReturn(okJson("{\"disabled\":true,\"lastIPFailure\":\"synthetische-ip\"}")));
        var adapter = adapter(Duration.ofSeconds(2), Duration.ofSeconds(1));

        assertThat(adapter.anmeldungGesperrt("urinet", "benutzer-1")).isTrue();
        assertThatThrownBy(() -> adapter.anmeldungGesperrt("vhf-gsk", "benutzer-1"))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.NICHT_GEFUNDEN));
        server.verify(1, getRequestedFor(urlPathEqualTo(sperre)));
        assertThat(log.volltext()).doesNotContain("synthetische-ip");
    }

    @Test
    void sperreAufhebenWirdUeberDenAdapterAusgefuehrt() {
        tokenAntwort();
        benutzerStub("benutzer-1", "urinet");
        String sperre = "/admin/realms/urinet-archiv/attack-detection/brute-force/users/benutzer-1";
        server.stubFor(delete(urlPathEqualTo(sperre)).willReturn(aResponse().withStatus(204)));
        var adapter = adapter(Duration.ofSeconds(2), Duration.ofSeconds(1));

        assertThatThrownBy(() -> adapter.sperreAufheben("vhf-gsk", "benutzer-1"))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.NICHT_GEFUNDEN));
        server.verify(0, deleteRequestedFor(urlPathEqualTo(sperre)));

        adapter.sperreAufheben("urinet", "benutzer-1");
        server.verify(1, deleteRequestedFor(urlPathEqualTo(sperre)));
    }

    @Test
    void abgelehntesDienstkontoWirdAls502Abgebildet() {
        server.stubFor(post(urlPathEqualTo(TOKEN)).willReturn(aResponse().withStatus(401)
                .withBody("{\"error_description\":\"Client not found: synthetic private detail\"}")));

        assertThatThrownBy(() -> adapter(Duration.ofSeconds(2), Duration.ofSeconds(1)).verbindungPruefen())
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.IDENTITAETSDIENST_FEHLER));
        assertThat(log.volltext()).contains("Kategorie CLIENT_UNBEKANNT")
                .contains("Operation POST /protocol/openid-connect/token")
                .doesNotContain("Client not found", "synthetic private detail");
        assertThat(dienstkontoAlarme).containsExactly(401);
        server.verify(1, postRequestedFor(urlPathEqualTo(TOKEN)));
    }

    @Test
    void einladungsfehlerLoggenNurEineFesteKategorie() {
        tokenAntwort();
        String id = "9a735b70-5648-42db-8391-1abe070391cb";
        benutzerStub(id, "urinet");
        KeycloakAdminAdapter adapter = adapter(Duration.ofSeconds(2), Duration.ofSeconds(1));
        String[][] faelle = {
                {"{\"errorMessage\":\"Invalid redirect uri: private@example.invalid\"}", "REDIRECT_URI_UNGUELTIG"},
                {"{\"error\":\"invalid_request\",\"error_description\":\"Invalid parameter: redirect_uri\"}",
                        "REDIRECT_URI_UNGUELTIG"},
                {"{\"error\":\"Client not found: private-client\"}", "CLIENT_UNBEKANNT"},
                {"{\"errorMessage\":\"User email missing: private@example.invalid\"}", "EMAIL_FEHLT"},
                {"{\"errorMessage\":\"Failed to send execute actions email: private SMTP detail\"}",
                        "MAILVERSAND_FEHLGESCHLAGEN"},
                {"{\"errorMessage\":\"unknown private detail\"}", "SONSTIGE"},
                {"kein JSON mit private detail", "SONSTIGE"},
                {"{\"errorMessage\":{\"text\":\"Invalid redirect uri\"}}", "SONSTIGE"}
        };
        for (String[] fall : faelle) {
            server.stubFor(put(urlPathEqualTo(USERS + "/" + id + "/execute-actions-email"))
                    .willReturn(aResponse().withStatus(400).withBody(fall[0])));
            int vorher = log.eintraege().size();
            assertThatThrownBy(() -> adapter.einladen("urinet", id,
                    Set.of(ErforderlicheAktion.VERIFY_EMAIL), Duration.ofHours(1)))
                    .isInstanceOfSatisfying(FachFehler.class, fehler -> {
                        assertThat(fehler.code()).isEqualTo(Fehlercode.IDENTITAETSDIENST_FEHLER);
                        assertThat(fehler.getMessage()).isEqualTo("IDENTITAETSDIENST_FEHLER");
                    });
            assertThat(log.eintraege().subList(vorher, log.eintraege().size()))
                    .anySatisfy(eintrag -> assertThat(log.nachricht(eintrag))
                            .contains("Operation PUT /users/{id}/execute-actions-email", "Kategorie " + fall[1])
                            .doesNotContain(id));
        }
        assertThat(log.volltext()).doesNotContain(
                "Invalid redirect uri", "Invalid parameter", "redirect_uri", "Client not found",
                "User email missing", "Failed to send execute actions email", "private@example.invalid",
                "private-client", "private SMTP detail", "unknown private detail", "kein JSON mit private detail");
    }

    @Test
    void abgelehnteAnlageLoggtNurDiePfadschablone() {
        tokenAntwort();
        server.stubFor(post(urlPathEqualTo(USERS)).willReturn(aResponse().withStatus(400)
                .withBody("{\"errorMessage\":\"private@example.invalid\"}")));
        String email = "private@example.invalid";

        assertThatThrownBy(() -> adapter(Duration.ofSeconds(2), Duration.ofSeconds(1)).anlegen("urinet",
                new Neuanlage("synthetic-user", email, "Ada", "Muster"), Rolle.MITARBEITER))
                .isInstanceOf(FachFehler.class);

        assertThat(log.volltext()).contains("Operation POST /users", "Kategorie SONSTIGE")
                .doesNotContain(email, "synthetic-user");
    }

    @Test
    void abgelehnteRollenzuweisungLoggtNurDiePfadschablone() {
        tokenAntwort();
        String id = "9a735b70-5648-42db-8391-1abe070391cb";
        benutzerStub(id, "urinet");
        server.stubFor(get(urlPathEqualTo(USERS + "/" + id + "/role-mappings/realm")).willReturn(okJson("[]")));
        server.stubFor(get(urlPathEqualTo(USERS + "/" + id + "/role-mappings/realm/available"))
                .willReturn(okJson("[{\"id\":\"role-1\",\"name\":\"mitarbeiter\"}]")));
        server.stubFor(post(urlPathEqualTo(USERS + "/" + id + "/role-mappings/realm"))
                .willReturn(aResponse().withStatus(400).withBody("{\"error\":\"private detail\"}")));

        assertThatThrownBy(() -> adapter(Duration.ofSeconds(2), Duration.ofSeconds(1))
                .rolleSetzen("urinet", id, Rolle.MITARBEITER))
                .isInstanceOf(FachFehler.class);

        assertThat(log.volltext()).contains("Operation POST /users/{id}/role-mappings/realm", "Kategorie SONSTIGE")
                .doesNotContain(id, "private detail");
    }

    @Test
    void abgleichLiestAuchFehlendeUndMehrwertigeMandantenOhnePersonenangaben() {
        String ersteId = "9a735b70-5648-42db-8391-1abe070391cb";
        String zweiteId = "2db61293-0570-4410-93dd-5d6e611a0049";
        tokenAntwort();
        server.stubFor(get(urlPathEqualTo(USERS)).withQueryParam("first", equalTo("50"))
                .withQueryParam("max", equalTo("50"))
                .willReturn(okJson("""
                        [{"id":"%s","username":"synthetisch-privat"},
                         {"id":"%s","email":"privat@example.invalid",
                          "attributes":{"mandant":["urinet","vhf-gsk"]}}]
                        """.formatted(ersteId, zweiteId))));
        server.stubFor(get(urlPathEqualTo(USERS + "/" + ersteId + "/role-mappings/realm"))
                .willReturn(okJson("[{\"name\":\"inhaber\"}]")));
        server.stubFor(get(urlPathEqualTo(USERS + "/" + zweiteId + "/role-mappings/realm"))
                .willReturn(okJson("[{\"name\":\"mitarbeiter\"},{\"name\":\"treuhaender\"}]")));

        var seite = adapter(Duration.ofSeconds(2), Duration.ofSeconds(1)).seite(1);

        assertThat(seite).containsExactly(
                new RealmBenutzer(UUID.fromString(ersteId), List.of(), Set.of(Rolle.INHABER)),
                new RealmBenutzer(UUID.fromString(zweiteId), List.of("urinet", "vhf-gsk"),
                        Set.of(Rolle.MITARBEITER, Rolle.TREUHAENDER)));
        assertThat(seite.toString()).doesNotContain("synthetisch-privat", "privat@example.invalid", "vhf-gsk");
        assertThat(log.volltext()).doesNotContain("synthetisch-privat", "privat@example.invalid");
        server.verify(1, getRequestedFor(urlPathEqualTo(USERS)).withQueryParam("first", equalTo("50"))
                .withQueryParam("max", equalTo("50")));
    }

    @Test
    void abgleichErhaeltUnbekannteRealmRollen() {
        String id = "9a735b70-5648-42db-8391-1abe070391cb";
        tokenAntwort();
        server.stubFor(get(urlPathEqualTo(USERS)).withQueryParam("first", equalTo("0"))
                .withQueryParam("max", equalTo("50"))
                .willReturn(okJson("""
                        [{"id":"%s","attributes":{"mandant":["urinet"]}}]
                        """.formatted(id))));
        server.stubFor(get(urlPathEqualTo(USERS + "/" + id + "/role-mappings/realm"))
                .willReturn(okJson("[{\"name\":\"fremde-rolle\"}]")));

        assertThat(adapter(Duration.ofSeconds(2), Duration.ofSeconds(1)).seite(0).getFirst().fremdeRollen())
                .containsExactly("fremde-rolle");
    }

    @Test
    void passkeyKennungenNurDesMandantenNurPasskeysUndOhneCredentialId() {
        String eigener = "9a735b70-5648-42db-8391-1abe070391cb";
        String fremder = "0b735b70-5648-42db-8391-1abe070391cc";
        tokenAntwort();
        server.stubFor(get(urlPathEqualTo(USERS + "/count")).withQueryParam("q", equalTo("mandant:urinet"))
                .willReturn(okJson("2")));
        server.stubFor(get(urlPathEqualTo(USERS)).withQueryParam("first", equalTo("0"))
                .withQueryParam("max", equalTo("50"))
                .willReturn(okJson("""
                        [{"id":"%s","attributes":{"mandant":["urinet"]}},
                         {"id":"%s","attributes":{"mandant":["vhf-gsk"]}}]
                        """.formatted(eigener, fremder))));
        server.stubFor(get(urlPathEqualTo(USERS + "/" + eigener + "/credentials")).willReturn(okJson("""
                [{"id":"pw-1","type":"password"},{"id":"otp-1","type":"otp"},
                 {"id":"pk-1","type":"webauthn-passwordless","userLabel":"Geraet A","createdDate":1766476800000},
                 {"id":"wa-1","type":"webauthn"}]
                """)));

        var kennungen = adapter(Duration.ofSeconds(2), Duration.ofSeconds(1)).passkeyKennungen("urinet")
                .orElseThrow();

        assertThat(kennungen).containsExactly(new IdentitaetsDienst.PasskeyKennung(eigener,
                KeycloakAdminAdapter.passkeyKennung("pk-1"), Instant.ofEpochMilli(1766476800000L)));
        assertThat(kennungen.getFirst().kennung()).hasSize(12).doesNotContain("pk-1");
        assertThat(kennungen.toString()).doesNotContain("Geraet");
        server.verify(0, getRequestedFor(urlPathEqualTo(USERS + "/" + fremder + "/credentials")));
    }

    @Test
    void passkeyKennungenBrechenBeiGeaenderterBenutzerzahlAb() {
        tokenAntwort();
        var ersteSeite = new ObjectMapper().createArrayNode();
        for (int i = 0; i < 50; i++) {
            ersteSeite.addObject().put("id", "benutzer-" + i).putObject("attributes").putArray("mandant")
                    .add("urinet");
        }
        server.stubFor(get(urlPathEqualTo(USERS + "/count")).withQueryParam("q", equalTo("mandant:urinet"))
                .inScenario("Benutzerzahl")
                .whenScenarioStateIs(STARTED)
                .willReturn(okJson("51"))
                .willSetStateTo("Nach erster Seite"));
        server.stubFor(get(urlPathEqualTo(USERS + "/count")).withQueryParam("q", equalTo("mandant:urinet"))
                .inScenario("Benutzerzahl")
                .whenScenarioStateIs("Nach erster Seite")
                .willReturn(okJson("50")));
        server.stubFor(get(urlPathEqualTo(USERS)).withQueryParam("q", equalTo("mandant:urinet"))
                .withQueryParam("first", equalTo("0")).withQueryParam("max", equalTo("50"))
                .willReturn(okJson(ersteSeite.toString())));
        server.stubFor(get(urlPathMatching(USERS + "/benutzer-[0-9]+/credentials")).willReturn(okJson("[]")));
        var adapter = adapter(Duration.ofSeconds(2), Duration.ofSeconds(1));

        assertThatThrownBy(() -> adapter.passkeyKennungen("urinet"))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.IDENTITAETSDIENST_FEHLER));
        server.verify(0, getRequestedFor(urlPathEqualTo(USERS)).withQueryParam("first", equalTo("50")));
    }

    @Test
    void abgleichMeldetTechnischeKeycloakRollenNichtAlsFremd() {
        String id = "9a735b70-5648-42db-8391-1abe070391cb";
        tokenAntwort();
        server.stubFor(get(urlPathEqualTo(USERS)).withQueryParam("first", equalTo("0"))
                .withQueryParam("max", equalTo("50"))
                .willReturn(okJson("""
                        [{"id":"%s","attributes":{"mandant":["urinet"]}}]
                        """.formatted(id))));
        server.stubFor(get(urlPathEqualTo(USERS + "/" + id + "/role-mappings/realm"))
                .willReturn(okJson("""
                        [{"name":"default-roles-urinet-archiv"},{"name":"offline_access"},
                         {"name":"uma_authorization"},{"name":"inhaber"},{"name":"fremde-rolle"}]
                        """)));

        assertThat(adapter(Duration.ofSeconds(2), Duration.ofSeconds(1)).seite(0).getFirst().fremdeRollen())
                .containsExactly("fremde-rolle");
    }

    @Test
    void abgleichWeistUngueltigeRealmAntwortZurueck() {
        tokenAntwort();
        server.stubFor(get(urlPathEqualTo(USERS)).willReturn(okJson("""
                [{"id":"9a735b70-5648-42db-8391-1abe070391cb","attributes":{"mandant":"urinet"}}]
                """)));
        var adapter = adapter(Duration.ofSeconds(2), Duration.ofSeconds(1));

        assertThatThrownBy(() -> adapter.seite(0)).isInstanceOfSatisfying(FachFehler.class,
                fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.IDENTITAETSDIENST_FEHLER));
        assertThatThrownBy(() -> adapter.seite(-1)).isInstanceOf(IllegalArgumentException.class);
        server.verify(0, getRequestedFor(urlPathMatching(USERS + "/.*/role-mappings/realm")));
    }

    @Test
    void abgelehnteAdminAnfrageIst502UndEnthaeltKeineKeycloakMeldung() {
        tokenAntwort();
        server.stubFor(get(urlPathEqualTo(USERS + "/benutzer-1"))
                .willReturn(aResponse().withStatus(401).withBody("{\"error\":\"synthetic private detail\"}")));

        assertThatThrownBy(() -> adapter(Duration.ofSeconds(2), Duration.ofSeconds(1))
                .benutzerLesen("urinet", "benutzer-1"))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.IDENTITAETSDIENST_FEHLER));
        assertThat(log.volltext()).doesNotContain("synthetic private detail");
        assertThat(dienstkontoAlarme).containsExactly(401);
    }

    @Test
    void lesefehlerWirdGenauEinmalNach200MillisekundenWiederholt() {
        tokenAntwort();
        server.stubFor(get(urlPathEqualTo(USERS + "/benutzer-1"))
                .inScenario("einmalige-wiederholung")
                .whenScenarioStateIs("Started")
                .willReturn(aResponse().withStatus(503))
                .willSetStateTo("zweiter-versuch"));
        server.stubFor(get(urlPathEqualTo(USERS + "/benutzer-1"))
                .inScenario("einmalige-wiederholung")
                .whenScenarioStateIs("zweiter-versuch")
                .willReturn(aResponse().withStatus(404)));

        long start = System.nanoTime();
        assertThatThrownBy(() -> adapter(Duration.ofSeconds(2), Duration.ofSeconds(1))
                .benutzerLesen("urinet", "benutzer-1"))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.NICHT_GEFUNDEN));

        assertThat(TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start)).isGreaterThanOrEqualTo(200);
        server.verify(2, getRequestedFor(urlPathEqualTo(USERS + "/benutzer-1")));
    }

    @Test
    void lesefehlerNachTransportwiederholungWirdNichtEinDrittesMalGesendet() {
        tokenAntwort();
        server.stubFor(get(urlPathEqualTo(USERS + "/benutzer-1"))
                .inScenario("transportfehler")
                .whenScenarioStateIs("Started")
                .willReturn(aResponse().withStatus(500).withFixedDelay(500))
                .willSetStateTo("zweiter-versuch"));
        server.stubFor(get(urlPathEqualTo(USERS + "/benutzer-1"))
                .inScenario("transportfehler")
                .whenScenarioStateIs("zweiter-versuch")
                .willReturn(aResponse().withStatus(503))
                .willSetStateTo("dritter-versuch"));
        server.stubFor(get(urlPathEqualTo(USERS + "/benutzer-1"))
                .inScenario("transportfehler")
                .whenScenarioStateIs("dritter-versuch")
                .willReturn(aResponse().withStatus(404)));

        assertThatThrownBy(() -> adapter(Duration.ofSeconds(1), Duration.ofMillis(100))
                .benutzerLesen("urinet", "benutzer-1"))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code())
                                .isEqualTo(Fehlercode.IDENTITAETSDIENST_NICHT_ERREICHBAR));

        server.verify(2, getRequestedFor(urlPathEqualTo(USERS + "/benutzer-1")));
    }

    @Test
    void schutzschalterOeffnetNachDreiFehlernUndVerhindertWeitereAufrufe() {
        tokenAntwort();
        server.stubFor(get(urlPathEqualTo(USERS + "/benutzer-1")).willReturn(aResponse().withStatus(503)));
        KeycloakAdminAdapter adapter = adapter(Duration.ofSeconds(2), Duration.ofSeconds(1));

        for (int i = 0; i < 3; i++) {
            assertThatThrownBy(() -> adapter.benutzerLesen("urinet", "benutzer-1"))
                    .isInstanceOfSatisfying(FachFehler.class,
                            fehler -> assertThat(fehler.code())
                                    .isEqualTo(Fehlercode.IDENTITAETSDIENST_NICHT_ERREICHBAR));
        }
        assertThatThrownBy(() -> adapter.benutzerLesen("urinet", "benutzer-1"))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code())
                                .isEqualTo(Fehlercode.IDENTITAETSDIENST_NICHT_ERREICHBAR));

        server.verify(6, getRequestedFor(urlPathEqualTo(USERS + "/benutzer-1")));
    }

    @Test
    void schreibaufrufWirdBei5xxNichtWiederholt() {
        tokenAntwort();
        server.stubFor(post(urlPathEqualTo(USERS)).willReturn(aResponse().withStatus(503)));
        KeycloakAdminAdapter adapter = adapter(Duration.ofSeconds(2), Duration.ofSeconds(1));

        assertThatThrownBy(() -> adapter.anlegen("urinet",
                new Neuanlage("synthetic-user", "user@example.invalid", "Ada", "Muster"),
                Rolle.MITARBEITER))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code())
                                .isEqualTo(Fehlercode.IDENTITAETSDIENST_NICHT_ERREICHBAR));

        server.verify(1, postRequestedFor(urlPathEqualTo(USERS)));
    }

    @Test
    void zeitueberschreitungDesTokenabrufsIst503OhneWiederholung() {
        server.stubFor(post(urlPathEqualTo(TOKEN)).willReturn(okJson("""
                {"access_token":"synthetic-token","expires_in":300}
                """).withFixedDelay(500)));

        assertThatThrownBy(() -> adapter(Duration.ofSeconds(1), Duration.ofMillis(100)).verbindungPruefen())
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code())
                                .isEqualTo(Fehlercode.IDENTITAETSDIENST_NICHT_ERREICHBAR));

        server.verify(1, postRequestedFor(urlPathEqualTo(TOKEN)));
    }

    @Test
    void begrenztAufZweiGleichzeitigeAufrufeUndWartetFuerDenDritten200Millisekunden() throws Exception {
        tokenAntwort();
        CountDownLatch laufendeAnfragen = new CountDownLatch(2);
        server.addMockServiceRequestListener((request, response) -> {
            if (request.getUrl().startsWith(USERS + "/")) {
                laufendeAnfragen.countDown();
            }
        });
        server.stubFor(get(urlPathMatching(USERS + "/benutzer-[12]"))
                .willReturn(aResponse().withStatus(404).withFixedDelay(800)));

        KeycloakAdminAdapter adapter = adapter(Duration.ofSeconds(2), Duration.ofSeconds(1));
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            var erster = executor.submit(() -> {
                assertThatThrownBy(() -> adapter.benutzerLesen("urinet", "benutzer-1"))
                        .isInstanceOfSatisfying(FachFehler.class,
                                fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.NICHT_GEFUNDEN));
            });
            var zweiter = executor.submit(() -> {
                assertThatThrownBy(() -> adapter.benutzerLesen("urinet", "benutzer-2"))
                        .isInstanceOfSatisfying(FachFehler.class,
                                fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.NICHT_GEFUNDEN));
            });
            assertThat(laufendeAnfragen.await(2, TimeUnit.SECONDS)).isTrue();

            long start = System.nanoTime();
            assertThatThrownBy(() -> adapter.benutzerLesen("urinet", "benutzer-3"))
                    .isInstanceOfSatisfying(FachFehler.class,
                            fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.UEBERLASTET));

            assertThat(TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start)).isGreaterThanOrEqualTo(200);
            erster.get(2, TimeUnit.SECONDS);
            zweiter.get(2, TimeUnit.SECONDS);
            server.verify(2, getRequestedFor(urlPathMatching(USERS + "/benutzer-[12]")));
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void benutzerAusFremdemMandantenWirdNichtWeiterverarbeitet() {
        tokenAntwort();
        server.stubFor(get(urlPathEqualTo(USERS)).willReturn(okJson("""
                [
                  {"id":"benutzer-1","username":"eins","enabled":true,
                   "attributes":{"mandant":["urinet"]},"requiredActions":[]},
                  {"id":"benutzer-2","username":"zwei","enabled":true,
                   "attributes":{"mandant":["vhf-gsk"]},"requiredActions":[]},
                  {"id":"benutzer-3","username":"drei","enabled":true,
                   "attributes":{"mandant":[]},"requiredActions":[]},
                  {"id":"benutzer-4","username":"vier","enabled":true,
                   "attributes":{"mandant":["urinet","vhf-gsk"]},"requiredActions":[]}
                ]
                """)));
        server.stubFor(get(urlPathEqualTo(USERS + "/benutzer-1/role-mappings/realm")).willReturn(okJson("[]")));
        server.stubFor(get(urlPathEqualTo(USERS + "/benutzer-1/credentials")).willReturn(okJson("[]")));
        server.stubFor(get(urlPathEqualTo(USERS + "/benutzer-1/federated-identity"))
                .willReturn(okJson("[]")));

        var benutzer = adapter(Duration.ofSeconds(2), Duration.ofSeconds(1))
                .benutzerSuchen("urinet", "", 0);

        assertThat(benutzer).hasSize(1);
        assertThat(benutzer.getFirst().id()).isEqualTo("benutzer-1");
        server.verify(0, getRequestedFor(urlPathEqualTo(USERS + "/benutzer-2/role-mappings/realm")));
        server.verify(0, getRequestedFor(urlPathEqualTo(USERS + "/benutzer-3/role-mappings/realm")));
        server.verify(0, getRequestedFor(urlPathEqualTo(USERS + "/benutzer-4/role-mappings/realm")));
    }

    @Test
    void zielzustandUnterscheidetFehlendenEigenenUndFremdenBenutzer() {
        tokenAntwort();
        realmAntwort();
        server.stubFor(get(urlPathEqualTo(USERS + "/eigen"))
                .willReturn(okJson("{\"attributes\":{\"mandant\":[\"urinet\"]}}")));
        server.stubFor(get(urlPathEqualTo(USERS + "/fremd"))
                .willReturn(okJson("{\"attributes\":{\"mandant\":[\"vhf-gsk\"]}}")));
        server.stubFor(get(urlPathEqualTo(USERS + "/unklar")).willReturn(okJson("{\"attributes\":{}}")));
        server.stubFor(get(urlPathEqualTo(USERS + "/mehrdeutig"))
                .willReturn(okJson("{\"attributes\":{\"mandant\":[\"urinet\",\"vhf-gsk\"]}}")));
        server.stubFor(get(urlPathEqualTo(USERS + "/fehlt")).willReturn(aResponse().withStatus(404)));

        var adapter = adapter(Duration.ofSeconds(2), Duration.ofSeconds(1));

        assertThat(adapter.zielzustandLesen("urinet", "eigen")).isEqualTo(IdentitaetsDienst.Zielzustand.VORHANDEN);
        assertThat(adapter.zielzustandLesen("urinet", "fremd"))
                .isEqualTo(IdentitaetsDienst.Zielzustand.ANDERER_MANDANT);
        assertThat(adapter.zielzustandLesen("urinet", "unklar"))
                .isEqualTo(IdentitaetsDienst.Zielzustand.NICHT_EINDEUTIG);
        assertThat(adapter.zielzustandLesen("urinet", "mehrdeutig"))
                .isEqualTo(IdentitaetsDienst.Zielzustand.NICHT_EINDEUTIG);
        assertThat(adapter.zielzustandLesen("urinet", "fehlt"))
                .isEqualTo(IdentitaetsDienst.Zielzustand.NICHT_VORHANDEN);
        server.verify(5, getRequestedFor(urlPathEqualTo(REALM)));
        server.verify(0, putRequestedFor(urlPathMatching(USERS + "/.*")));
        server.verify(0, deleteRequestedFor(urlPathMatching(USERS + "/.*")));
    }

    @Test
    void realm404WirdNichtAlsFehlenderBenutzerGewertet() {
        tokenAntwort();
        server.stubFor(get(urlPathEqualTo(REALM)).willReturn(aResponse().withStatus(404)));

        assertThatThrownBy(() -> adapter(Duration.ofSeconds(2), Duration.ofSeconds(1))
                .zielzustandLesen("urinet", "fehlt"))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.IDENTITAETSDIENST_FEHLER));

        server.verify(0, getRequestedFor(urlPathEqualTo(USERS + "/fehlt")));
    }

    @Test
    void realmAntwortMussDemKonfiguriertenRealmEntsprechen() {
        tokenAntwort();
        server.stubFor(get(urlPathEqualTo(REALM)).willReturn(okJson("{\"realm\":\"anderer-realm\"}")));

        assertThatThrownBy(() -> adapter(Duration.ofSeconds(2), Duration.ofSeconds(1))
                .zielzustandLesen("urinet", "fehlt"))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.IDENTITAETSDIENST_FEHLER));

        server.verify(0, getRequestedFor(urlPathEqualTo(USERS + "/fehlt")));
    }

    @Test
    void realmAntwortMussDieErwarteteFormHaben() {
        tokenAntwort();
        server.stubFor(get(urlPathEqualTo(REALM)).willReturn(okJson("{\"realm\":42}")));

        assertThatThrownBy(() -> adapter(Duration.ofSeconds(2), Duration.ofSeconds(1))
                .zielzustandLesen("urinet", "fehlt"))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.IDENTITAETSDIENST_FEHLER));

        server.verify(0, getRequestedFor(urlPathEqualTo(USERS + "/fehlt")));
    }

    @Test
    void realm5xxVerhindertDieZielabfrage() {
        tokenAntwort();
        server.stubFor(get(urlPathEqualTo(REALM)).willReturn(aResponse().withStatus(503)));

        assertThatThrownBy(() -> adapter(Duration.ofSeconds(2), Duration.ofSeconds(1))
                .zielzustandLesen("urinet", "fehlt"))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code())
                                .isEqualTo(Fehlercode.IDENTITAETSDIENST_NICHT_ERREICHBAR));

        server.verify(2, getRequestedFor(urlPathEqualTo(REALM)));
        server.verify(0, getRequestedFor(urlPathEqualTo(USERS + "/fehlt")));
    }

    @Test
    void realmTimeoutVerhindertDieZielabfrage() {
        tokenAntwort();
        server.stubFor(get(urlPathEqualTo(REALM))
                .willReturn(aResponse().withStatus(200)
                        .withBody("{\"realm\":\"urinet-archiv\"}")
                        .withFixedDelay(500)));

        assertThatThrownBy(() -> adapter(Duration.ofSeconds(1), Duration.ofMillis(100))
                .zielzustandLesen("urinet", "fehlt"))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code())
                                .isEqualTo(Fehlercode.IDENTITAETSDIENST_NICHT_ERREICHBAR));

        server.verify(2, getRequestedFor(urlPathEqualTo(REALM)));
        server.verify(0, getRequestedFor(urlPathEqualTo(USERS + "/fehlt")));
    }

    @Test
    void benutzerSuchePrueftGrenzenUndFiltertVorDerPaginierung() throws Exception {
        tokenAntwort();
        server.stubFor(get(urlPathEqualTo(USERS)).willReturn(okJson("[]")));
        KeycloakAdminAdapter adapter = adapter(Duration.ofSeconds(2), Duration.ofSeconds(1));

        assertThat(adapter.benutzerSuchen("urinet", "probe", 2, 7)).isEmpty();
        server.verify(1, getRequestedFor(urlPathEqualTo(USERS))
                .withQueryParam("q", equalTo("mandant:urinet"))
                .withQueryParam("search", absent())
                .withQueryParam("first", equalTo("0"))
                .withQueryParam("max", equalTo("50")));
        assertThatThrownBy(() -> adapter.benutzerSuchen("urinet", "", 0, 0))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> adapter.benutzerSuchen("urinet", "", 0, 51))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> adapter.benutzerSuchen("urinet", "", Integer.MAX_VALUE, 2))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> adapter.benutzerSuchen("urinet", "x".repeat(41), 0, 7))
                .isInstanceOf(IllegalArgumentException.class);
        server.verify(1, getRequestedFor(urlPathEqualTo(USERS)));

        var zuGross = new ObjectMapper().createArrayNode();
        for (int i = 0; i < 51; i++) {
            zuGross.addObject();
        }
        server.stubFor(get(urlPathEqualTo(USERS)).willReturn(okJson(zuGross.toString())));
        assertThatThrownBy(() -> adapter.benutzerSuchen("urinet", "", 0, 1))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.IDENTITAETSDIENST_FEHLER));
    }

    @Test
    void suchergebnisseWerdenMandantengefiltertUndSeitenuebergreifendPaginiert() {
        tokenAntwort();
        var json = new ObjectMapper();
        var erste = json.createArrayNode();
        for (int i = 0; i < 50; i++) {
            var user = erste.addObject();
            user.put("id", "benutzer-" + i);
            user.put("username", "synthetisch-" + i);
            user.put("enabled", true);
            user.putArray("requiredActions");
            user.putObject("attributes").putArray("mandant").add(i == 1 ? "fremd" : "urinet");
            if (i < 3) {
                user.put("firstName", "Sonne");
            }
        }
        var zweite = json.createArrayNode();
        for (int i = 50; i < 53; i++) {
            var user = zweite.addObject();
            user.put("id", "benutzer-" + i);
            user.put("username", "synthetisch-" + i);
            user.put("email", "sonne" + i + "@example.test");
            user.put("enabled", true);
            user.putArray("requiredActions");
            user.putObject("attributes").putArray("mandant").add("urinet");
        }
        server.stubFor(get(urlPathEqualTo(USERS)).withQueryParam("q", equalTo("mandant:urinet"))
                .withQueryParam("search", absent()).withQueryParam("first", equalTo("0"))
                .withQueryParam("max", equalTo("50")).willReturn(okJson(erste.toString())));
        server.stubFor(get(urlPathEqualTo(USERS)).withQueryParam("q", equalTo("mandant:urinet"))
                .withQueryParam("search", absent()).withQueryParam("first", equalTo("50"))
                .withQueryParam("max", equalTo("50")).willReturn(okJson(zweite.toString())));
        server.stubFor(get(urlPathMatching(USERS + "/benutzer-[0-9]+/role-mappings/realm"))
                .willReturn(okJson("[]")));
        server.stubFor(get(urlPathMatching(USERS + "/benutzer-[0-9]+/credentials"))
                .willReturn(okJson("[]")));
        server.stubFor(get(urlPathMatching(USERS + "/benutzer-[0-9]+/federated-identity"))
                .willReturn(okJson("[]")));

        var ergebnis = adapter(Duration.ofSeconds(2), Duration.ofSeconds(1))
                .benutzerSuchen("urinet", "SONNE", 1, 2);
        assertThat(ergebnis).extracting(b -> b.id()).containsExactly("benutzer-50", "benutzer-51");
        server.verify(0, getRequestedFor(urlPathEqualTo(USERS + "/benutzer-1/role-mappings/realm")));
        server.verify(2, getRequestedFor(urlPathEqualTo(USERS)).withQueryParam("search", absent()));
    }

    @Test
    void positivlisteLehntNichtFreigegebeneAufrufeAb() {
        KeycloakAdminAdapter adapter = adapter(Duration.ofSeconds(2), Duration.ofSeconds(1));

        assertThatThrownBy(() -> adapter.pruefePositivliste("POST", USERS + "/benutzer-1/reset-password"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> adapter.pruefePositivliste("GET", "/admin/realms/urinet-archiv/clients"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> adapter.pruefePositivliste("DELETE",
                USERS + "/benutzer-1/consents/anderer-client"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> adapter.pruefePositivliste("POST", "/admin/realms/master/users"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> adapter.pruefePositivliste("DELETE", USERS + "/benutzer-1/credentials"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> adapter.pruefePositivliste("GET", USERS + "/benutzer-1/credentials/credential-1"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> adapter.pruefePositivliste("GET",
                "/admin/realms/urinet-archiv/roles/inhaber")).isInstanceOf(IllegalArgumentException.class);
        adapter.pruefePositivliste("GET", USERS + "/benutzer-1/credentials");
        adapter.pruefePositivliste("DELETE", USERS + "/benutzer-1/credentials/credential-1");
        adapter.pruefePositivliste("DELETE", USERS + "/benutzer-1/consents/archiv-pwa");
        adapter.pruefePositivliste("GET", USERS + "/benutzer-1/role-mappings/realm/available");
    }

    @Test
    void benutzerLesenErkenntGoogleUeberDieListeDerVerknuepfungen() {
        tokenAntwort();
        benutzerStub("benutzer-1", "urinet");
        server.stubFor(get(urlPathEqualTo(USERS + "/benutzer-1/role-mappings/realm")).willReturn(okJson("[]")));
        server.stubFor(get(urlPathEqualTo(USERS + "/benutzer-1/credentials")).willReturn(okJson("[]")));
        server.stubFor(get(urlPathEqualTo(USERS + "/benutzer-1/federated-identity")).willReturn(okJson("""
                [{"identityProvider":"github"},{"identityProvider":"google"}]
                """)));

        var benutzer = adapter(Duration.ofSeconds(2), Duration.ofSeconds(1)).benutzerLesen("urinet", "benutzer-1");

        assertThat(benutzer.google()).isTrue();
        server.verify(0, getRequestedFor(urlPathEqualTo(USERS + "/benutzer-1/federated-identity/google")));
    }

    @Test
    void benutzerLesenOhneGoogleVerknuepfungMeldetFalse() {
        tokenAntwort();
        benutzerStub("benutzer-1", "urinet");
        server.stubFor(get(urlPathEqualTo(USERS + "/benutzer-1/role-mappings/realm")).willReturn(okJson("[]")));
        server.stubFor(get(urlPathEqualTo(USERS + "/benutzer-1/credentials")).willReturn(okJson("[]")));
        server.stubFor(get(urlPathEqualTo(USERS + "/benutzer-1/federated-identity")).willReturn(okJson("""
                [{"identityProvider":"github"}]
                """)));

        assertThat(adapter(Duration.ofSeconds(2), Duration.ofSeconds(1))
                .benutzerLesen("urinet", "benutzer-1").google()).isFalse();
    }

    @Test
    void inhaberZaehlenPrueftMandantRolleUndErforderlicheAktionen() {
        tokenAntwort();
        server.stubFor(get(urlPathEqualTo(USERS))
                .withQueryParam("q", equalTo("mandant:urinet"))
                .withQueryParam("max", equalTo("50"))
                .willReturn(okJson("""
                        [{"id":"inhaber-1","username":"eins","enabled":true},
                         {"id":"inhaber-2","username":"zwei","enabled":true,"attributes":{"mandant":["urinet"]},"requiredActions":[]},
                         {"id":"inhaber-3","username":"drei","enabled":false,"attributes":{"mandant":["urinet"]},"requiredActions":[]},
                         {"id":"inhaber-4","username":"vier","enabled":true,"attributes":{"mandant":["vhf-gsk"]},"requiredActions":[]},
                         {"id":"inhaber-5","username":"fuenf","enabled":true,"attributes":{"mandant":["urinet"]},"requiredActions":["VERIFY_EMAIL"]},
                         {"id":"inhaber-6","username":"sechs","enabled":true,"attributes":{"mandant":["urinet"]}},
                         {"id":"mitarbeiter-1","enabled":true,"attributes":{"mandant":["urinet"]},"requiredActions":[]}]
                        """)));
        benutzerStub("inhaber-1", "urinet");
        server.stubFor(get(urlPathEqualTo(USERS + "/inhaber-6")).willReturn(okJson("""
                {"id":"inhaber-6","username":"sechs","enabled":true,"attributes":{"mandant":["urinet"]},
                 "requiredActions":["CONFIGURE_TOTP"]}
                """)));
        for (String id : List.of("inhaber-1", "inhaber-2", "inhaber-5", "inhaber-6")) {
            server.stubFor(get(urlPathEqualTo(USERS + "/" + id + "/role-mappings/realm"))
                    .willReturn(okJson("[{\"name\":\"inhaber\"}]")));
        }
        server.stubFor(get(urlPathEqualTo(USERS + "/mitarbeiter-1/role-mappings/realm"))
                .willReturn(okJson("[{\"name\":\"mitarbeiter\"}]")));

        long anzahl = adapter(Duration.ofSeconds(2), Duration.ofSeconds(1)).inhaberZaehlen("urinet");

        assertThat(anzahl).isEqualTo(2);
        server.verify(1, getRequestedFor(urlPathEqualTo(USERS + "/inhaber-1")));
        server.verify(1, getRequestedFor(urlPathEqualTo(USERS + "/inhaber-6")));
        server.verify(0, getRequestedFor(urlPathEqualTo(USERS + "/inhaber-4/role-mappings/realm")));
    }

    @Test
    void benutzerZaehlenPrueftMandantenAufAllenSeitenUndZaehltDeaktivierte() {
        tokenAntwort();
        String ersteSeite = java.util.stream.IntStream.range(0, 50)
                .mapToObj(i -> "{\"id\":\"u" + i + "\",\"attributes\":{\"mandant\":[\""
                        + (i == 49 ? "vhf-gsk" : "urinet") + "\"]}}")
                .collect(java.util.stream.Collectors.joining(",", "[", "]"));
        server.stubFor(get(urlPathEqualTo(USERS))
                .withQueryParam("q", equalTo("mandant:urinet")).withQueryParam("first", equalTo("0"))
                .withQueryParam("max", equalTo("50")).willReturn(okJson(ersteSeite)));
        server.stubFor(get(urlPathEqualTo(USERS))
                .withQueryParam("q", equalTo("mandant:urinet")).withQueryParam("first", equalTo("50"))
                .withQueryParam("max", equalTo("50")).willReturn(okJson("""
                        [{"id":"deaktiviert","enabled":false,"attributes":{"mandant":["urinet"]}},
                         {"id":"ohne-attribute"},{"id":"ohne-mandant","attributes":{}}]
                        """)));
        server.stubFor(get(urlPathEqualTo(USERS + "/ohne-attribute"))
                .willReturn(okJson("{\"id\":\"ohne-attribute\",\"attributes\":{\"mandant\":[\"vhf-gsk\"]}}")));
        server.stubFor(get(urlPathEqualTo(USERS + "/ohne-mandant"))
                .willReturn(okJson("{\"id\":\"ohne-mandant\",\"attributes\":{\"mandant\":[\"urinet\"]}}")));

        assertThat(adapter(Duration.ofSeconds(2), Duration.ofSeconds(1)).benutzerZaehlen("urinet")).isEqualTo(51);
        server.verify(1, getRequestedFor(urlPathEqualTo(USERS + "/ohne-attribute")));
        server.verify(1, getRequestedFor(urlPathEqualTo(USERS + "/ohne-mandant")));
        server.verify(0, getRequestedFor(urlPathEqualTo(USERS + "/deaktiviert/credentials")));
    }

    @Test
    void benutzerZaehlenBrichtBeiMehrdeutigemMandantenattributAb() {
        tokenAntwort();
        server.stubFor(get(urlPathEqualTo(USERS)).willReturn(okJson("""
                [{"id":"mehrdeutig","attributes":{"mandant":["urinet","vhf-gsk"]}}]
                """)));

        assertThatThrownBy(() -> adapter(Duration.ofSeconds(2), Duration.ofSeconds(1)).benutzerZaehlen("urinet"))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.IDENTITAETSDIENST_FEHLER));
    }

    @Test
    void inhaberZaehlenBrichtBeiUnvollstaendigenOderUnbekanntenAktionenAb() {
        tokenAntwort();
        server.stubFor(get(urlPathEqualTo(USERS))
                .willReturn(okJson("""
                        [{"id":"inhaber-1","enabled":true,"attributes":{"mandant":["urinet"]}}]
                        """)));
        server.stubFor(get(urlPathEqualTo(USERS + "/inhaber-1")).willReturn(okJson("""
                {"id":"inhaber-1","enabled":true,"attributes":{"mandant":["urinet"]}}
                """)));
        KeycloakAdminAdapter adapter = adapter(Duration.ofSeconds(2), Duration.ofSeconds(1));
        assertThatThrownBy(() -> adapter.inhaberZaehlen("urinet"))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.IDENTITAETSDIENST_FEHLER));

        server.stubFor(get(urlPathEqualTo(USERS + "/inhaber-1")).willReturn(okJson("""
                {"id":"inhaber-1","enabled":true,"attributes":{"mandant":["urinet"]},
                 "requiredActions":["SYNTHETISCHE_AKTION"]}
                """)));
        server.stubFor(get(urlPathEqualTo(USERS + "/inhaber-1/role-mappings/realm"))
                .willReturn(okJson("[{\"name\":\"inhaber\"}]")));
        assertThatThrownBy(() -> adapter.inhaberZaehlen("urinet"))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.IDENTITAETSDIENST_FEHLER));
    }

    @Test
    void inhaberZaehlenPrueftAuchDieNaechsteMandantenseite() {
        tokenAntwort();
        String inaktiv = "{\"id\":\"inaktiv\",\"enabled\":false,\"attributes\":{\"mandant\":[\"urinet\"]},"
                + "\"requiredActions\":[]}";
        server.stubFor(get(urlPathEqualTo(USERS)).withQueryParam("first", equalTo("0"))
                .willReturn(okJson("[" + String.join(",", java.util.Collections.nCopies(50, inaktiv)) + "]")));
        server.stubFor(get(urlPathEqualTo(USERS)).withQueryParam("first", equalTo("50"))
                .willReturn(okJson("""
                        [{"id":"inhaber-1","enabled":true,"attributes":{"mandant":["urinet"]},"requiredActions":[]}]
                        """)));
        server.stubFor(get(urlPathEqualTo(USERS + "/inhaber-1/role-mappings/realm"))
                .willReturn(okJson("[{\"name\":\"inhaber\"}]")));

        assertThat(adapter(Duration.ofSeconds(2), Duration.ofSeconds(1)).inhaberZaehlen("urinet")).isEqualTo(1);
        server.verify(1, getRequestedFor(urlPathEqualTo(USERS)).withQueryParam("first", equalTo("50")));
    }

    @Test
    void benutzerLesenVerwirftUnbekannteErforderlicheAktionenNicht() {
        tokenAntwort();
        server.stubFor(get(urlPathEqualTo(USERS + "/benutzer-1")).willReturn(okJson("""
                {"id":"benutzer-1","enabled":true,"attributes":{"mandant":["urinet"]},
                 "requiredActions":["SYNTHETISCHE_AKTION"]}
                """)));
        server.stubFor(get(urlPathEqualTo(USERS + "/benutzer-1/role-mappings/realm")).willReturn(okJson("[]")));
        assertThatThrownBy(() -> adapter(Duration.ofSeconds(2), Duration.ofSeconds(1))
                .benutzerLesen("urinet", "benutzer-1"))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.IDENTITAETSDIENST_FEHLER));
    }

    @Test
    void inhaberZaehlenMeldetFehlerStattNullWennBenutzerNichtLesbarIst() {
        tokenAntwort();
        server.stubFor(get(urlPathEqualTo(USERS))
                .willReturn(okJson("[{\"id\":\"inhaber-1\",\"enabled\":true}]")));
        server.stubFor(get(urlPathEqualTo(USERS + "/inhaber-1")).willReturn(aResponse().withStatus(404)));

        assertThatThrownBy(() -> adapter(Duration.ofSeconds(2), Duration.ofSeconds(1)).inhaberZaehlen("urinet"))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.IDENTITAETSDIENST_FEHLER));
    }

    @Test
    void dreiKonflikteOeffnenDenSchutzschalterNichtUndWerdenWeitergereicht() {
        tokenAntwort();
        server.stubFor(post(urlPathEqualTo(USERS)).willReturn(aResponse().withStatus(409)));
        KeycloakAdminAdapter adapter = adapter(Duration.ofSeconds(2), Duration.ofSeconds(1));

        for (int i = 0; i < 4; i++) {
            assertThatThrownBy(() -> adapter.anlegen("urinet",
                    new Neuanlage("synthetic-user", "user@example.invalid", "Ada", "Muster"), Rolle.MITARBEITER))
                    .isInstanceOf(KonfliktException.class);
        }

        server.verify(4, postRequestedFor(urlPathEqualTo(USERS)));
    }

    @Test
    void andere4xxZaehlenNichtFuerDenSchutzschalter() {
        tokenAntwort();
        server.stubFor(post(urlPathEqualTo(USERS)).willReturn(aResponse().withStatus(400)));
        KeycloakAdminAdapter adapter = adapter(Duration.ofSeconds(2), Duration.ofSeconds(1));

        for (int i = 0; i < 4; i++) {
            assertThatThrownBy(() -> adapter.anlegen("urinet",
                    new Neuanlage("synthetic-user", "user@example.invalid", "Ada", "Muster"), Rolle.MITARBEITER))
                    .isInstanceOfSatisfying(FachFehler.class,
                            fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.IDENTITAETSDIENST_FEHLER));
        }

        server.verify(4, postRequestedFor(urlPathEqualTo(USERS)));
    }

    @Test
    void dreiMal403DesDienstkontosOeffnenDenSchutzschalter() {
        tokenAntwort();
        server.stubFor(get(urlPathEqualTo(USERS + "/benutzer-1")).willReturn(aResponse().withStatus(403)));
        KeycloakAdminAdapter adapter = adapter(Duration.ofSeconds(2), Duration.ofSeconds(1));

        for (int i = 0; i < 3; i++) {
            assertThatThrownBy(() -> adapter.benutzerLesen("urinet", "benutzer-1"))
                    .isInstanceOfSatisfying(FachFehler.class,
                            fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.IDENTITAETSDIENST_FEHLER));
        }
        assertThatThrownBy(() -> adapter.benutzerLesen("urinet", "benutzer-1"))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code())
                                .isEqualTo(Fehlercode.IDENTITAETSDIENST_NICHT_ERREICHBAR));

        server.verify(3, getRequestedFor(urlPathEqualTo(USERS + "/benutzer-1")));
        assertThat(dienstkontoAlarme).containsExactly(403, 403, 403);
    }

    @Test
    void ungueltigerTokenWirdBei401VerworfenUndLesendEinmalMitNeuemTokenWiederholt() {
        server.stubFor(post(urlPathEqualTo(TOKEN)).inScenario("token").whenScenarioStateIs("Started")
                .willReturn(okJson("{\"access_token\":\"alt\",\"expires_in\":300}"))
                .willSetStateTo("neu"));
        server.stubFor(post(urlPathEqualTo(TOKEN)).inScenario("token").whenScenarioStateIs("neu")
                .willReturn(okJson("{\"access_token\":\"neu\",\"expires_in\":300}")));
        server.stubFor(get(urlPathEqualTo(USERS + "/benutzer-1"))
                .withHeader("Authorization", equalTo("Bearer alt")).willReturn(aResponse().withStatus(401)));
        benutzerStub("benutzer-1", "urinet", "neu");
        server.stubFor(get(urlPathEqualTo(USERS + "/benutzer-1/role-mappings/realm")).willReturn(okJson("[]")));
        server.stubFor(get(urlPathEqualTo(USERS + "/benutzer-1/credentials")).willReturn(okJson("[]")));
        server.stubFor(get(urlPathEqualTo(USERS + "/benutzer-1/federated-identity")).willReturn(okJson("[]")));

        var benutzer = adapter(Duration.ofSeconds(2), Duration.ofSeconds(1)).benutzerLesen("urinet", "benutzer-1");

        assertThat(benutzer.id()).isEqualTo("benutzer-1");
        assertThat(dienstkontoAlarme).isEmpty();
        server.verify(2, postRequestedFor(urlPathEqualTo(TOKEN)));
    }

    @Test
    void schreibaufrufWirdBei401NichtWiederholtAberTokenWirdVerworfen() {
        tokenAntwort();
        benutzerStub("benutzer-1", "urinet");
        server.stubFor(delete(urlPathEqualTo(USERS + "/benutzer-1")).willReturn(aResponse().withStatus(401)));
        KeycloakAdminAdapter adapter = adapter(Duration.ofSeconds(2), Duration.ofSeconds(1));

        assertThatThrownBy(() -> adapter.loeschen("urinet", "benutzer-1")).isInstanceOf(FachFehler.class);
        assertThatThrownBy(() -> adapter.loeschen("urinet", "benutzer-1")).isInstanceOf(FachFehler.class);

        server.verify(2, deleteRequestedFor(urlPathEqualTo(USERS + "/benutzer-1")));
        server.verify(2, postRequestedFor(urlPathEqualTo(TOKEN)));
    }

    @Test
    void tokenWirdWiederverwendetUndNachAblaufMinusPufferNeuGeholt() {
        tokenAntwort();
        benutzerStub("benutzer-1", "urinet");
        server.stubFor(delete(urlPathEqualTo(USERS + "/benutzer-1")).willReturn(aResponse().withStatus(204)));
        SteuerbareUhr uhr = new SteuerbareUhr();
        KeycloakAdminAdapter adapter = adapter(Duration.ofSeconds(2), Duration.ofSeconds(1), uhr);

        adapter.loeschen("urinet", "benutzer-1");
        uhr.vor(Duration.ofSeconds(200));
        adapter.loeschen("urinet", "benutzer-1");
        server.verify(1, postRequestedFor(urlPathEqualTo(TOKEN)));

        uhr.vor(Duration.ofSeconds(71));
        adapter.loeschen("urinet", "benutzer-1");
        server.verify(2, postRequestedFor(urlPathEqualTo(TOKEN)));
    }

    @Test
    void verbindungPruefenErzwingtTrotzGueltigemCacheEinenEchtenTokenabruf() {
        tokenAntwort();
        KeycloakAdminAdapter adapter = adapter(Duration.ofSeconds(2), Duration.ofSeconds(1));

        adapter.verbindungPruefen();
        adapter.verbindungPruefen();

        server.verify(2, postRequestedFor(urlPathEqualTo(TOKEN)));
    }

    @Test
    void schutzschalterSchliesstNachDreissigSekundenWieder() {
        tokenAntwort();
        server.stubFor(get(urlPathEqualTo(USERS + "/benutzer-1")).willReturn(aResponse().withStatus(503)));
        SteuerbareUhr uhr = new SteuerbareUhr();
        KeycloakAdminAdapter adapter = adapter(Duration.ofSeconds(2), Duration.ofSeconds(1), uhr);
        for (int i = 0; i < 3; i++) {
            assertThatThrownBy(() -> adapter.benutzerLesen("urinet", "benutzer-1")).isInstanceOf(FachFehler.class);
        }
        assertThatThrownBy(() -> adapter.benutzerLesen("urinet", "benutzer-1")).isInstanceOf(FachFehler.class);
        server.verify(6, getRequestedFor(urlPathEqualTo(USERS + "/benutzer-1")));

        uhr.vor(Duration.ofSeconds(31));
        assertThatThrownBy(() -> adapter.benutzerLesen("urinet", "benutzer-1")).isInstanceOf(FachFehler.class);

        server.verify(8, getRequestedFor(urlPathEqualTo(USERS + "/benutzer-1")));
    }

    @Test
    void fehlerfensterBeginntNachDreissigSekundenNeu() {
        tokenAntwort();
        server.stubFor(get(urlPathEqualTo(USERS + "/benutzer-1")).willReturn(aResponse().withStatus(503)));
        SteuerbareUhr uhr = new SteuerbareUhr();
        KeycloakAdminAdapter adapter = adapter(Duration.ofSeconds(2), Duration.ofSeconds(1), uhr);
        for (int i = 0; i < 2; i++) {
            assertThatThrownBy(() -> adapter.benutzerLesen("urinet", "benutzer-1")).isInstanceOf(FachFehler.class);
        }
        uhr.vor(Duration.ofSeconds(31));
        assertThatThrownBy(() -> adapter.benutzerLesen("urinet", "benutzer-1")).isInstanceOf(FachFehler.class);
        assertThatThrownBy(() -> adapter.benutzerLesen("urinet", "benutzer-1")).isInstanceOf(FachFehler.class);

        server.verify(8, getRequestedFor(urlPathEqualTo(USERS + "/benutzer-1")));
    }

    @Test
    void schreibaktionenAufBenutzerEinesFremdenMandantenWerdenNichtAusgefuehrt() {
        tokenAntwort();
        benutzerStub("fremd-1", "vhf-gsk");
        KeycloakAdminAdapter adapter = adapter(Duration.ofSeconds(2), Duration.ofSeconds(1));

        for (Runnable aufruf : new Runnable[] {
                () -> adapter.loeschen("urinet", "fremd-1"),
                () -> adapter.anlageRueckgaengig("urinet", "fremd-1"),
                () -> adapter.aktivieren("urinet", "fremd-1", false),
                () -> adapter.rolleSetzen("urinet", "fremd-1", Rolle.INHABER),
                () -> adapter.otpEntfernen("urinet", "fremd-1"),
                () -> adapter.passkeysEntfernen("urinet", "fremd-1"),
                () -> adapter.googleLoesen("urinet", "fremd-1"),
                () -> adapter.benutzerLesen("urinet", "fremd-1")}) {
            assertThatThrownBy(aufruf::run).isInstanceOfSatisfying(FachFehler.class,
                    fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.NICHT_GEFUNDEN));
        }

        server.verify(0, deleteRequestedFor(urlPathMatching(".*")));
        server.verify(0, putRequestedFor(urlPathMatching(".*")));
        server.verify(0, postRequestedFor(urlPathMatching("/admin/.*")));
    }

    @Test
    void einladungPrueftDenMandanten() {
        tokenAntwort();
        benutzerStub("benutzer-1", "urinet");
        server.stubFor(put(urlPathEqualTo(USERS + "/benutzer-1/execute-actions-email"))
                .willReturn(aResponse().withStatus(204)));
        KeycloakAdminAdapter adapter = adapter(Duration.ofSeconds(2), Duration.ofSeconds(1));
        Set<ErforderlicheAktion> aktionen = Set.of(ErforderlicheAktion.VERIFY_EMAIL);

        assertThatThrownBy(() -> adapter.einladen("vhf-gsk", "benutzer-1", aktionen, Duration.ofHours(1)))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.NICHT_GEFUNDEN));
        server.verify(0, putRequestedFor(urlPathEqualTo(USERS + "/benutzer-1/execute-actions-email")));

        adapter.einladen("urinet", "benutzer-1", aktionen, Duration.ofHours(1));
        server.verify(1, putRequestedFor(urlPathEqualTo(USERS + "/benutzer-1/execute-actions-email"))
                .withRequestBody(equalToJson("[\"VERIFY_EMAIL\"]")));
        server.verify(0, postRequestedFor(urlPathMatching("/admin/.*")));
    }

    @Test
    void aktivierenSendetVollstaendigeDarstellungMitMandantenattribut() {
        tokenAntwort();
        benutzerStub("benutzer-1", "urinet");
        server.stubFor(put(urlPathEqualTo(USERS + "/benutzer-1")).willReturn(aResponse().withStatus(204)));

        adapter(Duration.ofSeconds(2), Duration.ofSeconds(1)).aktivieren("urinet", "benutzer-1", false);

        server.verify(1, putRequestedFor(urlPathEqualTo(USERS + "/benutzer-1"))
                .withRequestBody(com.github.tomakehurst.wiremock.client.WireMock.matchingJsonPath("$.enabled",
                        equalTo("false"))));
    }

    @Test
    void anlegenSetztErforderlicheAktionenSchonBeimErstellen() {
        tokenAntwort();
        server.stubFor(post(urlPathEqualTo(USERS)).willReturn(aResponse().withStatus(201)
                .withHeader("Location", server.baseUrl() + USERS + "/neu-1")));
        benutzerStub("neu-1", "urinet");
        server.stubFor(get(urlPathEqualTo(USERS + "/neu-1/role-mappings/realm")).willReturn(okJson("[]")));
        server.stubFor(get(urlPathEqualTo(USERS + "/neu-1/role-mappings/realm/available"))
                .willReturn(okJson("[{\"id\":\"r1\",\"name\":\"mitarbeiter\"}]")));
        server.stubFor(post(urlPathEqualTo(USERS + "/neu-1/role-mappings/realm"))
                .willReturn(aResponse().withStatus(204)));

        assertThat(adapter(Duration.ofSeconds(2), Duration.ofSeconds(1)).anlegen("urinet",
                new Neuanlage("synthetic-user", "user@example.invalid", "Ada", "Muster"), Rolle.MITARBEITER))
                .isEqualTo("neu-1");

        server.verify(1, postRequestedFor(urlPathEqualTo(USERS)).withRequestBody(equalToJson("""
                {"username":"synthetic-user","email":"user@example.invalid","firstName":"Ada","lastName":"Muster",
                 "enabled":true,"attributes":{"mandant":["urinet"]},
                 "requiredActions":["VERIFY_EMAIL","UPDATE_PASSWORD","CONFIGURE_TOTP"]}
                """)));
        server.verify(1, postRequestedFor(urlPathEqualTo(USERS + "/neu-1/role-mappings/realm"))
                .withRequestBody(equalToJson("[{\"id\":\"r1\",\"name\":\"mitarbeiter\"}]")));
    }

    @Test
    void erforderlicheAktionenErgaenzenErhaeltBestehendeUndPrueftDenMandanten() {
        tokenAntwort();
        server.stubFor(get(urlPathEqualTo(USERS + "/benutzer-1")).willReturn(okJson("""
                {"id":"benutzer-1","attributes":{"mandant":["urinet"]},
                 "requiredActions":["SYNTHETISCHE_AKTION","VERIFY_EMAIL"]}
                """)));
        server.stubFor(put(urlPathEqualTo(USERS + "/benutzer-1")).willReturn(aResponse().withStatus(204)));
        KeycloakAdminAdapter adapter = adapter(Duration.ofSeconds(2), Duration.ofSeconds(1));

        assertThatThrownBy(() -> adapter.aktionenHinzufuegen("vhf-gsk", "benutzer-1",
                Set.of(ErforderlicheAktion.UPDATE_PASSWORD)))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.NICHT_GEFUNDEN));
        server.verify(0, putRequestedFor(urlPathEqualTo(USERS + "/benutzer-1")));

        adapter.aktionenHinzufuegen("urinet", "benutzer-1",
                Set.of(ErforderlicheAktion.VERIFY_EMAIL, ErforderlicheAktion.UPDATE_PASSWORD));

        server.verify(1, putRequestedFor(urlPathEqualTo(USERS + "/benutzer-1"))
                .withRequestBody(equalToJson("""
                        {"id":"benutzer-1","attributes":{"mandant":["urinet"]},
                         "requiredActions":["SYNTHETISCHE_AKTION","VERIFY_EMAIL","UPDATE_PASSWORD"]}
                        """)));
    }

    @Test
    void ungueltigeErforderlicheAktionenWerdenNichtUeberschrieben() {
        tokenAntwort();
        server.stubFor(get(urlPathEqualTo(USERS + "/benutzer-1")).willReturn(okJson("""
                {"id":"benutzer-1","attributes":{"mandant":["urinet"]},"requiredActions":"ungueltig"}
                """)));

        assertThatThrownBy(() -> adapter(Duration.ofSeconds(2), Duration.ofSeconds(1))
                .aktionenHinzufuegen("urinet", "benutzer-1", Set.of(ErforderlicheAktion.CONFIGURE_TOTP)))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.IDENTITAETSDIENST_FEHLER));
        server.verify(0, putRequestedFor(urlPathEqualTo(USERS + "/benutzer-1")));
    }

    @Test
    void anlegenLoeschtBenutzerBeiFehlerEvenBeiOffenemSchutzschalter() {
        tokenAntwort();
        server.stubFor(post(urlPathEqualTo(USERS)).willReturn(aResponse().withStatus(201)
                .withHeader("Location", server.baseUrl() + USERS + "/neu-1")));
        benutzerStub("neu-1", "urinet");
        server.stubFor(get(urlPathEqualTo(USERS + "/neu-1/role-mappings/realm")).willReturn(aResponse().withStatus(503)));
        server.stubFor(delete(urlPathEqualTo(USERS + "/neu-1")).willReturn(aResponse().withStatus(204)));

        assertThatThrownBy(() -> adapter(Duration.ofSeconds(2), Duration.ofSeconds(1)).anlegen("urinet",
                new Neuanlage("synthetic-user", "user@example.invalid", "Ada", "Muster"), Rolle.MITARBEITER))
                .isInstanceOfSatisfying(AnlageException.class, fehler -> {
                    assertThat(fehler.ziel()).isEqualTo("neu-1");
                    assertThat(fehler.entfernt()).isTrue();
                    assertThat(fehler.getCause()).isInstanceOfSatisfying(FachFehler.class,
                            ursache -> assertThat(ursache.code())
                                    .isEqualTo(Fehlercode.IDENTITAETSDIENST_NICHT_ERREICHBAR));
                });

        server.verify(1, deleteRequestedFor(urlPathEqualTo(USERS + "/neu-1")));
    }

    @Test
    void kompensationNachEinladungsfehlerUmgehtOffenenSchutzschalter() {
        tokenAntwort();
        server.stubFor(get(urlPathEqualTo(USERS + "/stoerung")).willReturn(aResponse().withStatus(503)));
        benutzerStub("neu-1", "urinet");
        server.stubFor(delete(urlPathEqualTo(USERS + "/neu-1")).willReturn(aResponse().withStatus(204)));
        KeycloakAdminAdapter adapter = adapter(Duration.ofSeconds(2), Duration.ofSeconds(1));
        for (int i = 0; i < 3; i++) {
            assertThatThrownBy(() -> adapter.benutzerLesen("urinet", "stoerung")).isInstanceOf(FachFehler.class);
        }

        adapter.anlageRueckgaengig("urinet", "neu-1");

        server.verify(1, deleteRequestedFor(urlPathEqualTo(USERS + "/neu-1")));
    }

    @Test
    void angenommenerVersandOderLoeschungIstKeinBestaetigterAbschluss() {
        tokenAntwort();
        benutzerStub("neu-1", "urinet");
        server.stubFor(put(urlPathEqualTo(USERS + "/neu-1/execute-actions-email"))
                .willReturn(aResponse().withStatus(202)));
        server.stubFor(delete(urlPathEqualTo(USERS + "/neu-1")).willReturn(aResponse().withStatus(202)));
        KeycloakAdminAdapter adapter = adapter(Duration.ofSeconds(2), Duration.ofSeconds(1));
        assertThatThrownBy(() -> adapter.einladen("urinet", "neu-1",
                Set.of(ErforderlicheAktion.VERIFY_EMAIL), Duration.ofHours(1)))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.IDENTITAETSDIENST_NICHT_ERREICHBAR));
        assertThatThrownBy(() -> adapter.anlageRueckgaengig("urinet", "neu-1"))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.IDENTITAETSDIENST_NICHT_ERREICHBAR));
    }

    @Test
    void angenommeneZugangsaenderungenSindKeinBestaetigterAbschluss() {
        tokenAntwort();
        benutzerStub("benutzer-1", "urinet");
        server.stubFor(put(urlPathEqualTo(USERS + "/benutzer-1")).willReturn(aResponse().withStatus(202)));
        server.stubFor(post(urlPathEqualTo(USERS + "/benutzer-1/logout")).willReturn(aResponse().withStatus(202)));
        server.stubFor(get(urlPathEqualTo(USERS + "/benutzer-1/consents"))
                .willReturn(okJson("[{\"clientId\":\"archiv-pwa\"}]")));
        server.stubFor(delete(urlPathEqualTo(USERS + "/benutzer-1/consents/archiv-pwa"))
                .willReturn(aResponse().withStatus(202)));
        server.stubFor(delete(urlPathEqualTo(USERS + "/benutzer-1/federated-identity/google"))
                .willReturn(aResponse().withStatus(202)));
        server.stubFor(delete(urlPathEqualTo("/admin/realms/urinet-archiv/attack-detection/brute-force/users/benutzer-1"))
                .willReturn(aResponse().withStatus(202)));
        server.stubFor(get(urlPathEqualTo(USERS + "/benutzer-1/credentials"))
                .willReturn(okJson("[{\"id\":\"otp-1\",\"type\":\"otp\"}]")));
        server.stubFor(delete(urlPathEqualTo(USERS + "/benutzer-1/credentials/otp-1"))
                .willReturn(aResponse().withStatus(202)));
        server.stubFor(get(urlPathEqualTo(USERS + "/benutzer-1/credentials"))
                .willReturn(okJson("[{\"id\":\"otp-1\",\"type\":\"otp\"},"
                        + "{\"id\":\"pk-1\",\"type\":\"webauthn-passwordless\"}]")));
        server.stubFor(delete(urlPathEqualTo(USERS + "/benutzer-1/credentials/pk-1"))
                .willReturn(aResponse().withStatus(202)));
        KeycloakAdminAdapter adapter = adapter(Duration.ofSeconds(2), Duration.ofSeconds(1));

        for (Runnable aktion : List.<Runnable>of(
                () -> adapter.aktualisieren("urinet", "benutzer-1", new Aenderung(null, "Neu", null)),
                () -> adapter.aktivieren("urinet", "benutzer-1", false),
                () -> adapter.sitzungenBeenden("urinet", "benutzer-1"),
                () -> adapter.googleLoesen("urinet", "benutzer-1"),
                () -> adapter.sperreAufheben("urinet", "benutzer-1"),
                () -> adapter.otpEntfernen("urinet", "benutzer-1"),
                () -> adapter.passkeysEntfernen("urinet", "benutzer-1"))) {
            assertThatThrownBy(aktion::run).isInstanceOfSatisfying(FachFehler.class,
                    fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.IDENTITAETSDIENST_NICHT_ERREICHBAR));
        }
    }

    @Test
    void zugangErneuernEntferntAlleCredentialsUndAktiviertNurFuerNeueEinladung() {
        tokenAntwort();
        benutzerStubFuerZugangserneuerung("benutzer-1", "urinet");
        server.stubFor(post(urlPathEqualTo(USERS + "/benutzer-1/logout")).willReturn(aResponse().withStatus(204)));
        server.stubFor(get(urlPathEqualTo(USERS + "/benutzer-1/consents")).willReturn(okJson("[]")));
        server.stubFor(get(urlPathEqualTo(USERS + "/benutzer-1/credentials")).willReturn(okJson("""
                [{"id":"password-1","type":"password"},{"id":"otp-1","type":"otp"},
                 {"id":"pk-1","type":"webauthn-passwordless"}]
                """)));
        server.stubFor(delete(urlPathMatching(USERS + "/benutzer-1/credentials/.*"))
                .willReturn(aResponse().withStatus(204)));
        server.stubFor(put(urlPathEqualTo(USERS + "/benutzer-1/execute-actions-email"))
                .inScenario("Zugangserneuerung benutzer-1").whenScenarioStateIs("AKTIV")
                .willReturn(aResponse().withStatus(204)));
        Instant vorEinladung = Instant.now();

        var erneuerung = adapter(Duration.ofSeconds(2), Duration.ofSeconds(1)).zugangErneuern("urinet", "benutzer-1",
                Set.of(ErforderlicheAktion.UPDATE_PASSWORD, ErforderlicheAktion.CONFIGURE_TOTP), Duration.ofHours(1));

        assertThat(erneuerung.entferntePasskeys()).isEqualTo(1);
        assertThat(erneuerung.einladungSeit()).isAfterOrEqualTo(vorEinladung);
        server.verify(1, deleteRequestedFor(urlPathEqualTo(USERS + "/benutzer-1/federated-identity/google")));
        server.verify(1, deleteRequestedFor(urlPathEqualTo(USERS + "/benutzer-1/credentials/password-1")));
        server.verify(1, deleteRequestedFor(urlPathEqualTo(USERS + "/benutzer-1/credentials/otp-1")));
        server.verify(1, deleteRequestedFor(urlPathEqualTo(USERS + "/benutzer-1/credentials/pk-1")));
        server.verify(2, putRequestedFor(urlPathEqualTo(USERS + "/benutzer-1"))
                .withRequestBody(matchingJsonPath("$.enabled", equalTo("false"))));
        server.verify(1, putRequestedFor(urlPathEqualTo(USERS + "/benutzer-1"))
                .withRequestBody(matchingJsonPath("$.enabled", equalTo("true"))));
        server.verify(1, putRequestedFor(urlPathEqualTo(USERS + "/benutzer-1/execute-actions-email")));
    }

    @Test
    void zugangErneuernLaesstBenutzerBeiFehlgeschlagenerEinladungGesperrt() {
        tokenAntwort();
        benutzerStubFuerZugangserneuerung("benutzer-1", "urinet");
        server.stubFor(post(urlPathEqualTo(USERS + "/benutzer-1/logout")).willReturn(aResponse().withStatus(204)));
        server.stubFor(get(urlPathEqualTo(USERS + "/benutzer-1/consents")).willReturn(okJson("[]")));
        server.stubFor(get(urlPathEqualTo(USERS + "/benutzer-1/credentials")).willReturn(okJson("""
                [{"id":"password-1","type":"password"},{"id":"otp-1","type":"otp"}]
                """)));
        server.stubFor(delete(urlPathMatching(USERS + "/benutzer-1/credentials/.*"))
                .willReturn(aResponse().withStatus(204)));
        server.stubFor(put(urlPathEqualTo(USERS + "/benutzer-1/execute-actions-email"))
                .willReturn(aResponse().withStatus(503)));

        assertThatThrownBy(() -> adapter(Duration.ofSeconds(2), Duration.ofSeconds(1)).zugangErneuern("urinet",
                "benutzer-1", Set.of(ErforderlicheAktion.UPDATE_PASSWORD), Duration.ofHours(1)))
                .isInstanceOf(FachFehler.class);

        server.verify(3, putRequestedFor(urlPathEqualTo(USERS + "/benutzer-1"))
                .withRequestBody(matchingJsonPath("$.enabled", equalTo("false"))));
        server.verify(1, putRequestedFor(urlPathEqualTo(USERS + "/benutzer-1"))
                .withRequestBody(matchingJsonPath("$.enabled", equalTo("true"))));
    }

    @Test
    void sitzungenBeendenWiderruftPwaEinwilligung() {
        tokenAntwort();
        benutzerStub("benutzer-1", "urinet");
        server.stubFor(post(urlPathEqualTo(USERS + "/benutzer-1/logout")).willReturn(aResponse().withStatus(204)));
        server.stubFor(get(urlPathEqualTo(USERS + "/benutzer-1/consents"))
                .willReturn(okJson("[{\"clientId\":\"archiv-pwa\"}]")));
        server.stubFor(delete(urlPathEqualTo(USERS + "/benutzer-1/consents/archiv-pwa"))
                .willReturn(aResponse().withStatus(204)));

        adapter(Duration.ofSeconds(2), Duration.ofSeconds(1)).sitzungenBeenden("urinet", "benutzer-1");

        server.verify(1, postRequestedFor(urlPathEqualTo(USERS + "/benutzer-1/logout")));
        server.verify(1, deleteRequestedFor(urlPathEqualTo(USERS + "/benutzer-1/consents/archiv-pwa")));
    }

    @Test
    void sitzungenBeendenLaesstAndereEinwilligungenUnberuehrt() {
        tokenAntwort();
        benutzerStub("benutzer-1", "urinet");
        server.stubFor(post(urlPathEqualTo(USERS + "/benutzer-1/logout")).willReturn(aResponse().withStatus(204)));
        server.stubFor(get(urlPathEqualTo(USERS + "/benutzer-1/consents"))
                .willReturn(okJson("[{\"clientId\":\"anderer-client\"}]")));

        adapter(Duration.ofSeconds(2), Duration.ofSeconds(1)).sitzungenBeenden("urinet", "benutzer-1");

        server.verify(0, deleteRequestedFor(urlPathMatching(".*")));
    }

    @Test
    void anlegenMeldetZielUndUnklareKompensation() {
        tokenAntwort();
        server.stubFor(post(urlPathEqualTo(USERS)).willReturn(aResponse().withStatus(201)
                .withHeader("Location", server.baseUrl() + USERS + "/neu-1")));
        benutzerStub("neu-1", "urinet");
        server.stubFor(get(urlPathEqualTo(USERS + "/neu-1/role-mappings/realm")).willReturn(aResponse().withStatus(503)));
        server.stubFor(delete(urlPathEqualTo(USERS + "/neu-1")).willReturn(aResponse().withStatus(503)));

        assertThatThrownBy(() -> adapter(Duration.ofSeconds(2), Duration.ofSeconds(1)).anlegen("urinet",
                new Neuanlage("synthetic-user", "user@example.invalid", "Ada", "Muster"), Rolle.MITARBEITER))
                .isInstanceOfSatisfying(AnlageException.class, fehler -> {
                    assertThat(fehler.ziel()).isEqualTo("neu-1");
                    assertThat(fehler.entfernt()).isFalse();
                    assertThat(fehler.getSuppressed()).hasSize(1);
                });

        server.verify(1, deleteRequestedFor(urlPathEqualTo(USERS + "/neu-1")));
    }

    @Test
    void anlegenWertetAngenommeneAberNichtAbgeschlosseneLoeschungAlsUnklar() {
        tokenAntwort();
        server.stubFor(post(urlPathEqualTo(USERS)).willReturn(aResponse().withStatus(201)
                .withHeader("Location", server.baseUrl() + USERS + "/neu-1")));
        benutzerStub("neu-1", "urinet");
        server.stubFor(get(urlPathEqualTo(USERS + "/neu-1/role-mappings/realm")).willReturn(aResponse().withStatus(503)));
        server.stubFor(delete(urlPathEqualTo(USERS + "/neu-1")).willReturn(aResponse().withStatus(202)));

        assertThatThrownBy(() -> adapter(Duration.ofSeconds(2), Duration.ofSeconds(1)).anlegen("urinet",
                new Neuanlage("synthetic-user", "user@example.invalid", "Ada", "Muster"), Rolle.MITARBEITER))
                .isInstanceOfSatisfying(AnlageException.class, fehler -> {
                    assertThat(fehler.ziel()).isEqualTo("neu-1");
                    assertThat(fehler.entfernt()).isFalse();
                    assertThat(fehler.getSuppressed()).hasSize(1);
                });
    }

    @Test
    void rolleSetzenBehaeltBeiFehlerDerZielrolleDieBisherigeRolle() {
        tokenAntwort();
        benutzerStub("benutzer-1", "urinet");
        server.stubFor(get(urlPathEqualTo(USERS + "/benutzer-1/role-mappings/realm"))
                .willReturn(okJson("[{\"id\":\"r0\",\"name\":\"inhaber\"}]")));
        server.stubFor(get(urlPathEqualTo(USERS + "/benutzer-1/role-mappings/realm/available"))
                .willReturn(aResponse().withStatus(503)));

        assertThatThrownBy(() -> adapter(Duration.ofSeconds(2), Duration.ofSeconds(1))
                .rolleSetzen("urinet", "benutzer-1", Rolle.MITARBEITER)).isInstanceOf(FachFehler.class);

        server.verify(0, deleteRequestedFor(urlPathEqualTo(USERS + "/benutzer-1/role-mappings/realm")));
    }

    @Test
    void rolleSetzenFuegtZielrolleHinzuUndEntferntDanachDieUebrigen() {
        tokenAntwort();
        benutzerStub("benutzer-1", "urinet");
        server.stubFor(get(urlPathEqualTo(USERS + "/benutzer-1/role-mappings/realm")).willReturn(okJson("""
                [{"id":"r0","name":"inhaber"},{"id":"r9","name":"offline_access"}]
                """)));
        server.stubFor(get(urlPathEqualTo(USERS + "/benutzer-1/role-mappings/realm/available"))
                .willReturn(okJson("[{\"id\":\"r1\",\"name\":\"mitarbeiter\"}]")));
        server.stubFor(post(urlPathEqualTo(USERS + "/benutzer-1/role-mappings/realm"))
                .inScenario("rollenfolge").whenScenarioStateIs(STARTED).willSetStateTo("zugewiesen")
                .willReturn(aResponse().withStatus(204)));
        server.stubFor(delete(urlPathEqualTo(USERS + "/benutzer-1/role-mappings/realm"))
                .inScenario("rollenfolge").whenScenarioStateIs("zugewiesen")
                .willReturn(aResponse().withStatus(204)));

        adapter(Duration.ofSeconds(2), Duration.ofSeconds(1)).rolleSetzen("urinet", "benutzer-1", Rolle.MITARBEITER);

        server.verify(1, postRequestedFor(urlPathEqualTo(USERS + "/benutzer-1/role-mappings/realm")));
        server.verify(1, deleteRequestedFor(urlPathEqualTo(USERS + "/benutzer-1/role-mappings/realm"))
                .withRequestBody(com.github.tomakehurst.wiremock.client.WireMock.containing("inhaber"))
                .withRequestBody(com.github.tomakehurst.wiremock.client.WireMock.notMatching(".*offline_access.*")));
    }

    @Test
    void punktSegmenteWerdenAbgelehnt() {
        KeycloakAdminAdapter adapter = adapter(Duration.ofSeconds(2), Duration.ofSeconds(1));

        assertThatThrownBy(() -> adapter.benutzerLesen("urinet", "..")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> adapter.loeschen("urinet", ".")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> adapter.sperreAufheben("urinet", "..")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> adapter.pruefePositivliste("DELETE", USERS + "/.."))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> adapter.pruefePositivliste("DELETE", USERS + "/benutzer-1/credentials/.."))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> adapter.pruefePositivliste("GET", USERS + "/%2e%2e"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> KeycloakAdminAdapter.segment("..")).isInstanceOf(IllegalArgumentException.class);
        assertThat(KeycloakAdminAdapter.segment("a.b-1")).isEqualTo("a.b-1");
        server.verify(0, getRequestedFor(urlPathMatching(".*")));
    }

    @Test
    void positivlisteErlaubtNurDenListenAbrufDerVerknuepfungenZumLesen() {
        KeycloakAdminAdapter adapter = adapter(Duration.ofSeconds(2), Duration.ofSeconds(1));

        adapter.pruefePositivliste("GET", USERS + "/benutzer-1/federated-identity");
        adapter.pruefePositivliste("DELETE", USERS + "/benutzer-1/federated-identity/google");
        assertThatThrownBy(() -> adapter.pruefePositivliste("GET", USERS + "/benutzer-1/federated-identity/google"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> adapter.pruefePositivliste("DELETE", USERS + "/benutzer-1/federated-identity"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private void benutzerStub(String id, String mandant) {
        benutzerStub(id, mandant, null);
    }

    private void benutzerStub(String id, String mandant, String token) {
        var stub = get(urlPathEqualTo(USERS + "/" + id));
        if (token != null) {
            stub = stub.withHeader("Authorization", equalTo("Bearer " + token));
        }
        server.stubFor(stub.willReturn(okJson("{\"id\":\"" + id + "\",\"username\":\"u\",\"enabled\":true,"
                + "\"attributes\":{\"mandant\":[\"" + mandant + "\"]},\"requiredActions\":[]}")));
    }

    private void benutzerStubFuerZugangserneuerung(String id, String mandant) {
        String szenario = "Zugangserneuerung " + id;
        String userPfad = USERS + "/" + id;
        server.stubFor(get(urlPathEqualTo(userPfad)).inScenario(szenario).whenScenarioStateIs(STARTED)
                .willReturn(okJson("{\"id\":\"" + id + "\",\"enabled\":true,\"attributes\":{\"mandant\":[\""
                        + mandant + "\"]},\"requiredActions\":[]}")));
        server.stubFor(get(urlPathEqualTo(userPfad)).inScenario(szenario).whenScenarioStateIs("GESPERRT")
                .willReturn(okJson("{\"id\":\"" + id + "\",\"enabled\":false,\"attributes\":{\"mandant\":[\""
                        + mandant + "\"]},\"requiredActions\":[]}")));
        server.stubFor(get(urlPathEqualTo(userPfad)).inScenario(szenario).whenScenarioStateIs("AKTIV")
                .willReturn(okJson("{\"id\":\"" + id + "\",\"enabled\":true,\"attributes\":{\"mandant\":[\""
                        + mandant + "\"]},\"requiredActions\":[]}")));
        server.stubFor(put(urlPathEqualTo(userPfad)).inScenario(szenario).whenScenarioStateIs(STARTED)
                .withRequestBody(matchingJsonPath("$.enabled", equalTo("false")))
                .willSetStateTo("GESPERRT").willReturn(aResponse().withStatus(204)));
        server.stubFor(put(urlPathEqualTo(userPfad)).inScenario(szenario).whenScenarioStateIs("GESPERRT")
                .withRequestBody(matchingJsonPath("$.enabled", equalTo("false")))
                .willReturn(aResponse().withStatus(204)));
        server.stubFor(put(urlPathEqualTo(userPfad)).inScenario(szenario).whenScenarioStateIs("GESPERRT")
                .withRequestBody(matchingJsonPath("$.enabled", equalTo("true")))
                .willSetStateTo("AKTIV").willReturn(aResponse().withStatus(204)));
        server.stubFor(put(urlPathEqualTo(userPfad)).inScenario(szenario).whenScenarioStateIs("AKTIV")
                .withRequestBody(matchingJsonPath("$.enabled", equalTo("false")))
                .willSetStateTo("GESPERRT").willReturn(aResponse().withStatus(204)));
    }

    private static final class SteuerbareUhr extends Clock {
        private Instant jetzt = Instant.parse("2026-11-20T10:00:00Z");

        void vor(Duration dauer) {
            jetzt = jetzt.plus(dauer);
        }

        @Override
        public java.time.ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return jetzt;
        }
    }

    private static final String CREDENTIALS_GEMISCHT = """
            [{"id":"pw-1","type":"password"},{"id":"otp-1","type":"otp"},
             {"id":"pk-1","type":"webauthn-passwordless","userLabel":"Geraet A"},
             {"id":"pk-2","type":"webauthn-passwordless","userLabel":"Geraet B"},
             {"id":"wa-1","type":"webauthn"}]
            """;

    @Test
    void benutzerLesenZaehltNurPasskeysDesTypsWebauthnPasswordless() {
        tokenAntwort();
        benutzerStub("benutzer-1", "urinet");
        server.stubFor(get(urlPathEqualTo(USERS + "/benutzer-1/role-mappings/realm")).willReturn(okJson("[]")));
        server.stubFor(get(urlPathEqualTo(USERS + "/benutzer-1/credentials")).willReturn(okJson(CREDENTIALS_GEMISCHT)));
        server.stubFor(get(urlPathEqualTo(USERS + "/benutzer-1/federated-identity")).willReturn(okJson("[]")));

        var benutzer = adapter(Duration.ofSeconds(2), Duration.ofSeconds(1)).benutzerLesen("urinet", "benutzer-1");

        assertThat(benutzer.passkeys()).isEqualTo(2);
        assertThat(benutzer.totp()).isTrue();
        assertThat(benutzer.toString()).doesNotContain("Geraet");
        server.verify(1, getRequestedFor(urlPathEqualTo(USERS + "/benutzer-1/credentials")));
    }

    @Test
    void benutzerLesenOhnePasskeyMeldetNull() {
        tokenAntwort();
        benutzerStub("benutzer-1", "urinet");
        server.stubFor(get(urlPathEqualTo(USERS + "/benutzer-1/role-mappings/realm")).willReturn(okJson("[]")));
        server.stubFor(get(urlPathEqualTo(USERS + "/benutzer-1/credentials"))
                .willReturn(okJson("[{\"id\":\"pw-1\",\"type\":\"password\"}]")));
        server.stubFor(get(urlPathEqualTo(USERS + "/benutzer-1/federated-identity")).willReturn(okJson("[]")));

        var benutzer = adapter(Duration.ofSeconds(2), Duration.ofSeconds(1)).benutzerLesen("urinet", "benutzer-1");

        assertThat(benutzer.passkeys()).isZero();
        assertThat(benutzer.totp()).isFalse();
    }

    @Test
    void passkeysEntfernenLoeschtNurDenTypWebauthnPasswordlessUndMeldetDieZahl() {
        tokenAntwort();
        benutzerStub("benutzer-1", "urinet");
        server.stubFor(get(urlPathEqualTo(USERS + "/benutzer-1/credentials")).willReturn(okJson(CREDENTIALS_GEMISCHT)));
        server.stubFor(delete(urlPathMatching(USERS + "/benutzer-1/credentials/pk-[12]"))
                .willReturn(aResponse().withStatus(204)));

        int entfernt = adapter(Duration.ofSeconds(2), Duration.ofSeconds(1)).passkeysEntfernen("urinet", "benutzer-1");

        assertThat(entfernt).isEqualTo(2);
        server.verify(1, deleteRequestedFor(urlPathEqualTo(USERS + "/benutzer-1/credentials/pk-1")));
        server.verify(1, deleteRequestedFor(urlPathEqualTo(USERS + "/benutzer-1/credentials/pk-2")));
        // nie Passwort, TOTP oder anderes WebAuthn
        server.verify(2, deleteRequestedFor(urlPathMatching(".*")));
    }

    @Test
    void passkeysEntfernenOhnePasskeyLoeschtNichts() {
        tokenAntwort();
        benutzerStub("benutzer-1", "urinet");
        server.stubFor(get(urlPathEqualTo(USERS + "/benutzer-1/credentials"))
                .willReturn(okJson("[{\"id\":\"pw-1\",\"type\":\"password\"},{\"id\":\"otp-1\",\"type\":\"otp\"}]")));

        assertThat(adapter(Duration.ofSeconds(2), Duration.ofSeconds(1)).passkeysEntfernen("urinet", "benutzer-1"))
                .isZero();
        server.verify(0, deleteRequestedFor(urlPathMatching(".*")));
    }

    @Test
    void passkeysEntfernenBrichtNachFehlgeschlagenerZweiterLoeschungAb() {
        tokenAntwort();
        benutzerStub("benutzer-1", "urinet");
        server.stubFor(get(urlPathEqualTo(USERS + "/benutzer-1/credentials"))
                .willReturn(okJson(CREDENTIALS_GEMISCHT)));
        server.stubFor(delete(urlPathEqualTo(USERS + "/benutzer-1/credentials/pk-1"))
                .willReturn(aResponse().withStatus(204)));
        server.stubFor(delete(urlPathEqualTo(USERS + "/benutzer-1/credentials/pk-2"))
                .willReturn(aResponse().withStatus(500)));

        assertThatThrownBy(() -> adapter(Duration.ofSeconds(2), Duration.ofSeconds(1))
                .passkeysEntfernen("urinet", "benutzer-1"))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.IDENTITAETSDIENST_NICHT_ERREICHBAR));
        server.verify(1, deleteRequestedFor(urlPathEqualTo(USERS + "/benutzer-1/credentials/pk-1")));
        server.verify(1, deleteRequestedFor(urlPathEqualTo(USERS + "/benutzer-1/credentials/pk-2")));
        server.verify(2, deleteRequestedFor(urlPathMatching(".*")));
    }

    @Test
    void passkeysEntfernenMeldetFehlerDerAdminApiOhneKeycloakMeldung() {
        for (int status : new int[] {400, 403, 404, 500, 503}) {
            server.resetAll();
            tokenAntwort();
            benutzerStub("benutzer-1", "urinet");
            server.stubFor(get(urlPathEqualTo(USERS + "/benutzer-1/credentials")).willReturn(okJson(CREDENTIALS_GEMISCHT)));
            server.stubFor(delete(urlPathMatching(USERS + "/benutzer-1/credentials/pk-.*"))
                    .willReturn(aResponse().withStatus(status).withBody("{\"errorMessage\":\"geheim-geraet\"}")));

            assertThatThrownBy(() -> adapter(Duration.ofSeconds(2), Duration.ofSeconds(1))
                    .passkeysEntfernen("urinet", "benutzer-1"))
                    .isInstanceOfSatisfying(FachFehler.class, fehler -> {
                        assertThat(fehler.code()).isIn(Fehlercode.IDENTITAETSDIENST_FEHLER,
                                Fehlercode.IDENTITAETSDIENST_NICHT_ERREICHBAR);
                        assertThat(fehler.getMessage() == null ? "" : fehler.getMessage()).doesNotContain("geheim");
                    });
        }
    }

    @Test
    void passkeysEntfernenMeldetKonfliktAlsKonfliktNichtAlsAusfall() {
        tokenAntwort();
        benutzerStub("benutzer-1", "urinet");
        server.stubFor(get(urlPathEqualTo(USERS + "/benutzer-1/credentials")).willReturn(okJson(CREDENTIALS_GEMISCHT)));
        server.stubFor(delete(urlPathMatching(USERS + "/benutzer-1/credentials/pk-.*"))
                .willReturn(aResponse().withStatus(409)));

        assertThatThrownBy(() -> adapter(Duration.ofSeconds(2), Duration.ofSeconds(1))
                .passkeysEntfernen("urinet", "benutzer-1"))
                .isInstanceOf(IdentitaetsDienst.KonfliktException.class);
    }

    @Test
    void passkeysEntfernenBeiDienstausfallIstNichtErreichbar() {
        tokenAntwort();
        benutzerStub("benutzer-1", "urinet");
        server.stubFor(get(urlPathEqualTo(USERS + "/benutzer-1/credentials")).willReturn(aResponse().withStatus(503)));

        assertThatThrownBy(() -> adapter(Duration.ofSeconds(2), Duration.ofSeconds(1))
                .passkeysEntfernen("urinet", "benutzer-1"))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.IDENTITAETSDIENST_NICHT_ERREICHBAR));
    }

    @Test
    void passkeysEntfernenWeistUngueltigeCredentialListeZurueck() {
        tokenAntwort();
        benutzerStub("benutzer-1", "urinet");
        server.stubFor(get(urlPathEqualTo(USERS + "/benutzer-1/credentials")).willReturn(okJson("{}")));

        assertThatThrownBy(() -> adapter(Duration.ofSeconds(2), Duration.ofSeconds(1))
                .passkeysEntfernen("urinet", "benutzer-1"))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.IDENTITAETSDIENST_FEHLER));
    }

    private void tokenAntwort() {
        server.stubFor(post(urlPathEqualTo(TOKEN)).willReturn(okJson("""
                {"access_token":"synthetic-token","expires_in":300}
                """)));
    }

    private void realmAntwort() {
        server.stubFor(get(urlPathEqualTo(REALM))
                .willReturn(okJson("{\"realm\":\"urinet-archiv\"}")));
    }

    private KeycloakAdminAdapter adapter(Duration verbindung, Duration anfrage) {
        return adapter(verbindung, anfrage, Clock.systemUTC());
    }

    private KeycloakAdminAdapter adapter(Duration verbindung, Duration anfrage, Clock uhr) {
        return new KeycloakAdminAdapter(new ObjectMapper(), server.baseUrl(), "urinet-archiv",
                "archiv-verwaltung", "synthetic-client-secret", "archiv-pwa", "", verbindung, anfrage,
                uhr, dienstkontoAlarme::add);
    }
}
