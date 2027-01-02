package ch.urinet.archiv.kontakt.application;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class KontaktSucheTest {

    @Test
    void sucheMitTextEnthaeltAlleNormalisiertenKomponentenUndSchwelle() {
        KontaktSuche suche = new KontaktSuche("muster", "muster", "muster", "muster", "muster",
                new BigDecimal("0.6"), KontaktSuche.Status.AKTIV, null, null, 0, 1);

        assertThat(suche.mitText()).isTrue();
        assertThatThrownBy(() -> new KontaktSuche("muster", null, "muster", "muster", "muster",
                new BigDecimal("0.6"), KontaktSuche.Status.AKTIV, null, null, 0, 1))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new KontaktSuche("muster", "muster", null, "muster", "muster",
                new BigDecimal("0.6"), KontaktSuche.Status.AKTIV, null, null, 0, 1))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new KontaktSuche("muster", "muster", "muster", null, "muster",
                new BigDecimal("0.6"), KontaktSuche.Status.AKTIV, null, null, 0, 1))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new KontaktSuche("muster", "muster", "muster", "muster", null,
                new BigDecimal("0.6"), KontaktSuche.Status.AKTIV, null, null, 0, 1))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new KontaktSuche("muster", "muster", "muster", "muster", "muster",
                null, KontaktSuche.Status.AKTIV, null, null, 0, 1))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void sucheOhneTextErlaubtFehlendeSuchkomponentenUndVerlangtStatus() {
        KontaktSuche suche = new KontaktSuche(null, null, null, null, null, null,
                KontaktSuche.Status.ALLE, null, null, 0, 1);

        assertThat(suche.mitText()).isFalse();
        assertThatThrownBy(() -> new KontaktSuche(null, null, null, null, null, null,
                null, null, null, 0, 1))
                .isInstanceOf(NullPointerException.class)
                .hasMessage("status");
    }

    @Test
    void seiteNullUndGroesseEinsSindGueltigUndKleinereWerteUngueltig() {
        assertThat(new KontaktSuche(null, null, null, null, null, null,
                KontaktSuche.Status.AKTIV, null, null, 0, 1).seite()).isZero();

        assertThatThrownBy(() -> new KontaktSuche(null, null, null, null, null, null,
                KontaktSuche.Status.AKTIV, null, null, -1, 1))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new KontaktSuche(null, null, null, null, null, null,
                KontaktSuche.Status.AKTIV, null, null, 0, 0))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
