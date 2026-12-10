package ch.urinet.archiv.integration.application.mail;

import ch.urinet.archiv.integration.domain.mail.Absenderpruefung;
import ch.urinet.archiv.integration.domain.mail.MailHerkunft;
import ch.urinet.archiv.integration.domain.mail.MailStatus;
import ch.urinet.archiv.mandant.domain.MandantCode;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Driven Port zur Tabelle {@code mail_eingang} (Spec 02, Req 1.5): je Message-ID eine Zeile. In derselben Transaktion
 * wie die Erfassung, damit eine Nachricht nie zweimal erfasst wird.
 */
public interface MailEingangRegister {

    Optional<MailStatus> status(MandantCode mandant, String messageId);

    /** @return {@code false}, wenn die Message-ID schon eingetragen ist (dann bleibt alles unverändert) */
    boolean eintragen(MandantCode mandant, String messageId, Optional<String> absender, Optional<String> betreff,
                      MailStatus status, MailHerkunft herkunft, Absenderpruefung absenderpruefung);

    default boolean eintragen(MandantCode mandant, String messageId, Optional<String> absender,
                              Optional<String> betreff, MailStatus status, MailHerkunft herkunft) {
        return eintragen(mandant, messageId, absender, betreff, status, herkunft,
                Absenderpruefung.NICHT_ERMITTELT);
    }

    default boolean eintragen(MandantCode mandant, String messageId, Optional<String> absender,
                              Optional<String> betreff, MailStatus status) {
        return eintragen(mandant, messageId, absender, betreff, status, MailHerkunft.POSTFACH,
                Absenderpruefung.NICHT_ERMITTELT);
    }

    /**
     * Setzt eine Mail nach erneuter Prüfung aus der Quarantäne auf {@code ERFASST}.
     *
     * @return {@code false}, wenn sie nicht (mehr) in der Quarantäne steht
     */
    boolean ausQuarantaene(MandantCode mandant, String messageId);

    /**
     * Übernimmt eine Nachricht aus der Quarantäne über Gmail und aktualisiert Herkunft, Absender und Betreff;
     * Absenderprüfungsdaten bleiben unverändert und beziehen sich weiterhin auf den ursprünglichen Empfang im
     * E-Mail-Eingang, nicht auf die aktualisierten Gmail-Angaben.
     *
     * @return {@code false}, wenn sie nicht (mehr) in der Quarantäne steht
     */
    boolean ausQuarantaeneGmail(MandantCode mandant, String messageId, Optional<String> absender,
                                Optional<String> betreff);

    void dokumenteSetzen(MandantCode mandant, String messageId, List<UUID> dokumente);
}
