package ch.urinet.archiv.protokoll.adapter.out.kennzahlen;

import ch.urinet.archiv.gemeinsam.domain.Ursachen;
import ch.urinet.archiv.protokoll.application.ProtokollFehlerMelder;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.quarkus.runtime.Startup;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.jboss.logging.Logger;

import java.util.Optional;
import java.util.UUID;

/** Zählt fehlgeschlagene Zugriffsprotokolleinträge und schreibt eine korrelierbare Diagnose. */
@ApplicationScoped
@Startup
public class MicrometerProtokollFehlerMelder implements ProtokollFehlerMelder {

    static final String METRIK = "archiv.verweigerung.nicht.protokolliert";

    private static final Logger LOG = Logger.getLogger(MicrometerProtokollFehlerMelder.class);

    private final Counter zaehler;

    @Inject
    public MicrometerProtokollFehlerMelder(MeterRegistry registry) {
        zaehler = Counter.builder(METRIK).register(registry);
    }

    @Override
    public void nichtProtokolliert(UUID fehlerId, Optional<String> benutzerId, Optional<UUID> dokumentId,
                                   Optional<String> aktion, RuntimeException ursache) {
        zaehler.increment();
        LOG.errorf("Verweigerung nicht protokolliert: fehlerId=%s benutzer=%s dokument=%s aktion=%s ursache=%s",
                fehlerId, benutzerId.orElse("-"), dokumentId.map(UUID::toString).orElse("-"),
                aktion.orElse("-"), Ursachen.kette(ursache));
    }
}
