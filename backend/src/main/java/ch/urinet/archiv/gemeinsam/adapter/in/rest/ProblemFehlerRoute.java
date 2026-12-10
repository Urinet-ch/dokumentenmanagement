package ch.urinet.archiv.gemeinsam.adapter.in.rest;

import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.gemeinsam.domain.ZuVieleAnfragen;
import io.quarkus.oidc.OIDCException;
import io.quarkus.security.AuthenticationCompletionException;
import io.quarkus.security.AuthenticationFailedException;
import io.quarkus.security.ForbiddenException;
import io.quarkus.security.UnauthorizedException;
import io.quarkus.runtime.configuration.MemorySize;
import io.quarkus.vertx.http.runtime.RouteConstants;
import io.vertx.core.http.HttpHeaders;
import io.vertx.core.http.HttpClosedException;
import io.vertx.ext.web.Router;
import io.vertx.ext.web.RoutingContext;
import io.vertx.ext.web.handler.BodyHandler;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.util.Optional;

/**
 * Problem Details auch für Fehler vor der Resource (RFC 9457): Die Anmeldung und die HTTP-Rechte unter {@code /api/*}
 * scheitern in Vert.x, bevor eine {@code ServerExceptionMapper} greift. 401 mit {@code WWW-Authenticate: Bearer}, 403
 * {@code NICHT_ERLAUBT}; Keycloak nicht erreichbar ({@code OIDCException}) gilt als nicht angemeldet. Andere Fehler gehen
 * an den nächsten Handler.
 * <p>
 * Die Grenze der Anfrage ({@code quarkus.http.limits.max-body-size}) prüft Quarkus vor der REST-Ressource. Darum
 * prüft {@link #grenzePruefen} sie für {@code /api/*} vorab am {@code Content-Length}; ein früher BodyHandler fängt
 * zudem übergrosse nicht-multipart Anfragen ohne {@code Content-Length} ab. Für Uploads
 * ({@code multipart/form-data}) gilt {@code archiv.upload.max-anfrage}, für alle anderen Anfragen die kleinere Grenze
 * {@code archiv.http.max-anfrage}. Die Verbindung wird danach wie bei Quarkus geschlossen, weil der Rest der Anfrage
 * nicht gelesen wird.
 * <p>
 * {@code UEBERLASTET} aus der Prüfung eines API-Tokens (Req 2.5) entsteht bei der proaktiven Anmeldung auf jedem Pfad,
 * auch unter {@code /q/}; {@link #ueberlastet} antwortet darum auf allen Pfaden mit 503, {@code Retry-After} und Problem
 * Details.
 */
@ApplicationScoped
public class ProblemFehlerRoute {

    static final String API = "/api/*";
    static final String NOCHMALS_NACH_SEKUNDEN = "1";

    static final String MULTIPART = "multipart/form-data";
    static final int BEWERTUNG_MAX_BYTES = 8191;
    private static final String BEWERTUNG_PFAD = "^/api/v1/chat/nachrichten/[^/]+/bewertung/?$";
    private static final String GESPRAECHE_POST = "^/api/v1/chat/gespraeche/?$";
    private static final int EINSTELLUNGEN_MAX_BYTES = 16 * 1024;
    private static final String EINSTELLUNGEN_PATCH = "^/api/v1/mandant/einstellungen/?$";
    private static final String EINSTELLUNGEN_POST = "^/api/v1/mandant/einstellungen/(vorschau|zuruecksetzen)/?$";
    private static final String WISSEN_EINSTELLUNGEN_PUT = "^/api/v1/wissensbasis/einstellungen/?$";
    private static final int STARTSEITE_MAX_BYTES = 8 * 1024;
    private static final String STARTSEITE_PUT = "^/api/v1/ich/startseite/?$";
    // Trennblätter (Spec 09, Aufgabe 27.5): 100 Deckblätter mit je 60 als JSON-Escape geschriebenen Zeichen brauchen
    // rund 39 KiB; mehr ist nie eine gültige Anfrage
    static final int TRENNBLAETTER_MAX_BYTES = 64 * 1024;
    private static final String TRENNBLAETTER_POST = "^/api/v1/trennblaetter/?$";

    private final Optional<MemorySize> grenze;
    private final MemorySize grenzeOhneUpload;

    public ProblemFehlerRoute(@ConfigProperty(name = "quarkus.http.limits.max-body-size") Optional<MemorySize> grenze,
                              @ConfigProperty(name = "archiv.http.max-anfrage") MemorySize grenzeOhneUpload) {
        this.grenze = grenze;
        this.grenzeOhneUpload = grenzeOhneUpload;
    }

