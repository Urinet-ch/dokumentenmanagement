package ch.urinet.archiv.sicherheit.adapter.out.kennzahlen;

import ch.urinet.archiv.sicherheit.application.ZugangKennzahlen;
import ch.urinet.archiv.sicherheit.application.ZugangZustandCache;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.quarkus.runtime.Startup;
import jakarta.enterprise.context.ApplicationScoped;

@ApplicationScoped
@Startup
public class MicrometerZugangKennzahlen implements ZugangKennzahlen {

    static final String VERWEIGERT = "archiv.zugang.verweigert";
    static final String ZUSTAND = "archiv.zugang.zustand";
    static final String GRUND = "NUR_TAILNET";

    private final Counter verweigert;

    public MicrometerZugangKennzahlen(MeterRegistry registry, ZugangZustandCache zustand) {
        verweigert = Counter.builder(VERWEIGERT).tag("grund", GRUND).register(registry);
        Gauge.builder(ZUSTAND, zustand, cache -> cache.nurTailnet() ? 1 : 0)
                .strongReference(true).register(registry);
    }

    @Override
    public void verweigert() {
        verweigert.increment();
    }
}
