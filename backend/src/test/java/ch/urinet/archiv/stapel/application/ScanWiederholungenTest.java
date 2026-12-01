package ch.urinet.archiv.stapel.application;

import org.junit.jupiter.api.Test;

import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class ScanWiederholungenTest {
    @Test
    void wendetBackoffAnAlarmiertAbKonfiguriertemVersuchUndSetztBeiAenderungZurueck() {
        var wiederholungen = new ScanWiederholungen(3);
        var datei = java.nio.file.Path.of("scan.pdf");
        var geaendert = FileTime.from(Instant.parse("2026-01-01T00:00:00Z"));
        var schluessel = UUID.randomUUID();
        Instant jetzt = Instant.parse("2026-01-01T00:01:00Z");

        assertThat(wiederholungen.bereit(datei, 1, geaendert, schluessel, jetzt)).isTrue();
        assertThat(wiederholungen.fehlgeschlagen(datei, 1, geaendert, schluessel, jetzt)).isFalse();
        assertThat(wiederholungen.bereit(datei, 1, geaendert, schluessel, jetzt.plusSeconds(9))).isFalse();
        assertThat(wiederholungen.bereit(datei, 1, geaendert, schluessel, jetzt.plusSeconds(10))).isTrue();
        assertThat(wiederholungen.fehlgeschlagen(datei, 1, geaendert, schluessel, jetzt.plusSeconds(10))).isFalse();
        assertThat(wiederholungen.bereit(datei, 1, geaendert, schluessel, jetzt.plusSeconds(30))).isTrue();
        assertThat(wiederholungen.fehlgeschlagen(datei, 1, geaendert, schluessel, jetzt.plusSeconds(30))).isTrue();
        wiederholungen.alarmiert(datei);
        assertThat(wiederholungen.fehlgeschlagen(datei, 1, geaendert, schluessel, jetzt.plusSeconds(90))).isFalse();

        assertThat(wiederholungen.bereit(datei, 2, geaendert, schluessel, jetzt.plusSeconds(90))).isTrue();
        assertThat(wiederholungen.fehlgeschlagen(datei, 2, geaendert, schluessel, jetzt.plusSeconds(90))).isFalse();
    }
}
