package ch.urinet.archiv.integration.application.mail;

import ch.urinet.archiv.integration.application.mail.PostfachPort.Nachricht;
import ch.urinet.archiv.integration.application.mail.PostfachPort.Ziel;
import ch.urinet.archiv.integration.domain.mail.Postfach;
import ch.urinet.archiv.integration.domain.mail.SammelpostfachQuarantaeneGrund;
import ch.urinet.archiv.integration.domain.mail.Zulassungsliste;
import ch.urinet.archiv.mandant.application.MandantKontext;
import ch.urinet.archiv.mandant.application.MandantRegister;
import ch.urinet.archiv.mandant.domain.Geschaeftsjahresende;
import ch.urinet.archiv.mandant.domain.Mandant;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherheit.application.Verschluesselung;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;

class SammelpostfachAbrufTest {

    private static final MandantCode URINET = new MandantCode("urinet");
    private static final MandantCode VHF_GSK = new MandantCode("vhf-gsk");

    @Test
    void absenderBestimmtMandantBetreffWeistNurBeiFremdemAktivemCodeZurueck() {
        Register register = new Register();
        register.absender.put("privat@example.invalid", URINET);
        register.absender.put("firma@example.invalid", VHF_GSK);
        register.absender.put("inaktiv@example.invalid", new MandantCode("inaktiv"));
        PostfachTest postfach = new PostfachTest();
        RecordingNachricht verarbeitung = new RecordingNachricht();
        Kontext kontext = new Kontext();
        SammelpostfachAbruf abruf = new SammelpostfachAbruf(register, new AbsenderZuordnung(register),
                new Mandanten(), kontext, new Schluessel(), postfach, verarbeitung, 50);

        postfach.nachrichten.add(mail("id-1", "PRIVAT@example.invalid", "Re: Urinet: Beleg", true));
        postfach.nachrichten.add(mail("id-2", "firma@example.invalid", "AW: VHF-GSK Beleg", true));
        postfach.nachrichten.add(mail("id-3", "privat@example.invalid", "Fwd: Rechnung", true));
        postfach.nachrichten.add(mail("id-4", "privat@example.invalid", "WG: vhf-gsk Rechnung", true));
        postfach.nachrichten.add(mail("id-5", "privat@example.invalid", "Re: urinet Rechnung", false));
        postfach.nachrichten.add(mail("id-6", "unbekannt@example.invalid", "Rechnung", true));
        postfach.nachrichten.add(mail("id-7", "inaktiv@example.invalid", "Rechnung", true));

        abruf.abrufen();

        assertThat(verarbeitung.erfasst).containsExactly("urinet:id-1", "vhf-gsk:id-2", "urinet:id-3");
        assertThat(verarbeitung.abgelehnt).containsExactly(
                "id-4:BETREFF_ABWEICHEND", "id-5:NICHT_BESTAETIGT",
                "id-6:ABSENDER", "id-7:ABSENDER");
        assertThat(kontext.mandanten).containsExactly(URINET, VHF_GSK, URINET);
    }

    @Test
    void globaleMessageIdVerhindertErfassungInEinemZweitenMandanten() {
        Register register = new Register();
        Erfassung erfassung = new Erfassung();
        SammelpostfachNachricht nachricht = new SammelpostfachNachricht(register, erfassung);
        Nachricht mail = mail("<duplicate@example.invalid>", "privat@example.invalid", "Beleg", true);

        assertThat(nachricht.erfassen(URINET, mail, "privat@example.invalid")).isEqualTo(Ziel.ARCHIVIERT);
        assertThat(nachricht.erfassen(VHF_GSK, mail, "privat@example.invalid")).isEqualTo(Ziel.ARCHIVIERT);

        assertThat(erfassung.anzahl).isEqualTo(1);
        assertThat(register.ziele).hasSize(1);
    }

    private static Nachricht mail(String id, String absender, String betreff, boolean bestaetigt) {
        return new Nachricht(id, Optional.of(absender), Optional.of(betreff), Optional.empty(),
                Path.of("target", "synthetisch.eml"), List.of(), "synthetisch", bestaetigt);
    }

    private static final class Register implements SammelpostfachRegister {
        final Map<String, MandantCode> absender = new HashMap<>();
        final Set<String> messageIds = new HashSet<>();
        final Map<String, Ziel> ziele = new HashMap<>();

