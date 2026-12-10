package ch.urinet.archiv.startseite.application;

import ch.urinet.archiv.sicherheit.domain.Rolle;
import ch.urinet.archiv.startseite.domain.StartseitenElement;

import java.util.List;
import java.util.Map;

/** Standard-Favoriten für Benutzer ohne gespeicherte Anpassung. */
public final class StandardFavoriten {

    private static final Map<Rolle, List<StartseitenElement>> FAVORITEN = Map.of(
            Rolle.INHABER, List.of(StartseitenElement.EINGANGSKORB, StartseitenElement.ERFASSEN,
                    StartseitenElement.SUCHE),
            Rolle.GESCHAEFTSSTELLE, List.of(StartseitenElement.EINGANGSKORB, StartseitenElement.ERFASSEN,
                    StartseitenElement.SUCHE),
            Rolle.MITARBEITER, List.of(StartseitenElement.ERFASSEN, StartseitenElement.EINGANGSKORB),
            Rolle.TREUHAENDER, List.of(StartseitenElement.SUCHE, StartseitenElement.JAHRESEXPORT));

    private StandardFavoriten() {
    }

    public static List<StartseitenElement> fuer(Rolle rolle) {
        return rolle == null ? List.of() : FAVORITEN.getOrDefault(rolle, List.of());
    }
}
