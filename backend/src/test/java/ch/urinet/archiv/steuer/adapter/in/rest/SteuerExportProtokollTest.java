package ch.urinet.archiv.steuer.adapter.in.rest;

import ch.urinet.archiv.protokoll.domain.ProtokollAktion;
import ch.urinet.archiv.protokoll.domain.ZugriffEintrag;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SteuerExportProtokollTest {
    @Test
    void ergebnisUndExportkennungWerdenOhneBeleginhalteProtokolliert() {
        var eintraege = new ArrayList<ZugriffEintrag>();
        var protokoll = new SteuerExportProtokoll(eintraege::add);
        UUID id = UUID.randomUUID();
        protokoll.schreiben(id, 2026, "test-sub", Optional.of("INHABER"), "FEHLGESCHLAGEN");
        assertThat(eintraege).singleElement().satisfies(e -> {
            assertThat(e.aktion()).isEqualTo(ProtokollAktion.EXPORTIEREN);
            assertThat(e.dokumentId()).contains(id);
            assertThat(e.benutzer()).contains("test-sub");
            assertThat(e.details().grund()).isEqualTo("steuerjahr=2026;ergebnis=FEHLGESCHLAGEN");
        });
    }

    @Test
    void protokollfehlerWirdNichtUnterdrueckt() {
        var protokoll = new SteuerExportProtokoll(e -> { throw new IllegalStateException("Protokollfehler"); });
        assertThatThrownBy(() -> protokoll.schreiben(UUID.randomUUID(), 2026, "test-sub",
                Optional.of("INHABER"), "GESTARTET")).isInstanceOf(IllegalStateException.class);
    }
}
