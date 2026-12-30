package ch.urinet.archiv.sicherheit.adapter.out.kennzahlen;

import ch.urinet.archiv.sicherheit.application.ZugangEinstellungPort;
import ch.urinet.archiv.sicherheit.application.ZugangEinstellungPort.Aenderung;
import ch.urinet.archiv.sicherheit.application.ZugangZustandCache;
import ch.urinet.archiv.sicherheit.domain.ZugangEinstellung;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class MicrometerZugangKennzahlenTest {

    @Test
    @Tag("spec-16")
    @Tag("req-9.1")
    void zaehltNurDenFestgelegtenSperrgrundUndMeldetDenZustand() {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        ZugangEinstellungPort port = new ZugangEinstellungPort() {
            @Override
            public ZugangEinstellung lesen() {
                return new ZugangEinstellung(1, true, false, Optional.empty(), Instant.EPOCH);
            }

            @Override
            public Aenderung aendern(int erwarteteVersion, boolean nurTailnet, boolean ausnahmeWebseiten,
                                     String benutzer) {
                throw new UnsupportedOperationException();
            }
        };
        ZugangZustandCache cache = new ZugangZustandCache(port);
        cache.veroeffentlichen(port.lesen());
        MicrometerZugangKennzahlen kennzahlen = new MicrometerZugangKennzahlen(registry, cache);

        kennzahlen.verweigert();
        var verweigerungen = registry.get(MicrometerZugangKennzahlen.VERWEIGERT).counter();
        assertThat(verweigerungen.getId().getTags())
                .containsExactly(io.micrometer.core.instrument.Tag.of("grund", "NUR_TAILNET"));
        assertThat(verweigerungen.count()).isEqualTo(1);
        assertThat(registry.get(MicrometerZugangKennzahlen.ZUSTAND).gauge().value()).isEqualTo(1);

        cache.veroeffentlichen(new ZugangEinstellung(2, false, true, Optional.empty(), Instant.EPOCH));
        assertThat(registry.get(MicrometerZugangKennzahlen.ZUSTAND).gauge().value()).isZero();
    }

    @Test
    @Tag("spec-16")
    @Tag("req-10.2")
    void notausHebtDenGespeichertenSchalterAufUndMussExplizitSein() {
        ZugangEinstellungPort port = new ZugangEinstellungPort() {
            @Override
            public ZugangEinstellung lesen() {
                return new ZugangEinstellung(1, true, false, Optional.empty(), Instant.EPOCH);
            }

            @Override
            public Aenderung aendern(int erwarteteVersion, boolean nurTailnet, boolean ausnahmeWebseiten,
                                     String benutzer) {
                throw new UnsupportedOperationException();
            }
        };
        ZugangZustandCache normal = new ZugangZustandCache(port, false);
        ZugangZustandCache notaus = new ZugangZustandCache(port, true);
        normal.abgleichen();
        notaus.abgleichen();

        assertThat(normal.nurTailnet()).isTrue();
        assertThat(notaus.nurTailnet()).isFalse();
        assertThat(notaus.notausAktiv()).isTrue();
    }
}
