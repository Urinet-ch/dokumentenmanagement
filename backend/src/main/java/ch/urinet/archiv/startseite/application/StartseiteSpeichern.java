package ch.urinet.archiv.startseite.application;

import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.startseite.domain.Startseitenanpassung;
import ch.urinet.archiv.startseite.domain.StartseitenElement;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;

import java.util.List;
import java.util.Set;

@ApplicationScoped
public class StartseiteSpeichern {

    private final StartseitenSpeicher speicher;
    private final ElementSichtbarkeit sichtbarkeit;
    private final StartseiteLesen lesen;

    public StartseiteSpeichern(StartseitenSpeicher speicher, ElementSichtbarkeit sichtbarkeit, StartseiteLesen lesen) {
        this.speicher = speicher;
        this.sichtbarkeit = sichtbarkeit;
        this.lesen = lesen;
    }

    @Transactional
    public StartseiteLesen.Ergebnis speichern(Benutzer benutzer, MandantCode mandant, int erwarteteVersion,
                                              List<Startseitenanpassung.ElementStatus> elemente) {
        if (elemente == null) {
            throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
        }
        Set<StartseitenElement> sichtbar = sichtbarkeit.sichtbar(benutzer, mandant);
        if (elemente.stream().anyMatch(element -> element == null || !sichtbar.contains(element.element()))) {
            throw new FachFehler(Fehlercode.NICHT_ERLAUBT);
        }
        Startseitenanpassung anpassung;
        try {
            anpassung = new Startseitenanpassung(elemente);
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
        }
        StartseitenSpeicher.Eintrag eintrag =
                speicher.ersetzen(benutzer.id(), erwarteteVersion, anpassung, sichtbar);
        return lesen.ausEintrag(eintrag, sichtbar);
    }
}
