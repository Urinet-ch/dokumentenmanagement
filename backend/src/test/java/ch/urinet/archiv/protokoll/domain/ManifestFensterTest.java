package ch.urinet.archiv.protokoll.domain;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Fenster des Tages-Manifests in Europe/Zurich (Req 15.7). */
class ManifestFensterTest {

    @Test
    void umstellungstageHaben23Bzw25Stunden() {
        LocalDate sommer = LocalDate.of(2026, 3, 29);
        LocalDate winter = LocalDate.of(2026, 10, 25);
        assertThat(dauer(sommer)).isEqualTo(Duration.ofHours(23));
        assertThat(dauer(winter)).isEqualTo(Duration.ofHours(25));
        assertThat(dauer(LocalDate.of(2027, 3, 28))).isEqualTo(Duration.ofHours(23));
        assertThat(dauer(LocalDate.of(2027, 10, 31))).isEqualTo(Duration.ofHours(25));
        assertThat(dauer(LocalDate.of(2026, 1, 10))).isEqualTo(Duration.ofHours(24));
        assertThat(ManifestFenster.bis(winter)).isEqualTo(Instant.parse("2026-10-25T23:00:00Z"));
        assertThat(ManifestFenster.bis(LocalDate.of(2027, 10, 31))).isEqualTo(Instant.parse("2027-10-31T23:00:00Z"));
    }

    @Test
    void dieWiederholteStundeDerWinterzeitGehoertZumSelbenTag() {
        assertThat(ManifestFenster.tag(Instant.parse("2026-10-25T00:30:00Z"))).isEqualTo(LocalDate.of(2026, 10, 25));
        assertThat(ManifestFenster.tag(Instant.parse("2026-10-25T01:30:00Z"))).isEqualTo(LocalDate.of(2026, 10, 25));
        assertThat(ManifestFenster.tag(Instant.parse("2026-10-25T22:59:59Z"))).isEqualTo(LocalDate.of(2026, 10, 25));
        assertThat(ManifestFenster.tag(Instant.parse("2026-10-25T23:00:00Z"))).isEqualTo(LocalDate.of(2026, 10, 26));
        assertThat(ManifestFenster.tag(Instant.parse("2027-10-31T00:30:00Z"))).isEqualTo(LocalDate.of(2027, 10, 31));
        assertThat(ManifestFenster.tag(Instant.parse("2027-10-31T01:30:00Z"))).isEqualTo(LocalDate.of(2027, 10, 31));
        assertThat(ManifestFenster.tag(Instant.parse("2027-10-31T22:59:59Z"))).isEqualTo(LocalDate.of(2027, 10, 31));
        assertThat(ManifestFenster.tag(Instant.parse("2027-10-31T23:00:00Z"))).isEqualTo(LocalDate.of(2027, 11, 1));
    }

    @Test
    void jahreswechselTagIstInZuerichUndUtcEindeutig() {
        assertThat(ManifestFenster.bis(LocalDate.of(2026, 12, 31)))
                .isEqualTo(Instant.parse("2026-12-31T23:00:00Z"));
        assertThat(ManifestFenster.tag(Instant.parse("2026-12-31T22:30:00Z")))
                .isEqualTo(LocalDate.of(2026, 12, 31));
        assertThat(ManifestFenster.tag(Instant.parse("2026-12-31T22:59:00Z")))
                .isEqualTo(LocalDate.of(2026, 12, 31));
        for (String zeitpunkt : new String[]{
                "2026-12-31T23:00:00Z", "2026-12-31T23:30:00Z",
                "2026-12-31T23:59:00Z", "2027-01-01T00:00:00Z", "2027-01-01T00:30:00Z"}) {
            assertThat(ManifestFenster.tag(Instant.parse(zeitpunkt)))
                    .as(zeitpunkt).isEqualTo(LocalDate.of(2027, 1, 1));
        }
    }

    @Test
    void fensterSchliessenNahtlosAnUndPruefenIhreGrenzen() {
        LocalDate tag = LocalDate.of(2026, 1, 10);
        ManifestFenster erstes = ManifestFenster.fuer(tag, null);
        ManifestFenster zweites = ManifestFenster.fuer(tag.plusDays(1), erstes.bis());
        assertThat(erstes.erstes()).isTrue();
        assertThat(zweites.erstes()).isFalse();
        assertThat(zweites.von()).isEqualTo(erstes.bis());
        assertThatThrownBy(() -> new ManifestFenster(tag, null, Instant.parse("2026-01-09T22:59:59Z")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ManifestFenster.fuer(tag, erstes.bis()))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("von liegt nicht vor bis");
    }

    @Test
    void bisAmTagesbeginnLiegtAusserhalbDesFensters() {
        LocalDate tag = LocalDate.of(2026, 1, 10);

        assertThatThrownBy(() -> new ManifestFenster(tag, null, tag.atStartOfDay(ManifestFenster.ZUERICH).toInstant()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void schlussfensterKannAmExportzeitpunktEndenUndDasFolgefensterSchliesstNahtlosAn() {
        LocalDate tag = LocalDate.of(2026, 1, 10);
        Instant exportzeit = Instant.parse("2026-01-10T12:30:00Z");
        ManifestFenster schluss = new ManifestFenster(tag, null, exportzeit);
        ManifestFenster folgetag = ManifestFenster.fuer(tag.plusDays(1), schluss.bis());

        assertThat(schluss.bis()).isEqualTo(exportzeit);
        assertThat(folgetag.von()).isEqualTo(exportzeit);
        assertThatThrownBy(() -> new ManifestFenster(tag, null,
                Instant.parse("2026-01-09T22:59:59Z")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ManifestFenster(tag, null, ManifestFenster.bis(tag).plusNanos(1)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static Duration dauer(LocalDate datum) {
        return Duration.between(ManifestFenster.bis(datum.minusDays(1)), ManifestFenster.bis(datum));
    }
}
