package ch.urinet.archiv.stapel.domain;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SeitenAnalyseTest {
    private static final BigDecimal SCHWELLE = new BigDecimal("0.005");

    @ParameterizedTest
    @CsvSource({
            "0, LEER, false",
            "0.001, LEER, true",
            "0.005, INHALT, false"
    })
    void markiertMessbareSeitenUnterDerLeerschwelleAlsKnappLeer(String anteil, AnalysierteSeite.Typ typ,
                                                                boolean knappLeer) {
        AnalysierteSeite seite = SeitenAnalyse.einstufen(1, null, new BigDecimal(anteil),
                new BigDecimal("0.005"));

        assertThat(seite.typ()).isEqualTo(typ);
        assertThat(seite.knappLeer()).isEqualTo(knappLeer);
    }

    @Test
    void schwelleGiltStriktUndIstJeMandantVorgegeben() {
        BigDecimal anteil = new BigDecimal("0.005");
        assertThat(SeitenAnalyse.einstufen(1, null, anteil, new BigDecimal("0.005")).typ())
                .isEqualTo(AnalysierteSeite.Typ.INHALT);
        assertThat(SeitenAnalyse.einstufen(1, null, anteil, new BigDecimal("0.006")).typ())
                .isEqualTo(AnalysierteSeite.Typ.LEER);
        assertThat(SeitenAnalyse.einstufen(1, null, BigDecimal.ZERO, SeitenAnalyse.MIN_SCHWELLE).typ())
                .isEqualTo(AnalysierteSeite.Typ.LEER);
        assertThat(SeitenAnalyse.einstufen(1, null, BigDecimal.ZERO, SeitenAnalyse.MAX_SCHWELLE).typ())
                .isEqualTo(AnalysierteSeite.Typ.LEER);
    }

    @Test
    void erkannteTrennUndDeckblaetterSindNieLeer() {
        assertThat(SeitenAnalyse.einstufen(1, TrennblattCode.trenn("QUITTUNG"), BigDecimal.ZERO,
                SeitenAnalyse.MAX_SCHWELLE).typ()).isEqualTo(AnalysierteSeite.Typ.TRENN);
        assertThat(SeitenAnalyse.einstufen(2, TrennblattCode.ordner("Ordner"), BigDecimal.ZERO,
                SeitenAnalyse.MAX_SCHWELLE).typ()).isEqualTo(AnalysierteSeite.Typ.ORDNER);
    }

    @Test
    void codeWirdAnDerTintenanteilGrenzeAlsTrennblattEingestuft() {
        TrennblattCode code = TrennblattCode.trenn("QUITTUNG");
        BigDecimal grenze = SeitenAnalyse.MAX_TRENNBLATT_TINTENANTEIL;

        AnalysierteSeite anGrenze = SeitenAnalyse.einstufen(1, code, true, grenze, SCHWELLE);
        AnalysierteSeite darueber = SeitenAnalyse.einstufen(2, code, true, grenze.add(new BigDecimal("0.000001")),
                SCHWELLE);

        assertThat(anGrenze.typ()).isEqualTo(AnalysierteSeite.Typ.TRENN);
        assertThat(darueber.typ()).isEqualTo(AnalysierteSeite.Typ.INHALT);
        assertThat(darueber.code()).isEqualTo(code);
    }

    @Test
    void ungueltigeGrenzenUndMesswerteWerdenAbgelehnt() {
        assertThatThrownBy(() -> SeitenAnalyse.einstufen(1, null, BigDecimal.ZERO, new BigDecimal("0.0009")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> SeitenAnalyse.einstufen(1, null, BigDecimal.ZERO, new BigDecimal("0.031")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> SeitenAnalyse.einstufen(0, null, BigDecimal.ZERO, SeitenAnalyse.MIN_SCHWELLE))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> SeitenAnalyse.einstufen(1, null, new BigDecimal("1.01"), SeitenAnalyse.MIN_SCHWELLE))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
