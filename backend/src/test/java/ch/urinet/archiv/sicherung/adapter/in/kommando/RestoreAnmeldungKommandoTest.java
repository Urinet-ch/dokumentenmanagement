package ch.urinet.archiv.sicherung.adapter.in.kommando;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.github.tomakehurst.wiremock.WireMockServer;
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
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.containing;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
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

        Path restore = Files.createDirectory(temp.resolve("restore"));
        Files.writeString(restore.resolve(RestoreProbeKommando.INDEX_DATEI), index(), StandardCharsets.UTF_8);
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
                }, FESTE_UHR);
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
                () -> assertThat(server.getAllServeEvents()).hasSize(11));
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
        Path restore = Files.createDirectory(temp.resolve("restore"));
        Files.writeString(restore.resolve(RestoreProbeKommando.INDEX_DATEI), index(), StandardCharsets.UTF_8);
        Path password = temp.resolve("admin-password");
        Files.writeString(password, ADMIN_PASSWORT_MARKER, StandardCharsets.UTF_8);
        AtomicInteger zufallsaufrufe = new AtomicInteger();
        RestoreAnmeldungKommando kommando = new RestoreAnmeldungKommando(new ObjectMapper(), HttpClient.newHttpClient(),
                restore, "archiv-admin", password, URI.create(server.baseUrl()), URI.create(server.baseUrl()), true,
                () -> switch (zufallsaufrufe.getAndIncrement()) {
                    case 0 -> "bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb";
                    case 1 -> OTP_GEHEIMNIS_MARKER;
                    default -> PASSWORT_MARKER;
                }, FESTE_UHR);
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
        Path restore = Files.createDirectory(temp.resolve("restore"));
        Files.writeString(restore.resolve(RestoreProbeKommando.INDEX_DATEI), index(), StandardCharsets.UTF_8);
        Path password = temp.resolve("admin-password");
        Files.writeString(password, ADMIN_PASSWORT_MARKER, StandardCharsets.UTF_8);
        RestoreAnmeldungKommando kommando = new RestoreAnmeldungKommando(new ObjectMapper(), HttpClient.newHttpClient(),
                restore, "archiv-admin", password, URI.create(server.baseUrl()), URI.create(server.baseUrl()), true,
                () -> "cccccccc-cccc-cccc-cccc-cccccccccccc", FESTE_UHR);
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

    private RestoreAnmeldungKommando kommandoErzeugen(Path temp) throws Exception {
        return kommandoErzeugen(temp, URI.create(server.baseUrl()));
    }

    private RestoreAnmeldungKommando kommandoErzeugen(Path temp, URI keycloakUrl) throws Exception {
        Path restore = Files.createDirectory(temp.resolve("restore"));
        Files.writeString(restore.resolve(RestoreProbeKommando.INDEX_DATEI), index(), StandardCharsets.UTF_8);
        Path password = temp.resolve("admin-password");
        Files.writeString(password, ADMIN_PASSWORT_MARKER, StandardCharsets.UTF_8);
        return new RestoreAnmeldungKommando(new ObjectMapper(), HttpClient.newHttpClient(), restore,
                "archiv-admin", password, keycloakUrl, keycloakUrl, true,
                () -> "dddddddd-dddd-dddd-dddd-dddddddddddd", FESTE_UHR);
    }

    private static com.github.tomakehurst.wiremock.client.ResponseDefinitionBuilder json(int status, String body) {
        return aResponse().withStatus(status).withHeader("Content-Type", "application/json").withBody(body);
    }

    private static String index() {
        return "db\t-\t-\t" + hash(1) + "\n"
                + "keycloak\t-\t-\t" + hash(2) + "\n"
                + "realm\t-\t-\t" + hash(3) + "\n"
                + "schluessel\t-\t-\t" + hash(4) + "\n"
                + "inventar\tprobe\t-\t" + hash(5) + "\n"
                + "bucket\tprobe\t0\t" + hash(6) + "\n";
    }

    private static String hash(int wert) {
        return "%064x".formatted(wert);
    }

    private static PrintStream stream(ByteArrayOutputStream ausgabe) {
        return new PrintStream(ausgabe, true, StandardCharsets.UTF_8);
    }
}
