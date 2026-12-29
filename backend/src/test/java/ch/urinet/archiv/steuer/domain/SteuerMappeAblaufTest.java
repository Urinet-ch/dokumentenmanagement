package ch.urinet.archiv.steuer.domain;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

class SteuerMappeAblaufTest {
    @Test
    void downloadIstBisUnmittelbarVorAblaufErlaubtUndAbAblaufGesperrt() {
        Instant fertig = Instant.parse("2026-01-01T10:00:00Z");
        Instant ablauf = fertig.plusSeconds(24 * 60 * 60);
        SteuerMappe mappe = new SteuerMappe(UUID.randomUUID(), 2026, SteuerMappeStatus.FERTIG, "inhaber",
                "INHABER", 1, 1, 1, Optional.of(fertig), Optional.of(fertig), Optional.of(ablauf),
                Optional.of("steuer-mappen/test.pdf"), Optional.of("version"), Optional.of("0".repeat(64)),
                Optional.of(1L), Optional.empty());

        assertThat(mappe.herunterladbar(ablauf.minusNanos(1))).isTrue();
        assertThat(mappe.status(ablauf.minusNanos(1))).isEqualTo(SteuerMappeStatus.FERTIG);
        assertThat(mappe.herunterladbar(ablauf)).isFalse();
        assertThat(mappe.herunterladbar(ablauf.plusSeconds(1))).isFalse();
        assertThat(mappe.status(ablauf)).isEqualTo(SteuerMappeStatus.ABGELAUFEN);
    }

    @Test
    void wartendeMappeDarfNochKeineSeitenOderDokumenteHaben() {
        assertThatCode(() -> new SteuerMappe(UUID.randomUUID(), 2026, SteuerMappeStatus.OFFEN, "inhaber",
                "INHABER", 0, 0, 0, Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty()))
                .doesNotThrowAnyException();
    }

    @Test
    void downloadErfordertAblageschluesselUndObjektversion() {
        Instant jetzt = Instant.parse("2026-01-01T10:00:00Z");
        SteuerMappe ohneSchluessel = new SteuerMappe(UUID.randomUUID(), 2026, SteuerMappeStatus.FERTIG, "inhaber",
                "INHABER", 1, 1, 1, Optional.of(jetzt), Optional.of(jetzt), Optional.of(jetzt.plusSeconds(60)),
                Optional.empty(), Optional.of("version"), Optional.of("0".repeat(64)), Optional.of(1L), Optional.empty());
        SteuerMappe ohneVersion = new SteuerMappe(UUID.randomUUID(), 2026, SteuerMappeStatus.FERTIG, "inhaber",
                "INHABER", 1, 1, 1, Optional.of(jetzt), Optional.of(jetzt), Optional.of(jetzt.plusSeconds(60)),
                Optional.of("steuer-mappen/test.pdf"), Optional.empty(), Optional.of("0".repeat(64)),
                Optional.of(1L), Optional.empty());

        assertThat(ohneSchluessel.herunterladbar(jetzt)).isFalse();
        assertThat(ohneVersion.herunterladbar(jetzt)).isFalse();
    }
}
