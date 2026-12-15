package ch.urinet.archiv.verarbeitung.adapter.out.mail;

import jakarta.mail.AuthenticationFailedException;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SmtpErgebnisTest {

    @Test
    void erkenntTypisierteAuthentifizierungsfehlerAuchAlsUrsache() {
        assertThat(SmtpErgebnis.aus(new IllegalStateException(
                "SMTP-Versand fehlgeschlagen", new AuthenticationFailedException("Zugang abgelehnt"))))
                .isEqualTo(SmtpErgebnis.ANMELDUNG);
    }

    @Test
    void erkenntNurAuthentifizierungsAntwortcodesAmZeilenanfang() {
        assertThat(SmtpErgebnis.aus(new IllegalStateException("535 5.7.8 Zugang abgelehnt")))
                .isEqualTo(SmtpErgebnis.ANMELDUNG);
        assertThat(SmtpErgebnis.aus(new IllegalStateException("534 5.7.9 AUTH-Methode nicht zugelassen")))
                .isEqualTo(SmtpErgebnis.ANMELDUNG);
        assertThat(SmtpErgebnis.aus(new IllegalStateException("530 5.7.0 Authentication required")))
                .isEqualTo(SmtpErgebnis.ANMELDUNG);
    }

    @Test
    void ignoriertCodesUndAuthWorteAusFreitextOderNichtAuthAntworten() {
        assertThat(SmtpErgebnis.aus(new IllegalStateException("Empfängerfehler 535 AUTH im Begleittext")))
                .isEqualTo(SmtpErgebnis.VERBINDUNG);
        assertThat(SmtpErgebnis.aus(new IllegalStateException("550 5.1.1 Empfänger AUTH nicht gefunden")))
                .isEqualTo(SmtpErgebnis.VERBINDUNG);
        assertThat(SmtpErgebnis.aus(new IllegalStateException("530 5.7.0 STARTTLS command required")))
                .isEqualTo(SmtpErgebnis.VERBINDUNG);
    }
}
