package ch.urinet.archiv.integration.application.mail;

import ch.urinet.archiv.integration.application.mail.PostfachPort.Nachricht;
import ch.urinet.archiv.integration.application.mail.PostfachPort.Ziel;
import ch.urinet.archiv.integration.application.mail.PostfachPort.Abruf;
import ch.urinet.archiv.integration.domain.mail.Postfach;
import ch.urinet.archiv.integration.domain.mail.Absenderpruefung;
import ch.urinet.archiv.integration.domain.mail.SammelpostfachQuarantaeneGrund;
import ch.urinet.archiv.integration.domain.mail.Zulassungsliste;
import ch.urinet.archiv.mandant.application.MandantKontext;
import ch.urinet.archiv.mandant.application.MandantRegister;
import ch.urinet.archiv.mandant.domain.Geschaeftsjahresende;
import ch.urinet.archiv.mandant.domain.Mandant;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherheit.application.Verschluesselung;
import ch.urinet.archiv.verarbeitung.application.InhaberBenachrichtigung;
import ch.urinet.archiv.verarbeitung.application.PrueflaufRegister;
import ch.urinet.archiv.verarbeitung.domain.Befund;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;

class SammelpostfachAbrufTest {

    private static final MandantCode URINET = new MandantCode("urinet");
    private static final MandantCode VHF_GSK = new MandantCode("vhf-gsk");

