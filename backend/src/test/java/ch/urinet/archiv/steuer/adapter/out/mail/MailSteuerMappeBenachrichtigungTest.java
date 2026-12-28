package ch.urinet.archiv.steuer.adapter.out.mail;

import ch.urinet.archiv.mandant.domain.MandantCode;
import io.quarkus.mailer.Mail;
import io.smallrye.config.SmallRyeConfigBuilder;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class MailSteuerMappeBenachrichtigungTest {
    @Test
    void mailEnthaeltExportIdUndAnmeldeschrittZurSteueruebersicht() {
        UUID id = UUID.fromString("288f8fb7-43dd-45d5-a040-9a9d8b8b8506");
        List<Mail> gesendet = new ArrayList<>();
        SmallRyeConfigBuilder config = new SmallRyeConfigBuilder()
                .withDefaultValue("archiv.benachrichtigung.empfaenger.vhf-gsk", "stelle@example.invalid");
        MailSteuerMappeBenachrichtigung benachrichtigung = new MailSteuerMappeBenachrichtigung(
                mails -> gesendet.addAll(List.of(mails)), config.build(), "https://archiv.example.invalid/");

        benachrichtigung.fertig(new MandantCode("vhf-gsk"), 2026, id);

        assertThat(gesendet).singleElement().satisfies(mail -> {
            assertThat(mail.getTo()).containsExactly("stelle@example.invalid");
            assertThat(mail.getSubject()).isEqualTo("UriNet Archiv: Steuer-Mappe " + id + " bereit");
            assertThat(mail.getText()).isEqualTo("Die Steuer-Mappe " + id + " ist bereit.\n\n"
                    + "Melden Sie sich im UriNet Archiv an und öffnen Sie die Steuerübersicht:\n"
                    + "https://archiv.example.invalid/steuer?mappe=" + id + "\n");
            assertThat(mail.getText()).doesNotContain("Betrag", "Partner", "Kategorie", "Dokument", "PDF");
        });
    }
}
