package ch.urinet.archiv.integration.application.mail;

import ch.urinet.archiv.integration.application.mail.PostfachPort.Nachricht;
import ch.urinet.archiv.integration.application.mail.PostfachPort.Ziel;
import ch.urinet.archiv.integration.domain.mail.MailKopf;
import ch.urinet.archiv.integration.domain.mail.SammelpostfachQuarantaeneGrund;
import ch.urinet.archiv.integration.domain.mail.Zulassungsliste;
import ch.urinet.archiv.mandant.domain.MandantCode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;
import org.jboss.logging.Logger;

import java.util.List;
import java.util.Optional;

/** Verbucht die globale Message-ID und den Zielordner zusammen mit der Mandantenerfassung. */
@ApplicationScoped
public class SammelpostfachNachricht {

    private static final Logger LOG = Logger.getLogger(SammelpostfachNachricht.class);

    private final SammelpostfachRegister register;
    private final MailErfassen erfassen;

    public SammelpostfachNachricht(SammelpostfachRegister register, MailErfassen erfassen) {
        this.register = register;
        this.erfassen = erfassen;
    }

    @Transactional
    public Ziel erfassen(MandantCode mandant, Nachricht nachricht, String absender) {
        String id = MailKopf.messageId(nachricht.messageId())
                .orElseThrow(() -> new IllegalArgumentException("Nachricht ohne Message-ID"));
        String hash = MailKopf.sha256(id);
        Optional<Ziel> vorhanden = register.mailZiel(hash);
        if (vorhanden.isPresent()) {
            return vorhanden.get();
        }
        if (!register.mailMessageEintragen(hash)) {
            return register.mailZiel(hash).orElseThrow(
                    () -> new IllegalStateException("Sammelpostfach-Nachricht wird gleichzeitig verarbeitet"));
        }
        Ziel ziel = erfassen.erfassen(mandant, nachricht, Zulassungsliste.aus(List.of(absender)));
        register.mailZielSetzen(hash, ziel);
        return ziel;
    }

    @Transactional
    public Ziel ablehnen(Nachricht nachricht, SammelpostfachQuarantaeneGrund grund) {
        return ablehnen(nachricht.messageId(), grund);
    }

    @Transactional
    public Ziel ablehnen(String messageId, SammelpostfachQuarantaeneGrund grund) {
        String id = MailKopf.messageId(messageId)
                .orElseThrow(() -> new IllegalArgumentException("Nachricht ohne Message-ID"));
        String hash = MailKopf.sha256(id);
        Optional<Ziel> vorhanden = register.mailZiel(hash);
        if (vorhanden.isPresent()) {
            return vorhanden.get();
        }
        if (!register.mailMessageEintragen(hash)) {
            return register.mailZiel(hash).orElseThrow(
                    () -> new IllegalStateException("Sammelpostfach-Nachricht wird gleichzeitig verarbeitet"));
        }
        register.mailZielSetzen(hash, Ziel.QUARANTAENE);
        LOG.infof("Sammelpostfach in Quarantäne: nachricht=%s grund=%s", hash.substring(0, 12), grund.name());
        return Ziel.QUARANTAENE;
    }
}
