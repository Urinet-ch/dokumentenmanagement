package ch.urinet.archiv.gemeinsam.adapter.in.rest;

import ch.urinet.archiv.gemeinsam.domain.ZuVieleAnfragen;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.jboss.logging.Logger;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.EnumMap;
import java.util.Map;

/** Zählt jede Ablehnung je festem Grund und drosselt die zugehörigen Logmeldungen. */
@ApplicationScoped
public class AnfragelimitEreignisMelder {

    static final String METRIK = "archiv.anfragelimit.abgelehnt";
    static final Duration LOG_DROSSEL = Duration.ofMinutes(1);

    private static final Logger LOG = Logger.getLogger(AnfragelimitEreignisMelder.class);

    private final Map<ZuVieleAnfragen.Grund, Counter> zaehler = new EnumMap<>(ZuVieleAnfragen.Grund.class);
    private final Map<ZuVieleAnfragen.Grund, Instant> letzteMeldung = new EnumMap<>(ZuVieleAnfragen.Grund.class);
    private final Clock uhr;

    @Inject
    public AnfragelimitEreignisMelder(MeterRegistry registry) {
        this(registry, Clock.systemUTC());
    }

    AnfragelimitEreignisMelder(MeterRegistry registry, Clock uhr) {
        this.uhr = uhr;
        for (ZuVieleAnfragen.Grund grund : ZuVieleAnfragen.Grund.values()) {
            zaehler.put(grund, Counter.builder(METRIK).tag("grund", grund.name()).register(registry));
        }
    }

    public void abgelehnt(ZuVieleAnfragen.Grund grund) {
        zaehler.get(grund).increment();
        synchronized (letzteMeldung) {
            Instant jetzt = uhr.instant();
            Instant letzte = letzteMeldung.get(grund);
            if (letzte == null || !letzte.plus(LOG_DROSSEL).isAfter(jetzt)) {
                letzteMeldung.put(grund, jetzt);
                LOG.warnf("Anfrage wegen Anfragelimit abgelehnt: grund=%s", grund);
            }
        }
    }
}
