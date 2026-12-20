package ch.urinet.archiv.sicherheit.adapter.out.kennzahlen;

import ch.urinet.archiv.protokoll.domain.IpAdresse;
import ch.urinet.archiv.sicherheit.application.UnbekannteSchluesselIdMeldung;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.quarkus.runtime.Startup;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.jboss.logging.Logger;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

/** Zählt fehlgeschlagene Prüfungen unbekannter IDs ohne ID-Tag. */
@ApplicationScoped
@Startup
public class MicrometerUnbekannteSchluesselIdMeldung implements UnbekannteSchluesselIdMeldung {

    static final String METRIK = "archiv.schluessel.pruefung.unbekannt";
    static final Duration LOG_DROSSEL = Duration.ofMinutes(1);

    private static final Logger LOG = Logger.getLogger(MicrometerUnbekannteSchluesselIdMeldung.class);

    private final Counter zaehler;
    private final Clock uhr;
    private Instant letzteMeldung;

    @Inject
    public MicrometerUnbekannteSchluesselIdMeldung(MeterRegistry registry) {
        this(registry, Clock.systemUTC());
    }

    MicrometerUnbekannteSchluesselIdMeldung(MeterRegistry registry, Clock uhr) {
        zaehler = Counter.builder(METRIK).register(registry);
        this.uhr = uhr;
    }

    @Override
    public void abgelehnt(Optional<String> quelle) {
        zaehler.increment();
        String quellpraefix = quelle.flatMap(IpAdresse::aus).map(IpAdresse::gekuerzt).map(IpAdresse::text)
                .orElse("-");
        synchronized (this) {
            Instant jetzt = uhr.instant();
            if (letzteMeldung == null || !letzteMeldung.plus(LOG_DROSSEL).isAfter(jetzt)) {
                letzteMeldung = jetzt;
                LOG.warnf("Unbekannte Schlüssel-ID abgelehnt: quelle=%s", quellpraefix);
            }
        }
    }
}
