package ch.urinet.archiv.sicherheit.adapter.in.rest;

import ch.urinet.archiv.gemeinsam.adapter.in.rest.ProblemAntwort;
import ch.urinet.archiv.gemeinsam.adapter.in.rest.ProblemFehlerRoute;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.sicherheit.application.KlassifizierungsZugangsverweigerung.Pfadklasse;
import ch.urinet.archiv.sicherheit.application.TailnetIdentitaet;
import ch.urinet.archiv.sicherheit.application.TailnetWeg;
import ch.urinet.archiv.sicherheit.application.ZugangKennzahlen;
import ch.urinet.archiv.sicherheit.application.ZugangZustandCache;
import io.vertx.core.http.HttpHeaders;
import io.vertx.core.http.HttpServerRequest;
import io.vertx.core.http.HttpServerResponse;
import io.vertx.core.net.SocketAddress;
import io.vertx.ext.web.Router;
import io.vertx.ext.web.RoutingContext;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;

@ApplicationScoped
public class ZugangRouteFilter {

    private static final String ZUGANGSWEG = TailnetIdentitaet.ZUGANGSWEG;
    private static final String NO_STORE = "no-store";
    private static final CharSequence WWW_AUTHENTICATE = HttpHeaders.createOptimized("WWW-Authenticate");
    private static final String LIVE = "/q/health/live";
    private static final String READY = "/q/health/ready";
    private static final String METRICS = "/q/metrics";
    private static final String OPENAPI = "/q/openapi";
    private static final String SWAGGER_UI = "/q/swagger-ui";
    private static final String VERWALTUNG = "/api/v1/verwaltung/zugang";
    private static final String KLASSIFIZIERUNG = "/api/v1/klassifizierung";
    public static final String ENTSCHEIDUNG = ZugangRouteFilter.class.getName() + ".entscheidung";
    private static final String ABWEISUNG_HANDLER = ZugangRouteFilter.class.getName() + ".abweisungHandler";
    private static final Pattern KLASSIFIZIERUNGS_PFAD = Pattern.compile(
            "^/api/v1/klassifizierung/(?:abholen|"
                    + "[0-9a-fA-F]{8}-(?:[0-9a-fA-F]{4}-){3}[0-9a-fA-F]{12}"
                    + "(?:/seiten/[0-9]+|/vorschlag)?)$");
    private static final Pattern KLASSIFIZIERUNGS_SEITE = Pattern.compile(
            "^/api/v1/klassifizierung/[0-9a-fA-F-]{36}/seiten/[0-9]+$");
    private static final Pattern KLASSIFIZIERUNGS_VORSCHLAG = Pattern.compile(
            "^/api/v1/klassifizierung/[0-9a-fA-F-]{36}/vorschlag$");
    private static final Pattern KLASSIFIZIERUNGS_FREIGABE = Pattern.compile(
            "^/api/v1/klassifizierung/[0-9a-fA-F-]{36}$");
    private static final Pattern KODIERTER_TRENNER = Pattern.compile("%(?:25)*(?:2f|5c)", Pattern.CASE_INSENSITIVE);
    private static final Pattern KODIERTER_PUNKT = Pattern.compile("%(?:25)*2e", Pattern.CASE_INSENSITIVE);
    private static final Pattern KODIERTER_SEGMENTPARAMETER = Pattern.compile("%(?:25)*3b", Pattern.CASE_INSENSITIVE);

    private final ZugangZustandCache zustand;
    private final TailnetWeg tailnetWeg;
    private final ZugangKennzahlen kennzahlen;

    public record Entscheidung(boolean klassifizierung, boolean tailnet, Pfadklasse pfadklasse) {
    }

    public ZugangRouteFilter(ZugangZustandCache zustand, TailnetWeg tailnetWeg, ZugangKennzahlen kennzahlen) {
        this.zustand = zustand;
        this.tailnetWeg = tailnetWeg;
        this.kennzahlen = kennzahlen;
    }

    void einrichten(@Observes Router router) {
        router.route().order(-350).handler(this::behandeln);
    }

