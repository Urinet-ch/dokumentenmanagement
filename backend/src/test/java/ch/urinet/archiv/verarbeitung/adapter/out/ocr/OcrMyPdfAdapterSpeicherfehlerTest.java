package ch.urinet.archiv.verarbeitung.adapter.out.ocr;

import ch.urinet.archiv.verarbeitung.domain.OcrFehlgeschlagen;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class OcrMyPdfAdapterSpeicherfehlerTest {

    @Test
    void tesseractPixelallokationsfehlerGiltAlsSpeichergrenze() {
        OcrFehlgeschlagen fehler = OcrMyPdfAdapter.werkzeugFehler("ocrmypdf",
                new Werkzeugstarter.Lauf(1, "pixCreate: pixd not made"));

        assertThat(fehler.art()).isEqualTo(OcrFehlgeschlagen.Art.RESSOURCEN_GRENZE);
    }

    @Test
    void signalAbbruecheGeltenAlsSpeichergrenze() {
        for (int exitCode : List.of(-9, 137)) {
            OcrFehlgeschlagen fehler = OcrMyPdfAdapter.werkzeugFehler("ocrmypdf",
                    new Werkzeugstarter.Lauf(exitCode, ""));

            assertThat(fehler.art()).isEqualTo(OcrFehlgeschlagen.Art.RESSOURCEN_GRENZE);
            assertThat(fehler.getMessage()).isEqualTo("ocrmypdf wurde wegen einer Ressourcengrenze beendet");
        }

    }

    @Test
    void img2pdfMemoryErrorGiltAlsRessourcengrenze() {
        OcrFehlgeschlagen fehler = OcrMyPdfAdapter.werkzeugFehler("img2pdf",
                new Werkzeugstarter.Lauf(1, "Traceback\nMemoryError\nerror: "));
        assertThat(fehler.art()).isEqualTo(OcrFehlgeschlagen.Art.RESSOURCEN_GRENZE);
    }

    @Test
    void erkannterOcrKindprozessAbbruchGiltAlsRessourcengrenze() {
        OcrFehlgeschlagen fehler = OcrMyPdfAdapter.werkzeugFehler("ocrmypdf",
                new Werkzeugstarter.Lauf(7, "SubprocessOutputError\nMemoryError: Ressourcengrenze"));
        assertThat(fehler.art()).isEqualTo(OcrFehlgeschlagen.Art.RESSOURCEN_GRENZE);
        assertThat(OcrMyPdfAdapter.werkzeugFehler("ocrmypdf",
                new Werkzeugstarter.Lauf(7, "SubprocessOutputError")).art())
                .isEqualTo(OcrFehlgeschlagen.Art.TEXTERKENNUNG);
    }

    @Test
    void texterkennungsfehlerGiltNurFuerOcrMyPdf() {
        OcrFehlgeschlagen fehler = OcrMyPdfAdapter.werkzeugFehler("ocrmypdf", new Werkzeugstarter.Lauf(7, ""));
        assertThat(fehler.art()).isEqualTo(OcrFehlgeschlagen.Art.TEXTERKENNUNG);
        assertThat(fehler.getMessage()).isEqualTo("ocrmypdf: Texterkennung fehlgeschlagen");
        assertThat(OcrMyPdfAdapter.werkzeugFehler("img2pdf", new Werkzeugstarter.Lauf(7, "")).art())
                .isEqualTo(OcrFehlgeschlagen.Art.WERKZEUG);
        assertThat(OcrMyPdfAdapter.werkzeugFehler("ocrmypdf", new Werkzeugstarter.Lauf(1, "")).art())
                .isEqualTo(OcrFehlgeschlagen.Art.WERKZEUG);
    }

    @Test
    void bildgroessenfehlerErfordertPassendesWerkzeugUndPassendeAusgabe() {
        assertThat(OcrMyPdfAdapter.werkzeugFehler("ocrmypdf", new Werkzeugstarter.Lauf(15, "anderer Fehler")).art())
                .isEqualTo(OcrFehlgeschlagen.Art.WERKZEUG);
        assertThat(OcrMyPdfAdapter.werkzeugFehler("img2pdf", new Werkzeugstarter.Lauf(15, "DecompressionBombError"))
                .art()).isEqualTo(OcrFehlgeschlagen.Art.WERKZEUG);
        assertThat(OcrMyPdfAdapter.werkzeugFehler("ocrmypdf", new Werkzeugstarter.Lauf(1, "DecompressionBombError"))
                .art()).isEqualTo(OcrFehlgeschlagen.Art.WERKZEUG);
    }
}
