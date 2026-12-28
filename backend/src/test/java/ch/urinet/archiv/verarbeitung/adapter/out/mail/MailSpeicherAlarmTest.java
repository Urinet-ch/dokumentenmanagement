package ch.urinet.archiv.verarbeitung.adapter.out.mail;

import ch.urinet.archiv.verarbeitung.application.SpeicherMessung;
import ch.urinet.archiv.verarbeitung.application.SpeicherUeberwachung.Stufe;
import io.quarkus.mailer.Mail;
import io.smallrye.config.SmallRyeConfigBuilder;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Die Mail nennt nur Bereich, Prozent und Mengen, keine Betriebsangaben (Req 16.5, 16.7). */
class MailSpeicherAlarmTest {

    private static final long MIB = 1024 * 1024;
    private static final SpeicherMessung MESSUNG = new SpeicherMessung("Metaspace", 167 * MIB, 192 * MIB);

    @Test
    @Tag("req-16.5")
    void textNenntBereichProzentUndMengen() {
        assertThat(MailSpeicherAlarm.betreff("API", Stufe.WARNUNG, MESSUNG))
                .isEqualTo("UriNet Archiv: Speicher der API knapp (Metaspace 86 %)");
        assertThat(MailSpeicherAlarm.text("API", Stufe.WARNUNG, MESSUNG))
                .startsWith("Speicher der API knapp: Metaspace bei 86 % (167 von 192 MiB).")
                .contains("Prüfen Sie das Limit der betroffenen JVM-Einstellung und erhöhen Sie es bei Bedarf;");
        assertThat(MailSpeicherAlarm.betreff("API", Stufe.KRITISCH, MESSUNG)).contains("kritisch");
    }

    @Test
    @Tag("req-16.5")
    void bezeichnungNachRolle() {
        assertThat(MailSpeicherAlarm.bezeichnung("api")).isEqualTo("API");
        assertThat(MailSpeicherAlarm.bezeichnung("worker")).isEqualTo("Worker");
        assertThat(MailSpeicherAlarm.bezeichnung("api, worker")).isEqualTo("API und Worker");
    }

    @Test
    @Tag("req-16.5")
    void scanEingangAlarmNenntNurStufeUndFreienPlatz() {
        List<Mail> gesendet = new ArrayList<>();
        var config = new SmallRyeConfigBuilder()
                .withDefaultValue(MailInhaberBenachrichtigung.EMPFAENGER + "urinet", "betrieb@example.invalid")
                .build();
        MailSpeicherAlarm alarm = new MailSpeicherAlarm(mails -> gesendet.addAll(List.of(mails)), config,
                "urinet", "worker");

        assertThat(alarm.scanEingangPlatzKnapp(Stufe.KRITISCH, 32L * MIB)).isTrue();

        assertThat(gesendet).singleElement().satisfies(mail -> {
            assertThat(mail.getSubject()).isEqualTo("UriNet Archiv: Scan-Eingang Speicher kritisch");
            assertThat(mail.getText()).contains("kritisch (32 MiB frei)")
                    .doesNotContain("@", "://", "Host", "Pfad");
        });
    }
}
