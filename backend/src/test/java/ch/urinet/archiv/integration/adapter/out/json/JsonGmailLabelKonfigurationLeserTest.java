package ch.urinet.archiv.integration.adapter.out.json;

import ch.urinet.archiv.integration.application.mail.GmailLabelKonfiguration;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JsonGmailLabelKonfigurationLeserTest {

    private final JsonGmailLabelKonfigurationLeser leser = new JsonGmailLabelKonfigurationLeser();

    @Test
    void erlaubtGmailImapMitTlsPort() {
        GmailLabelKonfiguration konfiguration = leser.lesen(konfiguration("imap.gmail.com", 993));

        assertThat(konfiguration.postfach().host()).isEqualTo("imap.gmail.com");
        assertThat(konfiguration.postfach().port()).isEqualTo(993);
    }

    @Test
    void lehntFremdenHostAb() {
        assertThatThrownBy(() -> leser.lesen(konfiguration("mail.example.invalid", 993)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void lehntAbweichendenPortAb() {
        assertThatThrownBy(() -> leser.lesen(konfiguration("imap.gmail.com", 143)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static String konfiguration(String host, int port) {
        return """
                {"host":"%s","port":%d,"benutzer":"synthetisch@example.invalid",
                "label":"Belege","seit":"2026-01-01"}
                """.formatted(host, port);
    }
}
