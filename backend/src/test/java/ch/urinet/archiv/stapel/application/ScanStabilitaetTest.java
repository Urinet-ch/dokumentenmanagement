package ch.urinet.archiv.stapel.application;

import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Duration;
import java.time.Instant;
import java.util.Set;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class ScanStabilitaetTest {
    private static final Instant START = Instant.parse("2026-01-01T00:00:00Z");
    private static final FileTime ZEIT = FileTime.from(START);
    private static final Path DATEI = Path.of("scan-a/stapel/beispiel.pdf");

    @Test
    void ruhezeitBeginntBeiErsterBeobachtungUndJederAenderungNeu() {
        var stabilitaet = neu();
        assertThat(stabilitaet.stabil(DATEI, 10, ZEIT, "a", START)).isFalse();
        assertThat(stabilitaet.stabil(DATEI, 10, ZEIT, "a", START.plusSeconds(29))).isFalse();
        assertThat(stabilitaet.stabil(DATEI, 11, ZEIT, "a", START.plusSeconds(30))).isFalse();
        assertThat(stabilitaet.stabil(DATEI, 11, ZEIT, "a", START.plusSeconds(60))).isTrue();
        assertThat(stabilitaet.stabil(DATEI, 11, FileTime.from(START.plusSeconds(1)), "a",
                START.plusSeconds(61))).isFalse();
        assertThat(stabilitaet.stabil(DATEI, 11, FileTime.from(START.plusSeconds(1)), "b",
                START.plusSeconds(91))).isFalse();
    }

    @Test
    void temporaereNamenWerdenImmerIgnoriert() {
        var stabilitaet = neu();
        for (String name : new String[]{".scan.pdf", "scan.part", "scan.tmp"}) {
            Path pfad = Path.of("scan-a/stapel", name);
            assertThat(stabilitaet.stabil(pfad, 10, ZEIT, "a", START)).isFalse();
            assertThat(stabilitaet.stabil(pfad, 10, ZEIT, "a", START.plusSeconds(60))).isFalse();
        }
    }

    @Test
    void geloeschteDateiUndRueckwaertssprungDerUhrBeginnenErneut() {
        var stabilitaet = neu();
        assertThat(stabilitaet.stabil(DATEI, 10, ZEIT, "a", START)).isFalse();
        stabilitaet.behalten(Set.of());
        assertThat(stabilitaet.stabil(DATEI, 10, ZEIT, "a", START.plusSeconds(30))).isFalse();
        assertThat(stabilitaet.stabil(DATEI, 10, ZEIT, "a", START)).isFalse();
        assertThat(stabilitaet.stabil(DATEI, 10, ZEIT, "a", START.plusSeconds(30))).isTrue();
    }

    @Test
    void ungueltigeRuhezeitWirdAbgelehnt() {
        assertThatIllegalArgumentException().isThrownBy(() -> new ScanStabilitaet(Duration.ZERO, Pattern.compile(".*")));
    }

    private static ScanStabilitaet neu() {
        return new ScanStabilitaet(Duration.ofSeconds(30), Pattern.compile(".*\\.(tmp|part)"));
    }
}
