package ch.urinet.archiv.verarbeitung.adapter.out.ocr;

import ch.urinet.archiv.verarbeitung.domain.OcrFehlgeschlagen;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class OcrMyPdfAdapterSpeicherfehlerTest {

    @Test
    void tesseractPixelallokationsfehlerGiltAlsSpeichergrenze() {
        OcrFehlgeschlagen fehler = OcrMyPdfAdapter.werkzeugFehler("ocrmypdf",
                new Werkzeugstarter.Lauf(1, "pixCreate: pixd not made"));

        assertThat(fehler.art()).isEqualTo(OcrFehlgeschlagen.Art.RESSOURCEN_GRENZE);
    }
}
