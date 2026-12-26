package ch.urinet.archiv.sicherheit.adapter.in.rest;

import ch.urinet.archiv.sicherheit.application.QuellAdresse;
import ch.urinet.archiv.sicherheit.application.TailnetWeg;
import ch.urinet.archiv.sicherheit.application.ZugangEinstellungPort;
import ch.urinet.archiv.sicherheit.application.ZugangEinstellungPort.Aenderung;
import ch.urinet.archiv.sicherheit.application.ZugangZustandCache;
import ch.urinet.archiv.sicherheit.domain.ZugangEinstellung;
import io.vertx.core.Vertx;
import io.vertx.ext.web.Router;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

class ZugangRouteFilterTest {

    private final HttpClient client = HttpClient.newHttpClient();
    private Vertx vertx;

    @AfterEach
    void schliessen() throws Exception {
        if (vertx != null) {
            vertx.close().toCompletionStage().toCompletableFuture().get(10, TimeUnit.SECONDS);
        }
    }

    @Test
    void fehlenderZustandSperrtMitNeutralerAntwort() throws Exception {
        int port = starten(List.of("127.0.0.1/32"), Optional.empty());

        HttpResponse<String> antwort = abrufen(port, "/app.js", List.of(), null);

        assertThat(antwort.statusCode()).isEqualTo(403);
        assertThat(antwort.body()).isEqualTo("Forbidden");
        assertThat(antwort.headers().firstValue("Content-Type")).contains("text/plain");
        assertThat(antwort.headers().firstValue("Cache-Control")).contains("no-store");
        assertThat(antwort.headers().firstValue("Set-Cookie")).isEmpty();
    }

    @Test
    void nurDasEinzelneMerkmalVomVertrauenswuerdigenPeerErlaubtDenTailnetWeg() throws Exception {
        int port = starten(List.of("127.0.0.1/32"), Optional.of(einstellung(true, false)));

        assertThat(abrufen(port, "/api/v1/dokumentarten", List.of(), "203.0.113.17").statusCode()).isEqualTo(403);
        assertThat(abrufen(port, "/api/v1/dokumentarten", List.of("tailnet", "tailnet"), null).statusCode())
                .isEqualTo(403);
        assertThat(abrufen(port, "/api/v1/dokumentarten", List.of("tailnet"), null).statusCode()).isEqualTo(200);
    }

    @Test
    void ausnahmeWebseitenUndLivenessSindBegrenzt() throws Exception {
        int port = starten(List.of("127.0.0.1/32"), Optional.of(einstellung(true, true)));

        assertThat(abrufen(port, "/public/v1/chat", List.of(), null).statusCode()).isEqualTo(200);
        assertThat(abrufen(port, "/q/health/live", List.of(), null).statusCode()).isEqualTo(200);
        assertThat(abrufen(port, "/q/health/ready", List.of(), null).statusCode()).isEqualTo(200);
        assertThat(abrufen(port, "/q/metrics", List.of(), null).statusCode()).isEqualTo(200);
        assertThat(abrufen(port, "/q/openapi", List.of(), null).statusCode()).isEqualTo(200);
        assertThat(abrufen(port, "/q/swagger-ui/", List.of(), null).statusCode()).isEqualTo(200);
        assertThat(abrufen(port, "/q/health/startup", List.of(), null).statusCode()).isEqualTo(403);

        int ohneAusnahme = starten(List.of("127.0.0.1/32"), Optional.of(einstellung(true, false)));
        assertThat(abrufen(ohneAusnahme, "/public/v1/chat", List.of(), null).statusCode()).isEqualTo(403);
        assertThat(abrufen(ohneAusnahme, "/", List.of(), null).statusCode()).isEqualTo(403);
        assertThat(abrufen(ohneAusnahme, "/index.html", List.of(), null).statusCode()).isEqualTo(403);
    }

    @Test
    void nichtVertrauenswuerdigerPeerIstEinInternerZugangsweg() throws Exception {
        int port = starten(List.of("192.0.2.1/32"), Optional.of(einstellung(true, false)));

        assertThat(abrufen(port, "/api/v1/dokumentarten", List.of(), null).statusCode()).isEqualTo(200);
    }

    @Test
    void notausUebersteuertDenGespeichertenSchalterAuchBeiExternerAnfrage() throws Exception {
        int port = starten(List.of("127.0.0.1/32"), Optional.of(einstellung(true, false)), true);

        assertThat(abrufen(port, "/api/v1/dokumentarten", List.of(), null).statusCode()).isEqualTo(200);
    }

    private int starten(List<String> proxyNetze, Optional<ZugangEinstellung> stand) throws Exception {
        return starten(proxyNetze, stand, false);
    }

    private int starten(List<String> proxyNetze, Optional<ZugangEinstellung> stand, boolean notaus) throws Exception {
        if (vertx == null) {
            vertx = Vertx.vertx();
        }
        ZugangEinstellungPort port = new ZugangEinstellungPort() {
            @Override
            public ZugangEinstellung lesen() {
                return stand.orElseThrow();
            }

            @Override
            public Aenderung aendern(int erwarteteVersion, boolean nurTailnet,
                                     boolean ausnahmeWebseiten, String benutzer) {
                throw new UnsupportedOperationException();
            }
        };
        ZugangZustandCache cache = new ZugangZustandCache(port, notaus);
        stand.ifPresent(cache::veroeffentlichen);
        Router router = Router.router(vertx);
        new ZugangRouteFilter(cache, new TailnetWeg(new QuellAdresse(proxyNetze)), () -> { }).einrichten(router);
        router.route().handler(kontext -> kontext.response().setStatusCode(200).end("ok"));
        return vertx.createHttpServer().requestHandler(router).listen(0, "127.0.0.1")
                .toCompletionStage().toCompletableFuture().get(10, TimeUnit.SECONDS).actualPort();
    }

    private HttpResponse<String> abrufen(int port, String pfad, List<String> merkmale, String realIp)
            throws Exception {
        HttpRequest.Builder anfrage = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + pfad));
        merkmale.forEach(merkmal -> anfrage.header("X-Archiv-Zugangsweg", merkmal));
        if (realIp != null) {
            anfrage.header("X-Real-Ip", realIp);
        }
        return client.send(anfrage.GET().build(), HttpResponse.BodyHandlers.ofString());
    }

    private static ZugangEinstellung einstellung(boolean nurTailnet, boolean ausnahmeWebseiten) {
        return new ZugangEinstellung(1, nurTailnet, ausnahmeWebseiten, Optional.empty(), Instant.EPOCH);
    }
}
