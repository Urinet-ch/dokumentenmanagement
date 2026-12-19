package ch.urinet.archiv.sicherheit.adapter.in.rest;

import ch.urinet.archiv.sicherheit.application.QuellAdresse;
import io.vertx.core.Vertx;
import io.vertx.ext.web.Router;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

class QuellAdresseRouteTest {

    private final HttpClient client = HttpClient.newHttpClient();
    private Vertx vertx;

    @AfterEach
    void schliessen() throws Exception {
        if (vertx != null) {
            vertx.close().toCompletionStage().toCompletableFuture().get(10, TimeUnit.SECONDS);
        }
    }

    @Test
    void setztVorAllenProtokollstellenDieGepruefteAdresse() throws Exception {
        vertx = Vertx.vertx();
        int port = starten(List.of("127.0.0.1/32"));

        assertThat(abrufen(port, "203.0.113.17").body()).isEqualTo("203.0.113.17");
        assertThat(abrufen(port, "203.0.113.17, 198.51.100.1").body()).isEqualTo("127.0.0.1");
    }

    @Test
    void gefaelschterHeaderEinesNichtVertrauenswuerdigenPeersWirdNichtUebernommen() throws Exception {
        vertx = Vertx.vertx();
        int port = starten(List.of("192.0.2.0/24"));

        assertThat(abrufen(port, "203.0.113.17").body()).isEqualTo("127.0.0.1");
    }

    private int starten(List<String> proxyNetze) throws Exception {
        Router router = Router.router(vertx);
        new QuellAdresseRoute(new QuellAdresse(proxyNetze)).einrichten(router);
        router.route().handler(kontext -> {
            String ip = kontext.request().getHeader(QuellAdresseRoute.REAL_IP);
            kontext.response().end(ip == null ? "" : ip);
        });
        return vertx.createHttpServer().requestHandler(router).listen(0, "127.0.0.1")
                .toCompletionStage().toCompletableFuture().get(10, TimeUnit.SECONDS).actualPort();
    }

    private HttpResponse<String> abrufen(int port, String ip) throws Exception {
        HttpRequest anfrage = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/"))
                .header(QuellAdresseRoute.REAL_IP, ip).GET().build();
        return client.send(anfrage, HttpResponse.BodyHandlers.ofString());
    }
}
