package ch.urinet.archiv.verarbeitung.adapter.in.start;

import io.quarkus.runtime.StartupEvent;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.time.Duration;

@ApplicationScoped
public class KiRenderPruefung {

    void beimStart(@Observes StartupEvent ereignis,
                   @ConfigProperty(name = "archiv.ki.render-seiten-max") int seitenMax,
                   @ConfigProperty(name = "archiv.ki.render-pixel-max") long pixelMax,
                   @ConfigProperty(name = "archiv.ki.render-zeitgrenze") Duration zeitgrenze) {
        pruefe(seitenMax, pixelMax, zeitgrenze);
    }

    static void pruefe(int seitenMax, long pixelMax, Duration zeitgrenze) {
        if (seitenMax < 1) {
            throw new IllegalStateException("archiv.ki.render-seiten-max muss grösser als 0 sein");
        }
        if (pixelMax < 1) {
            throw new IllegalStateException("archiv.ki.render-pixel-max muss grösser als 0 sein");
        }
        if (zeitgrenze.isNegative() || zeitgrenze.isZero()) {
            throw new IllegalStateException("archiv.ki.render-zeitgrenze muss grösser als 0 sein");
        }
    }
}
