package ch.urinet.archiv.ki.application;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Tag;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

class SteuerNachlaufBudgetTest {

    @Test
    @Tag("req-2.6")
    void erreichtesMonatsbudgetStopptDenNachlauf() {
        KiVerbrauchPort verbrauch = new KiVerbrauchPort() {
            @Override
            public void erfassen(String zweck, KiPort.Verbrauch wert) {
            }

            @Override
            public long tokensSeit(String zweck, Instant seit) {
                assertThat(zweck).isEqualTo(STEUER_NACHLAUF);
                return 100;
            }
        };

        assertThat(new SteuerNachlaufBudget(verbrauch, 100).darfFortsetzen()).isFalse();
    }

    @Test
    @Tag("req-2.6")
    void nichtKonfiguriertesBudgetLaesstDenNachlaufFailClosedStoppen() {
        KiVerbrauchPort verbrauch = new KiVerbrauchPort() {
            @Override
            public void erfassen(String zweck, KiPort.Verbrauch wert) {
            }
        };

        assertThat(new SteuerNachlaufBudget(verbrauch, 0).darfFortsetzen()).isFalse();
    }
}
