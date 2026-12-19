package ch.urinet.archiv.sicherung.adapter.in.kommando;

import ch.urinet.archiv.sicherung.application.Wissenszaehler;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.stubbing.Scenario;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.concurrent.atomic.AtomicInteger;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.containing;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.put;
import static com.github.tomakehurst.wiremock.client.WireMock.delete;
import static com.github.tomakehurst.wiremock.client.WireMock.deleteRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertAll;

class RestoreAnmeldungKommandoTest {

    private static final String PASSWORT_MARKER = "restore-password-marker";
    private static final String ADMIN_PASSWORT_MARKER = "restore-admin-password-marker";
    private static final String OTP_GEHEIMNIS_MARKER = "restore-otp-secret-marker";
    private static final String ADMIN_TOKEN_MARKER = "restore-admin-token-marker";
    private static final String BENUTZER_TOKEN_MARKER = "restore-user-token-marker";
    private static final Clock FESTE_UHR = Clock.fixed(Instant.ofEpochSecond(1_700_000_000L), ZoneOffset.UTC);
    private static final String ID_BENUTZER = "11111111-1111-1111-1111-111111111111";
    private static final String ID_CLIENT = "22222222-2222-2222-2222-222222222222";
    private static final String ID_DOKUMENT = "44444444-4444-4444-4444-444444444444";
    private static final String DOKUMENTE = "/api/v1/dokumente?groesse=1";
    private static final String ARCHIVIERTE_DOKUMENTE = "/api/v1/dokumente?status=ARCHIVIERT&groesse=1";
    private static final String VERWORFENE_DOKUMENTE = "/api/v1/dokumente?status=VERWORFEN&groesse=1";
    private static final String LEERE_DOKUMENTE = "{\"treffer\":[],\"gesamt\":0,\"facetten\":[]}";
    private static final String EIN_DOKUMENT =
            "{\"treffer\":[{\"id\":\"" + ID_DOKUMENT + "\"}],\"gesamt\":1,\"facetten\":[]}";

    private WireMockServer server;

    @BeforeEach
    void serverStarten() {
        server = new WireMockServer(com.github.tomakehurst.wiremock.core.WireMockConfiguration.options().dynamicPort());
        server.start();
    }

    @AfterEach
    void serverStoppen() {
        server.stop();
    }

    @Test
    void prueftGeschuetztenApiAufrufMitWegwerfBenutzerOhnePasswortInDerAusgabe(@TempDir Path temp)
            throws Exception {
        server.stubFor(post(urlPathEqualTo("/realms/master/protocol/openid-connect/token"))
                .withRequestBody(containing("password=" + ADMIN_PASSWORT_MARKER))
                .withRequestBody(containing("username=probe-admin"))
                .willReturn(json(200, "{\"access_token\":\"" + ADMIN_TOKEN_MARKER + "\"}")));
        server.stubFor(get(urlEqualTo("/admin/realms/urinet-archiv/roles/inhaber"))
                .withHeader("Authorization", equalTo("Bearer " + ADMIN_TOKEN_MARKER))
                .willReturn(json(200, "{\"id\":\"33333333-3333-3333-3333-333333333333\",\"name\":\"inhaber\"}")));
        server.stubFor(post(urlEqualTo("/admin/realms/urinet-archiv/users"))
                .willReturn(aResponse().withStatus(201).withHeader("Location",
                        server.baseUrl() + "/admin/realms/urinet-archiv/users/" + ID_BENUTZER)));
        server.stubFor(post(urlEqualTo("/admin/realms/urinet-archiv/clients"))
                .willReturn(aResponse().withStatus(201).withHeader("Location",
                        server.baseUrl() + "/admin/realms/urinet-archiv/clients/" + ID_CLIENT)));
        server.stubFor(put(urlEqualTo("/admin/realms/urinet-archiv/users/" + ID_BENUTZER + "/reset-password"))
                .withRequestBody(containing(PASSWORT_MARKER))
                .willReturn(aResponse().withStatus(204)));
        server.stubFor(put(urlEqualTo("/admin/realms/urinet-archiv/users/" + ID_BENUTZER))
                .withRequestBody(containing("\"emailVerified\":true"))
                .withRequestBody(containing("\"requiredActions\":[]"))
                .willReturn(aResponse().withStatus(204)));
        server.stubFor(post(urlEqualTo("/admin/realms/urinet-archiv/users/" + ID_BENUTZER
                + "/role-mappings/realm")).willReturn(aResponse().withStatus(204)));
        server.stubFor(post(urlPathEqualTo("/realms/urinet-archiv/protocol/openid-connect/token"))
                .withRequestBody(containing("password=Aa1%21" + PASSWORT_MARKER))
                .withRequestBody(containing("totp=" + RestoreAnmeldungKommando.totp(
                        OTP_GEHEIMNIS_MARKER, FESTE_UHR.instant().getEpochSecond())))
                .willReturn(json(200, "{\"access_token\":\"" + BENUTZER_TOKEN_MARKER + "\"}")));
        server.stubFor(get(urlEqualTo("/api/v1/dokumente?groesse=1"))
                .withHeader("Authorization", equalTo("Bearer " + BENUTZER_TOKEN_MARKER))
                .willReturn(json(200, "{\"treffer\":[{\"id\":\"33333333-3333-3333-3333-333333333333\"}],"
                        + "\"gesamt\":1,\"facetten\":[]}")));
        server.stubFor(delete(urlEqualTo("/admin/realms/urinet-archiv/users/" + ID_BENUTZER))
                .willReturn(aResponse().withStatus(204)));
        server.stubFor(delete(urlEqualTo("/admin/realms/urinet-archiv/clients/" + ID_CLIENT))
                .willReturn(aResponse().withStatus(204)));

        Path restore = wiederherstellungAnlegen(temp,
                "urinet-wissenszaehler-v2\nprobe\t0\t0\t1\n", "probe");
        Path password = temp.resolve("admin-password");
        Files.writeString(password, ADMIN_PASSWORT_MARKER, StandardCharsets.UTF_8);
        AtomicInteger zufallsaufrufe = new AtomicInteger();
        RestoreAnmeldungKommando kommando = new RestoreAnmeldungKommando(new ObjectMapper(),
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build(), restore,
                "probe-admin", password,
                URI.create(server.baseUrl()), URI.create(server.baseUrl()), true, () -> switch (zufallsaufrufe.getAndIncrement()) {
                    case 0 -> "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa";
                    case 1 -> OTP_GEHEIMNIS_MARKER;
                    default -> PASSWORT_MARKER;
                }, FESTE_UHR, new Wissenszaehlvergleich(null));
        ByteArrayOutputStream stdout = new ByteArrayOutputStream();
        ByteArrayOutputStream stderr = new ByteArrayOutputStream();

        int exit = kommando.ausfuehren(List.of(), stream(stdout), stream(stderr));

        String ausgabe = stdout.toString(StandardCharsets.UTF_8) + stderr.toString(StandardCharsets.UTF_8);
        assertAll(
                () -> assertThat(exit).isZero(),
                () -> assertThat(stdout.toString(StandardCharsets.UTF_8)).isEqualTo("{\"anmeldung\":\"ok\"}\n"),
                () -> assertThat(ausgabe).doesNotContain(PASSWORT_MARKER, ADMIN_PASSWORT_MARKER,
                        OTP_GEHEIMNIS_MARKER, ADMIN_TOKEN_MARKER, BENUTZER_TOKEN_MARKER),
                () -> assertThat(zufallsaufrufe.get()).isEqualTo(3),
                () -> assertThat(server.getAllServeEvents()).hasSize(12));
        JsonNode benutzer = new ObjectMapper().readTree(server.getAllServeEvents().stream()
                .filter(ereignis -> ereignis.getRequest().getUrl().equals("/admin/realms/urinet-archiv/users"))
                .findFirst().orElseThrow().getRequest().getBodyAsString());
        JsonNode client = new ObjectMapper().readTree(server.getAllServeEvents().stream()
                .filter(ereignis -> ereignis.getRequest().getUrl().equals("/admin/realms/urinet-archiv/clients"))
                .findFirst().orElseThrow().getRequest().getBodyAsString());
        assertThat(benutzer.path("requiredActions")).isEqualTo(new ObjectMapper().createArrayNode());
        assertThat(benutzer.path("credentials").path(0).path("type").asText()).isEqualTo("otp");
        assertThat(benutzer.path("credentials").path(0).path("secretData").asText())
                .contains(OTP_GEHEIMNIS_MARKER);
        assertThat(client.path("directAccessGrantsEnabled").asBoolean()).isTrue();
        assertThat(client.path("clientId").asText()).startsWith("restore-probe-");
        server.verify(deleteRequestedFor(urlEqualTo("/admin/realms/urinet-archiv/users/" + ID_BENUTZER)));
        server.verify(deleteRequestedFor(urlEqualTo("/admin/realms/urinet-archiv/clients/" + ID_CLIENT)));
    }

