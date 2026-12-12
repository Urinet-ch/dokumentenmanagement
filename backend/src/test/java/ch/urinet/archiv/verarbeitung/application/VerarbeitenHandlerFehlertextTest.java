package ch.urinet.archiv.verarbeitung.application;

import ch.urinet.archiv.verarbeitung.domain.AuftragFehler;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class VerarbeitenHandlerFehlertextTest {

    @Test
    void pixelgrenzeErklaertUrsacheUndNaechstenSchritt() {
        String text = VerarbeitenHandler.grenzfehlertext(AuftragFehler.neu("ocr_pixelgrenze"));

        assertThat(text).contains("zulässige Pixelgrenze", "geringerer Auflösung", "Original ist unverändert")
                .doesNotContain("Zeit- oder Ressourcengrenze");
    }
}