    @Test
    void r1531s2() {
        Register register = new Register();
        register.absender.put("konto@example.invalid", URINET);
        Zulassungsliste liste = Zulassungsliste.aus(List.of("konto@example.invalid"));
        AbsenderZuordnung zuordnung = new AbsenderZuordnung(register);
        Optional<String> gueltig = Optional.of("Konto@example.invalid");
        Optional<String> ungueltig = Optional.of("\u212Aonto@example.invalid");
        assertThat(liste.zugelassen(gueltig)).isTrue();
        assertThat(zuordnung.mandant(gueltig)).contains(URINET);
        assertThat(liste.zugelassen(ungueltig)).isFalse();
        assertThat(zuordnung.mandant(ungueltig)).isEmpty();
    }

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
                new Mandanten(), kontext, new Schluessel(), postfach, verarbeitung, null, 50);

        postfach.nachrichten.add(mail("id-1", "PRIVAT@example.invalid", "Re: Urinet: Beleg", true));
        postfach.nachrichten.add(mail("id-2", "firma@example.invalid", "AW: VHF-GSK Beleg", true));
        postfach.nachrichten.add(mail("id-3", "privat@example.invalid", "Fwd: Rechnung", true));
        postfach.nachrichten.add(mail("id-4", "privat@example.invalid", "WG: vhf-gsk Rechnung", true));
        postfach.nachrichten.add(mail("id-5", "privat@example.invalid", "Re: urinet Rechnung", false));
        postfach.nachrichten.add(mail("id-6", "unbekannt@example.invalid", "Rechnung", true));
        postfach.nachrichten.add(mail("id-7", "inaktiv@example.invalid", "Rechnung", true));
        postfach.nachrichten.add(mail("id-8", "privat@example.invalid", "inaktiv Rechnung", true));

        abruf.abrufen();

        assertThat(verarbeitung.erfasst).containsExactly("urinet:id-1", "vhf-gsk:id-2", "urinet:id-3", "urinet:id-8");
        assertThat(verarbeitung.abgelehnt).containsExactly(
                "id-4:BETREFF_ABWEICHEND", "id-5:NICHT_BESTAETIGT",
                "id-6:ABSENDER", "id-7:ABSENDER");
        assertThat(kontext.mandanten).containsExactly(URINET, VHF_GSK, URINET, URINET);
    }

    @Test
    void globaleMessageIdVerhindertErfassungInEinemZweitenMandanten() {
        Register register = new Register();
        Erfassung erfassung = new Erfassung();
        SammelpostfachNachricht nachricht = new SammelpostfachNachricht(register, erfassung);
        Nachricht mail = mail("<duplicate@example.invalid>", "privat@example.invalid", "Beleg", true);

        assertThat(nachricht.erfassen(URINET, mail, "privat@example.invalid")).isEqualTo(Ziel.ARCHIVIERT);
        assertThat(nachricht.abweichendeZuordnung(mail, "privat@example.invalid", Optional.of(URINET))).isFalse();
        assertThat(nachricht.abweichendeZuordnung(mail, "andere@example.invalid", Optional.empty())).isTrue();
        assertThat(nachricht.abweichendeZuordnung(mail, "privat@example.invalid", Optional.of(VHF_GSK))).isTrue();
        assertThat(nachricht.erfassen(URINET, mail, "privat@example.invalid")).isEqualTo(Ziel.ARCHIVIERT);
        assertThat(nachricht.erfassen(URINET, mail, "andere@example.invalid")).isEqualTo(Ziel.QUARANTAENE);
        assertThat(nachricht.erfassen(VHF_GSK, mail, "privat@example.invalid")).isEqualTo(Ziel.QUARANTAENE);
        assertThat(nachricht.erfassen(VHF_GSK, mail, "firma@example.invalid")).isEqualTo(Ziel.QUARANTAENE);

        assertThat(erfassung.anzahl).isEqualTo(1);
        assertThat(register.eintraege).hasSize(1);
    }

    @Test
    void messageIdGiltUeberBeidePostfaecherInBeidenRichtungen() {
        Register register = new Register();
        Erfassung erfassung = new Erfassung();
        SammelpostfachNachricht verarbeitung = new SammelpostfachNachricht(register, erfassung);
        Zulassungsliste zulassung = Zulassungsliste.aus(List.of("privat@example.invalid"));
        Nachricht zuerstMandant = mail("id-mandant", "privat@example.invalid", "Beleg", true);
        Nachricht zuerstSammel = mail("id-sammel", "privat@example.invalid", "Beleg", true);

        assertThat(verarbeitung.mandantenpostfachErfassen(URINET, zuerstMandant, zulassung))
                .isEqualTo(Ziel.ARCHIVIERT);
        assertThat(verarbeitung.erfassen(VHF_GSK, zuerstMandant, "privat@example.invalid"))
                .isEqualTo(Ziel.QUARANTAENE);
        assertThat(verarbeitung.erfassen(URINET, zuerstSammel, "privat@example.invalid"))
                .isEqualTo(Ziel.ARCHIVIERT);
        assertThat(verarbeitung.mandantenpostfachErfassen(VHF_GSK, zuerstSammel, zulassung))
                .isEqualTo(Ziel.QUARANTAENE);
        assertThat(erfassung.anzahl).isEqualTo(2);
    }

    @Test
    void mandantenpostfachQuarantaeneReserviertKeineMessageId() {
        Register register = new Register();
        Erfassung erfassung = new Erfassung();
        erfassung.ziel = Ziel.QUARANTAENE;
        SammelpostfachNachricht verarbeitung = new SammelpostfachNachricht(register, erfassung);
        Nachricht mail = mail("id-q", "privat@example.invalid", "Beleg", false);

        assertThat(verarbeitung.mandantenpostfachErfassen(URINET, mail,
                Zulassungsliste.aus(List.of("privat@example.invalid")))).isEqualTo(Ziel.QUARANTAENE);
        assertThat(register.eintraege).isEmpty();
    }

    @Test
    void quarantaeneReserviertNichtUndKannErneutGeprueftWerden() {
        Register register = new Register();
        Erfassung erfassung = new Erfassung();
        SammelpostfachNachricht nachricht = new SammelpostfachNachricht(register, erfassung);
        Nachricht mail = mail("id-q", "privat@example.invalid", "Beleg", true);

        assertThat(nachricht.ablehnen(mail, SammelpostfachQuarantaeneGrund.ABSENDER)).isEqualTo(Ziel.QUARANTAENE);
        assertThat(register.eintraege).isEmpty();
        assertThat(nachricht.erfassen(URINET, mail, "privat@example.invalid")).isEqualTo(Ziel.ARCHIVIERT);
        assertThat(erfassung.anzahl).isEqualTo(1);
    }

    @Test
    void auchBeiQuarantaeneDurchErfassungBleibtKeineReservierung() {
        Register register = new Register();
        Erfassung erfassung = new Erfassung();
        erfassung.ziel = Ziel.QUARANTAENE;
        SammelpostfachNachricht nachricht = new SammelpostfachNachricht(register, erfassung);
        Nachricht mail = mail("id-q", "privat@example.invalid", "Beleg", true);

        assertThat(nachricht.erfassen(URINET, mail, "privat@example.invalid")).isEqualTo(Ziel.QUARANTAENE);
        assertThat(register.eintraege).isEmpty();
        erfassung.ziel = Ziel.ARCHIVIERT;
        assertThat(nachricht.erfassen(URINET, mail, "privat@example.invalid")).isEqualTo(Ziel.ARCHIVIERT);
        assertThat(erfassung.anzahl).isEqualTo(2);
    }

    @Test
    void abgelehnteZerlegungWirdBeimZugeordnetenMandantenVerbucht() {
        Register register = new Register();
        register.absender.put("privat@example.invalid", URINET);
        PostfachTest postfach = new PostfachTest();
        RecordingNachricht verarbeitung = new RecordingNachricht();
        Kontext kontext = new Kontext();
        postfach.zerlegung = true;
        SammelpostfachAbruf abruf = new SammelpostfachAbruf(register, new AbsenderZuordnung(register),
                new Mandanten(), kontext, new Schluessel(), postfach, verarbeitung, null, 50);

        abruf.abrufen();

        assertThat(verarbeitung.zerlegung).containsExactly("urinet:id-zerlegung");
        assertThat(kontext.mandanten).containsExactly(URINET);
    }

    @Test
    void srA42601GetrenntePhasen() {
        Register register = new Register();
        PostfachTest postfach = new PostfachTest();
        RecordingNachricht verarbeitung = new RecordingNachricht();
        Alarm alarm = new Alarm();
        SammelpostfachAbruf abruf = new SammelpostfachAbruf(register, new AbsenderZuordnung(register),
                new Mandanten(), new Kontext(), new Schluessel(), postfach, verarbeitung, alarm, 50);
        postfach.abruf = new Abruf(0, 1);
        abruf.abrufen();
        postfach.abruf = new Abruf(0, 0, 1);
        abruf.abrufen();
        postfach.abruf = new Abruf(0, 0);
        abruf.abrufen();
        assertThat(alarm.nachrichten).isEmpty();
        assertThat(alarm.abrufe).isEmpty();

        postfach.scheitern = true;
        for (int i = 0; i < MailEingang.MELDEN_NACH; i++) {
            abruf.abrufen();
        }
        assertThat(alarm.abrufe).containsExactly(6);

        postfach.scheitern = false;
        postfach.abruf = new Abruf(0, 0);
        abruf.abrufen();
        postfach.abruf = new Abruf(0, 1, 0, 1);
        abruf.abrufen();
        abruf.abrufen();
        assertThat(alarm.nachrichten).containsExactly(1);

        postfach.abruf = new Abruf(0, 0);
        abruf.abrufen();
        postfach.abruf = new Abruf(0, 1, 0, 1);
        abruf.abrufen();
        assertThat(alarm.nachrichten).containsExactly(1, 1);
        assertThat(alarm.abrufe).containsExactly(6);
    }

    @Test
    void srA42601AusfallzaehlerBeginntNachAbschaltenEineNeuePhase() {
        Register register = new Register();
        PostfachTest postfach = new PostfachTest();
        Alarm alarm = new Alarm();
        SammelpostfachAbruf abruf = new SammelpostfachAbruf(register, new AbsenderZuordnung(register),
                new Mandanten(), new Kontext(), new Schluessel(), postfach, new RecordingNachricht(), alarm, 50);
        postfach.scheitern = true;

        for (int i = 0; i < MailEingang.MELDEN_NACH; i++) {
            abruf.abrufen();
        }
        assertThat(alarm.abrufe).containsExactly(6);

        register.aktiv = false;
        abruf.abrufen();
        register.aktiv = true;
        register.geaendert = register.geaendert.plusSeconds(1);
        for (int i = 0; i < MailEingang.MELDEN_NACH; i++) {
            abruf.abrufen();
        }
        assertThat(alarm.abrufe).containsExactly(6, 6);
    }

    @Test
    void srA42601EinrichtenSetztAusfallzaehlerAuchOhneAbschaltenZurueck() {
        Register register = new Register();
        PostfachTest postfach = new PostfachTest();
        Alarm alarm = new Alarm();
        SammelpostfachAbruf abruf = new SammelpostfachAbruf(register, new AbsenderZuordnung(register),
                new Mandanten(), new Kontext(), new Schluessel(), postfach, new RecordingNachricht(), alarm, 50);
        postfach.scheitern = true;

        for (int i = 0; i < MailEingang.MELDEN_NACH; i++) {
            abruf.abrufen();
        }
        register.geaendert = register.geaendert.plusSeconds(1);
        for (int i = 0; i < MailEingang.MELDEN_NACH; i++) {
            abruf.abrufen();
        }

        assertThat(alarm.abrufe).containsExactly(6, 6);
    }

    @Test
    void abrufalarmWirdNachVersandfehlerWiederholtUndJeStoerungEinmalGesendet() {
        Register register = new Register();
        PostfachTest postfach = new PostfachTest();
        Alarm alarm = new Alarm();
        SammelpostfachAbruf abruf = new SammelpostfachAbruf(register, new AbsenderZuordnung(register),
                new Mandanten(), new Kontext(), new Schluessel(), postfach, new RecordingNachricht(), alarm, 50);
        postfach.scheitern = true;
        alarm.versandGelingt = false;
        for (int i = 0; i < MailEingang.MELDEN_NACH; i++) {
            abruf.abrufen();
        }
        assertThat(alarm.abrufe).containsExactly(6);

        alarm.versandGelingt = true;
        abruf.abrufen();
        abruf.abrufen();
        assertThat(alarm.abrufe).containsExactly(6, 7);

        postfach.scheitern = false;
        abruf.abrufen();
        postfach.scheitern = true;
        for (int i = 0; i < MailEingang.MELDEN_NACH; i++) {
            abruf.abrufen();
        }
        assertThat(alarm.abrufe).containsExactly(6, 7, 6);
    }

    @Test
    void nachrichtenalarmWirdNachVersandfehlerWiederholtUndNachErfolgNichtDoppeltGesendet() {
        Register register = new Register();
        PostfachTest postfach = new PostfachTest();
        Alarm alarm = new Alarm();
        SammelpostfachAbruf abruf = new SammelpostfachAbruf(register, new AbsenderZuordnung(register),
                new Mandanten(), new Kontext(), new Schluessel(), postfach, new RecordingNachricht(), alarm, 50);
        postfach.abruf = new Abruf(0, 1, 0, 1);
        alarm.versandGelingt = false;
        abruf.abrufen();
        abruf.abrufen();
        assertThat(alarm.nachrichten).containsExactly(1, 1);

        alarm.versandGelingt = true;
        abruf.abrufen();
        abruf.abrufen();
        assertThat(alarm.nachrichten).containsExactly(1, 1, 1);

        postfach.abruf = new Abruf(1, 0);
        abruf.abrufen();
        postfach.abruf = new Abruf(0, 1, 0, 1);
        abruf.abrufen();
        assertThat(alarm.nachrichten).containsExactly(1, 1, 1, 1);
    }

    private static Nachricht mail(String id, String absender, String betreff, boolean bestaetigt) {
        return new Nachricht(id, Optional.of(absender), Optional.of(betreff), Optional.empty(),
                Path.of("target", "synthetisch.eml"), List.of(), "synthetisch", bestaetigt);
    }

    private static final class Register implements SammelpostfachRegister {
        final Map<String, MandantCode> absender = new HashMap<>();
        final Map<String, MailEintrag> eintraege = new HashMap<>();
        boolean aktiv = true;
        Instant geaendert = Instant.EPOCH;

        @Override
        public Optional<Einstellung> laden() {
            return Optional.of(new Einstellung(new Postfach("imap.example.invalid", 993, "sammler@example.invalid"),
                    "enc".getBytes(), aktiv, geaendert));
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
        public Optional<MailEintrag> mailEintrag(String messageIdSha256) {
            return Optional.ofNullable(eintraege.get(messageIdSha256));
        }

        @Override
        public boolean mailMessageEintragen(String messageIdSha256, String adresse, MandantCode mandant) {
            return eintraege.putIfAbsent(messageIdSha256, new MailEintrag(adresse, mandant, null)) == null;
        }

        @Override
        public void mailZielSetzen(String messageIdSha256, Ziel ziel) {
            MailEintrag eintrag = eintraege.get(messageIdSha256);
            eintraege.put(messageIdSha256, new MailEintrag(eintrag.absender(), eintrag.mandant(), ziel));
        }

        @Override
        public void mailMessageLoeschen(String messageIdSha256) {
            eintraege.remove(messageIdSha256);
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
        boolean zerlegung;
        boolean scheitern;
        Abruf abruf;

        @Override
        public Abruf abrufen(Postfach postfach, String passwort, int max, Verarbeiter verarbeiter) {
            if (scheitern) {
                throw new PostfachNichtErreichbar("Anmeldung", new IllegalStateException());
            }
            if (zerlegung) {
                try {
                    verarbeiter.zerlegungAbgelehnt("id-zerlegung", Absenderpruefung.ausBestaetigung(true),
                            Optional.of("privat@example.invalid"));
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            }
            for (Nachricht mail : nachrichten) {
                try {
                    verarbeiter.verarbeiten(mail);
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            }
            return abruf == null ? new Abruf(nachrichten.size(), 0) : abruf;
        }
    }

    private static final class Alarm implements InhaberBenachrichtigung {
        final List<Integer> abrufe = new ArrayList<>();
        final List<Integer> nachrichten = new ArrayList<>();
        boolean versandGelingt = true;

        @Override public void archivierungGescheitert(MandantCode m, UUID d, UUID f) {
            throw new UnsupportedOperationException();
        }
        @Override public void prueflaufAbweichungen(MandantCode m, UUID l, PrueflaufRegister.Zaehler z,
                                                     List<PrueflaufRegister.Abweichung> e) {
            throw new UnsupportedOperationException();
        }
        @Override public void prueflaufAbgebrochen(MandantCode m, UUID l, int t,
                                                    PrueflaufRegister.Fortsetzung s,
                                                    PrueflaufRegister.Zaehler z,
                                                    List<PrueflaufRegister.Abweichung> e, UUID f) {
            throw new UnsupportedOperationException();
        }
        @Override public boolean alarm(MandantCode m, Befund b) {
            throw new UnsupportedOperationException();
        }
        @Override public boolean mailAbrufGestoert(MandantCode m, int n) {
            abrufe.add(n);
            return versandGelingt;
        }
        @Override public boolean mailNachrichtenGestoert(MandantCode m, int n) {
            nachrichten.add(n);
            return versandGelingt;
        }
        @Override public boolean sammelpostfachGestoert(int n) {
            abrufe.add(n);
            return versandGelingt;
        }
        @Override public boolean sammelpostfachNachrichtenGestoert(int n) {
            nachrichten.add(n);
            return versandGelingt;
        }
    }

    private static final class RecordingNachricht extends SammelpostfachNachricht {
        final List<String> erfasst = new ArrayList<>();
        final List<String> abgelehnt = new ArrayList<>();
        final List<String> zerlegung = new ArrayList<>();

        RecordingNachricht() {
            super(null, null);
        }

        @Override
        public boolean abweichendeZuordnung(Nachricht mail, String absender, Optional<MandantCode> mandant) {
            return false;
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

        @Override
        public void zerlegungAbgelehnt(MandantCode mandant, String messageId, Absenderpruefung pruefung) {
            zerlegung.add(mandant.wert() + ":" + messageId);
        }
    }

    private static final class Erfassung extends MailErfassen {
        int anzahl;
        Ziel ziel = Ziel.ARCHIVIERT;

        Erfassung() {
            super(null, null, null, null);
        }

        @Override
        public Ziel erfassen(MandantCode mandant, Nachricht mail,
                             ch.urinet.archiv.integration.domain.mail.Zulassungsliste zulassung) {
            anzahl++;
            return ziel;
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
