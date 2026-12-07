package ch.urinet.archiv.startseite.application;

import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;

@ApplicationScoped
public class StartseiteZuruecksetzen {

    private final StartseitenSpeicher speicher;

    public StartseiteZuruecksetzen(StartseitenSpeicher speicher) {
        this.speicher = speicher;
    }

    @Transactional
    public void zuruecksetzen(Benutzer benutzer, int erwarteteVersion) {
        if (!speicher.zuruecksetzen(benutzer.id(), erwarteteVersion)) {
            throw new FachFehler(Fehlercode.VERSION_KONFLIKT);
        }
    }
}
