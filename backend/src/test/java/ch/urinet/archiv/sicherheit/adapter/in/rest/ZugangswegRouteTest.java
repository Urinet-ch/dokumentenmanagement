package ch.urinet.archiv.sicherheit.adapter.in.rest;

import io.vertx.core.Vertx;
import io.vertx.ext.web.Router;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Tag("spec-15")
@Tag("req-8.1")
class ZugangswegRouteTest {
    private final HttpClient client = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();
    private Vertx vertx;

    @AfterEach
    void schliessen() throws Exception {
        if (vertx != null) {
            vertx.close().toCompletionStage().toCompletableFuture().get(10, TimeUnit.SECONDS);
        }
    }

    @Test
    void vertrauenswuerdigerPeerErhaeltAlleWerte() throws Exception {
        int port = starten(Optional.of("127.0.0.1/32"));
        assertThat(abrufen(port)).isEqualTo("tailnet|tailnet");
    }

    @Test
    void nichtVertrauenswuerdigerPeerVerliertAlleWerte() throws Exception {
        int port = starten(Optional.of("192.0.2.1/32"));
        assertThat(abrufen(port)).isEmpty();
    }

    @Test
    void ohneKonfigurationWirdKeinWertUebernommen() throws Exception {
        int port = starten(Optional.empty());
        assertThat(abrufen(port)).isEmpty();
    }

    @Test
    void ungueltigeKonfigurationWirdAbgelehnt() {
        assertThatThrownBy(() -> new ZugangswegRoute(Optional.of("ungueltig")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ZugangswegRoute(Optional.of("127.0.0.1/32,")))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void leereListeSperrtImmerUndWirdBeimStartGemeldet() {
        assertThat(new ZugangswegRoute(Optional.empty()).sperrtImmer()).isTrue();
        assertThat(new ZugangswegRoute(Optional.of("")).sperrtImmer()).isTrue();
        assertThat(new ZugangswegRoute(Optional.of("172.31.254.2/32")).sperrtImmer()).isFalse();
    }

    private int starten(Optional<String> netze) throws Exception {
        vertx = Vertx.vertx();
        Router router = Router.router(vertx);
        new ZugangswegRoute(netze).einrichten(router);
        router.route().handler(kontext -> kontext.response().end(
                String.join("|", kontext.request().headers().getAll(ZugangFilter.ZUGANGSWEG_HEADER))));
        return vertx.createHttpServer().requestHandler(router).listen(0, "127.0.0.1")
                .toCompletionStage().toCompletableFuture().get(10, TimeUnit.SECONDS).actualPort();
    }

    private String abrufen(int port) throws Exception {
        HttpRequest anfrage = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/"))
                .header("X-Archiv-Zugangsweg", "tailnet")
                .header("X-Archiv-Zugangsweg", "tailnet")
                .header("X-Forwarded-For", "192.0.2.1")
                .header("X-Real-Ip", "192.0.2.1")
                .GET().build();
        return client.send(anfrage, HttpResponse.BodyHandlers.ofString()).body();
    }
}
