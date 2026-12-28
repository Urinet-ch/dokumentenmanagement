package ch.urinet.archiv.ki.adapter.out.kennzahlen;

import ch.urinet.archiv.ki.application.oeffentlich.OeffentlicheGrenzen;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.quarkus.runtime.Startup;
import jakarta.enterprise.context.ApplicationScoped;

/** Lage der Plätze je Mandant im öffentlichen Chat ({@link OeffentlicheGrenzen.Lage}) ohne Tags. */
@ApplicationScoped
@Startup
public class MicrometerOeffentlicheChatPlaetze {

    static final String NAME = "archiv.oeffentlicher_chat.plaetze_lage";

    public MicrometerOeffentlicheChatPlaetze(MeterRegistry registry, OeffentlicheGrenzen grenzen) {
        Gauge.builder(NAME, grenzen, g -> g.lage().ordinal()).strongReference(true).register(registry);
    }
}
