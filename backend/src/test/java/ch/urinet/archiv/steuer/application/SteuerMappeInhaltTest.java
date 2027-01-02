package ch.urinet.archiv.steuer.application;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SteuerMappeInhaltTest {
    @Test
    void vollstaendigeReferenzMitEinerSeiteIstGueltig() {
        var markierung = markierung();

        var beleg = beleg(UUID.randomUUID(), 1, "ablage/beleg.pdf", "version-1", "sha256",
                List.of(markierung));

        assertThat(beleg.seiten()).isEqualTo(1);
        assertThat(beleg.markierungen()).containsExactly(markierung);
    }

    @Test
    void unvollstaendigeReferenzWirdAbgelehnt() {
        UUID dokumentId = UUID.randomUUID();
        var markierungen = List.of(markierung());

        assertThatThrownBy(() -> beleg(null, 1, "ablage/beleg.pdf", "version-1", "sha256", markierungen))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> beleg(dokumentId, 0, "ablage/beleg.pdf", "version-1", "sha256", markierungen))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> beleg(dokumentId, -1, "ablage/beleg.pdf", "version-1", "sha256", markierungen))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> beleg(dokumentId, 1, null, "version-1", "sha256", markierungen))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> beleg(dokumentId, 1, "ablage/beleg.pdf", null, "sha256", markierungen))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> beleg(dokumentId, 1, "ablage/beleg.pdf", "version-1", null, markierungen))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> beleg(dokumentId, 1, "ablage/beleg.pdf", "version-1", "sha256", List.of()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void spaetereAenderungenDerEingabelisteAendernBelegmarkierungenNicht() {
        var urspruenglicheMarkierung = markierung();
        var eingabe = new ArrayList<>(List.of(urspruenglicheMarkierung));

        var beleg = beleg(UUID.randomUUID(), 1, "ablage/beleg.pdf", "version-1", "sha256", eingabe);
        eingabe.set(0, markierung());
        eingabe.add(markierung());

        assertThat(beleg.markierungen()).containsExactly(urspruenglicheMarkierung);
    }

    private static SteuerMappeInhalt.Beleg beleg(UUID dokumentId, int seiten, String schluessel,
                                                   String versionId, String sha256,
                                                   List<SteuerMappeInhalt.Markierung> markierungen) {
        return new SteuerMappeInhalt.Beleg(dokumentId, LocalDate.of(2026, 1, 1), "Synthetischer Partner", seiten,
                schluessel, versionId, sha256, markierungen);
    }

    private static SteuerMappeInhalt.Markierung markierung() {
        return new SteuerMappeInhalt.Markierung(UUID.randomUUID(), "A", "Synthetische Kategorie",
                BigDecimal.ONE, "CHF");
    }
}
