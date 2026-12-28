package ch.urinet.archiv.steuer.adapter.out.mail;

import ch.urinet.archiv.steuer.application.SteuerMappeBenachrichtigung;
import ch.urinet.archiv.mandant.domain.MandantCode;
import io.quarkus.mailer.Mail;
import ch.urinet.archiv.gemeinsam.adapter.out.mail.Ueberwacht;
import io.quarkus.mailer.Mailer;
import jakarta.enterprise.context.ApplicationScoped;
import org.eclipse.microprofile.config.Config;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

import java.util.Optional;
import java.util.UUID;

@ApplicationScoped
public class MailSteuerMappeBenachrichtigung implements SteuerMappeBenachrichtigung {
    private static final String EMPFAENGER = "archiv.benachrichtigung.empfaenger.";
    private static final Logger LOG = Logger.getLogger(MailSteuerMappeBenachrichtigung.class);
    private final Mailer mailer;
    private final Config config;
    private final String adresse;

    public MailSteuerMappeBenachrichtigung(@Ueberwacht Mailer mailer, Config config,
                                           @ConfigProperty(name = "archiv.adresse") String adresse) {
        this.mailer = mailer;
        this.config = config;
        this.adresse = adresse.endsWith("/") ? adresse.substring(0, adresse.length() - 1) : adresse;
    }

    @Override
    public void fertig(MandantCode mandant, int steuerjahr, UUID mappeId) {
        Optional<String> empfaenger = config.getOptionalValue(EMPFAENGER + mandant.wert(), String.class)
                .map(String::strip).filter(s -> !s.isEmpty());
        if (empfaenger.isEmpty()) {
            LOG.warnf("Steuer-Mappe %s fertig; kein Empfänger für die Benachrichtigung konfiguriert", mappeId);
            return;
        }
        try {
            String link = adresse + "/steuer?mappe=" + mappeId;
            mailer.send(Mail.withText(empfaenger.get(), betreff(mappeId),
                    "Die Steuer-Mappe " + mappeId + " ist bereit.\n\n"
                            + "Melden Sie sich im UriNet Archiv an und öffnen Sie die Steuerübersicht:\n"
                            + link + "\n"));
            LOG.infof("Steuer-Mappe %s gemeldet", mappeId);
        } catch (RuntimeException e) {
            LOG.warnf("Meldung zur Steuer-Mappe %s nicht versandt (%s)", mappeId, e.getClass().getName());
        }
    }

    static String betreff(UUID mappeId) {
        return "UriNet Archiv: Steuer-Mappe " + mappeId + " bereit";
    }
}
