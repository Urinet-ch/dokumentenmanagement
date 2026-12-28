package ch.urinet.archiv.verarbeitung.adapter.out.kennzahlen;

import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.verarbeitung.application.KlassifizierungGrenzeKennzahl;
import ch.urinet.archiv.verarbeitung.application.KlassifizierungPort.Grenze;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.enterprise.context.ApplicationScoped;

/** Zählt erreichte Grenzen ohne Dokument- oder Tokenwerte als Kennzahl-Tags. */
@ApplicationScoped
public class MicrometerKlassifizierungGrenzeKennzahl implements KlassifizierungGrenzeKennzahl {

    static final String METRIK = "archiv.klassifizierung.grenze.erreicht";

    private final MeterRegistry registry;

    public MicrometerKlassifizierungGrenzeKennzahl(MeterRegistry registry) {
        this.registry = registry;
    }

    @Override
    public void erreicht(MandantCode mandant, Grenze grenze) {
        Counter.builder(METRIK)
                .tag("mandant", mandant.wert())
                .tag("grund", grenze.name())
                .register(registry)
                .increment();
    }
}
