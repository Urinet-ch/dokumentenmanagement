package ch.urinet.archiv.sicherung.adapter.in.kommando;

import com.fasterxml.jackson.databind.ObjectMapper;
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
import java.time.Duration;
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
                .willReturn(json(200, "{\"access_token\":\"admin-token\"}")));
        server.stubFor(get(urlEqualTo("/admin/realms/urinet-archiv/roles/inhaber"))
                .withHeader("Authorization", equalTo("Bearer admin-token"))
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
        server.stubFor(post(urlEqualTo("/admin/realms/urinet-archiv/users/" + ID_BENUTZER
                + "/role-mappings/realm")).willReturn(aResponse().withStatus(204)));
        server.stubFor(post(urlPathEqualTo("/realms/urinet-archiv/protocol/openid-connect/token"))
                .withRequestBody(containing("password=" + PASSWORT_MARKER))
                .willReturn(json(200, "{\"access_token\":\"user-token\"}")));
        server.stubFor(get(urlEqualTo("/api/v1/dokumente?groesse=1"))
                .withHeader("Authorization", equalTo("Bearer user-token"))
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
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build(), restore, password,
                URI.create(server.baseUrl()), URI.create(server.baseUrl()), true, () ->
                zufallsaufrufe.getAndIncrement() == 0 ? "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa" : PASSWORT_MARKER);
        ByteArrayOutputStream stdout = new ByteArrayOutputStream();
        ByteArrayOutputStream stderr = new ByteArrayOutputStream();

        int exit = kommando.ausfuehren(List.of(), stream(stdout), stream(stderr));

        String ausgabe = stdout.toString(StandardCharsets.UTF_8) + stderr.toString(StandardCharsets.UTF_8);
        assertAll(
                () -> assertThat(exit).isZero(),
                () -> assertThat(stdout.toString(StandardCharsets.UTF_8)).isEqualTo("{\"anmeldung\":\"ok\"}\n"),
                () -> assertThat(ausgabe).doesNotContain(PASSWORT_MARKER, ADMIN_PASSWORT_MARKER),
                () -> assertThat(zufallsaufrufe.get()).isEqualTo(2),
                () -> assertThat(server.getAllServeEvents()).hasSize(10));
        server.verify(deleteRequestedFor(urlEqualTo("/admin/realms/urinet-archiv/users/" + ID_BENUTZER)));
        server.verify(deleteRequestedFor(urlEqualTo("/admin/realms/urinet-archiv/clients/" + ID_CLIENT)));
    }

    @Test
    void meldetLeereApiAntwortOhneAntwortinhaltOderPasswortAuszugeben(@TempDir Path temp) throws Exception {
        server.stubFor(post(urlPathEqualTo("/realms/master/protocol/openid-connect/token"))
                .willReturn(json(200, "{\"access_token\":\"admin-token\"}")));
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
        server.stubFor(post(urlEqualTo("/admin/realms/urinet-archiv/users/" + ID_BENUTZER
                + "/role-mappings/realm")).willReturn(aResponse().withStatus(204)));
        server.stubFor(post(urlPathEqualTo("/realms/urinet-archiv/protocol/openid-connect/token"))
                .willReturn(json(200, "{\"access_token\":\"user-token\"}")));
        server.stubFor(get(urlEqualTo("/api/v1/dokumente?groesse=1"))
                .willReturn(json(200, "{\"treffer\":[],\"gesamt\":1,\"facetten\":[]}")));
        server.stubFor(delete(urlEqualTo("/admin/realms/urinet-archiv/users/" + ID_BENUTZER))
                .willReturn(aResponse().withStatus(204)));
        server.stubFor(delete(urlEqualTo("/admin/realms/urinet-archiv/clients/" + ID_CLIENT))
                .willReturn(aResponse().withStatus(204)));
        Path restore = Files.createDirectory(temp.resolve("restore"));
        Files.writeString(restore.resolve(RestoreProbeKommando.INDEX_DATEI), index(), StandardCharsets.UTF_8);
        Path password = temp.resolve("admin-password");
        Files.writeString(password, ADMIN_PASSWORT_MARKER, StandardCharsets.UTF_8);
        RestoreAnmeldungKommando kommando = new RestoreAnmeldungKommando(new ObjectMapper(), HttpClient.newHttpClient(),
                restore, password, URI.create(server.baseUrl()), URI.create(server.baseUrl()), true,
                () -> PASSWORT_MARKER);
        ByteArrayOutputStream stdout = new ByteArrayOutputStream();
        ByteArrayOutputStream stderr = new ByteArrayOutputStream();

        int exit = kommando.ausfuehren(List.of(), stream(stdout), stream(stderr));

        String ausgabe = stdout.toString(StandardCharsets.UTF_8) + stderr.toString(StandardCharsets.UTF_8);
        assertThat(exit).isEqualTo(3);
        assertThat(ausgabe).contains("Restore-Anmeldung fehlgeschlagen.")
                .doesNotContain(PASSWORT_MARKER, ADMIN_PASSWORT_MARKER, "\"treffer\"");
        server.verify(deleteRequestedFor(urlEqualTo("/admin/realms/urinet-archiv/users/" + ID_BENUTZER)));
        server.verify(deleteRequestedFor(urlEqualTo("/admin/realms/urinet-archiv/clients/" + ID_CLIENT)));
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
