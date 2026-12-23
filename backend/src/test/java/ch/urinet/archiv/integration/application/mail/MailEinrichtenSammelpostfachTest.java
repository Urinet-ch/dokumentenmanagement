package ch.urinet.archiv.integration.application.mail;

import ch.urinet.archiv.integration.application.mail.PostfachPort.Ziel;
import ch.urinet.archiv.integration.adapter.in.kommando.MailKommando;
import ch.urinet.archiv.integration.adapter.in.kommando.MailKommandoTransaktion;
import ch.urinet.archiv.integration.domain.mail.Postfach;
import ch.urinet.archiv.integration.domain.mail.Zulassungsliste;
import ch.urinet.archiv.mandant.application.MandantRegister;
import ch.urinet.archiv.mandant.domain.Geschaeftsjahresende;
import ch.urinet.archiv.mandant.domain.Mandant;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherheit.application.Verschluesselung;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MailEinrichtenSammelpostfachTest {

    @Test
    void mehrAlsZwanzigAbsenderWerdenFachlichAbgelehnt() {
        Konfiguration konfiguration = new Konfiguration();
        SammelpostfachPort sammelpostfach = new SammelpostfachPort();
        sammelpostfach.sammelpostfachEingerichtet = false;
        MailEinrichten einrichten = new MailEinrichten(new Register(), konfiguration, schluessel(), sammelpostfach);
        List<String> adressen = java.util.stream.IntStream.range(0, 21)
                .mapToObj(i -> "a" + i + "@example.invalid").toList();

        assertThatThrownBy(() -> einrichten.einrichten("probe", "imap.example.invalid", 993,
                "archiv@example.invalid", "synthetisch", adressen))
                .isInstanceOf(MailEinrichten.Fehler.class).hasMessageContaining("20");
        assertThat(konfiguration.gespeichert).isFalse();
        List<String> argumente = new java.util.ArrayList<>(List.of("einrichten", "probe", "imap.example.invalid",
                Integer.toString(Postfach.STANDARD_PORT), "archiv@example.invalid"));
        argumente.addAll(adressen);
        try (var ausgabe = new java.io.PrintStream(new java.io.ByteArrayOutputStream())) {
            assertThat(new MailKommando(new MailKommandoTransaktion(einrichten, null, null, null, null, null))
                    .ausfuehren(argumente, () -> "test".toCharArray(), ausgabe))
                    .isEqualTo(1);
        }
    }

    @Test
    void einMandantenpostfachDarfNichtDasselbeSammelpostfachkontoVerwenden() {
        Register register = new Register();
        Konfiguration konfiguration = new Konfiguration();
        SammelpostfachPort sammelpostfach = new SammelpostfachPort();
        MailEinrichten einrichten = new MailEinrichten(register, konfiguration, schluessel(), sammelpostfach);

        assertThatThrownBy(() -> einrichten.einrichten("probe", "imap.example.invalid", 993,
                "archiv@example.invalid", "synthetisch", List.of("absender@example.invalid")))
                .isInstanceOf(MailEinrichten.Fehler.class)
                .hasMessage("Das IMAP-Konto ist bereits als Sammelpostfach eingerichtet");

        assertThat(sammelpostfach.gesperrt).isTrue();
        assertThat(konfiguration.gespeichert).isFalse();
    }

    @Test
    void globaleAbsenderadresseDarfKeinemAnderenMandantenGehoeren() {
        Register register = new Register();
        Konfiguration konfiguration = new Konfiguration();
        SammelpostfachPort sammelpostfach = new SammelpostfachPort();
        sammelpostfach.absenderBelegt = true;
        sammelpostfach.sammelpostfachEingerichtet = false;
        MailEinrichten einrichten = new MailEinrichten(register, konfiguration, schluessel(), sammelpostfach);

        assertThatThrownBy(() -> einrichten.einrichten("probe", "imap.example.invalid", 993,
                "archiv@example.invalid", "synthetisch", List.of("absender@example.invalid")))
                .isInstanceOf(MailEinrichten.Fehler.class)
                .hasMessage("Eine Zulassungsadresse ist bereits einem Mandanten zugeordnet");

        assertThat(konfiguration.gespeichert).isFalse();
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

    private static final class Register implements MandantRegister {
        @Override
        public boolean existiert(MandantCode code) {
            return code.equals(new MandantCode("probe"));
        }

        @Override
        public void eintragen(Mandant mandant) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<Mandant> aktive() {
            MandantCode code = new MandantCode("probe");
            return List.of(new Mandant(code, "Probe", code.schema(), "bucket", Geschaeftsjahresende.STANDARD, true));
        }

        @Override
        public Optional<Instant> erstellt(MandantCode code) {
            return Optional.empty();
        }
    }

    private static final class Konfiguration implements MailKonfigurationPort {
        private boolean gespeichert;

        @Override
        public Optional<Einstellung> laden(MandantCode mandant) {
            return Optional.empty();
        }

        @Override
        public void speichern(MandantCode mandant, Postfach postfach, byte[] passwortVerschluesselt,
                              Zulassungsliste zulassung) {
            gespeichert = true;
        }

        @Override
        public boolean abschalten(MandantCode mandant) {
            return false;
        }

        @Override
        public int fehlschlagZaehlen(MandantCode mandant) {
            return 0;
        }

        @Override
        public void erfolgreich(MandantCode mandant) {
        }
    }

    private static final class SammelpostfachPort implements SammelpostfachRegister {
        private boolean gesperrt;
        private boolean sammelpostfachEingerichtet = true;
        private boolean absenderBelegt;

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
            return false;
        }

        @Override
        public boolean alsSammelpostfachEingerichtet(Postfach postfach) {
            return sammelpostfachEingerichtet;
        }

        @Override
        public boolean absenderSpeichern(MandantCode mandant, Zulassungsliste zulassung) {
            return !absenderBelegt;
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
            throw new AssertionError("Konto darf nicht gespeichert werden");
        }

        @Override
        public boolean abschalten() {
            return false;
        }
    }
}
