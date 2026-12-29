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

    private static Jahresfreigabe freigabe(int jahr, String widerrufenVon, Instant widerrufenAm) {
        return new Jahresfreigabe("urinet", jahr, "treuhaender", "inhaber", Instant.EPOCH,
                widerrufenVon, widerrufenAm);
    }
}
