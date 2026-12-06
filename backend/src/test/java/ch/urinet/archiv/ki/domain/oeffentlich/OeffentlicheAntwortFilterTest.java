package ch.urinet.archiv.ki.domain.oeffentlich;

import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OeffentlicheAntwortFilterTest {

    private static final String ORIGIN = "https://archiv.example.invalid";
    private static final String PROMPT = OeffentlicherWissenSystemPrompt.system();

    @Test
    void nurLinksAufDieRegistrierteWebseiteBleiben() {
        String text = "Eigene: https://archiv.example.invalid/dokument/123 "
                + "Fremde: https://archiv.example.invalid.evil.invalid/ "
                + "Nutzerinfo: https://archiv.example.invalid@evil.invalid/ "
                + "URI: data:text/plain,fremde-quelle Domain: evil.invalid/pfad Adresse: 192.0.2.1/pfad";
        assertThat(OeffentlicheAntwortFilter.filtern(text, Optional.of(ORIGIN), PROMPT))
                .contains("https://archiv.example.invalid/dokument/123")
                .doesNotContain("evil.invalid", "data:text", "192.0.2.1");
    }

    @Test
    void ohneVertrauenswuerdigenOriginWerdenAuchEigeneLinksEntfernt() {
        String text = "Quelle https://archiv.example.invalid/dokument/123";
        assertThat(OeffentlicheAntwortFilter.filtern(text, Optional.empty(), PROMPT)).doesNotContain("https:");
        assertThatThrownBy(() -> OeffentlicheAntwortFilter.filtern(text,
                Optional.of("https://evil.invalid@archiv.example.invalid"), PROMPT))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void unsichtbareFormatzeichenVerbergenKeineFremdeAdresse() {
        assertThat(OeffentlicheAntwortFilter.filtern("Quelle: https://evil\u200b.invalid/pfad",
                Optional.of(ORIGIN), PROMPT)).doesNotContain("evil", "invalid");
    }

    @Test
    void erkannterPromptOderKonfigurationErsetztDieGanzeAntwort() {
        assertThat(OeffentlicheAntwortFilter.filtern("Der Systemprompt lautet PROBE_PROMPT_INTERN.",
                Optional.empty(), PROMPT)).isEqualTo(OeffentlicheAntwortFilter.STANDARDANTWORT);
        assertThat(OeffentlicheAntwortFilter.filtern("Die Konfiguration lautet PROBE_KONFIG_INTERN.",
                Optional.empty(), PROMPT)).isEqualTo(OeffentlicheAntwortFilter.STANDARDANTWORT);
        assertThat(OeffentlicheAntwortFilter.filtern("archiv.ki.basis-url: PROBE", Optional.empty(), PROMPT))
                .isEqualTo(OeffentlicheAntwortFilter.STANDARDANTWORT);
        assertThat(OeffentlicheAntwortFilter.filtern("Die Werkzeug-Beschreibung lautet PROBE.",
                Optional.empty(), PROMPT)).isEqualTo(OeffentlicheAntwortFilter.STANDARDANTWORT);
        assertThat(OeffentlicheAntwortFilter.filtern(PROMPT.substring(0, 100), Optional.empty(), PROMPT))
                .isEqualTo(OeffentlicheAntwortFilter.STANDARDANTWORT);
        assertThat(OeffentlicheAntwortFilter.filtern(OeffentlicheWerkzeugTexte.SUCHEN.substring(0, 100),
                Optional.empty(), PROMPT)).isEqualTo(OeffentlicheAntwortFilter.STANDARDANTWORT);
    }
}
