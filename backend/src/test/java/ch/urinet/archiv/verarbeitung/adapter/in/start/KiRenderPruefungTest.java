package ch.urinet.archiv.verarbeitung.adapter.in.start;

import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

class KiRenderPruefungTest {

    @Test
    void grenzenMuessenPositivSein() {
        assertThatThrownBy(() -> KiRenderPruefung.pruefe(0, 1, Duration.ofSeconds(1)))
                .hasMessage("archiv.ki.render-seiten-max muss grösser als 0 sein");
        assertThatThrownBy(() -> KiRenderPruefung.pruefe(1, 0, Duration.ofSeconds(1)))
                .hasMessage("archiv.ki.render-pixel-max muss grösser als 0 sein");
        assertThatThrownBy(() -> KiRenderPruefung.pruefe(1, 1, Duration.ZERO))
                .hasMessage("archiv.ki.render-zeitgrenze muss grösser als 0 sein");
        assertThatThrownBy(() -> KiRenderPruefung.pruefe(1, 1, Duration.ofSeconds(-1)))
                .hasMessage("archiv.ki.render-zeitgrenze muss grösser als 0 sein");
    }
}
