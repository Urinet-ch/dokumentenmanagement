package ch.urinet.archiv.sicherheit.adapter.in.rest;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ApiTokenPasskeyPruefungTest {
    private static final Instant JETZT = Instant.parse("2026-12-22T12:00:00Z");
    private static final Duration FRIST = Duration.ofMinutes(5);

    @Test
    void frischePasskeyAnmeldung() {
        assertThat(ApiTokenPasskeyPruefung.gueltig("2", JETZT.getEpochSecond(), JETZT, FRIST)).isTrue();
        assertThat(ApiTokenPasskeyPruefung.gueltig("2", JETZT.minus(FRIST).getEpochSecond(), JETZT, FRIST))
                .isTrue();
    }

    @Test
    void ungueltigeClaimsWerdenAbgewiesen() {
        for (Object acr : new Object[] {null, "0", "1", "3", 2, "passkey"}) {
            assertThat(ApiTokenPasskeyPruefung.gueltig(acr, JETZT.getEpochSecond(), JETZT, FRIST)).isFalse();
        }
        for (Object authTime : new Object[] {null, "0", -1, Long.MAX_VALUE, new BigDecimal("1.5"),
                JETZT.plusSeconds(1).getEpochSecond(), JETZT.minus(FRIST).minusSeconds(1).getEpochSecond()}) {
            assertThat(ApiTokenPasskeyPruefung.gueltig("2", authTime, JETZT, FRIST)).isFalse();
        }
    }

    @Test
    void ungueltigeFristenWerdenAbgelehnt() {
        for (Duration dauer : new Duration[] {Duration.ZERO, Duration.ofNanos(1), Duration.ofMinutes(16)}) {
            assertThatThrownBy(() -> new ApiTokenPasskeyPruefung(null, null, dauer))
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }
}
