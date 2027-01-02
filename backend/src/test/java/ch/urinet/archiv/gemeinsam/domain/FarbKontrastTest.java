package ch.urinet.archiv.gemeinsam.domain;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.data.Offset.offset;

class FarbKontrastTest {

    // Referenz: WCAG 2.2, Understanding 1.4.3 Contrast (Minimum),
    // https://www.w3.org/WAI/WCAG22/Understanding/contrast-minimum.html.
    // Nicht exakte Werte sind auf sechs Dezimalstellen gerundet; Toleranz: 0.0000005.
    private static final double RUNDE_TOLERANZ = 0.0000005;

    @Test
    void schwarzUndWeissErgebenInBeidenReihenfolgenDenWcagReferenzwert() {
        assertThat(FarbKontrast.zwischen("#000000", "#ffffff")).isEqualTo(21.0);
        assertThat(FarbKontrast.zwischen("#ffffff", "#000000")).isEqualTo(21.0);
    }

    @Test
    void nichtGraueFarbenEntsprechenDemWcagReferenzwert() {
        assertThat(FarbKontrast.zwischen("#123456", "#abcdef"))
                .isCloseTo(7.697308, offset(RUNDE_TOLERANZ));
    }

    @Test
    void prueftBeideZweigeAmUebergangVonSrgb() {
        assertThat(FarbKontrast.zwischen("#000000", "#0a0a0a"))
                .isCloseTo(1.060705, offset(RUNDE_TOLERANZ));
        assertThat(FarbKontrast.zwischen("#000000", "#0b0b0b"))
                .isCloseTo(1.066931, offset(RUNDE_TOLERANZ));
    }
}
