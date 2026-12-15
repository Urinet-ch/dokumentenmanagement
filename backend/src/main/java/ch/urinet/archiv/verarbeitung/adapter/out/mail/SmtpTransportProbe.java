package ch.urinet.archiv.verarbeitung.adapter.out.mail;

import ch.urinet.archiv.verarbeitung.application.SmtpAnmeldeProbe;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.mail.MessagingException;
import jakarta.mail.Session;
import jakarta.mail.Transport;
import org.eclipse.microprofile.config.Config;
import org.jboss.logging.Logger;

import java.util.Properties;

@ApplicationScoped
class SmtpTransportProbe implements SmtpAnmeldeProbe {
    private static final Logger LOG = Logger.getLogger(SmtpTransportProbe.class);
    private final Config config;

    SmtpTransportProbe(Config config) {
        this.config = config;
    }

    @Override
    public Pruefung vorbereiten() {
        String host = config.getValue("quarkus.mailer.host", String.class);
        int port = config.getValue("quarkus.mailer.port", Integer.class);
        String benutzer = config.getValue("quarkus.mailer.username", String.class);
        String passwort = config.getValue("quarkus.mailer.password", String.class);
        return () -> pruefen(host, port, benutzer, passwort);
    }

    private static void pruefen(String host, int port, String benutzer, String passwort) throws MessagingException {
        Properties eigenschaften = new Properties();
        eigenschaften.setProperty("mail.smtp.auth", "true");
        eigenschaften.setProperty("mail.smtp.starttls.enable", "true");
        eigenschaften.setProperty("mail.smtp.starttls.required", "true");
        eigenschaften.setProperty("mail.smtp.ssl.checkserveridentity", "true");
        eigenschaften.setProperty("mail.smtp.connectiontimeout", "10000");
        eigenschaften.setProperty("mail.smtp.timeout", "10000");
        eigenschaften.setProperty("mail.smtp.writetimeout", "10000");
        eigenschaften.setProperty("mail.debug", "false");
        Session session = Session.getInstance(eigenschaften);
        Transport transport = session.getTransport("smtp");
        try {
            transport.connect(host, port, benutzer, passwort);
        } finally {
            try {
                transport.close();
            } catch (MessagingException fehler) {
                LOG.warn("SMTP-Anmeldetest: Kategorie VERBINDUNG_SCHLIESSEN");
            }
        }
    }
}
