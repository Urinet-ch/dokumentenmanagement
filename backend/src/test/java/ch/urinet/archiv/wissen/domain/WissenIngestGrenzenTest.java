package ch.urinet.archiv.wissen.domain;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatNoException;

class WissenIngestGrenzenTest {

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 2, 3, 4, 5, 6, 7})
    void groessenUndBudgetsMuessenPositivSein(int feld) {
        assertThatIllegalArgumentException().isThrownBy(() -> mitZahl(feld, 0));
        assertThatIllegalArgumentException().isThrownBy(() -> mitZahl(feld, -1));
    }

    @Test
    void positiveGroessenUndBudgetsSindGueltig() {
        var grenzen = mitZahl(0, 1);

        assertThat(grenzen).isEqualTo(new WissenIngestGrenzen(1, 1, 1, 1, 1, 1, 1, 1, 0.5, 0.5));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void anteileMuessenEndlichUndGroesserNullBisEinsSein(boolean ueberlappung) {
        for (double wert : new double[]{0.0, -0.0, -0.1, Math.nextUp(1.0),
                Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY}) {
            assertThatIllegalArgumentException()
                    .as("Anteil %s, Wert %s", ueberlappung, wert)
                    .isThrownBy(() -> mitAnteil(ueberlappung, wert));
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void positiveAnteilsgrenzenSindGueltig(boolean ueberlappung) {
        for (double wert : new double[]{Double.MIN_VALUE, 0.5, 1.0}) {
            assertThatNoException().as("Anteil %s, Wert %s", ueberlappung, wert)
                    .isThrownBy(() -> mitAnteil(ueberlappung, wert));
        }
    }

    private static WissenIngestGrenzen mitZahl(int feld, int wert) {
        int[] zahlen = {1, 1, 1, 1, 1, 1, 1, 1};
        zahlen[feld] = wert;
        return new WissenIngestGrenzen(zahlen[0], zahlen[1], zahlen[2], zahlen[3], zahlen[4],
                zahlen[5], zahlen[6], zahlen[7], 0.5, 0.5);
    }

    private static WissenIngestGrenzen mitAnteil(boolean ueberlappung, double wert) {
        return new WissenIngestGrenzen(1, 1, 1, 1, 1, 1, 1, 1,
                ueberlappung ? wert : 0.5, ueberlappung ? 0.5 : wert);
    }
}