    void einrichten(@Observes Router router) {
        router.putWithRegex(BEWERTUNG_PFAD).order(RouteConstants.ROUTE_ORDER_BODY_HANDLER - 1)
                .handler(BodyHandler.create(false).setBodyLimit(BEWERTUNG_MAX_BYTES))
                .failureHandler(this::begrenzteAnfrageZuGross);
        // der Körper ist hier optional: ohne Körper (Content-Length 0) gibt es nichts zu begrenzen, und der BodyHandler
        // würde auf ein Ende warten, das schon eingetroffen ist
        BodyHandler gespraecheKoerper = BodyHandler.create(false).setBodyLimit(BEWERTUNG_MAX_BYTES);
        router.postWithRegex(GESPRAECHE_POST).order(RouteConstants.ROUTE_ORDER_BODY_HANDLER - 1)
                .handler(kontext -> {
                    if ("0".equals(kontext.request().getHeader(HttpHeaders.CONTENT_LENGTH))) {
                        kontext.next();
                    } else {
                        gespraecheKoerper.handle(kontext);
                    }
                })
                .failureHandler(this::begrenzteAnfrageZuGross);
        router.patchWithRegex(EINSTELLUNGEN_PATCH).order(RouteConstants.ROUTE_ORDER_BODY_HANDLER - 1)
                .handler(BodyHandler.create(false).setBodyLimit(EINSTELLUNGEN_MAX_BYTES))
                .failureHandler(this::begrenzteAnfrageZuGross);
        router.postWithRegex(EINSTELLUNGEN_POST).order(RouteConstants.ROUTE_ORDER_BODY_HANDLER - 1)
                .handler(BodyHandler.create(false).setBodyLimit(EINSTELLUNGEN_MAX_BYTES))
                .failureHandler(this::begrenzteAnfrageZuGross);
        router.putWithRegex(WISSEN_EINSTELLUNGEN_PUT).order(RouteConstants.ROUTE_ORDER_BODY_HANDLER - 1)
                .handler(BodyHandler.create(false).setBodyLimit(EINSTELLUNGEN_MAX_BYTES))
                .failureHandler(this::begrenzteAnfrageZuGross);
        router.putWithRegex(STARTSEITE_PUT).order(RouteConstants.ROUTE_ORDER_BODY_HANDLER - 1)
                .handler(BodyHandler.create(false).setBodyLimit(STARTSEITE_MAX_BYTES))
                .failureHandler(this::begrenzteAnfrageZuGross);
        router.postWithRegex(TRENNBLAETTER_POST).order(RouteConstants.ROUTE_ORDER_BODY_HANDLER - 1)
                .handler(BodyHandler.create(false).setBodyLimit(TRENNBLAETTER_MAX_BYTES))
                .failureHandler(this::begrenzteAnfrageZuGross);
        router.route(API).order(RouteConstants.ROUTE_ORDER_BODY_HANDLER - 1)
                .handler(this::chunkedBegrenzen)
                .failureHandler(this::begrenzteAnfrageZuGross);
        // Erst die globale Grössengrenze (413), danach das Identitätskontingent, beide vor dem Multipart-Staging.
        router.route(API).order(RouteConstants.ROUTE_ORDER_UPLOAD_LIMIT - 2).handler(this::grenzePruefen);
        router.route().order(-2).failureHandler(this::ueberlastet);
        router.route(API).order(-1).failureHandler(this::behandeln);
    }

    void begrenzteAnfrageZuGross(RoutingContext kontext) {
        if (kontext.statusCode() != 413 || kontext.response().headWritten()) {
            kontext.next();
            return;
        }
        kontext.request().pause();
        kontext.request().exceptionHandler(fehler -> {
            if (!(fehler instanceof HttpClosedException && kontext.response().ended())) {
                kontext.fail(fehler);
            }
        });
        kontext.response().putHeader(HttpHeaders.CONNECTION, "close")
                .putHeader(HttpHeaders.CACHE_CONTROL, "no-store")
                .endHandler(ende -> kontext.request().connection().close());
        senden(kontext, ProblemAntwort.fuer(Fehlercode.DATEI_ZU_GROSS), false);
    }

    void ueberlastet(RoutingContext kontext) {
        if (kontext.response().headWritten()) {
            kontext.next();
            return;
        }
        ZuVieleAnfragen zuViele = zuViele(kontext.failure());
        if (zuViele != null) {
            kontext.response().putHeader("Retry-After", Long.toString(zuViele.wartezeitSekunden()));
            senden(kontext, ProblemAntwort.mitErweiterung(Fehlercode.ZU_VIELE_ANFRAGEN, "grund",
                    zuViele.grund().name()), false);
            return;
        }
        if (kontext.failure() instanceof FachFehler fehler && fehler.code() == Fehlercode.UEBERLASTET) {
            kontext.response().putHeader("Retry-After", NOCHMALS_NACH_SEKUNDEN);
            senden(kontext, ProblemAntwort.fuer(Fehlercode.UEBERLASTET), false);
            return;
        }
        kontext.next();
    }

