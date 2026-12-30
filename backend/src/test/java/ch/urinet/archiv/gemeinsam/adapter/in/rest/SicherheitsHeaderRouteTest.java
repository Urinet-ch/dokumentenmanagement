package ch.urinet.archiv.gemeinsam.adapter.in.rest;

import io.smallrye.config.SmallRyeConfigBuilder;
import io.vertx.core.Vertx;
import io.vertx.core.http.HttpMethod;
import io.vertx.ext.web.Router;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SicherheitsHeaderRouteTest {

    private static final Path SCANNER_WORKER_SCRIPT = Path.of("../frontend/scripts/pruefe-scanner-worker.mjs");

    @Test
    void cacheHeaderFolgtDerAntwortUndBewahrtStrengereVorgaben() throws Exception {
        Vertx vertx = Vertx.vertx();
        try (HttpClient client = HttpClient.newHttpClient()) {
            Router router = Router.router(vertx);
            new SicherheitsHeaderRoute(new SmallRyeConfigBuilder().build()).einrichten(router);
            router.route().handler(k -> {
                String pfad = k.normalizedPath();
                if (pfad.equals("/umleitung")) {
                    k.reroute("/");
                } else if (k.request().method() == HttpMethod.HEAD) {
                    k.response().putHeader("Cache-Control", "public, immutable, max-age=86400").end();
                } else if (pfad.startsWith("/api") || pfad.startsWith("/public")) {
                    k.response().putHeader("Content-Type", "text/html")
                            .putHeader("Cache-Control", pfad.endsWith("branding") ? "public, max-age=60"
                                    : "private, no-store").end("Antwort");
                } else if (pfad.equals("/fehler") || pfad.equals("/ngsw.json/fehler")) {
                    k.response().setStatusCode(404).putHeader("Content-Type", "text/html")
                            .putHeader("Cache-Control", "no-store").end("Fehler");
                } else if (pfad.equals("/vertraulich")) {
                    k.response().putHeader("Content-Type", "TEXT/HTML; charset=UTF-8")
                            .putHeader("Cache-Control", "private, no-store").end("Antwort");
                } else if (pfad.endsWith(".js") && !pfad.contains("fehlt")) {
                    k.response().putHeader("Content-Type", "application/javascript")
                            .putHeader("Cache-Control", "public, immutable, max-age=86400").end("Skript");
                } else if (pfad.equals("/ngsw.json") || pfad.equals("/manifest.webmanifest")) {
                    k.response().putHeader("Content-Type", "application/json")
                            .putHeader("Cache-Control", "public, immutable, max-age=86400").end("{}");
                } else {
                    k.response().putHeader("Content-Type", "text/html; charset=UTF-8")
                            .putHeader("Cache-Control", "public, immutable, max-age=86400").end("Startseite");
                }
            });
            int port = vertx.createHttpServer().requestHandler(router).listen(0)
                    .toCompletionStage().toCompletableFuture().get(10, TimeUnit.SECONDS).actualPort();
            for (String pfad : List.of("/", "/index.html", "/dokumente", "/robots.txt", "/fehlt-ABCDEFGH.js",
                    "/ngsw.json", "/ngsw-worker.js", "/manifest.webmanifest")) {
                assertThat(cacheHeader(client, port, pfad)).as(pfad).isEqualTo("no-cache");
            }
            assertThat(cacheHeader(client, port, "/main-ABCDEFGH.js"))
                    .isEqualTo("public, immutable, max-age=86400");
            assertThat(cacheHeader(client, port, "/api/v1/branding")).isEqualTo("public, max-age=60");
            assertThat(cacheHeader(client, port, "/api/v1/antwort")).isEqualTo("private, no-store");
            assertThat(cacheHeader(client, port, "/public/v1/antwort")).isEqualTo("private, no-store");
            assertThat(cacheHeader(client, port, "/fehler")).isEqualTo("no-store");
            assertThat(cacheHeader(client, port, "/ngsw.json/fehler")).isEqualTo("no-store");
            assertThat(cacheHeader(client, port, "/vertraulich")).isEqualTo("private, no-store");
            URI umleitung = new URI("http", null, InetAddress.getLoopbackAddress().getHostAddress(),
                    port, "/umleitung", null, null);
            assertThat(client.send(HttpRequest.newBuilder(umleitung).method("HEAD", HttpRequest.BodyPublishers.noBody())
                    .build(), HttpResponse.BodyHandlers.discarding()).headers().firstValue("Cache-Control"))
                    .contains("no-cache");
        } finally {
            vertx.close().toCompletionStage().toCompletableFuture().get(10, TimeUnit.SECONDS);
        }
    }

    private static String cacheHeader(HttpClient client, int port, String pfad) throws Exception {
        URI uri = new URI("http", null, InetAddress.getLoopbackAddress().getHostAddress(), port, pfad, null, null);
        return client.send(HttpRequest.newBuilder(uri).GET().build(), HttpResponse.BodyHandlers.discarding())
                .headers().firstValue("Cache-Control").orElse(null);
    }

    @Test
    void sicherheitsheaderSindGesetztUndResourcePolicyIstPfadbezogen() throws Exception {
        Vertx vertx = Vertx.vertx();
        try (HttpClient client = HttpClient.newHttpClient()) {
            Router router = Router.router(vertx);
            new SicherheitsHeaderRoute(new SmallRyeConfigBuilder().build()).einrichten(router);
            router.route().handler(k -> k.response().putHeader("Content-Type", "text/plain").end("Antwort"));
            int port = vertx.createHttpServer().requestHandler(router).listen(0)
                    .toCompletionStage().toCompletableFuture().get(10, TimeUnit.SECONDS).actualPort();

            HttpResponse<String> privat = antwort(client, port, "/intern");
            assertThat(privat.headers().firstValue("Content-Security-Policy"))
                    .hasValueSatisfying(wert -> assertThat(wert).contains("default-src 'self'").doesNotContain("*"));
            assertThat(privat.headers().firstValue("Referrer-Policy"))
                    .contains("strict-origin-when-cross-origin");
            assertThat(privat.headers().firstValue("X-Frame-Options")).contains("DENY");
            assertThat(privat.headers().firstValue("Permissions-Policy"))
                    .contains("camera=(self), microphone=(), geolocation=(), payment=(), usb=()");
            assertThat(privat.headers().firstValue("Cross-Origin-Opener-Policy")).contains("same-origin");
            assertThat(privat.headers().firstValue("X-Content-Type-Options")).contains("nosniff");
            assertThat(privat.headers().firstValue("Cross-Origin-Resource-Policy")).contains("same-origin");

            HttpResponse<String> oeffentlich = antwort(client, port, "/public/v1/artikel");
            assertThat(oeffentlich.headers().firstValue("Cross-Origin-Resource-Policy")).isEmpty();
        } finally {
            vertx.close().toCompletionStage().toCompletableFuture().get(10, TimeUnit.SECONDS);
        }
    }

    private static HttpResponse<String> antwort(HttpClient client, int port, String pfad) throws Exception {
        URI uri = new URI("http", null, InetAddress.getLoopbackAddress().getHostAddress(), port, pfad, null, null);
        return client.send(HttpRequest.newBuilder(uri).GET().build(), HttpResponse.BodyHandlers.ofString());
    }

    @Test
    void contentSecurityPolicyBeschraenktRessourcenAufArchivUndIdentitaetsdienst() {
        String richtlinie = SicherheitsHeaderRoute.contentSecurityPolicy(
                Optional.of("https://auth.example.invalid/realms/archiv"));

        assertThat(richtlinie)
                .contains("default-src 'self'")
                .contains("object-src 'none'")
                .contains("script-src 'self';")
                .contains("img-src 'self' data: blob:;")
                .contains("style-src 'self' 'unsafe-inline'")
                .contains("connect-src 'self' https://auth.example.invalid")
                .contains("frame-src 'none'")
                .doesNotContain("realms/archiv")
                .doesNotContain("frame-src 'self'")
                .doesNotContain("'unsafe-eval'")
                .doesNotContain("script-src 'unsafe-inline'")
                .doesNotContain("*");
    }

    @Test
    void ohneOidcAdresseErlaubtDieRichtlinieNurDenEigenenUrsprung() {
        var config = new SmallRyeConfigBuilder().build();

        String richtlinie = new SicherheitsHeaderRoute(config).contentSecurityPolicy("/");

        assertThat(richtlinie)
                .contains("connect-src 'self';")
                .endsWith("frame-src 'none'")
                .contains("script-src 'self';")
                .doesNotContain("http");
    }

    @Test
    void nurDerScannerWorkerDarfEvalVerwenden() {
        var route = new SicherheitsHeaderRoute(new SmallRyeConfigBuilder()
                .withDefaultValue("quarkus.oidc.auth-server-url", "https://auth.example.invalid/realms/archiv")
                .build());

        String scannerWorker = "/worker-OTI2IWZW.js";
        assertThat(SicherheitsHeaderRoute.SCANNER_WORKER_PFAD.matcher(scannerWorker).matches()).isTrue();
        assertThat(route.contentSecurityPolicy(scannerWorker))
                .contains("script-src 'self' 'unsafe-eval';")
                .contains("connect-src 'self' https://auth.example.invalid")
                .contains("object-src 'none'");
        for (String pfad : List.of("/", "/index.html", "/main-VRKZ4CIP.js", "/ngsw-worker.js", "/worker-basic.min.js",
                "/api/worker-OTI2IWZW.js", "/worker-OTI2IWZW.js.map", "/worker-a.js")) {
            assertThat(SicherheitsHeaderRoute.SCANNER_WORKER_PFAD.matcher(pfad).matches()).as(pfad).isFalse();
            assertThat(route.contentSecurityPolicy(pfad)).as(pfad)
                    .contains("script-src 'self';")
                    .doesNotContain("unsafe-eval");
        }
    }

    @Test
    void scannerWorkerMusterStimmtMitDemFrontendBuildUeberein() throws IOException {
        String skript = Files.readString(SCANNER_WORKER_SCRIPT, StandardCharsets.UTF_8);
        Matcher musterImSkript = Pattern.compile("const SCANNER_WORKER_PFAD = /(.+)/;").matcher(skript);

        assertThat(musterImSkript.find()).as("Worker-Muster im Frontend-Skript").isTrue();
        String javascriptMuster = musterImSkript.group(1).replace("\\/", "/");
        assertThat(javascriptMuster)
                .isEqualTo("^" + SicherheitsHeaderRoute.SCANNER_WORKER_PFAD.pattern() + "$");
    }

    @Test
    void eineUngueltigeOidcAdresseBrichtDenStartAb() {
        var config = new SmallRyeConfigBuilder()
                .withDefaultValue("quarkus.oidc.auth-server-url", "kein uri")
                .build();

        assertThatThrownBy(() -> new SicherheitsHeaderRoute(config))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("OIDC-Adresse");
    }

    @Test
    void cspVerwendetDieOeffentlicheIssuerOrigin() {
        var route = new SicherheitsHeaderRoute(new SmallRyeConfigBuilder()
                .withDefaultValue("archiv.oidc.public-issuer", "https://auth.example.invalid/realms/archiv")
                .withDefaultValue("quarkus.oidc.auth-server-url", "http://kc-intern:8080/realms/archiv")
                .build());

        assertThat(route.contentSecurityPolicy("/"))
                .contains("connect-src 'self' https://auth.example.invalid")
                .doesNotContain("kc-intern");
    }

    @Test
    void contentSecurityPolicyLehntUnsichereIdentitaetsdienstAdressenAb() {
        assertThatThrownBy(() -> SicherheitsHeaderRoute.contentSecurityPolicy(Optional.of("file:///tmp/realm")))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> SicherheitsHeaderRoute.contentSecurityPolicy(
                Optional.of("https://benutzer@auth.example.invalid/realm")))
                .isInstanceOf(IllegalStateException.class);
    }
}
