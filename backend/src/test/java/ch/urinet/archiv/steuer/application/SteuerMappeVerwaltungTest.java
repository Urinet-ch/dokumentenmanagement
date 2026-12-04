package ch.urinet.archiv.steuer.application;

import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SteuerMappeVerwaltungTest {
    @Test
    void jedeOperationPrueftDenKanonischenSichtfilterVorDemZugriff() {
        AtomicInteger aufrufe = new AtomicInteger();
        SteuerSichtfilter filter = jahr -> {
            assertThat(jahr).isEqualTo(2026);
            aufrufe.incrementAndGet();
            throw new FachFehler(Fehlercode.NICHT_ERLAUBT);
        };
        SteuerMappeVerwaltung verwaltung = new SteuerMappeVerwaltung(null, filter, null, null, Clock.systemUTC());
        Benutzer benutzer = new Benutzer("synthetisch", Rolle.INHABER);
        UUID id = UUID.randomUUID();

        assertThatThrownBy(() -> verwaltung.anfordern(benutzer, 2026)).isInstanceOf(FachFehler.class);
        assertThatThrownBy(() -> verwaltung.status(benutzer, 2026, id)).isInstanceOf(FachFehler.class);
        assertThatThrownBy(() -> verwaltung.download(benutzer, 2026, id)).isInstanceOf(FachFehler.class);
        assertThat(aufrufe).hasValue(3);
    }
}
