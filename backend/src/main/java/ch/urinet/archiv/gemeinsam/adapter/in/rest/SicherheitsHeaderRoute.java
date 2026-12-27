package ch.urinet.archiv.gemeinsam.adapter.in.rest;

import io.vertx.ext.web.Router;
import io.vertx.ext.web.RoutingContext;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import org.eclipse.microprofile.config.Config;

import java.net.URI;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

@ApplicationScoped
public class SicherheitsHeaderRoute {

    private static final String URSPRUENGLICHER_PFAD = SicherheitsHeaderRoute.class.getName() + ".pfad";
    private static final Set<String> PWA_DATEIEN_OHNE_CACHE =
            Set.of("/ngsw.json", "/ngsw-worker.js", "/manifest.webmanifest");
    /** Einstiegsdatei des Scanner-Workers im Angular-Build (`worker-<HASH>.js` im Wurzelverzeichnis der PWA). */
    static final Pattern SCANNER_WORKER_PFAD = Pattern.compile("/worker-[A-Z0-9]+\\.js");
    private final String contentSecurityPolicy;
    private final String workerContentSecurityPolicy;

    /**
     * Die OIDC-Adresse ist optional: Kommandos (QuarkusMainLauncher, z.B. Token- und Mandantenkommandos) starten
     * ohne Identitätsdienst, die Route wird aber auch dort eingerichtet. Ohne Adresse erlaubt die CSP nur den
     * eigenen Ursprung. Eine gesetzte, aber ungültige Adresse bleibt ein Konfigurationsfehler und bricht den Start
     * ab; eine stillschweigend engere oder weitere CSP würde die Anmeldung verdeckt brechen.
     */
    public SicherheitsHeaderRoute(Config config) {
        Optional<String> oidcUrl = config.getOptionalValue("archiv.oidc.public-issuer", String.class)
                .or(() -> config.getOptionalValue("quarkus.oidc.auth-server-url", String.class));
        this.contentSecurityPolicy = contentSecurityPolicy(oidcUrl);
        this.workerContentSecurityPolicy = workerContentSecurityPolicy(oidcUrl);
    }

    static String contentSecurityPolicy(Optional<String> oidcUrl) {
        return richtlinie(oidcUrl, "'self'");
    }

    /**
     * Richtlinie für die Antwort mit dem Scanner-Worker; ein Worker erhält die CSP seines eigenen Skripts, nicht die
     * der Seite. OpenCV.js (im Bundle, nie von einem CDN) erzeugt beim Start Funktionen mit {@code new Function}
     * (Emscripten-embind) und kompiliert WebAssembly; beides verlangt {@code 'unsafe-eval'}. Die Ausnahme gilt nur
     * im Worker ohne DOM-Zugriff; die Seite selbst bleibt bei {@code script-src 'self'}.
     */
    static String workerContentSecurityPolicy(Optional<String> oidcUrl) {
        return richtlinie(oidcUrl, "'self' 'unsafe-eval'");
    }

    private static String richtlinie(Optional<String> oidcUrl, String skriptQuellen) {
        String oidcQuelle = oidcUrl.map(url -> " " + oidcUrsprung(url)).orElse("");
        // blob: für Bilder: Vorschauen (Eingangskorb, Stapel, Handy-Erfassung, Scanqualität, Dokumentansicht)
        // entstehen per URL.createObjectURL aus geladenen oder lokal aufgenommenen Bildern.
        // Die PWA verwendet keine Frames: OIDC läuft über Redirects, PDFs öffnen als Top-Level-Link.
        return "default-src 'self'; base-uri 'self'; object-src 'none'; frame-ancestors 'none'; "
                + "form-action 'self'; script-src " + skriptQuellen + "; style-src 'self' 'unsafe-inline'; "
                + "img-src 'self' data: blob:; font-src 'self' data:; connect-src 'self'" + oidcQuelle
                + "; frame-src 'none'";
    }

    private static String oidcUrsprung(String oidcUrl) {
        URI uri;
        try {
            uri = URI.create(oidcUrl);
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("Die OIDC-Adresse muss eine gültige HTTP(S)-Adresse sein.", e);
        }
        String scheme = uri.getScheme();
        if (scheme == null || !Set.of("http", "https").contains(scheme.toLowerCase(Locale.ROOT))
                || uri.getHost() == null || uri.getRawUserInfo() != null || uri.getRawAuthority() == null) {
            throw new IllegalStateException("Die OIDC-Adresse muss eine gültige HTTP(S)-Adresse sein.");
        }
        return scheme.toLowerCase(Locale.ROOT) + "://" + uri.getRawAuthority();
    }

    String contentSecurityPolicy(String pfad) {
        return SCANNER_WORKER_PFAD.matcher(pfad).matches() ? workerContentSecurityPolicy : contentSecurityPolicy;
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
        String richtlinie = contentSecurityPolicy(pfad);
        kontext.addHeadersEndHandler(ignoriert -> {
            kontext.response().putHeader("Content-Security-Policy", richtlinie);
            kontext.response().putHeader("Referrer-Policy", "strict-origin-when-cross-origin");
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
            String contentType = kontext.response().headers().get("Content-Type");
            boolean html = contentType != null && contentType.split(";", 2)[0].trim().equalsIgnoreCase("text/html");
            boolean api = angeforderterPfad.equals("/api") || angeforderterPfad.startsWith("/api/");
            boolean noStore = kontext.response().headers().getAll("Cache-Control").stream()
                    .flatMap(wert -> List.of(wert.split(",")).stream())
                    .anyMatch(wert -> wert.trim().equalsIgnoreCase("no-store"));
            // Quinoa leitet SPA-Fallbacks intern auf / um; HEAD- und 304-Antworten haben keinen Content-Type.
            boolean startpfad = angeforderterPfad.equals("/") || angeforderterPfad.equals("/index.html")
                    || kontext.normalizedPath().equals("/");
            if (!api && !oeffentlicheWebseitenSchnittstelle && !noStore
                    && (startpfad || (kontext.response().getStatusCode() < 400
                            && (html || PWA_DATEIEN_OHNE_CACHE.contains(angeforderterPfad))))) {
                kontext.response().putHeader("Cache-Control", "no-cache");
            }
            if (angeforderterPfad.equals("/manifest.webmanifest")
                    && (!html || kontext.response().getStatusCode() >= 400)) {
                kontext.response().putHeader("Content-Type", "application/manifest+json");
            }
        });
        kontext.next();
    }
}