    @Test
    void meldetLeereApiAntwortOhneAntwortinhaltOderPasswortAuszugeben(@TempDir Path temp) throws Exception {
        server.stubFor(post(urlPathEqualTo("/realms/master/protocol/openid-connect/token"))
                .willReturn(json(200, "{\"access_token\":\"" + ADMIN_TOKEN_MARKER + "\"}")));
        server.stubFor(get(urlEqualTo("/admin/realms/urinet-archiv/roles/inhaber"))
                .willReturn(json(200, "{\"id\":\"33333333-3333-3333-3333-333333333333\",\"name\":\"inhaber\"}")));
        server.stubFor(post(urlEqualTo("/admin/realms/urinet-archiv/users"))
                .willReturn(aResponse().withStatus(201).withHeader("Location",
                        server.baseUrl() + "/admin/realms/urinet-archiv/users/" + ID_BENUTZER)));
        server.stubFor(post(urlEqualTo("/admin/realms/urinet-archiv/clients"))
                .willReturn(aResponse().withStatus(201).withHeader("Location",
                        server.baseUrl() + "/admin/realms/urinet-archiv/clients/" + ID_CLIENT)));
        server.stubFor(put(urlEqualTo("/admin/realms/urinet-archiv/users/" + ID_BENUTZER + "/reset-password"))
                .willReturn(aResponse().withStatus(204)));
        server.stubFor(put(urlEqualTo("/admin/realms/urinet-archiv/users/" + ID_BENUTZER))
                .willReturn(aResponse().withStatus(204)));
        server.stubFor(post(urlEqualTo("/admin/realms/urinet-archiv/users/" + ID_BENUTZER
                + "/role-mappings/realm")).willReturn(aResponse().withStatus(204)));
        server.stubFor(post(urlPathEqualTo("/realms/urinet-archiv/protocol/openid-connect/token"))
                .willReturn(json(200, "{\"access_token\":\"" + BENUTZER_TOKEN_MARKER + "\"}")));
        server.stubFor(get(urlEqualTo("/api/v1/dokumente?groesse=1"))
                .willReturn(json(401, "{\"fehlercode\":\"OIDC_TOKEN_UNGUELTIG\","
                        + "\"detail\":\"secret-response-marker\"}")));
        server.stubFor(delete(urlEqualTo("/admin/realms/urinet-archiv/users/" + ID_BENUTZER))
                .willReturn(aResponse().withStatus(204)));
        server.stubFor(delete(urlEqualTo("/admin/realms/urinet-archiv/clients/" + ID_CLIENT))
                .willReturn(aResponse().withStatus(204)));
        Path restore = wiederherstellungAnlegen(temp,
                "urinet-wissenszaehler-v2\nprobe\t0\t0\t1\n", "probe");
        Path password = temp.resolve("admin-password");
        Files.writeString(password, ADMIN_PASSWORT_MARKER, StandardCharsets.UTF_8);
        AtomicInteger zufallsaufrufe = new AtomicInteger();
        RestoreAnmeldungKommando kommando = new RestoreAnmeldungKommando(new ObjectMapper(), HttpClient.newHttpClient(),
                restore, "archiv-admin", password, URI.create(server.baseUrl()), URI.create(server.baseUrl()), true,
                () -> switch (zufallsaufrufe.getAndIncrement()) {
                    case 0 -> "bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb";
                    case 1 -> OTP_GEHEIMNIS_MARKER;
                    default -> PASSWORT_MARKER;
                }, FESTE_UHR, new Wissenszaehlvergleich(null));
        ByteArrayOutputStream stdout = new ByteArrayOutputStream();
        ByteArrayOutputStream stderr = new ByteArrayOutputStream();

        int exit = kommando.ausfuehren(List.of(), stream(stdout), stream(stderr));

        String ausgabe = stdout.toString(StandardCharsets.UTF_8) + stderr.toString(StandardCharsets.UTF_8);
        assertThat(exit).isEqualTo(3);
        assertThat(ausgabe).contains("Phase «Geschützter Aufruf»", "HTTP-Status 401",
                        "API-Fehlercode «OIDC_TOKEN_UNGUELTIG»", "Exit-Code 3")
                .doesNotContain(PASSWORT_MARKER, ADMIN_PASSWORT_MARKER, OTP_GEHEIMNIS_MARKER,
                        ADMIN_TOKEN_MARKER, BENUTZER_TOKEN_MARKER, "secret-response-marker");
        server.verify(deleteRequestedFor(urlEqualTo("/admin/realms/urinet-archiv/users/" + ID_BENUTZER)));
        server.verify(deleteRequestedFor(urlEqualTo("/admin/realms/urinet-archiv/clients/" + ID_CLIENT)));
    }

