package ch.urinet.archiv.startseite.domain;

import java.util.List;
import java.util.Map;

/** Standard-Favoriten für Benutzer ohne gespeicherte Anpassung. */
public final class StandardFavoriten {

    private static final Map<String, List<StartseitenElement>> FAVORITEN = Map.of(
            "INHABER", List.of(StartseitenElement.EINGANGSKORB, StartseitenElement.ERFASSEN,
                    StartseitenElement.SUCHE),
            "GESCHAEFTSSTELLE", List.of(StartseitenElement.EINGANGSKORB, StartseitenElement.ERFASSEN,
                    StartseitenElement.SUCHE),
            "MITARBEITER", List.of(StartseitenElement.ERFASSEN, StartseitenElement.EINGANGSKORB),
            "TREUHAENDER", List.of(StartseitenElement.SUCHE, StartseitenElement.JAHRESEXPORT));

    private StandardFavoriten() {
    }

    public static List<StartseitenElement> fuer(String rollenCode) {
        return FAVORITEN.get(rollenCode);
    }
}
