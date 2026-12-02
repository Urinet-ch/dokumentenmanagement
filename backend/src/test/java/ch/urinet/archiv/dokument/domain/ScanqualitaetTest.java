package ch.urinet.archiv.dokument.domain;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static ch.urinet.archiv.dokument.domain.Scanqualitaet.Grund.AUFLOESUNG;
import static ch.urinet.archiv.dokument.domain.Scanqualitaet.Grund.WENIG_ZEICHEN;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ScanqualitaetTest {
    @Test
    void beurteiltInhaltsseitenUndGrenzwerteJeSeite() {
        var seiten = List.of(
                new Scanqualitaet.Seite(1, true, new BigDecimal("150")),
                new Scanqualitaet.Seite(2, true, new BigDecimal("290")),
                new Scanqualitaet.Seite(3, false, new BigDecimal("100")),
                new Scanqualitaet.Seite(4, true, null));
        var vermerke = Scanqualitaet.pruefen(seiten,
                "  ä😀 \f12345678901234567890\f\f", new BigDecimal("290"), 20);
        assertThat(vermerke).containsExactly(
                new Scanqualitaet.Vermerk(1, AUFLOESUNG, new BigDecimal("150")),
                new Scanqualitaet.Vermerk(1, WENIG_ZEICHEN, BigDecimal.valueOf(2)),
                new Scanqualitaet.Vermerk(4, WENIG_ZEICHEN, BigDecimal.ZERO));
    }

    @Test
    void lehntUngueltigeSchwellenAb() {
        assertThatThrownBy(() -> Scanqualitaet.pruefen(List.of(), "", BigDecimal.ZERO, 20))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Scanqualitaet.pruefen(List.of(), "", BigDecimal.ONE, 0))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
