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
import io.quarkus.vertx.http.runtime.VertxHttpRecorder;
import io.vertx.core.http.HttpHeaders;
import io.vertx.ext.web.Router;
import io.vertx.ext.web.RoutingContext;
import io.vertx.ext.web.handler.BodyHandler;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import jakarta.ws.rs.container.ContainerRequestContext;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.resteasy.reactive.server.ServerRequestFilter;

import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Optional;

/**
 * Problem Details auch für Fehler vor der Resource (RFC 9457): Die Anmeldung und die HTTP-Rechte unter {@code /api/*}
 * scheitern in Vert.x, bevor eine {@code ServerExceptionMapper} greift. 401 mit {@code WWW-Authenticate: Bearer}, 403
 * {@code NICHT_ERLAUBT}; Keycloak nicht erreichbar ({@code OIDCException}) gilt als nicht angemeldet. Andere Fehler gehen
 * an den nächsten Handler.
 * <p>
 * Die Grenze der Anfrage prüft {@link #grenzePruefen} für {@code /api/*} und {@code /public/*} vor der Anmeldung
 * am {@code Content-Length}; die Auswahl beruht auf Upload-Pfad und Multipart-Typ. Nach Anmeldung und
 * Kontingentprüfung begrenzt ein BodyHandler chunked-Anfragen ausserhalb der Upload-Pfade. Chunked Multipart auf
 * Upload-Pfaden wird beim Lesen begrenzt und vom bestehenden Multipart-Parser verarbeitet.
 * Alle anderen Anfragen (auch Multipart auf normalen Pfaden) nutzen die kleinere Grenze
 * {@code archiv.http.max-anfrage}. Bei einer Überschreitung wird die Verbindung geschlossen, weil der Rest der Anfrage
 * nicht gelesen wird.
 * <p>
 * {@code UEBERLASTET} entsteht unter anderem bei der Prüfung eines API-Tokens (Req 2.5), die vor der Resource auf jedem
 * Pfad, auch unter {@code /q/}, erfolgt. {@link #ueberlastet} antwortet darum auf allen Pfaden mit 503,
 * {@code Retry-After} und Problem Details. Der Generator verwendet denselben Fehlercode, wenn die Namenssperre nicht
 * rechtzeitig verfügbar ist (Req 11.15).
 */
@ApplicationScoped
public class ProblemFehlerRoute {

    /**
     * Merkmal an der Anfrage: Sie wird nach der Anmeldung in jedem Fall abgewiesen. Ihr Körper wird darum nicht gelesen,
     * damit die Antwort nicht von der Anmeldung abhängt.
     */
    public static final String WIRD_ABGEWIESEN = ProblemFehlerRoute.class.getName() + ".wirdAbgewiesen";

    static final String API = "/api/*";
    static final String PUBLIC = "/public/*";
    static final String NOCHMALS_NACH_SEKUNDEN = "1";
    // Nach Sicherheits- und CORS-Headern sowie WebseitenRoute (-250), vor Anmeldung (-200).
    private static final int GRENZE_VOR_ANMELDUNG = -225;
    private static final int BODY_NACH_ANMELDUNG = RouteConstants.ROUTE_ORDER_UPLOAD_LIMIT + 1;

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
    private static final String[] UPLOAD_PFADE = {
            "^/api/v1/dokumente/?$",
            "^/api/v1/dokumente/generator/?$",
            "^/api/v1/importe/crm/?$",
            "^/api/v1/wissensentwuerfe/import/?$"
    };

    private final Optional<MemorySize> grenze;
    private final MemorySize grenzeOhneUpload;
    private final String webseitenPfadIntern;
    private final AnfragelimitEreignisMelder anfragelimit;

    @Inject
    public ProblemFehlerRoute(@ConfigProperty(name = "quarkus.http.limits.max-body-size") Optional<MemorySize> grenze,
                              @ConfigProperty(name = "archiv.http.max-anfrage") MemorySize grenzeOhneUpload,
                              @ConfigProperty(name = "quarkus.rest.path") String restPfad,
                              AnfragelimitEreignisMelder anfragelimit) {
        this.grenze = grenze;
        this.grenzeOhneUpload = grenzeOhneUpload;
        this.webseitenPfadIntern = WebseitenPfade.intern(restPfad, WebseitenPfade.ERFASSUNG_DOKUMENTE);
        this.anfragelimit = anfragelimit;
    }