    @Test
    void meldetKeycloakFehlercodeBeimTokenholenOhneAntwortinhaltAuszugeben(@TempDir Path temp) throws Exception {
        server.stubFor(post(urlPathEqualTo("/realms/master/protocol/openid-connect/token"))
                .willReturn(json(400, "{\"error\":\"invalid_grant\","
                        + "\"error_description\":\"secret-response-marker " + ADMIN_PASSWORT_MARKER + "\"}")));
        Path restore = wiederherstellungAnlegen(temp,
                "urinet-wissenszaehler-v2\nprobe\t0\t0\t1\n", "probe");
        Path password = temp.resolve("admin-password");
        Files.writeString(password, ADMIN_PASSWORT_MARKER, StandardCharsets.UTF_8);
        RestoreAnmeldungKommando kommando = new RestoreAnmeldungKommando(new ObjectMapper(), HttpClient.newHttpClient(),
                restore, "archiv-admin", password, URI.create(server.baseUrl()), URI.create(server.baseUrl()), true,
                () -> "cccccccc-cccc-cccc-cccc-cccccccccccc", FESTE_UHR,
                new Wissenszaehlvergleich(null));
        ByteArrayOutputStream stdout = new ByteArrayOutputStream();
        ByteArrayOutputStream stderr = new ByteArrayOutputStream();

        int exit = kommando.ausfuehren(List.of(), stream(stdout), stream(stderr));

        String ausgabe = stdout.toString(StandardCharsets.UTF_8) + stderr.toString(StandardCharsets.UTF_8);
        assertThat(exit).isEqualTo(3);
        assertThat(ausgabe).contains("Phase «Token holen (Admin)»", "HTTP-Status 400",
                        "Keycloak-Fehlercode «invalid_grant»", "Exit-Code 3")
                .doesNotContain(ADMIN_PASSWORT_MARKER, "secret-response-marker");
        assertThat(server.getAllServeEvents()).hasSize(1);
    }

    @Test
    void meldetPasswortrichtlinienfehlerBeimSetzenOhneAntwortinhaltAuszugeben(@TempDir Path temp) throws Exception {
        anmeldungBisPasswortSetzenStubben();
        server.stubFor(put(urlEqualTo("/admin/realms/urinet-archiv/users/" + ID_BENUTZER + "/reset-password"))
                .willReturn(json(400, "{\"error\":\"invalidPasswordMinLength\","
                        + "\"error_description\":\"secret-response-marker " + PASSWORT_MARKER + "\"}")));
        server.stubFor(delete(urlEqualTo("/admin/realms/urinet-archiv/users/" + ID_BENUTZER))
                .willReturn(aResponse().withStatus(204)));
        server.stubFor(delete(urlEqualTo("/admin/realms/urinet-archiv/clients/" + ID_CLIENT))
                .willReturn(aResponse().withStatus(204)));
        RestoreAnmeldungKommando kommando = kommandoErzeugen(temp);
        ByteArrayOutputStream stderr = new ByteArrayOutputStream();

        int exit = kommando.ausfuehren(List.of(), stream(new ByteArrayOutputStream()), stream(stderr));

        assertThat(exit).isEqualTo(3);
        assertThat(stderr.toString(StandardCharsets.UTF_8))
                .contains("Phase «Passwort setzen»", "HTTP-Status 400",
                        "Keycloak-Fehlercode «invalidPasswordMinLength»", "Exit-Code 3")
                .doesNotContain(PASSWORT_MARKER, ADMIN_PASSWORT_MARKER, OTP_GEHEIMNIS_MARKER,
                        ADMIN_TOKEN_MARKER, BENUTZER_TOKEN_MARKER, "secret-response-marker");
        server.verify(deleteRequestedFor(urlEqualTo("/admin/realms/urinet-archiv/users/" + ID_BENUTZER)));
        server.verify(deleteRequestedFor(urlEqualTo("/admin/realms/urinet-archiv/clients/" + ID_CLIENT)));
    }

