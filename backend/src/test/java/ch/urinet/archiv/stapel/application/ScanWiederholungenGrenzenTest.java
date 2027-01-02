package ch.urinet.archiv.stapel.application;

import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class ScanWiederholungenGrenzenTest {
    private static final Path DATEI = Path.of("scan.pdf");
    private static final FileTime GEAENDERT = FileTime.from(Instant.parse("2026-01-01T00:00:00Z"));
    private static final UUID DATEISCHLUESSEL = UUID.randomUUID();
    private static final Instant START = Instant.parse("2026-01-01T00:01:00Z");

    @Test
    void begrenztWiederholungspauseAufFuenfMinuten() {
        var wiederholungen = new ScanWiederholungen(5);
        long[] versuchBeiSekunden = {0, 10, 30, 70, 150, 310};

        for (int versuch = 0; versuch < versuchBeiSekunden.length; versuch++) {
            Instant zeitpunkt = START.plusSeconds(versuchBeiSekunden[versuch]);
            assertThat(wiederholungen.bereit(DATEI, 1, GEAENDERT, DATEISCHLUESSEL, zeitpunkt)).isTrue();
            wiederholungen.fehlgeschlagen(DATEI, 1, GEAENDERT, DATEISCHLUESSEL, zeitpunkt);
        }

        assertThat(wiederholungen.bereit(DATEI, 1, GEAENDERT, DATEISCHLUESSEL, START.plusSeconds(609)))
                .isFalse();
        assertThat(wiederholungen.bereit(DATEI, 1, GEAENDERT, DATEISCHLUESSEL, START.plusSeconds(610)))
                .isTrue();
    }

    @Test
    void setztVersuchszaehlerUndPauseNachErfolgZurueck() {
        var wiederholungen = new ScanWiederholungen(3);

        assertThat(wiederholungen.fehlgeschlagen(DATEI, 1, GEAENDERT, DATEISCHLUESSEL, START)).isFalse();
        wiederholungen.erfolgreich(DATEI);

        assertThat(wiederholungen.bereit(DATEI, 1, GEAENDERT, DATEISCHLUESSEL, START.plusSeconds(1))).isTrue();
        assertThat(wiederholungen.fehlgeschlagen(DATEI, 1, GEAENDERT, DATEISCHLUESSEL,
                START.plusSeconds(1))).isFalse();
        assertThat(wiederholungen.bereit(DATEI, 1, GEAENDERT, DATEISCHLUESSEL, START.plusSeconds(10))).isFalse();
        assertThat(wiederholungen.bereit(DATEI, 1, GEAENDERT, DATEISCHLUESSEL, START.plusSeconds(11))).isTrue();
        assertThat(wiederholungen.fehlgeschlagen(DATEI, 1, GEAENDERT, DATEISCHLUESSEL,
                START.plusSeconds(11))).isFalse();
        assertThat(wiederholungen.bereit(DATEI, 1, GEAENDERT, DATEISCHLUESSEL, START.plusSeconds(31))).isTrue();
        assertThat(wiederholungen.fehlgeschlagen(DATEI, 1, GEAENDERT, DATEISCHLUESSEL,
                START.plusSeconds(31))).isTrue();
    }

    @Test
    void alarmiertErneutBisDerAlarmErfolgreichVorgemerktWurde() {
        var wiederholungen = new ScanWiederholungen(2);

        assertThat(wiederholungen.fehlgeschlagen(DATEI, 1, GEAENDERT, DATEISCHLUESSEL, START)).isFalse();
        assertThat(wiederholungen.fehlgeschlagen(DATEI, 1, GEAENDERT, DATEISCHLUESSEL,
                START.plusSeconds(10))).isTrue();
        assertThat(wiederholungen.fehlgeschlagen(DATEI, 1, GEAENDERT, DATEISCHLUESSEL,
                START.plusSeconds(30))).isTrue();

        wiederholungen.alarmiert(DATEI);
        assertThat(wiederholungen.fehlgeschlagen(DATEI, 1, GEAENDERT, DATEISCHLUESSEL,
                START.plusSeconds(70))).isFalse();
    }
}
