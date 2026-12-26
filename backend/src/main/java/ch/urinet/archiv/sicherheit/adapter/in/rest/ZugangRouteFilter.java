package ch.urinet.archiv.sicherheit.adapter.in.rest;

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

@ApplicationScoped
public class ZugangRouteFilter {

    private static final String ZUGANGSWEG = TailnetIdentitaet.ZUGANGSWEG;
    private static final String NO_STORE = "no-store";
    private static final String CONTENT_TYPE = "text/plain";
    private static final String ANTWORT = "Forbidden";
    private static final String LIVE = "/q/health/live";
    private static final String READY = "/q/health/ready";
    private static final String METRICS = "/q/metrics";
    private static final String OPENAPI = "/q/openapi";
    private static final String SWAGGER_UI = "/q/swagger-ui";
    private static final String VERWALTUNG = "/api/v1/verwaltung/zugang";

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
        if (istBetriebspfad(pfad)) {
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
                && tailnetWeg.istVertrauenswuerdig(peer) && istWebseitenpfad(pfad)) {
            kontext.next();
            return;
        }
        kennzahlen.verweigert();
        kontext.response().setStatusCode(403).putHeader("Content-Type", CONTENT_TYPE)
                .putHeader("Cache-Control", NO_STORE).end(ANTWORT);
    }

    private static boolean istZugangspfad(String pfad) {
        return pfad.equals(VERWALTUNG) || pfad.equals(VERWALTUNG + "/");
    }

    private static boolean istBetriebspfad(String pfad) {
        return LIVE.equals(pfad) || READY.equals(pfad) || METRICS.equals(pfad) || OPENAPI.equals(pfad)
                || pfad.equals(SWAGGER_UI) || pfad.startsWith(SWAGGER_UI + "/");
    }

    private static boolean istWebseitenpfad(String pfad) {
        return unter(pfad, "/public") || unter(pfad, "/api/v1/public");
    }

    private static boolean unter(String pfad, String praefix) {
        return pfad.equals(praefix) || pfad.startsWith(praefix + "/");
    }

    private static String peer(HttpServerRequest anfrage) {
        SocketAddress adresse = anfrage.connection().remoteAddress();
        return adresse == null ? null : adresse.hostAddress();
    }
}