    @Test
    void meldetDirectGrantFehlerBeimTokenholenOhneAntwortinhaltAuszugeben(@TempDir Path temp) throws Exception {
        anmeldungBisPasswortSetzenStubben();
        server.stubFor(put(urlEqualTo("/admin/realms/urinet-archiv/users/" + ID_BENUTZER + "/reset-password"))
                .willReturn(aResponse().withStatus(204)));
        server.stubFor(put(urlEqualTo("/admin/realms/urinet-archiv/users/" + ID_BENUTZER))
                .willReturn(aResponse().withStatus(204)));
        server.stubFor(post(urlEqualTo("/admin/realms/urinet-archiv/users/" + ID_BENUTZER
                + "/role-mappings/realm")).willReturn(aResponse().withStatus(204)));
        server.stubFor(post(urlPathEqualTo("/realms/urinet-archiv/protocol/openid-connect/token"))
                .willReturn(json(400, "{\"error\":\"invalid_grant\","
                        + "\"error_description\":\"Account is not fully set up\"}")));
        server.stubFor(delete(urlEqualTo("/admin/realms/urinet-archiv/users/" + ID_BENUTZER))
                .willReturn(aResponse().withStatus(204)));
        server.stubFor(delete(urlEqualTo("/admin/realms/urinet-archiv/clients/" + ID_CLIENT))
                .willReturn(aResponse().withStatus(204)));
        RestoreAnmeldungKommando kommando = kommandoErzeugen(temp);
        ByteArrayOutputStream stderr = new ByteArrayOutputStream();

        int exit = kommando.ausfuehren(List.of(), stream(new ByteArrayOutputStream()), stream(stderr));

        assertThat(exit).isEqualTo(3);
        assertThat(stderr.toString(StandardCharsets.UTF_8))
                .contains("Phase «Token holen»", "HTTP-Status 400",
                        "Keycloak-Fehlercode «invalid_grant»",
                        "Keycloak-Hinweis «interaktive Pflichtaktion offen»", "Exit-Code 3")
                .doesNotContain(PASSWORT_MARKER, ADMIN_PASSWORT_MARKER, OTP_GEHEIMNIS_MARKER,
                        ADMIN_TOKEN_MARKER, BENUTZER_TOKEN_MARKER, "Account is not fully set up");
        server.verify(deleteRequestedFor(urlEqualTo("/admin/realms/urinet-archiv/users/" + ID_BENUTZER)));
        server.verify(deleteRequestedFor(urlEqualTo("/admin/realms/urinet-archiv/clients/" + ID_CLIENT)));
    }

    @Test
    void berechnetTotpNachRfc6238() {
        assertThat(RestoreAnmeldungKommando.totp("12345678901234567890", 59)).isEqualTo("287082");
    }

    @Test
    void prueftAlleMandantenAuchWennAlleDokumentenlistenLeerSind(@TempDir Path temp) throws Exception {
        anmeldungStubben();
        adminTokenAntwortenNacheinander(200, 200, 200, 200);
        server.stubFor(get(urlEqualTo(DOKUMENTE)).willReturn(json(200, LEERE_DOKUMENTE)));
        server.stubFor(get(urlEqualTo(VERWORFENE_DOKUMENTE)).willReturn(json(200, LEERE_DOKUMENTE)));
        RestoreAnmeldungKommando kommando = kommandoErzeugen(temp,
                "urinet-wissenszaehler-v2\nalpha\t0\t0\t0\nbeta\t0\t0\t0\n", "alpha", "beta");

        int exit = kommando.ausfuehren(List.of(), stream(new ByteArrayOutputStream()),
                stream(new ByteArrayOutputStream()));

        assertThat(exit).isZero();
        assertThat(angelegteMandanten()).containsExactly("alpha", "beta");
        server.verify(2, getRequestedFor(urlEqualTo(DOKUMENTE)));
        server.verify(2, getRequestedFor(urlEqualTo(VERWORFENE_DOKUMENTE)));
        server.verify(2, deleteRequestedFor(urlEqualTo("/admin/realms/urinet-archiv/users/" + ID_BENUTZER)));
        server.verify(2, deleteRequestedFor(urlEqualTo("/admin/realms/urinet-archiv/clients/" + ID_CLIENT)));
        server.verify(4, postRequestedFor(urlPathEqualTo("/realms/master/protocol/openid-connect/token")));
        server.verify(getRequestedFor(urlEqualTo("/admin/realms/urinet-archiv/roles/inhaber"))
                .withHeader("Authorization", equalTo("Bearer admin-token-1")));
        server.verify(getRequestedFor(urlEqualTo("/admin/realms/urinet-archiv/roles/inhaber"))
                .withHeader("Authorization", equalTo("Bearer admin-token-3")));
        for (String token : List.of("admin-token-2", "admin-token-4")) {
            server.verify(deleteRequestedFor(urlEqualTo("/admin/realms/urinet-archiv/users/" + ID_BENUTZER))
                    .withHeader("Authorization", equalTo("Bearer " + token)));
            server.verify(deleteRequestedFor(urlEqualTo("/admin/realms/urinet-archiv/clients/" + ID_CLIENT))
                    .withHeader("Authorization", equalTo("Bearer " + token)));
        }
    }

    @Test
    void prueftLeerenUndBefuelltenMandantenInEinemLauf(@TempDir Path temp) throws Exception {
        anmeldungStubben();
        antwortenNacheinander(DOKUMENTE, new int[] {200, 200}, LEERE_DOKUMENTE, EIN_DOKUMENT);
        server.stubFor(get(urlEqualTo(VERWORFENE_DOKUMENTE)).willReturn(json(200, LEERE_DOKUMENTE)));
        RestoreAnmeldungKommando kommando = kommandoErzeugen(temp,
                "urinet-wissenszaehler-v2\nalpha\t0\t0\t0\nbeta\t0\t0\t1\n", "alpha", "beta");

        int exit = kommando.ausfuehren(List.of(), stream(new ByteArrayOutputStream()),
                stream(new ByteArrayOutputStream()));

        assertThat(exit).isZero();
        assertThat(angelegteMandanten()).containsExactly("alpha", "beta");
    }

    @Test
    void prueftAlleMandantenMitDokumenten(@TempDir Path temp) throws Exception {
        anmeldungStubben();
        server.stubFor(get(urlEqualTo(DOKUMENTE)).willReturn(json(200, EIN_DOKUMENT)));
        RestoreAnmeldungKommando kommando = kommandoErzeugen(temp,
                "urinet-wissenszaehler-v2\nalpha\t0\t0\t1\nbeta\t0\t0\t2\n", "alpha", "beta");

        int exit = kommando.ausfuehren(List.of(), stream(new ByteArrayOutputStream()),
                stream(new ByteArrayOutputStream()));

        assertThat(exit).isZero();
        assertThat(angelegteMandanten()).containsExactly("alpha", "beta");
        server.verify(2, getRequestedFor(urlEqualTo(DOKUMENTE)));
    }

