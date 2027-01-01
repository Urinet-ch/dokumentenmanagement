package ch.urinet.archiv.steuerunterlagen.domain;

import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JahresfreigabeTest {

    @Test
    void jahresgrenzenSindInklusiv() {
        assertThatCode(() -> freigabe(1, null, null)).doesNotThrowAnyException();
        assertThatCode(() -> freigabe(9999, null, null)).doesNotThrowAnyException();
        assertThatThrownBy(() -> freigabe(0, null, null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> freigabe(10000, null, null)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void widerrufsbenutzerUndZeitpunktMuessenGemeinsamVorliegen() {
        assertThatCode(() -> freigabe(2026, null, null)).doesNotThrowAnyException();
        assertThatCode(() -> freigabe(2026, "inhaber", Instant.EPOCH)).doesNotThrowAnyException();
        assertThatThrownBy(() -> freigabe(2026, "inhaber", null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> freigabe(2026, null, Instant.EPOCH)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void benutzerkennungenHaltenDieDatenbankgrenzeEin() {
        String grenzwert = "x".repeat(255);
        assertThatCode(() -> new Jahresfreigabe("urinet", 2026, grenzwert, grenzwert, Instant.EPOCH,
                grenzwert, Instant.EPOCH)).doesNotThrowAnyException();
        assertThatCode(() -> new Jahresfreigabe("urinet", 2026, "😀".repeat(255), "inhaber",
                Instant.EPOCH, null, null)).doesNotThrowAnyException();
        assertThatThrownBy(() -> new Jahresfreigabe("urinet", 2026, "x".repeat(256), "inhaber",
                Instant.EPOCH, null, null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Jahresfreigabe("urinet", 2026, "😀".repeat(256), "inhaber",
                Instant.EPOCH, null, null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Jahresfreigabe("urinet", 2026, "treuhaender", "x".repeat(256),
                Instant.EPOCH, null, null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Jahresfreigabe("urinet", 2026, "treuhaender", "inhaber",
                Instant.EPOCH, "x".repeat(256), Instant.EPOCH)).isInstanceOf(IllegalArgumentException.class);
    }

    private static Jahresfreigabe freigabe(int jahr, String widerrufenVon, Instant widerrufenAm) {
        return new Jahresfreigabe("urinet", jahr, "treuhaender", "inhaber", Instant.EPOCH,
                widerrufenVon, widerrufenAm);
    }
}
