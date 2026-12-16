package ch.urinet.archiv.verarbeitung.adapter.out.mail;

import ch.urinet.archiv.gemeinsam.adapter.out.mail.Ueberwacht;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.verarbeitung.application.AuftragAlarm;
import ch.urinet.archiv.verarbeitung.application.AuftragAlarmVersand;
import io.quarkus.mailer.Mail;
import io.quarkus.mailer.Mailer;
import jakarta.enterprise.context.ApplicationScoped;
import org.eclipse.microprofile.config.Config;

import java.util.List;

@ApplicationScoped
public class MailAuftragAlarm implements AuftragAlarmVersand {
    private final Mailer mailer;
    private final Config config;

    public MailAuftragAlarm(@Ueberwacht Mailer mailer, Config config) {
        this.mailer = mailer;
        this.config = config;
    }

    @Override
    public void senden(MandantCode mandant, List<AuftragAlarm> auftraege) {
        if (config.getOptionalValue("quarkus.mailer.mock", Boolean.class).orElse(false)) {
            throw new IllegalStateException("Auftragsalarm benötigt einen Mailversand");
        }
        String empfaenger = config.getOptionalValue(MailInhaberBenachrichtigung.EMPFAENGER + mandant.wert(), String.class)
                .map(String::strip).filter(s -> !s.isEmpty())
                .orElseThrow(() -> new IllegalStateException("Kein Alarmempfänger konfiguriert"));
        StringBuilder text = new StringBuilder("Anzahl: ").append(auftraege.size()).append('\n');
        for (AuftragAlarm auftrag : auftraege) {
            text.append("Auftrag: ").append(auftrag.id()).append(", Typ: ").append(auftrag.typ())
                    .append(", Zeitpunkt: ").append(auftrag.zeitpunkt()).append(", Fehler-ID: ")
                    .append(auftrag.fehlerId().map(Object::toString).orElse("-")).append('\n');
        }
        mailer.send(Mail.withText(empfaenger, "UriNet Archiv: Fehlgeschlagene Aufträge", text.toString()));
    }
}