        @Override
        public Optional<Einstellung> laden() {
            return Optional.of(new Einstellung(new Postfach("imap.example.invalid", 993, "sammler@example.invalid"),
                    "enc".getBytes(), true));
        }

        @Override
        public void kontoSperren(Postfach postfach) {
        }

        @Override
        public boolean alsMandantenpostfachEingerichtet(Postfach postfach) {
            return false;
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
            return Optional.ofNullable(absender.get(adresse));
        }

        @Override
        public Optional<Ziel> mailZiel(String messageIdSha256) {
            return Optional.ofNullable(ziele.get(messageIdSha256));
        }

        @Override
        public boolean mailMessageEintragen(String messageIdSha256) {
            return messageIds.add(messageIdSha256);
        }

        @Override
        public void mailZielSetzen(String messageIdSha256, Ziel ziel) {
            ziele.put(messageIdSha256, ziel);
        }

        @Override
        public void speichern(Postfach postfach, byte[] passwortVerschluesselt) {
        }

        @Override
        public boolean abschalten() {
            return false;
        }
    }

    private static final class PostfachTest implements PostfachPort {
        final List<Nachricht> nachrichten = new ArrayList<>();

        @Override
        public Abruf abrufen(Postfach postfach, String passwort, int max, Verarbeiter verarbeiter) {
            for (Nachricht mail : nachrichten) {
                try {
                    verarbeiter.verarbeiten(mail);
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            }
            return new Abruf(nachrichten.size(), 0);
        }
    }

    private static final class RecordingNachricht extends SammelpostfachNachricht {
        final List<String> erfasst = new ArrayList<>();
        final List<String> abgelehnt = new ArrayList<>();

        RecordingNachricht() {
            super(null, null);
        }

        @Override
        public Ziel erfassen(MandantCode mandant, Nachricht mail, String absender) {
            erfasst.add(mandant.wert() + ":" + mail.messageId());
            return Ziel.ARCHIVIERT;
        }

        @Override
        public Ziel ablehnen(Nachricht mail, SammelpostfachQuarantaeneGrund grund) {
            abgelehnt.add(mail.messageId() + ":" + grund.name());
            return Ziel.QUARANTAENE;
        }

        @Override
        public Ziel ablehnen(String messageId, SammelpostfachQuarantaeneGrund grund) {
            abgelehnt.add(messageId + ":" + grund.name());
            return Ziel.QUARANTAENE;
        }
    }

    private static final class Erfassung extends MailErfassen {
        int anzahl;

        Erfassung() {
            super(null, null, null, null);
        }

        @Override
        public Ziel erfassen(MandantCode mandant, Nachricht mail,
                             ch.urinet.archiv.integration.domain.mail.Zulassungsliste zulassung) {
            anzahl++;
            return Ziel.ARCHIVIERT;
        }
    }

    private static final class Mandanten implements MandantRegister {
        @Override
        public boolean existiert(MandantCode code) {
            return true;
        }

        @Override
        public void eintragen(Mandant mandant) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<Mandant> aktive() {
            return List.of(
                    new Mandant(URINET, "UriNet", URINET.schema(), "b", Geschaeftsjahresende.STANDARD, true),
                    new Mandant(VHF_GSK, "VHF-GSK", VHF_GSK.schema(), "b", Geschaeftsjahresende.STANDARD, true));
        }

        @Override
        public Optional<java.time.Instant> erstellt(MandantCode code) {
            return Optional.empty();
        }
    }

    private static final class Kontext extends MandantKontext {
        final List<MandantCode> mandanten = new ArrayList<>();

        Kontext() {
            super(null, null, null);
        }

        @Override
        public <T> T mit(MandantCode code, Supplier<T> arbeit) {
            mandanten.add(code);
            return arbeit.get();
        }
    }

    private static final class Schluessel implements Verschluesselung {
        @Override
        public boolean verfuegbar() {
            return true;
        }

        @Override
        public byte[] verschluesseln(byte[] klartext, String bezug) {
            return klartext;
        }

        @Override
        public byte[] entschluesseln(byte[] chiffrat, String bezug) {
            return "synthetisch".getBytes();
        }
    }
}
