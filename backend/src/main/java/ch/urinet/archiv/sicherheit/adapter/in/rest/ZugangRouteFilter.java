package ch.urinet.archiv.sicherheit.adapter.in.rest;

import ch.urinet.archiv.gemeinsam.adapter.in.rest.ProblemAntwort;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.sicherheit.application.TailnetIdentitaet;
import ch.urinet.archiv.sicherheit.application.TailnetWeg;
import ch.urinet.archiv.sicherheit.application.ZugangKennzahlen;
import ch.urinet.archiv.sicherheit.application.ZugangZustandCache;
import io.vertx.core.http.HttpServerRequest;
import io.vertx.core.net.SocketAddress;
import io.vertx.ext.web.Router;
import io.vertx.ext.web.RoutingContext;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import org.jboss.logging.Logger;

import java.util.Arrays;
import java.util.regex.Pattern;

@ApplicationScoped
public class ZugangRouteFilter {

    private static final Logger LOG = Logger.getLogger(ZugangRouteFilter.class);
    private static final String ZUGANGSWEG = TailnetIdentitaet.ZUGANGSWEG;
    private static final String NO_STORE = "no-store";
    private static final String LIVE = "/q/health/live";
    private static final String READY = "/q/health/ready";
    private static final String METRICS = "/q/metrics";
    private static final String OPENAPI = "/q/openapi";
    private static final String SWAGGER_UI = "/q/swagger-ui";
    private static final String VERWALTUNG = "/api/v1/verwaltung/zugang";
    private static final String KLASSIFIZIERUNG = "/api/v1/klassifizierung";
    private static final Pattern KLASSIFIZIERUNGS_PFAD = Pattern.compile(
            "^/api/v1/klassifizierung/(?:abholen|"
                    + "[0-9a-fA-F]{8}-(?:[0-9a-fA-F]{4}-){3}[0-9a-fA-F]{12}"
                    + "(?:/seiten/[0-9]+|/vorschlag)?)$");
    private static final Pattern KODIERTER_TRENNER = Pattern.compile("%(?:25)*(?:2f|5c)", Pattern.CASE_INSENSITIVE);
    private static final Pattern KODIERTER_PUNKT = Pattern.compile("%(?:25)*2e", Pattern.CASE_INSENSITIVE);
    private static final Pattern KODIERTER_SEGMENTPARAMETER = Pattern.compile("%(?:25)*3b", Pattern.CASE_INSENSITIVE);

    private final ZugangZustandCache zustand;
    private final TailnetWeg tailnetWeg;
    private final ZugangKennzahlen kennzahlen;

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
        if (klassifizierungspfad(pfad) || klassifizierungspfad(rohPfad)) {
            boolean tailnet = tailnetWeg.istTailnet(peer(anfrage), anfrage.headers().getAll(ZUGANGSWEG));
            if (!tailnet) {
                kennzahlen.verweigert();
                verweigerungProtokollieren("KLASSIFIZIERUNG", "TAILNET");
                verweigernOhneAnmeldung(kontext);
                return;
            }
            if (pfad.equals(rohPfad) && KLASSIFIZIERUNGS_PFAD.matcher(rohPfad).matches()) {
                kontext.next();
                return;
            }
            verweigerungProtokollieren("KLASSIFIZIERUNG", "PFAD");
            ProblemAntwort problem = ProblemAntwort.fuer(Fehlercode.NICHT_GEFUNDEN);
            kontext.response().setStatusCode(problem.status())
                    .putHeader("Content-Type", ProblemAntwort.MEDIENTYP)
                    .putHeader("Cache-Control", NO_STORE).end(problem.json());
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
        if (tailnetWeg.istTailnet(peer, anfrage.headers().getAll(ZUGANGSWEG))) {
            kontext.next();
            return;
        }
        if (einstellung.map(s -> s.ausnahmeWebseiten()).orElse(false)
                && tailnetWeg.istVertrauenswuerdig(peer) && istWebseitenpfad(pfad, anfrage.uri())) {
            kontext.next();
            return;
        }
        kennzahlen.verweigert();
        verweigerungProtokollieren("ANWENDUNG", "TAILNET");
        kontext.response().setStatusCode(403).putHeader("Content-Type", "text/plain")
                .putHeader("Cache-Control", NO_STORE).end("Forbidden");
    }

    private static void verweigerungProtokollieren(String bereich, String grund) {
        LOG.warnf("Zugang verweigert: ereignis=ZUGANG_VERWEIGERT, bereich=%s, grund=%s", bereich, grund);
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

    private static String rohPfad(String uri) {
        int queryIndex = uri.indexOf('?');
        return queryIndex < 0 ? uri : uri.substring(0, queryIndex);
    }

    private static boolean klassifizierungspfad(String pfad) {
        return unter(pfad, KLASSIFIZIERUNG) || pfad.startsWith(KLASSIFIZIERUNG + ";")
                || pfad.startsWith(KLASSIFIZIERUNG + "%");
    }

    private static void verweigernOhneAnmeldung(RoutingContext kontext) {
        ProblemAntwort problem = ProblemAntwort.fuer(Fehlercode.NICHT_ANGEMELDET);
        kontext.response().setStatusCode(problem.status())
                .putHeader("Content-Type", ProblemAntwort.MEDIENTYP)
                .putHeader("WWW-Authenticate", "Bearer")
                .putHeader("Cache-Control", NO_STORE).end(problem.json());
    }

    private static String peer(HttpServerRequest anfrage) {
        SocketAddress adresse = anfrage.connection().remoteAddress();
        return adresse == null ? null : adresse.hostAddress();
    }
}
