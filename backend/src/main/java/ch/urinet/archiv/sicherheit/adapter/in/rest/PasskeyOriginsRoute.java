package ch.urinet.archiv.sicherheit.adapter.in.rest;

import ch.urinet.archiv.gemeinsam.adapter.in.rest.ProblemAbbildung;
import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import io.vertx.core.http.HttpHeaders;
import io.vertx.core.json.JsonArray;
import io.vertx.core.json.JsonObject;
import io.vertx.ext.web.Router;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Optional;

@ApplicationScoped
public class PasskeyOriginsRoute {
    private static final String PFAD = "/.well-known/webauthn";
    private final Optional<String> keycloakUrl;
    private final ProblemAbbildung problemAbbildung;

    @Inject
    public PasskeyOriginsRoute(@ConfigProperty(name = "archiv.oidc.public-issuer") Optional<String> publicIssuer,
                               @ConfigProperty(name = "quarkus.oidc.auth-server-url") Optional<String> keycloakUrl,
                               ProblemAbbildung problemAbbildung) {
        this.keycloakUrl = publicIssuer.or(() -> keycloakUrl);
        this.problemAbbildung = problemAbbildung;
    }

    void einrichten(@Observes Router router) {
        router.get(PFAD).order(-1).handler(kontext -> {
            Optional<String> origin = keycloakUrl.flatMap(PasskeyOriginsRoute::origin);
            if (origin.isEmpty()) {
                try (var problem = problemAbbildung
                        .fachFehler(new FachFehler(Fehlercode.IDENTITAETSDIENST_NICHT_ERREICHBAR))) {
                    kontext.response().setStatusCode(problem.getStatus())
                            .putHeader(HttpHeaders.CONTENT_TYPE, problem.getMediaType().toString())
                            .putHeader(HttpHeaders.CACHE_CONTROL, "no-store")
                            .putHeader(HttpHeaders.RETRY_AFTER, problem.getHeaderString("Retry-After"))
                            .end((String) problem.getEntity());
                }
                return;
            }
            kontext.response().putHeader(HttpHeaders.CONTENT_TYPE, "application/json")
                    .putHeader(HttpHeaders.CACHE_CONTROL, "no-store")
                    .end(new JsonObject().put("origins", new JsonArray().add(origin.get())).encode());
        });
    }

    static Optional<String> origin(String adresse) {
        try {
            URI uri = new URI(adresse);
            if (!("https".equals(uri.getScheme()) || "http".equals(uri.getScheme()))
                    || uri.getHost() == null || uri.getUserInfo() != null
                    || uri.getQuery() != null || uri.getFragment() != null
                    || uri.getPort() > 65535) {
                return Optional.empty();
            }
            int port = uri.getPort();
            if (("https".equals(uri.getScheme()) && port == 443) || ("http".equals(uri.getScheme()) && port == 80)) {
                port = -1;
            }
            return Optional.of(new URI(uri.getScheme(), null, uri.getHost(), port, null, null, null).toString());
        } catch (URISyntaxException e) {
            return Optional.empty();
        }
    }
}
