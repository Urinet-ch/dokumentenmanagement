package ch.urinet.archiv.verarbeitung.adapter.out.mail;

import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.verarbeitung.domain.Befund;
import io.quarkus.mailer.Mail;
import io.smallrye.config.SmallRyeConfigBuilder;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class MailInhaberBenachrichtigungMehrereMandantenTest {

    @Test
    void manifestAlarmVerwendetJeMandantEmpfaengerUndBetreff() {
        MandantCode urinet = new MandantCode("urinet");
        MandantCode vhfGsk = new MandantCode("vhf-gsk");
        List<Mail> gesendet = new ArrayList<>();
        var config = new SmallRyeConfigBuilder()
                .withDefaultValue(MailInhaberBenachrichtigung.EMPFAENGER + urinet.wert(), "urinet@example.invalid")
                .withDefaultValue(MailInhaberBenachrichtigung.EMPFAENGER + vhfGsk.wert(), "vhf-gsk@example.invalid")
                .build();
        var benachrichtigung = new MailInhaberBenachrichtigung(
                mails -> gesendet.addAll(List.of(mails)), config, urinet.wert());
        var befund = new Befund(Befund.Quelle.MANIFEST, "2026-12-30", "FEHLT");

        assertThat(benachrichtigung.alarm(urinet, befund)).isTrue();
        assertThat(benachrichtigung.alarm(vhfGsk, befund)).isTrue();

        assertThat(gesendet).extracting(Mail::getTo)
                .containsExactly(List.of("urinet@example.invalid"), List.of("vhf-gsk@example.invalid"));
        assertThat(gesendet).extracting(Mail::getSubject)
                .containsExactly("UriNet Archiv: Manifest 2026-12-30 für urinet FEHLT",
                        "UriNet Archiv: Manifest 2026-12-30 für vhf-gsk FEHLT");
    }
}
