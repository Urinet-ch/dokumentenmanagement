package ch.urinet.archiv.verarbeitung.adapter.out.mail;

import ch.urinet.archiv.gemeinsam.adapter.out.mail.Ueberwacht;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.verarbeitung.application.AuftragAlarm;
import ch.urinet.archiv.verarbeitung.application.AuftragAlarmVersand;
import ch.urinet.archiv.verarbeitung.application.AuftragAlarmSpeicher;
import io.quarkus.mailer.Mail;
import io.quarkus.mailer.Mailer;
import jakarta.enterprise.context.ApplicationScoped;
import org.eclipse.microprofile.config.Config;

import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.time.Instant;

@ApplicationScoped
public class MailAuftragAlarm implements AuftragAlarmVersand {
    private final Mailer mailer;
    private final Config config;

    public MailAuftragAlarm(@Ueberwacht Mailer mailer, Config config) {
        this.mailer = mailer;
        this.config = config;
    }

    @Override
    public void senden(MandantCode mandant, AuftragAlarmSpeicher.Buendel buendel) {
        StringBuilder text = new StringBuilder("Mandant: ").append(mandant.wert())
                .append("\nAnzahl: ").append(buendel.gesamtzahl()).append('\n');
        for (AuftragAlarm auftrag : buendel.auftraege()) {
            text.append("Auftrag: ").append(auftrag.id()).append(", Typ: ").append(auftrag.typ())
                    .append(", Zeitpunkt: ").append(auftrag.zeitpunkt()).append(", Fehler-ID: ")
                    .append(auftrag.fehlerId().map(Object::toString).orElse("-")).append('\n');
        }
        senden(mandant, "UriNet Archiv: Fehlgeschlagene Aufträge", text.toString());
    }

    public void testSenden(MandantCode mandant, Instant zeitpunkt) {
        senden(mandant, "Testalarm Auftragsüberwachung",
                "Testalarm Auftragsüberwachung\nZeitpunkt: " + zeitpunkt + "\nMandant: " + mandant.wert() + "\n");
    }

    private void senden(MandantCode mandant, String betreff, String text) {
        if (config.getOptionalValue("quarkus.mailer.mock", Boolean.class).orElse(false)) {
            throw new IllegalStateException("Auftragsalarm benötigt einen Mailversand");
        }
        String empfaenger = config.getOptionalValue(MailInhaberBenachrichtigung.EMPFAENGER + mandant.wert(), String.class)
                .map(String::strip).filter(s -> !s.isEmpty())
                .orElseThrow(() -> new IllegalStateException("Kein Alarmempfänger konfiguriert"));
        Mail mail = Mail.withText(empfaenger, betreff, text);
        FutureTask<Void> versand = new FutureTask<>(() -> {
            mailer.send(mail);
            return null;
        });
        Thread.ofVirtual().name("auftrag-alarm-mail").start(versand);
        try {
            versand.get(60, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            versand.cancel(true);
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Auftragsalarm-Versand unterbrochen", e);
        } catch (TimeoutException e) {
            versand.cancel(true);
            throw new IllegalStateException("Zeitgrenze des Auftragsalarm-Versands erreicht", e);
        } catch (ExecutionException e) {
            throw new IllegalStateException("Auftragsalarm-Versand fehlgeschlagen", e.getCause());
        }
    }
}
