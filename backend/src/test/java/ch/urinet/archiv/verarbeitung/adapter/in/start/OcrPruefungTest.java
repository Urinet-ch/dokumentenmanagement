package ch.urinet.archiv.verarbeitung.adapter.in.start;

import ch.urinet.archiv.verarbeitung.adapter.out.ocr.OcrEinstellungen;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.net.URI;
import java.time.Duration;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OcrPruefungTest {

    @Test
    void prodVerlangtWerkzeugDienst() {
        var ocr = new OcrEinstellungen(Duration.ofMinutes(8), 1, Path.of("/tmp/archiv-ocr"),
                Optional.of(URI.create("http://werkzeuge:8090")), "/usr/bin");

        assertThatCode(() -> OcrPruefung.pruefe(ocr, Duration.ofMinutes(10), false, true))
                .doesNotThrowAnyException();
        assertThatCode(() -> OcrPruefung.pruefe(ocr, Duration.ofMinutes(10), true, true))
                .doesNotThrowAnyException();
        var apiOhneWerkzeuglauf = new OcrEinstellungen(Duration.ofMinutes(8), 1, Path.of("/tmp/archiv-ocr"),
                Optional.empty(), "/usr/bin");
        assertThatCode(() -> OcrPruefung.pruefe(apiOhneWerkzeuglauf, Duration.ofMinutes(10), true, false))
                .doesNotThrowAnyException();

        var direkt = new OcrEinstellungen(Duration.ofMinutes(8), 1, Path.of("/tmp/archiv-ocr"),
                Optional.empty(), "/usr/bin");
        assertThatThrownBy(() -> OcrPruefung.pruefe(direkt, Duration.ofMinutes(10), true, true))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("werkzeug-dienst");
    }

    @Test
    void fehlendeWerkzeugeWerdenGenannt() {
        assertThat(OcrPruefung.fehlendeWerkzeuge("/gibt/es/nicht")).containsExactlyElementsOf(OcrPruefung.WERKZEUGE);
    }
}
