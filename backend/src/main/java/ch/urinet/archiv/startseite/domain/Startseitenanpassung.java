package ch.urinet.archiv.startseite.domain;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/** Validierter, vom Standard abweichender Zustand eines Benutzers. */
public record Startseitenanpassung(List<ElementStatus> elemente) {

    public record ElementStatus(StartseitenElement element, ElementZustand zustand, Integer position) {
        public ElementStatus {
            Objects.requireNonNull(element);
            Objects.requireNonNull(zustand);
            if (zustand == ElementZustand.FAVORIT && (position == null || position < 1)
                    || zustand == ElementZustand.AUSGEBLENDET && position != null) {
                throw new IllegalArgumentException("Ungültige Elementposition");
            }
        }
    }

    public Startseitenanpassung {
        Objects.requireNonNull(elemente);
        elemente = List.copyOf(elemente);
        if (elemente.size() > StartseitenElement.katalog().size()) {
            throw new IllegalArgumentException("Zu viele Startseitenelemente");
        }
        Set<StartseitenElement> ids = new HashSet<>();
        Set<Integer> positionen = new HashSet<>();
        int favoriten = 0;
        for (ElementStatus element : elemente) {
            Objects.requireNonNull(element);
            if (!ids.add(element.element())) {
                throw new IllegalArgumentException("Doppeltes Startseitenelement");
            }
            if (element.zustand() == ElementZustand.FAVORIT) {
                favoriten++;
                if (!positionen.add(element.position())) {
                    throw new IllegalArgumentException("Doppelte Favoritenposition");
                }
            }
        }
        for (int position = 1; position <= favoriten; position++) {
            if (!positionen.contains(position)) {
                throw new IllegalArgumentException("Lückenhafte Favoritenreihenfolge");
            }
        }
    }
}
