package ch.urinet.archiv.steuer.application;

import ch.urinet.archiv.protokoll.InMemoryZugriffProtokoll;
import ch.urinet.archiv.protokoll.domain.ProtokollAktion;
import ch.urinet.archiv.protokoll.domain.ZugriffEintrag;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SteuerMappeProtokollTest {
    @Test
    void schreibtJedeTatsaechlicheQuelleUndKennzeichnetDieMappe() {
        List<ZugriffEintrag> eintraege = new ArrayList<>();
        SteuerMappeProtokoll protokoll = new SteuerMappeProtokoll(new InMemoryZugriffProtokoll(eintraege::add));
        Benutzer benutzer = new Benutzer("synthetisch", Rolle.INHABER);
        UUID mappe = UUID.randomUUID();
        UUID dokument = UUID.randomUUID();
        UUID markierung = UUID.randomUUID();

        protokoll.schreiben(benutzer, 2026, mappe, ProtokollAktion.HERUNTERLADEN, "DOWNLOAD",
                List.of(new SteuerMappeRepository.Quelle(dokument, markierung)), Optional.empty());

        assertThat(eintraege).hasSize(1);
        assertThat(eintraege.getFirst().benutzer()).contains("synthetisch");
        assertThat(eintraege.getFirst().dokumentId()).contains(dokument);
        assertThat(eintraege.getFirst().details().steuerMarkierungId()).isEqualTo(markierung);
        assertThat(eintraege.getFirst().details().grund()).contains(mappe.toString(), "DOWNLOAD");
    }

    @Test
    void protokollfehlerWirdNichtUnterdrueckt() {
        SteuerMappeProtokoll protokoll = new SteuerMappeProtokoll(new InMemoryZugriffProtokoll(eintrag -> {
            throw new IllegalStateException("synthetischer Protokollfehler");
        }));
        assertThatThrownBy(() -> protokoll.schreiben(new Benutzer("synthetisch", Rolle.INHABER), 2026,
                UUID.randomUUID(), ProtokollAktion.EXPORTIEREN, "ANGEFORDERT", List.of(), Optional.empty()))
                .isInstanceOf(IllegalStateException.class);
    }
}
