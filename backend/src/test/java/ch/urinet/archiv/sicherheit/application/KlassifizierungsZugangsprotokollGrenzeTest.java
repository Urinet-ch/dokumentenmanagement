package ch.urinet.archiv.sicherheit.application;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

class KlassifizierungsZugangsprotokollGrenzeTest {

    private static final class TestUhr extends Clock {
        private Instant jetzt = Instant.parse("2026-12-27T00:00:00Z");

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

    @Test
    void begrenztProTokenUndVerwirftAlteEintraegeBeiVollemSpeicher() {
        TestUhr uhr = new TestUhr();
        var grenze = new KlassifizierungsZugangsprotokollGrenze(1, 1, uhr);

        assertThat(grenze.darfProtokollieren("token-a")).isTrue();
        assertThat(grenze.darfProtokollieren("token-a")).isFalse();
        assertThat(grenze.darfProtokollieren("token-b")).isFalse();

        uhr.jetzt = uhr.jetzt.plusSeconds(60);

        assertThat(grenze.darfProtokollieren("token-b")).isTrue();
        assertThat(grenze.darfProtokollieren("token-b")).isFalse();
    }
}
