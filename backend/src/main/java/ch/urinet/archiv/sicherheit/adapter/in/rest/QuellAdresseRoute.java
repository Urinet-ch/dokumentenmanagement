package ch.urinet.archiv.sicherheit.adapter.in.rest;

import ch.urinet.archiv.sicherheit.application.QuellAdresse;
import io.vertx.core.http.HttpServerRequest;
import io.vertx.core.net.SocketAddress;
import io.vertx.ext.web.Router;
import io.vertx.ext.web.RoutingContext;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;

import java.util.Optional;

/** Ersetzt den eingehenden X-Real-Ip-Wert vor Authentisierung und Protokollierung durch die geprüfte Quelladresse. */
@ApplicationScoped
public class QuellAdresseRoute {

    static final String REAL_IP = "X-Real-Ip";

    private final QuellAdresse quellAdresse;

    public QuellAdresseRoute(QuellAdresse quellAdresse) {
        this.quellAdresse = quellAdresse;
    }

    void einrichten(@Observes Router router) {
        router.route().order(-390).handler(this::behandeln);
    }

    void behandeln(RoutingContext kontext) {
        HttpServerRequest anfrage = kontext.request();
        SocketAddress peer = anfrage.remoteAddress();
        Optional<String> quelle = quellAdresse.aufloesen(peer == null ? null : peer.hostAddress(),
                anfrage.getHeader(REAL_IP));
        if (quelle.isPresent()) {
            anfrage.headers().set(REAL_IP, quelle.get());
        } else {
            anfrage.headers().remove(REAL_IP);
        }
        kontext.next();
    }
}
