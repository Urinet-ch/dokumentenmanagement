package ch.urinet.archiv.ki.application;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Tag;

import java.time.Instant;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;

class SteuerNachlaufBudgetTest {

    @Test
    @Tag("req-2.6")
    void produktionsstandardErlaubtEinenNachlaufOhneVerbrauch() throws Exception {
        Properties konfiguration = new Properties();
        try (var eingabe = Files.newInputStream(Path.of("src/main/resources/application.properties"))) {
            konfiguration.load(eingabe);
        }
        long standard = Long.parseLong(konfiguration.getProperty("archiv.steuer.nachlauf.monatsbudget-tokens"));
        KiVerbrauchPort verbrauch = new KiVerbrauchPort() {
            @Override
            public void erfassen(String zweck, KiPort.Verbrauch wert) {
            }

            @Override
            public long tokensSeit(String zweck, Instant seit) {
                return 0;
            }
        };
        assertThat(standard).isEqualTo(13_000_000L).isPositive();
        assertThat(new SteuerNachlaufBudget(verbrauch, standard).darfFortsetzen()).isTrue();
    }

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
