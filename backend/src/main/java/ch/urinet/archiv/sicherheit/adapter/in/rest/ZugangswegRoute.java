package ch.urinet.archiv.sicherheit.adapter.in.rest;

import ch.urinet.archiv.sicherheit.application.QuellAdresse;
import io.quarkus.runtime.LaunchMode;
import io.quarkus.runtime.StartupEvent;
import io.vertx.core.net.SocketAddress;
import io.vertx.ext.web.Router;
import io.vertx.ext.web.RoutingContext;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

import java.util.Optional;

@ApplicationScoped
public class ZugangswegRoute {

    private static final Logger LOG = Logger.getLogger(ZugangswegRoute.class);

    private final QuellAdresse proxies;

    @Inject
    public ZugangswegRoute(
            @ConfigProperty(name = "archiv.lese-token.vertrauenswuerdige-proxies") Optional<String> netze) {
        this.proxies = new QuellAdresse(netze);
    }

    /** Leere Liste: fail-closed (Lese-Tokens erhalten auch über das Tailnet 401), aber sichtbar machen (SR-B16-03). */
    void beimStart(@Observes StartupEvent ereignis) {
        if (sperrtImmer() && LaunchMode.current() == LaunchMode.NORMAL) {
            LOG.warn("archiv.lese-token.vertrauenswuerdige-proxies ist leer: X-Archiv-Zugangsweg wird nie übernommen, "
                    + "Lese-Tokens erhalten auch über das Tailnet 401");
        }
    }

    boolean sperrtImmer() {
        return proxies.ohneNetze();
    }

    void einrichten(@Observes Router router) {
        router.route().order(-390).handler(this::behandeln);
    }

    void behandeln(RoutingContext kontext) {
        SocketAddress peer = kontext.request().connection().remoteAddress();
        if (!proxies.vertrauenswuerdig(peer == null ? null : peer.hostAddress())) {
            kontext.request().headers().remove(ZugangFilter.ZUGANGSWEG_HEADER);
        }
        kontext.next();
    }
}
