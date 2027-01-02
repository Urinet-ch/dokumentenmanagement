package ch.urinet.archiv.integration.application.mail;

import ch.urinet.archiv.integration.application.mail.PostfachPort.Ziel;
import ch.urinet.archiv.integration.domain.mail.MailKopf;
import ch.urinet.archiv.integration.domain.mail.Postfach;
import ch.urinet.archiv.integration.domain.mail.Zulassungsliste;
import ch.urinet.archiv.mandant.domain.MandantCode;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class AbsenderZuordnungTest {

    private static final MandantCode URINET = new MandantCode("urinet");
    private static final MandantCode VHF_GSK = new MandantCode("vhf-gsk");

    @Test
    void leereUnzulaessigeUndUeberlangeAbsenderFragenDasRegisterNicht() {
        AufzeichnendesRegister register = new AufzeichnendesRegister();
        AbsenderZuordnung zuordnung = new AbsenderZuordnung(register);

        assertThat(zuordnung.mandant(Optional.empty())).isEmpty();
        assertThat(zuordnung.mandant(Optional.of(""))).isEmpty();
        assertThat(zuordnung.mandant(Optional.of("keine adresse"))).isEmpty();
        assertThat(zuordnung.mandant(Optional.of("k\u00f6nto@example.invalid"))).isEmpty();
        assertThat(zuordnung.mandant(Optional.of("konto@example.invalid"
                + " ".repeat(MailKopf.MAX_ABSENDER)))).isEmpty();

        assertThat(register.abfragen).isEmpty();
    }

    @Test
    void gueltigerAbsenderWirdVorDerRegisterabfrageNormalisiert() {
        AufzeichnendesRegister register = new AufzeichnendesRegister();
        register.mandanten.put("konto@example.invalid", URINET);

        assertThat(new AbsenderZuordnung(register).mandant(Optional.of("  Konto@Example.Invalid  ")))
                .contains(URINET);

        assertThat(register.abfragen).containsExactly("konto@example.invalid");
    }

    @Test
    void gibtAusschliesslichDieRegisterzuordnungFuerBeideMandantenZurueck() {
        AufzeichnendesRegister register = new AufzeichnendesRegister();
        register.mandanten.put("eins@example.invalid", URINET);
        register.mandanten.put("zwei@example.invalid", VHF_GSK);
        AbsenderZuordnung zuordnung = new AbsenderZuordnung(register);

        assertThat(zuordnung.mandant(Optional.of("eins@example.invalid"))).contains(URINET);
        assertThat(zuordnung.mandant(Optional.of("zwei@example.invalid"))).contains(VHF_GSK);
        assertThat(zuordnung.mandant(Optional.of("unbekannt@example.invalid"))).isEmpty();

        assertThat(register.abfragen).containsExactly(
                "eins@example.invalid", "zwei@example.invalid", "unbekannt@example.invalid");
    }

    private static final class AufzeichnendesRegister implements SammelpostfachRegister {
        private final Map<String, MandantCode> mandanten = new HashMap<>();
        private final List<String> abfragen = new ArrayList<>();

        @Override
        public Optional<Einstellung> laden() {
            return Optional.empty();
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
            return false;
        }

        @Override
        public Optional<MandantCode> mandantFuerAbsender(String adresse) {
            abfragen.add(adresse);
            return Optional.ofNullable(mandanten.get(adresse));
        }

        @Override
        public Optional<MailEintrag> mailEintrag(String messageIdSha256) {
            return Optional.empty();
        }

        @Override
        public boolean mailMessageEintragen(String messageIdSha256, String absender, MandantCode mandant) {
            return false;
        }

        @Override
        public void mailZielSetzen(String messageIdSha256, Ziel ziel) {
        }

        @Override
        public void mailMessageLoeschen(String messageIdSha256) {
        }

        @Override
        public void speichern(Postfach postfach, byte[] passwortVerschluesselt) {
        }

        @Override
        public boolean abschalten() {
            return false;
        }
    }
}
