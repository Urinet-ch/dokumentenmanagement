package ch.urinet.archiv.integration.adapter.in.rest.webseite;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.quarkus.runtime.Startup;
import jakarta.enterprise.context.ApplicationScoped;

import java.util.concurrent.atomic.AtomicBoolean;

/** Zählt fehlgeschlagene oder abgebrochene öffentliche Chat-Streams ohne Tags oder Nutzdaten; beim Start mit 0 angelegt. */
@ApplicationScoped
@Startup
public class OeffentlicheFragenKennzahl {

    private final Counter zaehler;

    public OeffentlicheFragenKennzahl(MeterRegistry registry) {
        zaehler = Counter.builder("archiv.oeffentliche.fragen.abgebrochen_oder_gescheitert").register(registry);
    }

    public Messung neueFrage() {
        return new Messung(zaehler);
    }

    public static final class Messung {
        private final Counter zaehler;
        private final AtomicBoolean erfasst = new AtomicBoolean();

        private Messung(Counter zaehler) {
            this.zaehler = zaehler;
        }

        public void gescheitert() {
            erfassen();
        }

        public void abgebrochen() {
            erfassen();
        }

        private void erfassen() {
            if (erfasst.compareAndSet(false, true)) {
                zaehler.increment();
            }
        }
    }
}
