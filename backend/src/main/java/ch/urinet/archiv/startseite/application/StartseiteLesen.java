package ch.urinet.archiv.startseite.application;

import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.startseite.domain.StartseitenElement;
import jakarta.enterprise.context.ApplicationScoped;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

@ApplicationScoped
public class StartseiteLesen {

    public record Katalogelement(StartseitenElement id, LocalDate eingefuehrt) {
    }

    public record Ergebnis(boolean angepasst, int version, Instant geaendertAm,
                           List<ch.urinet.archiv.startseite.domain.Startseitenanpassung.ElementStatus> elemente,
                           List<Katalogelement> katalog) {
        public Ergebnis {
            elemente = List.copyOf(elemente);
            katalog = List.copyOf(katalog);
        }
    }

    private final StartseitenSpeicher speicher;
    private final ElementSichtbarkeit sichtbarkeit;

    public StartseiteLesen(StartseitenSpeicher speicher, ElementSichtbarkeit sichtbarkeit) {
        this.speicher = speicher;
        this.sichtbarkeit = sichtbarkeit;
    }

    public Ergebnis lesen(Benutzer benutzer, MandantCode mandant) {
        Set<StartseitenElement> sichtbar = sichtbarkeit.sichtbar(benutzer, mandant);
        StartseitenSpeicher.Eintrag eintrag = speicher.lesen(benutzer.id());
        return ausEintrag(eintrag, sichtbar);
    }

    Ergebnis ausEintrag(StartseitenSpeicher.Eintrag eintrag, Set<StartseitenElement> sichtbar) {
        List<ch.urinet.archiv.startseite.domain.Startseitenanpassung.ElementStatus> elemente =
                eintrag.elemente().stream()
                        .filter(zustand -> !zustand.element().entfernt() && sichtbar.contains(zustand.element()))
                        .toList();
        List<Katalogelement> katalog = StartseitenElement.katalog().stream()
                .filter(sichtbar::contains)
                .map(element -> new Katalogelement(element, element.eingefuehrt())).toList();
        return new Ergebnis(eintrag.angepasst(), eintrag.version(), eintrag.geaendertAm(), elemente, katalog);
    }
}
