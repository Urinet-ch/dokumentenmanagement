package ch.urinet.archiv.ki.adapter.out.kennzahlen;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class MicrometerKiVorschlagKennzahlTest {

    @Test
    void zaehltUnvollstaendigeVorschlaege() {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        MicrometerKiVorschlagKennzahl kennzahl = new MicrometerKiVorschlagKennzahl(registry);

        kennzahl.unvollstaendig();

        assertThat(registry.counter(MicrometerKiVorschlagKennzahl.METRIK).count()).isEqualTo(1);
    }
}
