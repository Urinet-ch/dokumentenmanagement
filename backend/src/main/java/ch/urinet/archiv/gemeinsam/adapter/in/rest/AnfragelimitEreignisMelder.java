package ch.urinet.archiv.gemeinsam.adapter.in.rest;

import ch.urinet.archiv.gemeinsam.domain.ZuVieleAnfragen;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.quarkus.runtime.Startup;
import io.vertx.ext.web.RoutingContext;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.jboss.logging.Logger;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

/** Zählt jede Ablehnung je festem Grund und drosselt die zugehörigen Logmeldungen. */
@ApplicationScoped
@Startup
public class AnfragelimitEreignisMelder {

    static final String METRIK = "archiv.anfragelimit.abgelehnt";
    static final Duration LOG_DROSSEL = Duration.ofMinutes(1);
    private static final String GEZAEHLT = AnfragelimitEreignisMelder.class.getName() + ".gezaehlt";

    private static final Logger LOG = Logger.getLogger(AnfragelimitEreignisMelder.class);

    static final String UEBERLASTET = "UEBERLASTET";
    static final String PLATZMANGEL = "PLATZMANGEL";
    static final String BUDGET = "BUDGET";
    private final Map<String, Counter> zaehler = new HashMap<>();
    private final Map<String, Instant> letzteMeldung = new HashMap<>();
    private final Clock uhr;

    @Inject
    public AnfragelimitEreignisMelder(MeterRegistry registry) {
        this(registry, Clock.systemUTC());
    }

    AnfragelimitEreignisMelder(MeterRegistry registry, Clock uhr) {
        this.uhr = uhr;
        for (ZuVieleAnfragen.Grund grund : ZuVieleAnfragen.Grund.values()) {
            registrieren(registry, grund.name());
        }
        registrieren(registry, UEBERLASTET);
        registrieren(registry, PLATZMANGEL);
        registrieren(registry, BUDGET);
    }

    private void registrieren(MeterRegistry registry, String grund) {
        zaehler.put(grund, Counter.builder(METRIK).tag("grund", grund).register(registry));
    }

    public void abgelehnt(ZuVieleAnfragen.Grund grund) {
        abgelehnt(grund, null);
    }

    void abgelehnt(ZuVieleAnfragen.Grund grund, RoutingContext kontext) {
        abgelehnt(grund.name(), kontext);
    }

    void ueberlastet(RoutingContext kontext) {
        abgelehnt(UEBERLASTET, kontext);
    }

    void platzmangel(RoutingContext kontext) {
        abgelehnt(PLATZMANGEL, kontext);
    }

    void budget(RoutingContext kontext) {
        abgelehnt(BUDGET, kontext);
    }

    private void abgelehnt(String grund, RoutingContext kontext) {
        if (kontext != null) {
            synchronized (kontext) {
                if (Boolean.TRUE.equals(kontext.get(GEZAEHLT))) {
                    return;
                }
                kontext.put(GEZAEHLT, true);
            }
        }
        zaehler.get(grund).increment();
        synchronized (letzteMeldung) {
            Instant jetzt = uhr.instant();
            Instant letzte = letzteMeldung.get(grund);
            if (letzte == null || !letzte.plus(LOG_DROSSEL).isAfter(jetzt)) {
                letzteMeldung.put(grund, jetzt);
                LOG.warnf("Anfrage abgelehnt: grund=%s", grund);
            }
        }
    }
}
