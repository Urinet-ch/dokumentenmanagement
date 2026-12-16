package ch.urinet.archiv.gemeinsam.adapter.in.rest;

import io.vertx.core.http.HttpClosedException;
import io.vertx.ext.web.Router;
import io.vertx.ext.web.RoutingContext;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import org.jboss.logging.Logger;

import java.nio.channels.ClosedChannelException;

@ApplicationScoped
public class VerbindungsendeRoute {

    private static final Logger LOG = Logger.getLogger(VerbindungsendeRoute.class);

    void einrichten(@Observes Router router) {
        // Vor dem Standard-Handler, damit dieser weiterhin alle übrigen Fehler behandelt.
        router.route().order(Integer.MAX_VALUE - 1).failureHandler(this::behandeln);
    }

    void behandeln(RoutingContext kontext) {
        Throwable fehler = kontext.failure();
        if (fehler instanceof HttpClosedException || fehler instanceof ClosedChannelException
                || kontext.response().closed()) {
            LOG.infof("%s %s: Verbindung vorzeitig geschlossen (%s)",
                    kontext.request().method(), kontext.request().path(),
                    fehler == null ? "keine Ausnahme" : fehler.getClass().getName());
            return;
        }
        kontext.next();
    }
}