    void behandeln(RoutingContext kontext) {
        HttpServerRequest anfrage = kontext.request();
        String pfad = kontext.normalizedPath();
        if (istZugangspfad(pfad)) {
            kontext.addHeadersEndHandler(ignoriert -> {
                anfrage.response().headers().set("Cache-Control", NO_STORE);
                anfrage.response().headers().remove("Set-Cookie");
            });
        }
        String rohPfad = rohPfad(anfrage.uri());
        boolean klassifizierung = klassifizierungspfad(pfad) || klassifizierungspfad(rohPfad);
        boolean tailnet = tailnetWeg.istTailnet(peer(anfrage), anfrage.headers().getAll(ZUGANGSWEG));
        kontext.put(ENTSCHEIDUNG, new Entscheidung(klassifizierung, tailnet, pfadklasse(pfad)));
        // Bei jedem Durchlauf neu: Nach einem Reroute gilt der neue Pfad, sonst entfiele dort die Grössengrenze
        kontext.put(ProblemFehlerRoute.WIRD_ABGEWIESEN, klassifizierung && !tailnet);
        if (klassifizierung) {
            if (!tailnet) {
                if (zustand.nurTailnet()) {
                    kennzahlen.verweigert();
                    kontext.response().setStatusCode(403).putHeader("Content-Type", "text/plain")
                            .putHeader("Cache-Control", NO_STORE).end("Forbidden");
                    return;
                }
                anfrage.headers().remove(ZUGANGSWEG);
                if (!Boolean.TRUE.equals(kontext.get(ABWEISUNG_HANDLER))) {
                    kontext.put(ABWEISUNG_HANDLER, true);
                    kontext.addHeadersEndHandler(ignoriert -> {
                        HttpServerResponse antwort = anfrage.response();
                        if (Boolean.TRUE.equals(kontext.get(ProblemFehlerRoute.WIRD_ABGEWIESEN))
                                && antwort.getStatusCode() == 401) {
                            kennzahlen.verweigert();
                            abweisungVereinheitlichen(antwort);
                        }
                    });
                }
            } else if (!pfad.equals(rohPfad) || !KLASSIFIZIERUNGS_PFAD.matcher(rohPfad).matches()) {
                ProblemAntwort problem = ProblemAntwort.fuer(Fehlercode.NICHT_GEFUNDEN);
                kontext.response().setStatusCode(problem.status())
                        .putHeader("Content-Type", ProblemAntwort.MEDIENTYP)
                        .putHeader("Cache-Control", NO_STORE).end(problem.json());
                return;
            }
            kontext.next();
            return;
        }
        if (istBetriebspfad(pfad, anfrage.uri())) {
            kontext.next();
            return;
        }
        if (!zustand.nurTailnet()) {
            kontext.next();
            return;
        }
        var einstellung = zustand.stand();
        String peer = peer(anfrage);
        if (tailnet) {
            kontext.next();
            return;
        }
        if (einstellung.map(s -> s.ausnahmeWebseiten()).orElse(false)
                && tailnetWeg.istVertrauenswuerdig(peer) && istWebseitenpfad(pfad, anfrage.uri())) {
            kontext.next();
            return;
        }
        kennzahlen.verweigert();
        kontext.response().setStatusCode(403).putHeader("Content-Type", "text/plain")
                .putHeader("Cache-Control", NO_STORE).end("Forbidden");
    }

    /**
     * Die 401 entsteht je nach Anfrage in der Anmeldung oder in Quarkus REST. Hier erhält sie in beiden Fällen dieselben
     * Kopfzeilen in derselben Reihenfolge, auch bei {@code HEAD}.
     */
    private static void abweisungVereinheitlichen(HttpServerResponse antwort) {
        if (antwort.getStatusCode() != 401) {
            return;
        }
        var kopf = antwort.headers();
        String verbindung = kopf.get(HttpHeaders.CONNECTION);
        String laenge = kopf.get(HttpHeaders.CONTENT_LENGTH);
        if (laenge == null) {
            laenge = Integer.toString(ProblemAntwort.fuer(Fehlercode.NICHT_ANGEMELDET).json()
                    .getBytes(StandardCharsets.UTF_8).length);
        }
        List.of(HttpHeaders.CONTENT_LENGTH, HttpHeaders.CONTENT_TYPE, WWW_AUTHENTICATE,
                HttpHeaders.CONNECTION).forEach(kopf::remove);
        kopf.set(HttpHeaders.CONTENT_LENGTH, laenge);
        kopf.set(HttpHeaders.CONTENT_TYPE, ProblemAntwort.MEDIENTYP);
        kopf.set(WWW_AUTHENTICATE, "Bearer");
        if (verbindung != null) {
            kopf.set(HttpHeaders.CONNECTION, verbindung);
        }
    }