    ProblemFehlerRoute(Optional<MemorySize> grenze, MemorySize grenzeOhneUpload) {
        this(grenze, grenzeOhneUpload, "/api/v1",
                new AnfragelimitEreignisMelder(new io.micrometer.core.instrument.simple.SimpleMeterRegistry()));
    }

    ProblemFehlerRoute(Optional<MemorySize> grenze, MemorySize grenzeOhneUpload,
                       AnfragelimitEreignisMelder anfragelimit) {
        this(grenze, grenzeOhneUpload, "/api/v1", anfragelimit);
    }

    void einrichten(@Observes Router router) {
        router.route(API).order(GRENZE_VOR_ANMELDUNG).handler(this::grenzePruefen);
        router.route(PUBLIC).order(GRENZE_VOR_ANMELDUNG).handler(this::grenzePruefen);
        router.putWithRegex(BEWERTUNG_PFAD).order(BODY_NACH_ANMELDUNG)
                .handler(BodyHandler.create(false).setBodyLimit(BEWERTUNG_MAX_BYTES))
                .failureHandler(this::begrenzteAnfrageZuGross);
        // der Körper ist hier optional: ohne Körper (Content-Length 0) gibt es nichts zu begrenzen, und der BodyHandler
        // würde auf ein Ende warten, das schon eingetroffen ist
        BodyHandler gespraecheKoerper = BodyHandler.create(false).setBodyLimit(BEWERTUNG_MAX_BYTES);
        router.postWithRegex(GESPRAECHE_POST).order(BODY_NACH_ANMELDUNG)
                .handler(kontext -> {
                    if ("0".equals(kontext.request().getHeader(HttpHeaders.CONTENT_LENGTH))) {
                        kontext.next();
                    } else {
                        gespraecheKoerper.handle(kontext);
                    }
                })
                .failureHandler(this::begrenzteAnfrageZuGross);
        router.patchWithRegex(EINSTELLUNGEN_PATCH).order(BODY_NACH_ANMELDUNG)
                .handler(BodyHandler.create(false).setBodyLimit(EINSTELLUNGEN_MAX_BYTES))
                .failureHandler(this::begrenzteAnfrageZuGross);
        router.postWithRegex(EINSTELLUNGEN_POST).order(BODY_NACH_ANMELDUNG)
                .handler(BodyHandler.create(false).setBodyLimit(EINSTELLUNGEN_MAX_BYTES))
                .failureHandler(this::begrenzteAnfrageZuGross);
        router.putWithRegex(WISSEN_EINSTELLUNGEN_PUT).order(BODY_NACH_ANMELDUNG)
                .handler(BodyHandler.create(false).setBodyLimit(EINSTELLUNGEN_MAX_BYTES))
                .failureHandler(this::begrenzteAnfrageZuGross);
        router.putWithRegex(STARTSEITE_PUT).order(BODY_NACH_ANMELDUNG)
                .handler(BodyHandler.create(false).setBodyLimit(STARTSEITE_MAX_BYTES))
                .failureHandler(this::begrenzteAnfrageZuGross);
        router.postWithRegex(TRENNBLAETTER_POST).order(BODY_NACH_ANMELDUNG)
                .handler(BodyHandler.create(false).setBodyLimit(TRENNBLAETTER_MAX_BYTES))
                .failureHandler(this::begrenzteAnfrageZuGross);
        router.route(API).order(BODY_NACH_ANMELDUNG)
                .handler(this::chunkedBegrenzen)
                .failureHandler(this::begrenzteAnfrageZuGross);
        router.route(PUBLIC).order(BODY_NACH_ANMELDUNG)
                .handler(this::chunkedBegrenzen)
                .failureHandler(this::begrenzteAnfrageZuGross);
        // Erst die globale Grössengrenze (413), danach das Identitätskontingent, beide vor dem Multipart-Staging.
        router.route(API).order(RouteConstants.ROUTE_ORDER_UPLOAD_LIMIT - 2).handler(this::grenzePruefen);
        router.route().order(-2).failureHandler(this::ueberlastet);
        router.route(API).order(-1).failureHandler(this::behandeln);
    }

