package ch.urinet.archiv.verarbeitung.adapter.in.start;

import ch.urinet.archiv.verarbeitung.adapter.out.ocr.OcrEinstellungen;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.time.Duration;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OcrPruefungTest {

    @Test
    void prodVerlangtContainerImageUndArbeitsvolume() {
        var ocr = new OcrEinstellungen(Duration.ofMinutes(8), 1, Path.of("/tmp/archiv-ocr"),
                Optional.of("urinet-archiv-werkzeuge:lokal"), "docker", "/usr/bin",
                Optional.of("archiv_arbeit"), Optional.of("ocr"), Optional.empty());

        assertThatCode(() -> OcrPruefung.pruefe(ocr, Duration.ofMinutes(10), false, true))
                .doesNotThrowAnyException();
        assertThatCode(() -> OcrPruefung.pruefe(ocr, Duration.ofMinutes(10), true, true))
                .doesNotThrowAnyException();
        var apiOhneWerkzeuglauf = new OcrEinstellungen(Duration.ofMinutes(8), 1, Path.of("/tmp/archiv-ocr"),
                Optional.empty(), "docker", "/usr/bin");
        assertThatCode(() -> OcrPruefung.pruefe(apiOhneWerkzeuglauf, Duration.ofMinutes(10), true, false))
                .doesNotThrowAnyException();

        var direkt = new OcrEinstellungen(Duration.ofMinutes(8), 1, Path.of("/tmp/archiv-ocr"),
                Optional.empty(), "docker", "/usr/bin");
        assertThatThrownBy(() -> OcrPruefung.pruefe(direkt, Duration.ofMinutes(10), true, true))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("container-image");

        var ohneVolume = new OcrEinstellungen(Duration.ofMinutes(8), 1, Path.of("/tmp/archiv-ocr"),
                Optional.of("urinet-archiv-werkzeuge:lokal"), "docker", "/usr/bin");
        assertThatThrownBy(() -> OcrPruefung.pruefe(ohneVolume, Duration.ofMinutes(10), true, true))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("container-volume");
    }

    @Test
    void fehlendeWerkzeugeWerdenGenannt() {
        assertThat(OcrPruefung.fehlendeWerkzeuge("/gibt/es/nicht")).containsExactlyElementsOf(OcrPruefung.WERKZEUGE);
    }
}