    @Test
    void dateipruefungVerweigertAbweichendeDokumentzahl(@TempDir Path temp) throws Exception {
        ByteArrayOutputStream fehler = new ByteArrayOutputStream();
        int exit = kommandoErzeugen(temp, "urinet-wissenszaehler-v2\nprobe\t0\t0\t2\n", "probe")
                .ausfuehren(List.of("datei"), stream(new ByteArrayOutputStream()), stream(fehler));

        assertThat(exit).isEqualTo(3);
        assertThat(fehler.toString(StandardCharsets.UTF_8)).contains("Dokumentzahlen vergleichen");
    }

    @Test
    void dateipruefungVerweigertSammlungOhneDokumentzaehler(@TempDir Path temp) throws Exception {
        ByteArrayOutputStream fehler = new ByteArrayOutputStream();
        int exit = kommandoErzeugen(temp, "urinet-wissenszaehler-v1\nprobe\t0\t0\n", "probe")
                .ausfuehren(List.of("datei"), stream(new ByteArrayOutputStream()), stream(fehler));

        assertThat(exit).isEqualTo(3);
        assertThat(fehler.toString(StandardCharsets.UTF_8)).contains("Dokumentzahlen vergleichen");
    }

    @Test
    void oeffnetDateiUeberDieGeschuetzteSchnittstelle(@TempDir Path temp) throws Exception {
        anmeldungStubben();
        server.stubFor(get(urlEqualTo(DOKUMENTE)).willReturn(json(200, EIN_DOKUMENT)));
        server.stubFor(get(urlEqualTo(ARCHIVIERTE_DOKUMENTE)).willReturn(json(200, EIN_DOKUMENT)));
        server.stubFor(get(urlEqualTo("/api/v1/dokumente/" + ID_DOKUMENT + "/datei?variante=original"))
                .willReturn(json(200, "{\"url\":\"" + server.baseUrl() + "/urinet-archiv-p-probe/beleg\"}")));
        server.stubFor(get(urlEqualTo("/urinet-archiv-p-probe/beleg"))
                .willReturn(aResponse().withStatus(200).withBody("synthetische Datei")));

        int exit = kommandoErzeugen(temp).ausfuehren(List.of("datei"),
                stream(new ByteArrayOutputStream()), stream(new ByteArrayOutputStream()));

        assertThat(exit).isZero();
        server.verify(getRequestedFor(urlEqualTo("/urinet-archiv-p-probe/beleg")));
    }

    @Test
    void meldetFehlendeDateiUndRaeumtIdentitaetAuf(@TempDir Path temp) throws Exception {
        anmeldungStubben();
        server.stubFor(get(urlEqualTo(DOKUMENTE)).willReturn(json(200, EIN_DOKUMENT)));
        server.stubFor(get(urlEqualTo(ARCHIVIERTE_DOKUMENTE)).willReturn(json(200, EIN_DOKUMENT)));
        server.stubFor(get(urlEqualTo("/api/v1/dokumente/" + ID_DOKUMENT + "/datei?variante=original"))
                .willReturn(json(200, "{\"url\":\"" + server.baseUrl() + "/urinet-archiv-p-probe/beleg\"}")));
        server.stubFor(get(urlEqualTo("/urinet-archiv-p-probe/beleg")).willReturn(aResponse().withStatus(404)));
        ByteArrayOutputStream fehler = new ByteArrayOutputStream();

        int exit = kommandoErzeugen(temp).ausfuehren(List.of("datei"), stream(new ByteArrayOutputStream()),
                stream(fehler));

        assertThat(exit).isEqualTo(3);
        assertThat(fehler.toString(StandardCharsets.UTF_8)).contains("Datei lesen");
        server.verify(deleteRequestedFor(urlEqualTo("/admin/realms/urinet-archiv/users/" + ID_BENUTZER)));
    }

    @Test
    void verweigertDateiadresseAusFremdemBucket(@TempDir Path temp) throws Exception {
        anmeldungStubben();
        server.stubFor(get(urlEqualTo(DOKUMENTE)).willReturn(json(200, EIN_DOKUMENT)));
        server.stubFor(get(urlEqualTo(ARCHIVIERTE_DOKUMENTE)).willReturn(json(200, EIN_DOKUMENT)));
        server.stubFor(get(urlEqualTo("/api/v1/dokumente/" + ID_DOKUMENT + "/datei?variante=original"))
                .willReturn(json(200, "{\"url\":\"" + server.baseUrl() + "/fremd/beleg\"}")));

        int exit = kommandoErzeugen(temp).ausfuehren(List.of("datei"),
                stream(new ByteArrayOutputStream()), stream(new ByteArrayOutputStream()));

        assertThat(exit).isEqualTo(3);
        server.verify(0, getRequestedFor(urlEqualTo("/fremd/beleg")));
    }

    @Test
    void lehntTrefferMitUngueltigerIdAb(@TempDir Path temp) throws Exception {
        anmeldungStubben();
        server.stubFor(get(urlEqualTo(DOKUMENTE)).willReturn(json(200,
                "{\"treffer\":[{\"id\":\"keine-uuid\"}],\"gesamt\":1,\"facetten\":[]}")));
        RestoreAnmeldungKommando kommando = kommandoErzeugen(temp,
                "urinet-wissenszaehler-v2\nprobe\t0\t0\t1\n", "probe");
        ByteArrayOutputStream stderr = new ByteArrayOutputStream();

        int exit = kommando.ausfuehren(List.of(), stream(new ByteArrayOutputStream()), stream(stderr));

        assertThat(exit).isEqualTo(3);
        assertThat(stderr.toString(StandardCharsets.UTF_8))
                .contains("Phase «Geschützter Aufruf»", "HTTP-Status 200", "Exit-Code 3");
    }

