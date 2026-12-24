package ch.urinet.archiv.integration.application.mail;

import ch.urinet.archiv.gemeinsam.domain.KonfigurationUngueltig;
import ch.urinet.archiv.integration.domain.mail.Zulassungsliste;
import ch.urinet.archiv.mandant.domain.MandantCode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;

import java.util.List;
import java.util.Optional;

@ApplicationScoped
public class MailAbsenderVerwaltung {

    private final MailAbsenderRegister register;
    private final SammelpostfachRegister sammelpostfach;

    public MailAbsenderVerwaltung(MailAbsenderRegister register, SammelpostfachRegister sammelpostfach) {
        this.register = register;
        this.sammelpostfach = sammelpostfach;
    }

    public record Stand(String mandant, String sammeladresse, List<String> adressen) {
    }

    public record Aenderung(int vorher, int nachher) {
    }

    public Stand lesen(MandantCode mandant) {
        Optional<SammelpostfachRegister.Einstellung> postfach = sammelpostfach.laden();
        String adresse = postfach.filter(SammelpostfachRegister.Einstellung::aktiv)
                .map(e -> e.postfach().benutzer()).orElse(null);
        return new Stand(mandant.wert(), adresse, register.lesen(mandant));
    }

    @Transactional
    public Aenderung hinzufuegen(MandantCode mandant, String adresse) {
        String sauber = pruefen(adresse);
        register.sperren(mandant);
        List<String> bisher = register.lesen(mandant);
        if (bisher.contains(sauber)) {
            return new Aenderung(bisher.size(), bisher.size());
        }
        if (bisher.size() >= 20) {
            throw fehler("GRENZE", "Höchstens 20 Absenderadressen sind erlaubt.");
        }
        if (!register.hinzufuegen(mandant, sauber)) {
            throw fehler("BELEGT", "Adresse kann nicht zugelassen werden.");
        }
        return new Aenderung(bisher.size(), bisher.size() + 1);
    }

    @Transactional
    public Aenderung entfernen(MandantCode mandant, String adresse) {
        String sauber = pruefen(adresse);
        register.sperren(mandant);
        List<String> bisher = register.lesen(mandant);
        register.entfernen(mandant, sauber);
        return new Aenderung(bisher.size(), bisher.size() - (bisher.contains(sauber) ? 1 : 0));
    }

    private static String pruefen(String adresse) {
        try {
            return Zulassungsliste.vollstaendigeAdresse(adresse);
        } catch (IllegalArgumentException e) {
            throw fehler("ADRESSE", "Bitte eine vollständige Absenderadresse eingeben.");
        }
    }

    private static KonfigurationUngueltig fehler(String code, String meldung) {
        return new KonfigurationUngueltig(List.of(new KonfigurationUngueltig.Befund("adresse", code, meldung)));
    }
}
