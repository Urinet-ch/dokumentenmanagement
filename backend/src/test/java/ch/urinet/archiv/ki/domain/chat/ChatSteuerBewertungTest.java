package ch.urinet.archiv.ki.domain.chat;

import ch.urinet.archiv.sicherheit.domain.Rolle;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class ChatSteuerBewertungTest {

    @Test
    void speichertNurBewertungsdatenUndSteuerMetadaten() {
        ChatSteuerBewertung bewertung = new ChatSteuerBewertung(UUID.randomUUID(), Rolle.INHABER, 3,
                ChatBewertung.Grund.UNVOLLSTAENDIG, "Text\u0000 bleibt Text", Instant.now());

        assertThat(bewertung.rolle()).isEqualTo(Rolle.INHABER);
        assertThat(bewertung.freitext()).isEqualTo("Text bleibt Text");
        assertThat(ChatSteuerBewertung.KENNZEICHEN).isEqualTo("STEUERANTWORT");
    }

    @Test
    void prueftSterneFreitextUndMetadaten() {
        assertThatIllegalArgumentException().isThrownBy(() -> new ChatSteuerBewertung(
                UUID.randomUUID(), Rolle.INHABER, 6, null, null, Instant.now()));
        assertThatIllegalArgumentException().isThrownBy(() -> new ChatSteuerBewertung(
                UUID.randomUUID(), Rolle.INHABER, 5, null, "x".repeat(501), Instant.now()));
        assertThatIllegalArgumentException().isThrownBy(() -> new ChatSteuerBewertung(
                null, Rolle.INHABER, 5, null, null, Instant.now()));
    }
}