    static Pfadklasse pfadklasse(String pfad) {
        int klassifizierungsPfad = pfad.indexOf("/klassifizierung");
        if (klassifizierungsPfad >= 0 && !pfad.startsWith(KLASSIFIZIERUNG)) {
            pfad = KLASSIFIZIERUNG + pfad.substring(klassifizierungsPfad + "/klassifizierung".length());
        }
        if (pfad.equals(KLASSIFIZIERUNG + "/abholen")) {
            return Pfadklasse.ABHOLEN;
        }
        if (KLASSIFIZIERUNGS_SEITE.matcher(pfad).matches()) {
            return Pfadklasse.SEITE;
        }
        if (KLASSIFIZIERUNGS_VORSCHLAG.matcher(pfad).matches()) {
            return Pfadklasse.VORSCHLAG;
        }
        if (KLASSIFIZIERUNGS_FREIGABE.matcher(pfad).matches()) {
            return Pfadklasse.FREIGEBEN;
        }
        return Pfadklasse.ANDERER_PFAD;
    }

    private static boolean istZugangspfad(String pfad) {
        return pfad.equals(VERWALTUNG) || pfad.equals(VERWALTUNG + "/");
    }

    private static boolean istBetriebspfad(String pfad, String uri) {
        if (enthaeltSegmentparameter(pfad, uri)) {
            return false;
        }
        return LIVE.equals(pfad) || READY.equals(pfad) || METRICS.equals(pfad) || OPENAPI.equals(pfad)
                || pfad.equals(SWAGGER_UI) || pfad.startsWith(SWAGGER_UI + "/");
    }

    private static boolean istWebseitenpfad(String pfad, String uri) {
        if (!unter(pfad, "/public") && !unter(pfad, "/api/v1/public")) {
            return false;
        }
        int queryIndex = uri.indexOf('?');
        String rohPfad = queryIndex < 0 ? uri : uri.substring(0, queryIndex);
        if (enthaeltSegmentparameter(pfad, uri) || KODIERTER_TRENNER.matcher(rohPfad).find()
                || Arrays.stream(rohPfad.split("/", -1))
                        .map(segment -> KODIERTER_PUNKT.matcher(segment).replaceAll("."))
                        .anyMatch(segment -> segment.equals(".") || segment.equals(".."))) {
            return false;
        }
        return unter(rohPfad, "/public") || unter(rohPfad, "/api/v1/public");
    }

    private static boolean enthaeltSegmentparameter(String pfad, String uri) {
        int queryIndex = uri.indexOf('?');
        String rohPfad = queryIndex < 0 ? uri : uri.substring(0, queryIndex);
        return pfad.indexOf(';') >= 0 || rohPfad.indexOf(';') >= 0
                || KODIERTER_SEGMENTPARAMETER.matcher(rohPfad).find();
    }

    private static boolean unter(String pfad, String praefix) {
        return pfad.equals(praefix) || pfad.startsWith(praefix + "/");
    }

    public static String rohPfad(String uri) {
        int queryIndex = uri.indexOf('?');
        return queryIndex < 0 ? uri : uri.substring(0, queryIndex);
    }

    public static boolean klassifizierungspfad(String pfad) {
        return unter(pfad, KLASSIFIZIERUNG) || pfad.startsWith(KLASSIFIZIERUNG + ";")
                || pfad.startsWith(KLASSIFIZIERUNG + "%");
    }

    static String peer(HttpServerRequest anfrage) {
        SocketAddress adresse = anfrage.connection().remoteAddress();
        return adresse == null ? null : adresse.hostAddress();
    }
}
