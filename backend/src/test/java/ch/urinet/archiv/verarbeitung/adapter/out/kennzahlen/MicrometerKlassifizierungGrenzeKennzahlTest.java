package ch.urinet.archiv.verarbeitung.adapter.out.kennzahlen;

import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.verarbeitung.application.KlassifizierungPort.Grenze;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class MicrometerKlassifizierungGrenzeKennzahlTest {

    @Test
    void zaehlerEnthaeltNurMandantUndGrenzgrund() {
        var registry = new SimpleMeterRegistry();
        var kennzahl = new MicrometerKlassifizierungGrenzeKennzahl(registry);

        kennzahl.erreicht(new MandantCode("urinet"), Grenze.SPERRGRENZE);

        var counter = registry.get(MicrometerKlassifizierungGrenzeKennzahl.METRIK)
                .tag("mandant", "urinet")
                .tag("grund", "SPERRGRENZE")
                .counter();
        assertThat(counter.count()).isEqualTo(1);
        assertThat(counter.getId().getTags()).extracting("key")
                .containsExactlyInAnyOrder("mandant", "grund");
    }
}