    void begrenzteAnfrageZuGross(RoutingContext kontext) {
        // Vert.x kann den Abbruch eines zu grossen Dateistreams als Folgefehler melden.
        boolean uploadZuGross = kontext.failure() != null
                && istMultipart(kontext.request().getHeader(HttpHeaders.CONTENT_TYPE))
                && istUploadPfad(kontext.request().method().name(), kontext.request().path())
                && kontext.request().bytesRead() > grenze(kontext);
        if (uploadZuGross && kontext.response().headWritten()) {
            return;
        }
        if ((kontext.statusCode() != 413 && !uploadZuGross) || kontext.response().headWritten()) {
            kontext.next();
            return;
        }
        kontext.response().putHeader(HttpHeaders.CONNECTION, "close")
                .putHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        kontext.addEndHandler(ende -> kontext.request().connection().close());
        senden(kontext, ProblemAntwort.fuer(Fehlercode.DATEI_ZU_GROSS), false);
    }

    void ueberlastet(RoutingContext kontext) {
        if (kontext.response().headWritten()) {
            kontext.next();
            return;
        }
        ZuVieleAnfragen zuViele = zuViele(kontext.failure());
        if (zuViele != null) {
            anfragelimit.abgelehnt(zuViele.grund(), kontext);
            kontext.response().putHeader("Retry-After", Long.toString(zuViele.wartezeitSekunden()));
            senden(kontext, ProblemAntwort.mitErweiterung(Fehlercode.ZU_VIELE_ANFRAGEN, "grund",
                    zuViele.grund().name()), false);
            return;
        }
        if (kontext.failure() instanceof FachFehler fehler && fehler.code() == Fehlercode.UEBERLASTET) {
            anfragelimit.ueberlastet(kontext);
            kontext.response().putHeader("Retry-After", NOCHMALS_NACH_SEKUNDEN);
            senden(kontext, ProblemAntwort.fuer(Fehlercode.UEBERLASTET), false);
            return;
        }
        if (kontext.failure() instanceof FachFehler fehler
                && (fehler.code() == Fehlercode.SPEICHERPLATZ_FEHLT
                || fehler.code() == Fehlercode.SPEICHER_NICHT_ERREICHBAR)) {
            if (fehler.code() == Fehlercode.SPEICHERPLATZ_FEHLT) {
                anfragelimit.platzmangel(kontext);
            }
            kontext.response().putHeader("Retry-After", ProblemAbbildung.SPEICHER_NOCHMALS_NACH_SEKUNDEN);
            senden(kontext, ProblemAntwort.fuer(fehler.code()), false);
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
        if (laenge != null && zuGross(laenge, grenze(kontext))) {
            kontext.response().putHeader(HttpHeaders.CONNECTION, "close")
                    .putHeader(HttpHeaders.CACHE_CONTROL, "no-store");
            kontext.addEndHandler(ende -> kontext.request().connection().close());
            senden(kontext, ProblemAntwort.fuer(Fehlercode.DATEI_ZU_GROSS), false);
            return;
        }
        kontext.next();
    }

    void chunkedBegrenzen(RoutingContext kontext) {
        if (hatEigeneGrenze(kontext) || Boolean.TRUE.equals(kontext.get(WIRD_ABGEWIESEN))) {
            kontext.next();
            return;
        }
        String inhaltstyp = kontext.request().getHeader(HttpHeaders.CONTENT_TYPE);
        if (kontext.request().getHeader(HttpHeaders.CONTENT_LENGTH) != null) {
            grenzePruefen(kontext);
            return;
        }
        if (!hatKoerper(kontext)) {
            kontext.next();
            return;
        }
        if (istMultipart(inhaltstyp) && istUploadPfad(kontext.request().method().name(),
                kontext.request().path())) {
            kontext.next();
        } else {
            BodyHandler.create(false).setBodyLimit(grenze(kontext)).handle(kontext);
        }
    }

    @ServerRequestFilter(preMatching = true)
    public void uploadStromBegrenzen(ContainerRequestContext anfrage, RoutingContext kontext) {
        if (kontext.request().getHeader(HttpHeaders.CONTENT_LENGTH) != null
                || !istMultipart(kontext.request().getHeader(HttpHeaders.CONTENT_TYPE))
                || !istUploadPfad(kontext.request().method().name(), kontext.request().path())
                || grenze.isEmpty()) {
            return;
        }
        long limit = grenze(kontext);
        // Der eigene Stromzähler ersetzt Quarkus' leere 413-Antwort durch Problem Details.
        kontext.remove(VertxHttpRecorder.MAX_REQUEST_SIZE_KEY);
        InputStream strom = anfrage.getEntityStream();
        anfrage.setEntityStream(new FilterInputStream(strom) {
            private long gelesen;
            private boolean zuGross;

            private void zaehlen(int anzahl) {
                if (anzahl > 0 && (gelesen > limit - anzahl)) {
                    zuGross = true;
                    kontext.response().putHeader(HttpHeaders.CONNECTION, "close")
                            .putHeader(HttpHeaders.CACHE_CONTROL, "no-store");
                    kontext.addEndHandler(ende -> kontext.request().connection().close());
                    throw new FachFehler(Fehlercode.DATEI_ZU_GROSS);
                }
                if (anzahl > 0) {
                    gelesen += anzahl;
                }
            }

            @Override
            public int read() throws IOException {
                int wert = in.read();
                zaehlen(wert < 0 ? 0 : 1);
                return wert;
            }

            @Override
            public int read(byte[] bytes, int offset, int laenge) throws IOException {
                int anzahl = in.read(bytes, offset, laenge);
                zaehlen(anzahl);
                return anzahl;
            }

            @Override
            public void close() throws IOException {
                // Bei Überschreitung schliesst erst der End-Handler die Verbindung nach der Antwort.
                if (!zuGross) {
                    super.close();
                }
            }
        });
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

    private static boolean hatKoerper(RoutingContext kontext) {
        String laenge = kontext.request().getHeader(HttpHeaders.CONTENT_LENGTH);
        return (laenge != null && !laenge.equals("0"))
                || kontext.request().getHeader(HttpHeaders.TRANSFER_ENCODING) != null;
    }

    /** Upload-Pfade dürfen die konfigurierte Upload-Grenze erreichen; alle übrigen nutzen die kleinere Grenze. */
    long grenze(RoutingContext kontext) {
        String methode = kontext.request().method().name();
        String pfad = kontext.request().path();
        String inhaltstyp = kontext.request().getHeader(HttpHeaders.CONTENT_TYPE);
        return grenze(methode, pfad, inhaltstyp);
    }

    long grenze(String methode, String pfad, String inhaltstyp) {
        long gesamt = grenze.map(MemorySize::asLongValue).orElse(Long.MAX_VALUE);
        boolean upload = methode.equals("POST") && istMultipart(inhaltstyp)
                && istUploadPfad(methode, pfad);
        return upload ? gesamt : Math.min(gesamt, grenzeOhneUpload.asLongValue());
    }

    private boolean istUploadPfad(String methode, String pfad) {
        String normalisiert = pfad.endsWith("/") ? pfad.substring(0, pfad.length() - 1) : pfad;
        return methode.equals("POST") && (normalisiert.equals(WebseitenPfade.ERFASSUNG_DOKUMENTE)
                || normalisiert.equals(webseitenPfadIntern)
                || java.util.Arrays.stream(UPLOAD_PFADE).anyMatch(pfad::matches));
    }

    private static boolean istMultipart(String inhaltstyp) {
        return inhaltstyp != null
                && inhaltstyp.strip().toLowerCase(java.util.Locale.ROOT).startsWith(MULTIPART);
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
            ProblemAnmeldung.senden(kontext, problem);
            return;
        }
        kontext.response().setStatusCode(problem.status())
                .putHeader(HttpHeaders.CONTENT_TYPE, ProblemAntwort.MEDIENTYP)
                .end(problem.json());
    }
}