    @Test
    void akzeptiertBeiPositivemSollAuchEinNurVerworfenesDokument(@TempDir Path temp) throws Exception {
        anmeldungStubben();
        server.stubFor(get(urlEqualTo(DOKUMENTE)).willReturn(json(200, LEERE_DOKUMENTE)));
        server.stubFor(get(urlEqualTo(VERWORFENE_DOKUMENTE)).willReturn(json(200, EIN_DOKUMENT)));
        RestoreAnmeldungKommando kommando = kommandoErzeugen(temp,
                "urinet-wissenszaehler-v2\nprobe\t0\t0\t1\n", "probe");

        int exit = kommando.ausfuehren(List.of(), stream(new ByteArrayOutputStream()),
                stream(new ByteArrayOutputStream()));

        assertThat(exit).isZero();
        server.verify(getRequestedFor(urlEqualTo(VERWORFENE_DOKUMENTE)));
    }

    @Test
    void meldetLeereTrefferlistenTrotzPositivemSoll(@TempDir Path temp) throws Exception {
        anmeldungStubben();
        server.stubFor(get(urlEqualTo(DOKUMENTE)).willReturn(json(200, LEERE_DOKUMENTE)));
        server.stubFor(get(urlEqualTo(VERWORFENE_DOKUMENTE)).willReturn(json(200, LEERE_DOKUMENTE)));
        RestoreAnmeldungKommando kommando = kommandoErzeugen(temp,
                "urinet-wissenszaehler-v2\nprobe\t0\t0\t1\n", "probe");
        ByteArrayOutputStream stderr = new ByteArrayOutputStream();

        int exit = kommando.ausfuehren(List.of(), stream(new ByteArrayOutputStream()), stream(stderr));

        assertThat(exit).isEqualTo(3);
        assertThat(stderr.toString(StandardCharsets.UTF_8))
                .contains("Phase «Geschützter Aufruf»", "HTTP-Status 200", "Exit-Code 3");
    }

    @Test
    void meldetTrefferTrotzSollwertNullAuchWennDerTrefferVerworfenIst(@TempDir Path temp) throws Exception {
        anmeldungStubben();
        server.stubFor(get(urlEqualTo(DOKUMENTE)).willReturn(json(200, LEERE_DOKUMENTE)));
        server.stubFor(get(urlEqualTo(VERWORFENE_DOKUMENTE)).willReturn(json(200, EIN_DOKUMENT)));
        RestoreAnmeldungKommando kommando = kommandoErzeugen(temp,
                "urinet-wissenszaehler-v2\nprobe\t0\t0\t0\n", "probe");
        ByteArrayOutputStream stderr = new ByteArrayOutputStream();

        int exit = kommando.ausfuehren(List.of(), stream(new ByteArrayOutputStream()), stream(stderr));

        assertThat(exit).isEqualTo(3);
        assertThat(stderr.toString(StandardCharsets.UTF_8))
                .contains("Phase «Geschützter Aufruf»", "HTTP-Status 200", "Exit-Code 3");
    }

    @Test
    void fehlenderDokumentzaehlerImFormatV1VerlangtWeiterhinEinenTreffer(@TempDir Path temp) throws Exception {
        anmeldungStubben();
        server.stubFor(get(urlEqualTo(DOKUMENTE)).willReturn(json(200, LEERE_DOKUMENTE)));
        RestoreAnmeldungKommando kommando = kommandoErzeugen(temp,
                "urinet-wissenszaehler-v1\nprobe\t0\t0\n", "probe");
        ByteArrayOutputStream stderr = new ByteArrayOutputStream();

        int exit = kommando.ausfuehren(List.of(), stream(new ByteArrayOutputStream()), stream(stderr));

        assertThat(exit).isEqualTo(3);
        assertThat(stderr.toString(StandardCharsets.UTF_8))
                .contains("Phase «Geschützter Aufruf»", "HTTP-Status 200", "Exit-Code 3");
        server.verify(0, getRequestedFor(urlEqualTo(VERWORFENE_DOKUMENTE)));
    }

    @Test
    void raeumtNachFehlerBeimZweitenMandantenBeideWegwerfIdentitaetenAuf(@TempDir Path temp) throws Exception {
        anmeldungStubben();
        adminTokenAntwortenNacheinander(200, 200, 200, 200);
        antwortenNacheinander(DOKUMENTE, new int[] {200, 401}, EIN_DOKUMENT,
                "{\"fehlercode\":\"OIDC_TOKEN_UNGUELTIG\"}");
        RestoreAnmeldungKommando kommando = kommandoErzeugen(temp,
                "urinet-wissenszaehler-v2\nalpha\t0\t0\t1\nbeta\t0\t0\t1\n", "alpha", "beta");
        ByteArrayOutputStream stderr = new ByteArrayOutputStream();

        int exit = kommando.ausfuehren(List.of(), stream(new ByteArrayOutputStream()), stream(stderr));

        assertThat(exit).isEqualTo(3);
        assertThat(angelegteMandanten()).containsExactly("alpha", "beta");
        assertThat(stderr.toString(StandardCharsets.UTF_8))
                .contains("Phase «Geschützter Aufruf»", "HTTP-Status 401", "Exit-Code 3");
        server.verify(2, deleteRequestedFor(urlEqualTo("/admin/realms/urinet-archiv/users/" + ID_BENUTZER)));
        server.verify(2, deleteRequestedFor(urlEqualTo("/admin/realms/urinet-archiv/clients/" + ID_CLIENT)));
        server.verify(deleteRequestedFor(urlEqualTo("/admin/realms/urinet-archiv/users/" + ID_BENUTZER))
                .withHeader("Authorization", equalTo("Bearer admin-token-4")));
        server.verify(deleteRequestedFor(urlEqualTo("/admin/realms/urinet-archiv/clients/" + ID_CLIENT))
                .withHeader("Authorization", equalTo("Bearer admin-token-4")));
    }

