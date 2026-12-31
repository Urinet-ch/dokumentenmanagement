package ch.urinet.archiv.gemeinsam.domain;

import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class NfcTest {

    @Test
    void lehntNullElementeInDerTaglisteAlsUngueltigeAnfrageAb() {
        assertThatThrownBy(() -> Nfc.texte(Arrays.asList("Tag", null)))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.ANFRAGE_UNGUELTIG));
    }
}
