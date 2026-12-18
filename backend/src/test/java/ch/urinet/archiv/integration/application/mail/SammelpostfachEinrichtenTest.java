package ch.urinet.archiv.integration.application.mail;

import ch.urinet.archiv.integration.application.mail.PostfachPort.Ziel;
import ch.urinet.archiv.integration.domain.mail.Postfach;
import ch.urinet.archiv.integration.domain.mail.Zulassungsliste;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherheit.application.Verschluesselung;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SammelpostfachEinrichtenTest {

    @Test
    void verschluesseltPasswortUndSpeichertDasGlobalePostfach() {
        Register register = new Register();
        Verschluesselung verschluesselung = new Verschluesselung() {
            @Override
            public boolean verfuegbar() {
                return true;
            }

            @Override
            public byte[] verschluesseln(byte[] klartext, String bezug) {
                assertThat(new String(klartext)).isEqualTo("synthetisch");
                assertThat(bezug).isEqualTo("sammelpostfach.passwort:global");
                return new byte[]{1, 2, 3};
            }

            @Override
            public byte[] entschluesseln(byte[] chiffrat, String bezug) {
                throw new UnsupportedOperationException();
            }
        };
        SammelpostfachEinrichten einrichten = new SammelpostfachEinrichten(register, verschluesselung);

        einrichten.einrichten("imap.example.invalid", 993, "archiv@example.invalid", "synthetisch");

        assertThat(register.gesperrt).isTrue();
        assertThat(register.postfach).isEqualTo(new Postfach("imap.example.invalid", 993, "archiv@example.invalid"));
        assertThat(register.passwort).containsExactly(1, 2, 3);
    }

    @Test
    void lehntKontoEinesMandantenpostfachsAb() {
        Register register = new Register();
        register.mandantenpostfach = true;
        SammelpostfachEinrichten einrichten = new SammelpostfachEinrichten(register, schluessel());

        assertThatThrownBy(() -> einrichten.einrichten("imap.example.invalid", 993, "archiv@example.invalid",
                "synthetisch"))
                .isInstanceOf(MailEinrichten.Fehler.class)
                .hasMessage("Das IMAP-Konto ist bereits als Mandantenpostfach eingerichtet");
        assertThat(register.postfach).isNull();
    }

    @Test
    void leeresPasswortWirdVorJederDatenbankoperationAbgelehnt() {
        Register register = new Register();
        SammelpostfachEinrichten einrichten = new SammelpostfachEinrichten(register, schluessel());

        assertThatThrownBy(() -> einrichten.einrichten("imap.example.invalid", 993, "archiv@example.invalid", ""))
                .isInstanceOf(MailEinrichten.Fehler.class)
                .hasMessage("Passwort fehlt (erste Zeile der Standardeingabe)");
        assertThat(register.gesperrt).isFalse();
    }

    private static Verschluesselung schluessel() {
        return new Verschluesselung() {
            @Override
            public boolean verfuegbar() {
                return true;
            }

            @Override
            public byte[] verschluesseln(byte[] klartext, String bezug) {
                return klartext.clone();
            }

            @Override
            public byte[] entschluesseln(byte[] chiffrat, String bezug) {
                throw new UnsupportedOperationException();
            }
        };
    }

    private static final class Register implements SammelpostfachRegister {
        private boolean gesperrt;
        private boolean mandantenpostfach;
        private Postfach postfach;
        private byte[] passwort;

        @Override
        public Optional<Einstellung> laden() {
            return Optional.empty();
        }

        @Override
        public void kontoSperren(Postfach postfach) {
            gesperrt = true;
        }

        @Override
        public boolean alsMandantenpostfachEingerichtet(Postfach postfach) {
            return mandantenpostfach;
        }

        @Override
        public boolean alsSammelpostfachEingerichtet(Postfach postfach) {
            return false;
        }

        @Override
        public boolean absenderSpeichern(MandantCode mandant, Zulassungsliste zulassung) {
            return true;
        }

        @Override
        public Optional<MandantCode> mandantFuerAbsender(String adresse) {
            return Optional.empty();
        }

        @Override
        public Optional<MailEintrag> mailEintrag(String messageIdSha256) {
            return Optional.empty();
        }

        @Override
        public boolean mailMessageEintragen(String messageIdSha256, String absender, MandantCode mandant) {
            return true;
        }

        @Override
        public void mailZielSetzen(String messageIdSha256, Ziel ziel) {
        }

        @Override
        public void mailMessageLoeschen(String messageIdSha256) {
        }

        @Override
        public void speichern(Postfach postfach, byte[] passwortVerschluesselt) {
            this.postfach = postfach;
            passwort = passwortVerschluesselt;
        }

        @Override
        public boolean abschalten() {
            return false;
        }
    }
}
