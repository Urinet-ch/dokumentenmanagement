package ch.urinet.archiv.ki.domain.oeffentlich;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class ChatBudgetGrenzenTest {

    @Test
    void berechnetTagesanteilUndRundetAb() {
        var grenzen = new ChatBudgetGrenzen(new BigDecimal("0.0333333333333333333333333333"));

        assertThat(grenzen.tageskontingent(300)).isEqualTo(9);
        assertThat(grenzen.tageskontingent(10)).isEqualTo(1);
        assertThat(grenzen.tageskontingent(0)).isZero();
    }

    @Test
    void erkenntJedeErreichteSchwelleAuchWennEinVerbrauchMehrereUeberspringt() {
        var grenzen = new ChatBudgetGrenzen(new BigDecimal("0.05"));

        assertThat(grenzen.erreichteAlarmschwellen(100, 49)).isEmpty();
        assertThat(grenzen.erreichteAlarmschwellen(100, 50)).containsExactly(50);
        assertThat(grenzen.erreichteAlarmschwellen(100, 100)).containsExactly(50, 80, 100);
        assertThat(grenzen.erreichteAlarmschwellen(0, 100)).isEmpty();
    }

    @Test
    void alarmkennungIstJeSchwelleMonatUndMandantStabil() {
        LocalDate dezember = LocalDate.of(2026, 12, 1);

        assertThat(ChatBudgetGrenzen.alarmStatus(50, dezember))
                .isEqualTo(ChatBudgetGrenzen.alarmStatus(50, dezember));
        assertThat(ChatBudgetGrenzen.alarmStatus(50, dezember))
                .isNotEqualTo(ChatBudgetGrenzen.alarmStatus(80, dezember));
        assertThat(ChatBudgetGrenzen.alarmStatus(50, dezember))
                .isNotEqualTo(ChatBudgetGrenzen.alarmStatus(50, dezember.plusMonths(1)));
    }

    @Test
    void restGiltNurWennMonatUndTagNochNichtErreichtSind() {
        var grenzen = new ChatBudgetGrenzen(new BigDecimal("0.1"));

        assertThat(grenzen.restVorhanden(1000, 999, 99)).isTrue();
        assertThat(grenzen.restVorhanden(1000, 1000, 0)).isFalse();
        assertThat(grenzen.restVorhanden(1000, 0, 100)).isFalse();
        assertThat(grenzen.restVorhanden(0, 0, 0)).isFalse();
    }

    @Test
    void deckungZaehltVerbrauchReservierungenUndEigenenBedarfInMonatUndTag() {
        var grenzen = new ChatBudgetGrenzen(new BigDecimal("0.1"));

        assertThat(grenzen.gedeckt(1000, 900, 0, 40, 60)).isTrue();
        assertThat(grenzen.gedeckt(1000, 901, 0, 40, 60)).isFalse();
        assertThat(grenzen.gedeckt(1000, 0, 0, 40, 61)).as("Tageskontingent 100").isFalse();
        assertThat(grenzen.gedeckt(1000, 0, 1, 40, 60)).isFalse();
        assertThat(grenzen.gedeckt(0, 0, 0, 0, 1)).isFalse();
    }

    @Test
    void tagesalarmkennungEnthaeltDasDatum() {
        LocalDate tag = LocalDate.of(2026, 12, 27);

        assertThat(ChatBudgetGrenzen.tagesalarmStatus(tag)).isEqualTo("CHAT_BUDGET_TAG_20261227");
        assertThat(ChatBudgetGrenzen.tagesalarmStatus(tag))
                .isNotEqualTo(ChatBudgetGrenzen.tagesalarmStatus(tag.plusDays(1)));
    }

    @Test
    void lehntUngueltigeTagesanteileAb() {
        assertThatIllegalArgumentException().isThrownBy(() -> new ChatBudgetGrenzen(BigDecimal.ZERO));
        assertThatIllegalArgumentException().isThrownBy(() -> new ChatBudgetGrenzen(new BigDecimal("1.01")));
    }
}
