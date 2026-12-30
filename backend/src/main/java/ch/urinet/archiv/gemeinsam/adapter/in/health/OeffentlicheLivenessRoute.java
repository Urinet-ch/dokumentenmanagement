package ch.urinet.archiv.gemeinsam.adapter.in.health;

import ch.urinet.archiv.gemeinsam.domain.Ursachen;
import io.smallrye.health.SmallRyeHealthReporter;
import io.vertx.ext.web.Router;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

@ApplicationScoped
public class OeffentlicheLivenessRoute {

    private static final Logger LOG = Logger.getLogger(OeffentlicheLivenessRoute.class);
    private final SmallRyeHealthReporter reporter;
    private final boolean managementAktiv;

    public OeffentlicheLivenessRoute(SmallRyeHealthReporter reporter,
                                    @ConfigProperty(name = "quarkus.management.enabled", defaultValue = "false")
                                    boolean managementAktiv) {
        this.reporter = reporter;
        this.managementAktiv = managementAktiv;
    }

    void einrichten(@Observes Router router) {
        if (managementAktiv) {
            router.get("/q/health/live").handler(kontext ->
                    reporter.getLivenessAsync().subscribe().with(health -> {
                        boolean bereit = !health.isDown();
                        kontext.response().setStatusCode(bereit ? 200 : 503)
                                .putHeader("Content-Type", "application/json")
                                .end("{\"status\":\"" + (bereit ? "UP" : "DOWN") + "\",\"checks\":[]}");
                    }, fehler -> {
                        protokolliereFehler(fehler);
                        kontext.response().setStatusCode(503).putHeader("Content-Type", "application/json")
                                .end("{\"status\":\"DOWN\",\"checks\":[]}");
                    }));
        }
    }

    static void protokolliereFehler(Throwable fehler) {
        LOG.errorf("Liveness-Prüfung fehlgeschlagen: ursache=%s", Ursachen.kette(fehler));
    }
}
