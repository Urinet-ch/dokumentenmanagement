package ch.urinet.archiv.sicherheit.adapter.in.rest;

import ch.urinet.archiv.sicherheit.application.QuellAdresse;
import ch.urinet.archiv.sicherheit.application.TailnetWeg;
import ch.urinet.archiv.sicherheit.application.ZugangEinstellungPort;
import ch.urinet.archiv.sicherheit.application.ZugangZustandCache;
import ch.urinet.archiv.sicherheit.domain.ZugangEinstellung;
import io.vertx.core.Vertx;
import io.vertx.ext.web.Router;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("spec-16")
class ZugangRouteFilterTest {

    private final HttpClient client = HttpClient.newHttpClient();
    private Vertx vertx;
    private ZugangZustandCache cache;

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
    @Tag("req-5.3")
    void nurDasEinzelneMerkmalVomVertrauenswuerdigenPeerErlaubtDenTailnetWeg() throws Exception {
        int port = starten(List.of("127.0.0.1/32"), Optional.of(einstellung(true, false)));

        assertThat(abrufen(port, "/api/v1/dokumentarten", List.of(), "203.0.113.17").statusCode()).isEqualTo(403);
        assertThat(abrufen(port, "/api/v1/dokumentarten", List.of(), "203.0.113.17", "198.51.100.19")
                .statusCode()).isEqualTo(403);
        assertThat(abrufen(port, "/api/v1/dokumentarten", List.of("tailnet", "tailnet"), null).statusCode())
                .isEqualTo(403);
        assertThat(abrufen(port, "/api/v1/dokumentarten", List.of("tailnet"), null).statusCode()).isEqualTo(200);
    }

    @Test
    @Tag("req-4.1")
    @Tag("req-4.3")
    @Tag("req-5.3")
    void zugangPrueftDenUnmittelbarenPeer() throws Exception {
        int port = starten(List.of("192.0.2.1/32"), Optional.of(einstellung(true, false)));

        HttpResponse<String> antwort = abrufen(port, "/api/v1/dokumentarten", List.of("tailnet"),
                "198.51.100.17", "203.0.113.19");

        assertThat(antwort.statusCode()).isEqualTo(403);
        assertThat(antwort.body()).isEqualTo("Forbidden");
    }

    @Test
    @Tag("req-6.3")
    @Tag("req-8.1")
    void modusBegrenztAppShellApiDateienUndWebseitenpfad() throws Exception {
        int port = starten(List.of("192.0.2.1/32"), Optional.of(einstellung(true, false)));
        List<String> pfade = List.of("/", "/index.html", "/api/v1/dokumentarten",
                "/api/v1/dokumente/" + UUID.randomUUID() + "/datei", "/public/v1/chat");

        for (String pfad : pfade) {
            assertNeutral(abrufen(port, pfad, List.of("tailnet"), "198.51.100.17", "203.0.113.19"));
        }
    }

    @Test
    @Tag("req-6.3")
    void aenderungWirktAbDemNaechstenAufruf() throws Exception {
        int port = starten(List.of("127.0.0.1/32"), Optional.of(einstellung(false, false)));

        assertThat(abrufen(port, "/api/v1/dokumentarten", List.of(), null).statusCode()).isEqualTo(200);
        cache.veroeffentlichen(einstellung(true, false));

        assertNeutral(abrufen(port, "/api/v1/dokumentarten", List.of(), null));
    }

    @Test
    @Tag("req-8.1")
    @Tag("req-8.2")
    @Tag("req-8.3")
    void gesperrteAntwortBleibtNeutralUndEinheitlich() throws Exception {
        int vertrauenswuerdigerPort = starten(List.of("127.0.0.1/32"), Optional.of(einstellung(true, false)));
        HttpResponse<String> ohneTailnet = abrufen(vertrauenswuerdigerPort, "/api/v1/dokumentarten", List.of(), null);

        int nichtVertrauenswuerdigerPort = starten(List.of("192.0.2.1/32"),
                Optional.of(einstellung(true, false)));
        HttpResponse<String> andererPeer = abrufen(nichtVertrauenswuerdigerPort,
                "/api/v1/dokumentarten", List.of("tailnet"), "198.51.100.17", null);

        assertNeutral(ohneTailnet);
        assertNeutral(andererPeer);
        assertThat(andererPeer.statusCode()).isEqualTo(ohneTailnet.statusCode());
        assertThat(andererPeer.headers().firstValue("Content-Type"))
                .isEqualTo(ohneTailnet.headers().firstValue("Content-Type"));
        assertThat(andererPeer.body()).isEqualTo(ohneTailnet.body());
    }

    @Test
    @Tag("req-6.4")
    @Tag("req-6.8")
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
    @Tag("req-4.3")
    @Tag("req-6.3")
    void nichtVertrauenswuerdigerPeerErhaeltKeinenAppZugang() throws Exception {
        int port = starten(List.of("192.0.2.1/32"), Optional.of(einstellung(true, false)));

        assertNeutral(abrufen(port, "/api/v1/dokumentarten", List.of(), null));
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
            public ZugangEinstellung aendern(int erwarteteVersion, boolean nurTailnet,
                                              boolean ausnahmeWebseiten, String benutzer) {
                throw new UnsupportedOperationException();
            }
        };
        cache = new ZugangZustandCache(port, notaus);
        stand.ifPresent(cache::veroeffentlichen);
        Router router = Router.router(vertx);
        new ZugangRouteFilter(cache, new TailnetWeg(new QuellAdresse(proxyNetze)), () -> { }).einrichten(router);
        router.route().handler(kontext -> kontext.response().setStatusCode(200).end("ok"));
        return vertx.createHttpServer().requestHandler(router).listen(0, "127.0.0.1")
                .toCompletionStage().toCompletableFuture().get(10, TimeUnit.SECONDS).actualPort();
    }

    private HttpResponse<String> abrufen(int port, String pfad, List<String> merkmale, String realIp)
            throws Exception {
        return abrufen(port, pfad, merkmale, realIp, null);
    }

    private HttpResponse<String> abrufen(int port, String pfad, List<String> merkmale, String realIp,
                                          String forwardedFor) throws Exception {
        HttpRequest.Builder anfrage = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + pfad));
        merkmale.forEach(merkmal -> anfrage.header("X-Archiv-Zugangsweg", merkmal));
        if (realIp != null) {
            anfrage.header("X-Real-Ip", realIp);
        }
        if (forwardedFor != null) {
            anfrage.header("X-Forwarded-For", forwardedFor);
        }
        return client.send(anfrage.GET().build(), HttpResponse.BodyHandlers.ofString());
    }

    private static void assertNeutral(HttpResponse<String> antwort) {
        assertThat(antwort.statusCode()).isEqualTo(403);
        assertThat(antwort.body()).isEqualTo("Forbidden");
        assertThat(antwort.headers().firstValue("Content-Type")).contains("text/plain");
        assertThat(antwort.headers().firstValue("Cache-Control")).contains("no-store");
        assertThat(antwort.headers().firstValue("Set-Cookie")).isEmpty();
    }

    private static ZugangEinstellung einstellung(boolean nurTailnet, boolean ausnahmeWebseiten) {
        return new ZugangEinstellung(1, nurTailnet, ausnahmeWebseiten, Optional.empty(), Instant.EPOCH);
    }
}
