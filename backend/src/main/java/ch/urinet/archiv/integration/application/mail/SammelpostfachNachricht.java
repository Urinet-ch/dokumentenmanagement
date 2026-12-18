package ch.urinet.archiv.integration.application.mail;

import ch.urinet.archiv.integration.application.mail.PostfachPort.Nachricht;
import ch.urinet.archiv.integration.application.mail.PostfachPort.Ziel;
import ch.urinet.archiv.integration.domain.mail.MailKopf;
import ch.urinet.archiv.integration.domain.mail.Absenderpruefung;
import ch.urinet.archiv.integration.domain.mail.SammelpostfachQuarantaeneGrund;
import ch.urinet.archiv.integration.domain.mail.Zulassungsliste;
import ch.urinet.archiv.mandant.domain.MandantCode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;
import org.jboss.logging.Logger;

import java.util.List;
import java.util.Locale;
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

    public boolean abweichendeZuordnung(Nachricht nachricht, String absender, Optional<MandantCode> mandant) {
        String id = MailKopf.messageId(nachricht.messageId())
                .orElseThrow(() -> new IllegalArgumentException("Nachricht ohne Message-ID"));
        return register.mailEintrag(MailKopf.sha256(id))
                .filter(e -> !e.absender().equals(absender)
                        || mandant.filter(m -> !m.equals(e.mandant())).isPresent())
                .isPresent();
    }

    @Transactional
    public Ziel erfassen(MandantCode mandant, Nachricht nachricht, String absender) {
        return gemeinsamErfassen(mandant, nachricht, absender, Zulassungsliste.aus(List.of(absender)));
    }

    @Transactional
    public Ziel mandantenpostfachErfassen(MandantCode mandant, Nachricht nachricht, Zulassungsliste zulassung) {
        if (!nachricht.absenderBestaetigt() || !zulassung.zugelassen(nachricht.absender())) {
            return erfassen.erfassen(mandant, nachricht, zulassung);
        }
        String absender = nachricht.absender().orElseThrow().strip().toLowerCase(Locale.ROOT);
        return gemeinsamErfassen(mandant, nachricht, absender, zulassung);
    }

    private Ziel gemeinsamErfassen(MandantCode mandant, Nachricht nachricht, String absender,
                                   Zulassungsliste zulassung) {
        String id = MailKopf.messageId(nachricht.messageId())
                .orElseThrow(() -> new IllegalArgumentException("Nachricht ohne Message-ID"));
        String hash = MailKopf.sha256(id);
        if (!register.mailMessageEintragen(hash, absender, mandant)) {
            SammelpostfachRegister.MailEintrag vorhanden = register.mailEintrag(hash).orElseThrow(
                    () -> new IllegalStateException("Sammelpostfach-Nachricht wird gleichzeitig verarbeitet"));
            if (!vorhanden.absender().equals(absender) || !vorhanden.mandant().equals(mandant)) {
                return ablehnen(id, SammelpostfachQuarantaeneGrund.MESSAGE_ID_ABSENDER_ABWEICHEND);
            }
            if (vorhanden.ziel() == null) {
                throw new IllegalStateException("Sammelpostfach-Nachricht wird gleichzeitig verarbeitet");
            }
            return vorhanden.ziel();
        }
        Ziel ziel = erfassen.erfassen(mandant, nachricht, zulassung);
        if (ziel == Ziel.QUARANTAENE) {
            register.mailMessageLoeschen(hash);
        } else {
            register.mailZielSetzen(hash, ziel);
        }
        return ziel;
    }

    @Transactional
    public Ziel ablehnen(Nachricht nachricht, SammelpostfachQuarantaeneGrund grund) {
        return ablehnen(nachricht.messageId(), grund);
    }

    @Transactional
    public void zerlegungAbgelehnt(MandantCode mandant, String messageId, Absenderpruefung pruefung) {
        erfassen.zerlegungAbgelehnt(mandant, messageId, pruefung);
        ablehnen(messageId, SammelpostfachQuarantaeneGrund.ZERLEGUNG);
    }

    @Transactional
    public Ziel ablehnen(String messageId, SammelpostfachQuarantaeneGrund grund) {
        String id = MailKopf.messageId(messageId)
                .orElseThrow(() -> new IllegalArgumentException("Nachricht ohne Message-ID"));
        String hash = MailKopf.sha256(id);
        LOG.infof("Sammelpostfach in Quarantäne: nachricht=%s grund=%s", hash.substring(0, 12), grund.name());
        return Ziel.QUARANTAENE;
    }
}
