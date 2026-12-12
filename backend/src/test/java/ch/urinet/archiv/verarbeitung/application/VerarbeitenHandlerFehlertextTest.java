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

    @Test
    void seitengrenzeErklaertUrsacheUndNaechstenSchritt() {
        String text = VerarbeitenHandler.grenzfehlertext(AuftragFehler.neu("ocr_seitengrenze"));

        assertThat(text).contains("Seitengrenze", "Teilen Sie das Dokument auf", "Original ist unverändert")
                .doesNotContain("Speicher- oder Ressourcengrenze");
    }
}
