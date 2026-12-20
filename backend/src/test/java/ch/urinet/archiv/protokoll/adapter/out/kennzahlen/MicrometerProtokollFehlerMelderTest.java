package ch.urinet.archiv.protokoll.adapter.out.kennzahlen;

import ch.urinet.archiv.gemeinsam.LogMitschnitt;
import ch.urinet.archiv.sicherheit.domain.Aktion;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("spec-01")
@Tag("req-10.7")
class MicrometerProtokollFehlerMelderTest {

    @Test
    void zaehltUndProtokolliertNurKorrelationsdaten() {
        var registry = new SimpleMeterRegistry();
        var melder = new MicrometerProtokollFehlerMelder(registry);
        UUID fehlerId = UUID.randomUUID();
        UUID dokumentId = UUID.randomUUID();

        try (LogMitschnitt log = LogMitschnitt.starten()) {
            melder.nichtProtokolliert(fehlerId, Optional.of("synthetic-sub"), Optional.of(dokumentId),
                    Optional.of(Aktion.A2.name()), new IllegalStateException("synthetic message"));
            String meldungen = log.eintraege().stream()
                    .filter(eintrag -> eintrag.getLoggerName().equals(MicrometerProtokollFehlerMelder.class.getName()))
                    .map(log::nachricht).reduce("", (links, rechts) -> links + rechts);

            assertThat(meldungen).contains(fehlerId.toString(), "synthetic-sub", dokumentId.toString(), "aktion=A2")
                    .doesNotContain("synthetic message");
        }

        var zaehler = registry.get(MicrometerProtokollFehlerMelder.METRIK).counter();
        assertThat(zaehler.count()).isEqualTo(1);
        assertThat(zaehler.getId().getTags()).isEmpty();
    }
}
