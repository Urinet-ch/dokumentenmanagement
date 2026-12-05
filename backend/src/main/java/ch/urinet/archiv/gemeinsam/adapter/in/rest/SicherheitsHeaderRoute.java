package ch.urinet.archiv.gemeinsam.adapter.in.rest;

import io.vertx.ext.web.Router;
import io.vertx.ext.web.RoutingContext;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import org.eclipse.microprofile.config.Config;

import java.net.URI;
import java.util.List;
import java.util.Locale;
import java.util.Set;

@ApplicationScoped
public class SicherheitsHeaderRoute {

    private static final String URSPRUENGLICHER_PFAD = SicherheitsHeaderRoute.class.getName() + ".pfad";
    private final Config config;

    public SicherheitsHeaderRoute(Config config) {
        this.config = config;
    }

    static String contentSecurityPolicy(String oidcUrl) {
        URI uri = URI.create(oidcUrl);
        String scheme = uri.getScheme();
        if (scheme == null || !Set.of("http", "https").contains(scheme.toLowerCase(Locale.ROOT))
                || uri.getHost() == null || uri.getRawUserInfo() != null || uri.getRawAuthority() == null) {
            throw new IllegalStateException("quarkus.oidc.auth-server-url muss eine gültige HTTP(S)-Adresse sein.");
        }
        String oidcOrigin = scheme.toLowerCase(Locale.ROOT) + "://" + uri.getRawAuthority();
        return "default-src 'self'; base-uri 'self'; object-src 'none'; frame-ancestors 'none'; "
                + "form-action 'self'; script-src 'self'; style-src 'self' 'unsafe-inline'; "
                + "img-src 'self' data: blob:; font-src 'self' data:; connect-src 'self' " + oidcOrigin
                + "; frame-src 'self' " + oidcOrigin;
    }

    void einrichten(@Observes Router router) {
        if ("kommando".equals(config.getValue("archiv.rolle", String.class))
                && !config.getOptionalValue("quarkus.http.host-enabled", Boolean.class).orElse(true)) {
            return;
        }
        String richtlinie = contentSecurityPolicy(config.getValue("quarkus.oidc.auth-server-url", String.class));
        router.route().order(-400).handler(kontext -> behandeln(kontext, richtlinie));
    }

    void behandeln(RoutingContext kontext, String richtlinie) {
        String pfad = kontext.get(URSPRUENGLICHER_PFAD);
        if (pfad == null) {
            pfad = kontext.normalizedPath().replaceAll(";[^/]*", "").replaceAll("/{2,}", "/");
            kontext.put(URSPRUENGLICHER_PFAD, pfad);
        }
        boolean api = pfad.equals("/api") || pfad.startsWith("/api/");
        kontext.addHeadersEndHandler(ignoriert -> {
            kontext.response().putHeader("Content-Security-Policy", richtlinie);
            kontext.response().putHeader("X-Frame-Options", "DENY");
            if (!kontext.response().headers().getAll("X-Content-Type-Options").equals(List.of("nosniff"))) {
                kontext.response().putHeader("X-Content-Type-Options", "nosniff");
            }
            if (api) {
                kontext.response().putHeader("Cross-Origin-Resource-Policy", "same-origin");
            }
        });
        kontext.next();
    }
}
