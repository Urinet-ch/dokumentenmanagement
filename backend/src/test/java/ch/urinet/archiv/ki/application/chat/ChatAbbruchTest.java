package ch.urinet.archiv.ki.application.chat;

import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

class ChatAbbruchTest {

    @Test
    void setzenWirdSichtbarUndWartenKehrtZurueck() throws InterruptedException {
        ChatAbbruch abbruch = new ChatAbbruch();

        assertThat(abbruch.gesetzt()).isFalse();
        assertThat(abbruch.warten(Duration.ZERO)).isFalse();

        abbruch.setzen();

        assertThat(abbruch.gesetzt()).isTrue();
        assertThat(abbruch.warten(Duration.ZERO)).isTrue();
    }
}
