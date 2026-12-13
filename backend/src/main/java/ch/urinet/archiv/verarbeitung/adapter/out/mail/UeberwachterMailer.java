package ch.urinet.archiv.verarbeitung.adapter.out.mail;

import ch.urinet.archiv.verarbeitung.adapter.in.kennzahlen.MicrometerMailVersandKennzahl;
import io.quarkus.mailer.Mail;
import io.quarkus.mailer.Mailer;
import org.eclipse.microprofile.config.Config;

public class UeberwachterMailer implements Mailer {
    private final Mailer mailer;
    private final MicrometerMailVersandKennzahl kennzahl;
    private final Config config;

    public UeberwachterMailer(Mailer mailer, MicrometerMailVersandKennzahl kennzahl, Config config) {
        this.mailer = mailer;
        this.kennzahl = kennzahl;
        this.config = config;
    }

    @Override
    public void send(Mail... mails) {
        boolean konfiguriert = mails.length > 0 && konfiguriert(config);
        try {
            mailer.send(mails);
            if (konfiguriert) {
                kennzahl.erfolg();
            }
        } catch (RuntimeException fehler) {
            if (konfiguriert) {
                if (SmtpErgebnis.aus(fehler) == SmtpErgebnis.ANMELDUNG) {
                    kennzahl.anmeldungsfehler();
                } else {
                    kennzahl.unbekannt();
                }
            }
            throw fehler;
        }
    }

    static boolean konfiguriert(Config config) {
        return config.getOptionalValue("quarkus.mailer.password", String.class)
                .filter(wert -> !wert.isBlank()).isPresent();
    }
}
