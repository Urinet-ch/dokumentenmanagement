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
    private final String contentSecurityPolicy;

    public SicherheitsHeaderRoute(Config config) {
        this.contentSecurityPolicy = contentSecurityPolicy(
                config.getValue("quarkus.oidc.auth-server-url", String.class));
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
                + "img-src 'self' data:; font-src 'self' data:; connect-src 'self' " + oidcOrigin
                + "; frame-src 'self' " + oidcOrigin;
    }

    void einrichten(@Observes Router router) {
        router.route().order(-400).handler(this::behandeln);
    }

    void behandeln(RoutingContext kontext) {
        String pfad = kontext.get(URSPRUENGLICHER_PFAD);
        if (pfad == null) {
            pfad = kontext.normalizedPath().replaceAll(";[^/]*", "").replaceAll("/{2,}", "/");
            kontext.put(URSPRUENGLICHER_PFAD, pfad);
        }
        String angeforderterPfad = pfad;
        boolean oeffentlicheWebseitenSchnittstelle = angeforderterPfad.equals("/public")
                || angeforderterPfad.startsWith("/public/");
        kontext.addHeadersEndHandler(ignoriert -> {
            kontext.response().putHeader("Content-Security-Policy", contentSecurityPolicy);
            kontext.response().putHeader("X-Frame-Options", "DENY");
            kontext.response().putHeader("Permissions-Policy",
                    "camera=(self), microphone=(), geolocation=(), payment=(), usb=()");
            kontext.response().putHeader("Cross-Origin-Opener-Policy", "same-origin");
            if (!kontext.response().headers().getAll("X-Content-Type-Options").equals(List.of("nosniff"))) {
                kontext.response().putHeader("X-Content-Type-Options", "nosniff");
            }
            if (!oeffentlicheWebseitenSchnittstelle) {
                kontext.response().putHeader("Cross-Origin-Resource-Policy", "same-origin");
            }
            if (angeforderterPfad.equals("/") || angeforderterPfad.equals("/index.html")) {
                kontext.response().putHeader("Cache-Control", "no-cache");
            } else if (angeforderterPfad.equals("/manifest.webmanifest")) {
                kontext.response().putHeader("Content-Type", "application/manifest+json");
            }
        });
        kontext.next();
    }
}
