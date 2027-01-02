package ch.urinet.archiv.integration.application.mail;

import ch.urinet.archiv.integration.domain.mail.MailKopf;
import ch.urinet.archiv.integration.domain.mail.Zulassungsliste;
import ch.urinet.archiv.mandant.domain.MandantCode;
import jakarta.enterprise.context.ApplicationScoped;

import java.util.List;
import java.util.Optional;

/** Bestimmt den aktiven Zielmandanten ausschliesslich aus der bestätigten, global zugelassenen Absenderadresse. */
@ApplicationScoped
public class AbsenderZuordnung {

    private final SammelpostfachRegister register;

    public AbsenderZuordnung(SammelpostfachRegister register) {
        this.register = register;
    }

    public Optional<MandantCode> mandant(Optional<String> absender) {
        return normalisieren(absender).flatMap(register::mandantFuerAbsender);
    }

    public Optional<String> normalisieren(Optional<String> absender) {
        Optional<String> sauber = MailKopf.wert(absender
                        .filter(a -> a.codePointCount(0, a.length()) <= MailKopf.MAX_ABSENDER)
                        .filter(a -> a.chars().allMatch(c -> c < 128)),
                MailKopf.MAX_ABSENDER);
        if (sauber.isEmpty()) {
            return Optional.empty();
        }
        try {
            String normalisiert = Zulassungsliste.aus(List.of(sauber.get())).adressen().iterator().next();
            return Optional.of(normalisiert);
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }
}