    @Test
    void verwendetBeiTokenfehlerBeimAufraeumenDasBisherigeTokenUndMeldetBeideFehler(@TempDir Path temp)
            throws Exception {
        anmeldungStubben();
        adminTokenAntwortenNacheinander(200, 400);
        server.stubFor(get(urlEqualTo(DOKUMENTE))
                .willReturn(json(401, "{\"fehlercode\":\"OIDC_TOKEN_UNGUELTIG\"}")));
        RestoreAnmeldungKommando kommando = kommandoErzeugen(temp);
        ByteArrayOutputStream stderr = new ByteArrayOutputStream();

        int exit = kommando.ausfuehren(List.of(), stream(new ByteArrayOutputStream()), stream(stderr));

        assertThat(exit).isEqualTo(3);
        String diagnose = stderr.toString(StandardCharsets.UTF_8);
        assertThat(diagnose).doesNotContain("admin-token-1");
        assertThat(diagnose.lines().toList()).hasSize(2)
                .satisfies(zeilen -> {
                    assertThat(zeilen.get(0)).contains("Phase «Geschützter Aufruf», HTTP-Status 401");
                    assertThat(zeilen.get(1)).contains("Phase «Token holen (Admin)», HTTP-Status 400");
                });
        server.verify(deleteRequestedFor(urlEqualTo("/admin/realms/urinet-archiv/users/" + ID_BENUTZER))
                .withHeader("Authorization", equalTo("Bearer admin-token-1")));
        server.verify(deleteRequestedFor(urlEqualTo("/admin/realms/urinet-archiv/clients/" + ID_CLIENT))
                .withHeader("Authorization", equalTo("Bearer admin-token-1")));
    }

    @Test
    void meldetTokenfehlerBeimAufraeumenAuchNachErfolgreicherPruefung(@TempDir Path temp) throws Exception {
        anmeldungStubben();
        adminTokenAntwortenNacheinander(200, 400);
        server.stubFor(get(urlEqualTo(DOKUMENTE)).willReturn(json(200, EIN_DOKUMENT)));
        RestoreAnmeldungKommando kommando = kommandoErzeugen(temp);
        ByteArrayOutputStream stderr = new ByteArrayOutputStream();

        int exit = kommando.ausfuehren(List.of(), stream(new ByteArrayOutputStream()), stream(stderr));

        assertThat(exit).isEqualTo(3);
        assertThat(stderr.toString(StandardCharsets.UTF_8))
                .contains("Phase «Token holen (Admin)», HTTP-Status 400");
        server.verify(deleteRequestedFor(urlEqualTo("/admin/realms/urinet-archiv/users/" + ID_BENUTZER))
                .withHeader("Authorization", equalTo("Bearer admin-token-1")));
        server.verify(deleteRequestedFor(urlEqualTo("/admin/realms/urinet-archiv/clients/" + ID_CLIENT))
                .withHeader("Authorization", equalTo("Bearer admin-token-1")));
    }

    @Test
    void meldetBeimNichtErreichbarenKeycloakNurDieTransportfehlerklasse(@TempDir Path temp) throws Exception {
        URI keycloakUrl = URI.create(server.baseUrl());
        server.stop();
        RestoreAnmeldungKommando kommando = kommandoErzeugen(temp, keycloakUrl);
        ByteArrayOutputStream stderr = new ByteArrayOutputStream();

        int exit = kommando.ausfuehren(List.of(), stream(new ByteArrayOutputStream()), stream(stderr));

        assertThat(exit).isEqualTo(3);
        assertThat(stderr.toString(StandardCharsets.UTF_8))
                .contains("Phase «Token holen (Admin)»", "ohne HTTP-Antwort",
                        "Keycloak-Fehlercode «nicht verfügbar»", "Transportfehler «ConnectException»", "Exit-Code 3")
                .doesNotContain(ADMIN_PASSWORT_MARKER, ADMIN_TOKEN_MARKER, PASSWORT_MARKER,
                        OTP_GEHEIMNIS_MARKER, BENUTZER_TOKEN_MARKER);
    }

    private void anmeldungBisPasswortSetzenStubben() {
        server.stubFor(post(urlPathEqualTo("/realms/master/protocol/openid-connect/token"))
                .willReturn(json(200, "{\"access_token\":\"" + ADMIN_TOKEN_MARKER + "\"}")));
        server.stubFor(get(urlEqualTo("/admin/realms/urinet-archiv/roles/inhaber"))
                .willReturn(json(200, "{\"id\":\"33333333-3333-3333-3333-333333333333\",\"name\":\"inhaber\"}")));
        server.stubFor(post(urlEqualTo("/admin/realms/urinet-archiv/users"))
                .willReturn(aResponse().withStatus(201).withHeader("Location",
                        server.baseUrl() + "/admin/realms/urinet-archiv/users/" + ID_BENUTZER)));
        server.stubFor(post(urlEqualTo("/admin/realms/urinet-archiv/clients"))
                .willReturn(aResponse().withStatus(201).withHeader("Location",
                        server.baseUrl() + "/admin/realms/urinet-archiv/clients/" + ID_CLIENT)));
    }

    private void anmeldungStubben() {
        server.stubFor(post(urlPathEqualTo("/realms/master/protocol/openid-connect/token"))
                .willReturn(json(200, "{\"access_token\":\"" + ADMIN_TOKEN_MARKER + "\"}")));
        server.stubFor(get(urlEqualTo("/admin/realms/urinet-archiv/roles/inhaber"))
                .willReturn(json(200, "{\"id\":\"33333333-3333-3333-3333-333333333333\",\"name\":\"inhaber\"}")));
        server.stubFor(post(urlEqualTo("/admin/realms/urinet-archiv/users"))
                .willReturn(aResponse().withStatus(201).withHeader("Location",
                        server.baseUrl() + "/admin/realms/urinet-archiv/users/" + ID_BENUTZER)));
        server.stubFor(post(urlEqualTo("/admin/realms/urinet-archiv/clients"))
                .willReturn(aResponse().withStatus(201).withHeader("Location",
                        server.baseUrl() + "/admin/realms/urinet-archiv/clients/" + ID_CLIENT)));
        server.stubFor(put(urlEqualTo("/admin/realms/urinet-archiv/users/" + ID_BENUTZER + "/reset-password"))
                .willReturn(aResponse().withStatus(204)));
        server.stubFor(put(urlEqualTo("/admin/realms/urinet-archiv/users/" + ID_BENUTZER))
                .willReturn(aResponse().withStatus(204)));
        server.stubFor(post(urlEqualTo("/admin/realms/urinet-archiv/users/" + ID_BENUTZER
                + "/role-mappings/realm")).willReturn(aResponse().withStatus(204)));
        server.stubFor(post(urlPathEqualTo("/realms/urinet-archiv/protocol/openid-connect/token"))
                .willReturn(json(200, "{\"access_token\":\"" + BENUTZER_TOKEN_MARKER + "\"}")));
        server.stubFor(delete(urlEqualTo("/admin/realms/urinet-archiv/users/" + ID_BENUTZER))
                .willReturn(aResponse().withStatus(204)));
        server.stubFor(delete(urlEqualTo("/admin/realms/urinet-archiv/clients/" + ID_CLIENT))
                .willReturn(aResponse().withStatus(204)));
    }