    private static ZuVieleAnfragen zuViele(Throwable fehler) {
        if (fehler instanceof ZuVieleAnfragen zuViele) {
            return zuViele;
        }
        if (fehler instanceof AuthenticationCompletionException anmeldung
                && anmeldung.getCause() instanceof ZuVieleAnfragen zuViele) {
            return zuViele;
        }
        return null;
    }

    void grenzePruefen(RoutingContext kontext) {
        String laenge = kontext.request().getHeader(HttpHeaders.CONTENT_LENGTH);
        if (laenge != null && zuGross(laenge, grenze(kontext.request().getHeader(HttpHeaders.CONTENT_TYPE)))) {
            kontext.response().putHeader(HttpHeaders.CONNECTION, "close")
                    .endHandler(ende -> kontext.request().connection().close());
            senden(kontext, ProblemAntwort.fuer(Fehlercode.DATEI_ZU_GROSS), false);
            return;
        }
        kontext.next();
    }

    void chunkedBegrenzen(RoutingContext kontext) {
        String inhaltstyp = kontext.request().getHeader(HttpHeaders.CONTENT_TYPE);
        if (hatEigeneGrenze(kontext) || istMultipart(inhaltstyp)
                || kontext.request().getHeader(HttpHeaders.CONTENT_LENGTH) != null || !hatKoerper(kontext)) {
            kontext.next();
            return;
        }
        BodyHandler.create(false).setBodyLimit(grenze(inhaltstyp)).handle(kontext);
    }

    private static boolean hatEigeneGrenze(RoutingContext kontext) {
        String methode = kontext.request().method().name();
        String pfad = kontext.request().path();
        return (methode.equals("PUT") && (pfad.matches(BEWERTUNG_PFAD) || pfad.matches(WISSEN_EINSTELLUNGEN_PUT)
                || pfad.matches(STARTSEITE_PUT)))
                || (methode.equals("POST") && (pfad.matches(GESPRAECHE_POST) || pfad.matches(EINSTELLUNGEN_POST)
                        || pfad.matches(TRENNBLAETTER_POST)))
                || (methode.equals("PATCH") && pfad.matches(EINSTELLUNGEN_PATCH));
    }

    private static boolean istMultipart(String inhaltstyp) {
        return inhaltstyp != null
                && inhaltstyp.strip().toLowerCase(java.util.Locale.ROOT).startsWith(MULTIPART);
    }

    private static boolean hatKoerper(RoutingContext kontext) {
        String laenge = kontext.request().getHeader(HttpHeaders.CONTENT_LENGTH);
        return (laenge != null && !laenge.equals("0"))
                || kontext.request().getHeader(HttpHeaders.TRANSFER_ENCODING) != null;
    }

    /** Grenze je Art der Anfrage; die kleinere Grenze gilt für alles ausser {@code multipart/form-data}. */
    long grenze(String inhaltstyp) {
        long gesamt = grenze.map(MemorySize::asLongValue).orElse(Long.MAX_VALUE);
        boolean upload = istMultipart(inhaltstyp);
        return upload ? gesamt : Math.min(gesamt, grenzeOhneUpload.asLongValue());
    }

    private static boolean zuGross(String laenge, long grenze) {
        try {
            return Long.parseLong(laenge.trim()) > grenze;
        } catch (NumberFormatException e) {
            // ungültige Länge prüft Quarkus selbst
            return false;
        }
    }

    void behandeln(RoutingContext kontext) {
        Throwable fehler = kontext.failure();
        if (kontext.response().headWritten()) {
            kontext.next();
            return;
        }
        if (fehler instanceof AuthenticationFailedException || fehler instanceof UnauthorizedException
                || fehler instanceof AuthenticationCompletionException || fehler instanceof OIDCException) {
            senden(kontext, ProblemAntwort.fuer(Fehlercode.NICHT_ANGEMELDET, fehler), true);
        } else if (fehler instanceof ForbiddenException) {
            senden(kontext, ProblemAntwort.fuer(Fehlercode.NICHT_ERLAUBT), false);
        } else {
            kontext.next();
        }
    }

    private static void senden(RoutingContext kontext, ProblemAntwort problem, boolean anmelden) {
        if (anmelden) {
            kontext.response().putHeader("WWW-Authenticate", ProblemAbbildung.BEARER);
        }
        kontext.response().setStatusCode(problem.status())
                .putHeader(HttpHeaders.CONTENT_TYPE, ProblemAntwort.MEDIENTYP)
                .end(problem.json());
    }
}
