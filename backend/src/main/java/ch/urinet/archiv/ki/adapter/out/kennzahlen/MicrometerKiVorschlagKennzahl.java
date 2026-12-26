package ch.urinet.archiv.ki.adapter.out.kennzahlen;

import ch.urinet.archiv.ki.application.KiVorschlagKennzahlPort;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.enterprise.context.ApplicationScoped;

@ApplicationScoped
public class MicrometerKiVorschlagKennzahl implements KiVorschlagKennzahlPort {

    static final String METRIK = "archiv.ki.vorschlag.unvollstaendig";

    private final Counter counter;

    public MicrometerKiVorschlagKennzahl(MeterRegistry registry) {
        counter = Counter.builder(METRIK).register(registry);
    }

    @Override
    public void unvollstaendig() {
        counter.increment();
    }
}
