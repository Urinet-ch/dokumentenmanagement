package ch.urinet.archiv.ki.adapter.out.persistence;

import ch.urinet.archiv.mandant.domain.MandantCode;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

class JdbcMandantBudgetZeitTest {

    @Test
    void tageskontingentVerwendetDenZuercherKalendertagVorUndNachZeitumstellungen() {
        assertThat(heute("2027-03-27T23:30:00Z")).isEqualTo(LocalDate.of(2027, 3, 28));
        assertThat(heute("2027-03-28T00:59:59Z")).isEqualTo(LocalDate.of(2027, 3, 28));
        assertThat(heute("2027-03-28T01:00:00Z")).isEqualTo(LocalDate.of(2027, 3, 28));
        assertThat(heute("2027-03-28T21:59:59Z")).isEqualTo(LocalDate.of(2027, 3, 28));
        assertThat(heute("2027-03-28T22:00:00Z")).isEqualTo(LocalDate.of(2027, 3, 29));

        assertThat(heute("2027-10-30T22:00:00Z")).isEqualTo(LocalDate.of(2027, 10, 31));
        assertThat(heute("2027-10-31T00:59:59Z")).isEqualTo(LocalDate.of(2027, 10, 31));
        assertThat(heute("2027-10-31T01:00:00Z")).isEqualTo(LocalDate.of(2027, 10, 31));
        assertThat(heute("2027-10-31T22:59:59Z")).isEqualTo(LocalDate.of(2027, 10, 31));
        assertThat(heute("2027-10-31T23:00:00Z")).isEqualTo(LocalDate.of(2027, 11, 1));
    }

    private static LocalDate heute(String zeitpunkt) {
        var budget = new JdbcMandantBudget(null, 100, BigDecimal.ONE,
                Clock.fixed(Instant.parse(zeitpunkt), ZoneOffset.UTC), Duration.ofMinutes(5), 1, 100, null,
                new MandantCode("urinet"));
        return budget.heute();
    }
}
