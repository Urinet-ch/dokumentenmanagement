package ch.urinet.archiv.verarbeitung.adapter.out.mail;

import ch.urinet.archiv.gemeinsam.adapter.out.mail.Ueberwacht;
import ch.urinet.archiv.verarbeitung.adapter.in.kennzahlen.MicrometerMailVersandKennzahl;
import io.quarkus.mailer.Mailer;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Produces;
import org.eclipse.microprofile.config.Config;

@ApplicationScoped
class UeberwachterMailerProduzent {
    @Produces
    @Ueberwacht
    Mailer mailer(Mailer delegate, MicrometerMailVersandKennzahl kennzahl, Config config) {
        return new UeberwachterMailer(delegate, kennzahl, config);
    }
}
