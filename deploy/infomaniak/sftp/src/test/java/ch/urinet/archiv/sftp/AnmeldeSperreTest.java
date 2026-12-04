package ch.urinet.archiv.sftp;

import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class AnmeldeSperreTest {

    @Test
    void unbekannteUndUngueltigeNamenTeilenEinenBegrenztenZaehlerJeAdresse() {
        Uhr uhr = new Uhr();
        String langerGueltigerName = "scan-" + "a".repeat(63);
        AnmeldeSperre sperre = new AnmeldeSperre(5, Duration.ofMinutes(10), Duration.ofHours(1), uhr,
                Set.of("scan-test", "scan-andere", langerGueltigerName, "ungueltig"));
        var adresse = new InetSocketAddress(InetAddress.getLoopbackAddress(), 0);

        for (int i = 0; i < 1000; i++) {
            sperre.fehlgeschlagen(adresse, "scan-unbekannt-" + i);
        }
        sperre.fehlgeschlagen(adresse, "scan-test" + "x".repeat(200_000));
        sperre.fehlgeschlagen(adresse, "ungueltig");
        sperre.fehlgeschlagen(adresse, "scan-test");
        sperre.fehlgeschlagen(adresse, "scan-andere");
        sperre.fehlgeschlagen(adresse, langerGueltigerName);
        sperre.fehlgeschlagen(null, "unbekannt");

        assertThat(sperre.anzahlZustaende()).isEqualTo(5);
        assertThat(sperre.gesperrt(adresse, "scan-irgendwer")).isTrue();
        assertThat(sperre.gesperrt(null, "scan-irgendwer")).isFalse();
        assertThat(sperre.gesperrt(adresse, "scan-test")).isFalse();
    }

    @Test
    void bereinigungEntferntAbgelaufeneZustaendeOhneSperrenZuVerlaengern() {
        Uhr uhr = new Uhr();
        AnmeldeSperre sperre = new AnmeldeSperre(2, Duration.ofMinutes(10), Duration.ofHours(1), uhr,
                Set.of("scan-test", "scan-andere"));
        var adresse = new InetSocketAddress(InetAddress.getLoopbackAddress(), 0);
        sperre.fehlgeschlagen(adresse, "scan-test");
        sperre.fehlgeschlagen(adresse, "scan-test");
        sperre.fehlgeschlagen(adresse, "scan-andere");
        uhr.jetzt = uhr.jetzt.plus(Duration.ofMinutes(11));
        sperre.fehlgeschlagen(adresse, "scan-unbekannt");
        assertThat(sperre.anzahlZustaende()).isEqualTo(2);
        assertThat(sperre.gesperrt(adresse, "scan-test")).isTrue();
        uhr.jetzt = uhr.jetzt.plus(Duration.ofMinutes(49));
        assertThat(sperre.gesperrt(adresse, "scan-test")).isFalse();
    }

    private static final class Uhr extends Clock {
        private Instant jetzt = Instant.parse("2026-12-04T07:00:00Z");

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return Clock.fixed(jetzt, zone);
        }

        @Override
        public Instant instant() {
            return jetzt;
        }
    }
}
