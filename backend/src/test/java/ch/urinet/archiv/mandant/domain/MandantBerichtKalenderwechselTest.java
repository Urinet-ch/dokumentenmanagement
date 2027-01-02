package ch.urinet.archiv.mandant.domain;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.time.YearMonth;

import static org.assertj.core.api.Assertions.assertThat;

class MandantBerichtKalenderwechselTest {

    @Test
    void vormonatWechseltAnZuercherMonatsmitternacht() {
        MandantBerichtFenster vorher = MandantBerichtFenster.vormonat(
                Instant.parse("2026-05-31T21:59:59Z"));
        MandantBerichtFenster nachher = MandantBerichtFenster.vormonat(
                Instant.parse("2026-05-31T22:00:00Z"));

        assertThat(vorher.monat()).isEqualTo(YearMonth.of(2026, 4));
        assertThat(vorher.von()).isEqualTo(Instant.parse("2026-03-31T22:00:00Z"));
        assertThat(vorher.bis()).isEqualTo(Instant.parse("2026-04-30T22:00:00Z"));
        assertThat(nachher.monat()).isEqualTo(YearMonth.of(2026, 5));
        assertThat(nachher.von()).isEqualTo(Instant.parse("2026-04-30T22:00:00Z"));
        assertThat(nachher.bis()).isEqualTo(Instant.parse("2026-05-31T22:00:00Z"));
    }

    @Test
    void vormonatWechseltAnZuercherJahresmitternacht() {
        MandantBerichtFenster vorher = MandantBerichtFenster.vormonat(
                Instant.parse("2026-12-31T22:59:59Z"));
        MandantBerichtFenster nachher = MandantBerichtFenster.vormonat(
                Instant.parse("2026-12-31T23:00:00Z"));

        assertThat(vorher.monat()).isEqualTo(YearMonth.of(2026, 11));
        assertThat(vorher.von()).isEqualTo(Instant.parse("2026-10-31T23:00:00Z"));
        assertThat(vorher.bis()).isEqualTo(Instant.parse("2026-11-30T23:00:00Z"));
        assertThat(nachher.monat()).isEqualTo(YearMonth.of(2026, 12));
        assertThat(nachher.von()).isEqualTo(Instant.parse("2026-11-30T23:00:00Z"));
        assertThat(nachher.bis()).isEqualTo(Instant.parse("2026-12-31T23:00:00Z"));
    }

    @Test
    void oktoberfensterEnthaeltDieZusaetzlicheStundeDerWinterzeit() {
        MandantBerichtFenster fenster = MandantBerichtFenster.fuer(YearMonth.of(2026, 10));

        assertThat(fenster.von()).isEqualTo(Instant.parse("2026-09-30T22:00:00Z"));
        assertThat(fenster.bis()).isEqualTo(Instant.parse("2026-10-31T23:00:00Z"));
        assertThat(Duration.between(fenster.von(), fenster.bis())).isEqualTo(Duration.ofHours(31 * 24 + 1));
    }
}