    private void antwortenNacheinander(String url, int[] status, String... antworten) {
        assertThat(status).hasSize(antworten.length);
        String szenario = "Antwortfolge " + url;
        for (int i = 0; i < antworten.length; i++) {
            var zuordnung = get(urlEqualTo(url)).inScenario(szenario)
                    .whenScenarioStateIs(i == 0 ? Scenario.STARTED : "Antwort " + i)
                    .willReturn(json(status[i], antworten[i]));
            if (i + 1 < antworten.length) {
                zuordnung.willSetStateTo("Antwort " + (i + 1));
            }
            server.stubFor(zuordnung);
        }
    }

    private void adminTokenAntwortenNacheinander(int... status) {
        String szenario = "Admin-Token";
        for (int i = 0; i < status.length; i++) {
            String body = status[i] == 200 ? "{\"access_token\":\"admin-token-" + (i + 1) + "\"}"
                    : "{\"error\":\"invalid_grant\"}";
            var zuordnung = post(urlPathEqualTo("/realms/master/protocol/openid-connect/token"))
                    .inScenario(szenario)
                    .whenScenarioStateIs(i == 0 ? Scenario.STARTED : "Token " + i)
                    .willReturn(json(status[i], body));
            if (i + 1 < status.length) {
                zuordnung.willSetStateTo("Token " + (i + 1));
            }
            server.stubFor(zuordnung);
        }
    }

    private List<String> angelegteMandanten() throws Exception {
        List<String> mandanten = new ArrayList<>();
        for (var ereignis : server.getAllServeEvents()) {
            if (ereignis.getRequest().getUrl().equals("/admin/realms/urinet-archiv/users")) {
                mandanten.add(new ObjectMapper().readTree(ereignis.getRequest().getBodyAsString())
                        .path("attributes").path("mandant").path(0).asText());
            }
        }
        return mandanten.stream().sorted().toList();
    }

    private RestoreAnmeldungKommando kommandoErzeugen(Path temp) throws Exception {
        return kommandoErzeugen(temp, URI.create(server.baseUrl()));
    }

    private RestoreAnmeldungKommando kommandoErzeugen(Path temp, URI keycloakUrl) throws Exception {
        return kommandoErzeugen(temp, keycloakUrl, "urinet-wissenszaehler-v2\nprobe\t0\t0\t1\n", "probe");
    }

    private RestoreAnmeldungKommando kommandoErzeugen(Path temp, String zaehler, String... mandanten)
            throws Exception {
        return kommandoErzeugen(temp, URI.create(server.baseUrl()), zaehler, mandanten);
    }

    private RestoreAnmeldungKommando kommandoErzeugen(Path temp, URI keycloakUrl, String zaehler,
                                                       String... mandanten) throws Exception {
        Path restore = wiederherstellungAnlegen(temp, zaehler, mandanten);
        Path password = temp.resolve("admin-password");
        Files.writeString(password, ADMIN_PASSWORT_MARKER, StandardCharsets.UTF_8);
        return new RestoreAnmeldungKommando(new ObjectMapper(), HttpClient.newHttpClient(), restore,
                "archiv-admin", password, keycloakUrl, keycloakUrl, true,
                () -> "dddddddd-dddd-dddd-dddd-dddddddddddd", FESTE_UHR,
                new Wissenszaehlvergleich(mandant -> new Wissenszaehler.Anzahl(0, 0, OptionalLong.of(1))),
                Optional.of(keycloakUrl));
    }

    private static com.github.tomakehurst.wiremock.client.ResponseDefinitionBuilder json(int status, String body) {
        return aResponse().withStatus(status).withHeader("Content-Type", "application/json").withBody(body);
    }

    private static Path wiederherstellungAnlegen(Path temp, String wissenszaehler, String... mandanten)
            throws Exception {
        Path restore = Files.createDirectory(temp.resolve("restore"));
        Files.writeString(restore.resolve(RestoreProbeKommando.INDEX_DATEI), index(mandanten),
                StandardCharsets.UTF_8);
        Path realmInhalt = Files.createDirectory(temp.resolve("realm-inhalt"));
        Files.writeString(realmInhalt.resolve("wissenszaehler.tsv"), wissenszaehler, StandardCharsets.UTF_8);
        Process tar = new ProcessBuilder("tar", "-cf", restore.resolve(hash(3)).toString(),
                "-C", realmInhalt.toString(), "wissenszaehler.tsv").start();
        assertThat(tar.waitFor()).isZero();
        return restore;
    }

    private static String index(String... mandanten) {
        StringBuilder index = new StringBuilder("db\t-\t-\t").append(hash(1)).append('\n')
                .append("keycloak\t-\t-\t").append(hash(2)).append('\n')
                .append("realm\t-\t-\t").append(hash(3)).append('\n')
                .append("schluessel\t-\t-\t").append(hash(4)).append('\n');
        int hash = 5;
        for (String mandant : mandanten) {
            index.append("inventar\t").append(mandant).append("\t-\t").append(hash(hash)).append('\n');
            hash++;
            index.append("bucket\t").append(mandant).append("\t0\t").append(hash(hash)).append('\n');
            hash++;
        }
        return index.toString();
    }

    private static String hash(int wert) {
        return "%064x".formatted(wert);
    }

    private static PrintStream stream(ByteArrayOutputStream ausgabe) {
        return new PrintStream(ausgabe, true, StandardCharsets.UTF_8);
    }
}
