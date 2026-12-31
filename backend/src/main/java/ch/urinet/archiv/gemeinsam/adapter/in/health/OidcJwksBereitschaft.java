package ch.urinet.archiv.gemeinsam.adapter.in.health;

import io.vertx.core.json.DecodeException;
import io.vertx.core.json.JsonArray;
import io.vertx.core.json.JsonObject;
import jakarta.enterprise.context.ApplicationScoped;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.eclipse.microprofile.health.HealthCheck;
import org.eclipse.microprofile.health.HealthCheckResponse;
import org.eclipse.microprofile.health.Readiness;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

@Readiness
@ApplicationScoped
public class OidcJwksBereitschaft implements HealthCheck {

    private static final String NAME = "OIDC JWKS";
    private static final int MAX_ANTWORT_BYTES = 65_536;

    private final boolean aktiv;
    private final String authServerUrl;
    private final String jwksPath;
    private final Duration zeitgrenze;
    private final HttpClient client;

    public OidcJwksBereitschaft(
            @ConfigProperty(name = "archiv.oidc.jwks-bereitschaft.enabled", defaultValue = "false") boolean aktiv,
            @ConfigProperty(name = "quarkus.oidc.tenant-enabled", defaultValue = "true") boolean tenantEnabled,
            @ConfigProperty(name = "quarkus.oidc.auth-server-url") Optional<String> authServerUrl,
            @ConfigProperty(name = "quarkus.oidc.jwks-path") Optional<String> jwksPath,
            @ConfigProperty(name = "archiv.oidc.jwks-bereitschaft.zeitgrenze", defaultValue = "PT5S")
            Duration zeitgrenze) {
        this.aktiv = aktiv && tenantEnabled;
        this.authServerUrl = authServerUrl.orElse("");
        this.jwksPath = jwksPath.orElse("");
        this.zeitgrenze = zeitgrenze;
        this.client = HttpClient.newBuilder().connectTimeout(zeitgrenze).build();
    }

    @Override
    public HealthCheckResponse call() {
        if (!aktiv) {
            return HealthCheckResponse.named(NAME).up().build();
        }
        long ende = System.nanoTime() + zeitgrenze.toNanos();
        try {
            HttpRequest request = HttpRequest.newBuilder(jwksUri())
                    .timeout(zeitgrenze)
                    .GET()
                    .build();
            HttpResponse<InputStream> response = client.send(request, HttpResponse.BodyHandlers.ofInputStream());
            try (InputStream body = response.body()) {
                if (response.statusCode() != 200) {
                    return nichtBereit();
                }
                byte[] daten = lesen(body, ende);
                if (daten == null) {
                    return nichtBereit();
                }
                if (daten.length > MAX_ANTWORT_BYTES) {
                    return nichtBereit();
                }
                JsonArray keys = new JsonObject(new String(daten, StandardCharsets.UTF_8)).getValue("keys")
                        instanceof JsonArray array ? array : null;
                if (keys == null || keys.isEmpty()) {
                    return nichtBereit();
                }
                return HealthCheckResponse.named(NAME).up().build();
            }
        } catch (IOException | IllegalArgumentException | DecodeException e) {
            return nichtBereit();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return nichtBereit();
        }
    }

    private byte[] lesen(InputStream body, long ende) throws IOException, InterruptedException {
        long rest = ende - System.nanoTime();
        if (rest <= 0) {
            return null;
        }
        FutureTask<byte[]> lesen = new FutureTask<>(() -> body.readNBytes(MAX_ANTWORT_BYTES + 1));
        Thread.ofVirtual().start(lesen);
        try {
            return lesen.get(rest, TimeUnit.NANOSECONDS);
        } catch (TimeoutException e) {
            lesen.cancel(true);
            return null;
        } catch (ExecutionException e) {
            if (e.getCause() instanceof IOException io) {
                throw io;
            }
            throw new IOException("JWKS-Antwort konnte nicht gelesen werden", e.getCause());
        } catch (InterruptedException e) {
            lesen.cancel(true);
            throw e;
        }
    }

    private URI jwksUri() {
        if (authServerUrl.isBlank() || jwksPath.isBlank()
                || jwksPath.contains("://") || jwksPath.startsWith("//")
                || jwksPath.contains("?") || jwksPath.contains("#")) {
            throw new IllegalArgumentException("OIDC-Endpunkt ist ungültig");
        }
        String basis = authServerUrl;
        while (basis.endsWith("/")) {
            basis = basis.substring(0, basis.length() - 1);
        }
        String pfad = jwksPath;
        while (pfad.startsWith("/")) {
            pfad = pfad.substring(1);
        }
        URI uri = URI.create(basis + "/" + pfad);
        if (!("http".equals(uri.getScheme()) || "https".equals(uri.getScheme()))
                || uri.getHost() == null || uri.getUserInfo() != null || uri.getFragment() != null) {
            throw new IllegalArgumentException("OIDC-Endpunkt ist ungültig");
        }
        return uri;
    }

    private static HealthCheckResponse nichtBereit() {
        return HealthCheckResponse.named(NAME).down()
                .withData("fehlercode", OidcBereitschaftWaechter.FEHLERCODE)
                .build();
    }
}
