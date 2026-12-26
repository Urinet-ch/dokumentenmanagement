package ch.urinet.archiv.sicherheit.adapter.in.rest;

import ch.urinet.archiv.gemeinsam.adapter.in.rest.AnfragelimitEreignisMelder;
import ch.urinet.archiv.gemeinsam.adapter.in.rest.ProblemAbbildung;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.vertx.core.Vertx;
import io.vertx.core.json.JsonObject;
import io.vertx.ext.web.Router;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

class PasskeyOriginsRouteTest {
    @Test
    void liefertDieOeffentlicheOriginStattDerInternenKeycloakAdresse() throws Exception {
        pruefen(Optional.of("https://auth.example.invalid:8443/realms/test"),
                Optional.of("http://kc-intern:8080/realms/test"), 200,
                "{\"origins\":[\"https://auth.example.invalid:8443\"]}", "application/json");
    }

    @Test
    void fehlendeOderUngueltigeKonfigurationLiefertKeinenErfolg() throws Exception {
        pruefen(Optional.empty(), Optional.empty(), 503, null, "application/problem+json");
        pruefen(Optional.of("https://user@auth.example.invalid/realms/test"), Optional.empty(), 503,
                null, "application/problem+json");
    }

    @Test
    void ohneGesondertenIssuerBleibtDieKeycloakAdresseDerRueckfall() throws Exception {
        pruefen(Optional.empty(), Optional.of("https://auth.example.invalid/realms/test"), 200,
                "{\"origins\":[\"https://auth.example.invalid\"]}", "application/json");
    }

    @Test
    void standardPortGehoertNichtZurSerialisiertenOrigin() {
        assertThat(PasskeyOriginsRoute.origin("https://auth.example.invalid:443/realms/test"))
                .contains("https://auth.example.invalid");
        assertThat(PasskeyOriginsRoute.origin("http://localhost:80/realms/test"))
                .contains("http://localhost");
    }

    private void pruefen(Optional<String> publicIssuer, Optional<String> keycloakUrl,
                         int status, String inhalt, String contentType) throws Exception {
        Vertx vertx = Vertx.vertx();
        try {
            Router router = Router.router(vertx);
            new PasskeyOriginsRoute(publicIssuer, keycloakUrl,
                    new ProblemAbbildung(new AnfragelimitEreignisMelder(new SimpleMeterRegistry())))
                    .einrichten(router);
            var server = vertx.createHttpServer().requestHandler(router).listen(0, "127.0.0.1")
                    .toCompletionStage().toCompletableFuture().get(10, TimeUnit.SECONDS);
            URI adresse = URI.create("http://127.0.0.1:" + server.actualPort() + "/.well-known/webauthn");
            HttpResponse<String> antwort = HttpClient.newHttpClient().send(
                    HttpRequest.newBuilder(adresse).GET().build(), HttpResponse.BodyHandlers.ofString());
            assertThat(antwort.statusCode()).isEqualTo(status);
            assertThat(antwort.headers().firstValue("cache-control")).contains("no-store");
            if (contentType != null) {
                assertThat(antwort.headers().firstValue("content-type")).contains(contentType);
            }
            if (status == 503) {
                JsonObject problem = new JsonObject(antwort.body());
                assertThat(problem.getString("type"))
                        .isEqualTo("urn:urinet:archiv:fehler:IDENTITAETSDIENST_NICHT_ERREICHBAR");
                assertThat(problem.getString("fehlercode")).isEqualTo("IDENTITAETSDIENST_NICHT_ERREICHBAR");
                assertThat(problem.getInteger("status")).isEqualTo(503);
                assertThat(antwort.headers().firstValue("retry-after")).contains("1");
                assertThat(antwort.body()).doesNotContain("Keycloak-Origin", "auth.example.invalid",
                        "PasskeyOriginsRoute", "java.lang.");
            } else {
                assertThat(antwort.body()).isEqualTo(inhalt);
            }
        } finally {
            vertx.close().toCompletionStage().toCompletableFuture().get(10, TimeUnit.SECONDS);
        }
    }
}
