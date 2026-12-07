package ch.urinet.archiv.sicherheit.application;

import ch.urinet.archiv.sicherheit.domain.Benutzer;

import java.util.Collection;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Driven Port: Ist das Dokument im Mandanten des Benutzers vorhanden und für ihn nach A2–A4 sichtbar? Umsetzung mit
 * dem {@code VertraulichkeitFilter} (Aufgabe 2.2); ein Dokument eines anderen Mandanten ist nie sichtbar.
 */
@FunctionalInterface
public interface Sichtbarkeit {

    boolean sichtbar(Benutzer benutzer, UUID dokumentId);

    /** Produktionsadapter müssen die ganze Menge in einer Abfrage prüfen, wenn Freigaben wechseln können. */
    default Set<UUID> sichtbareDokumentIds(Benutzer benutzer, Collection<UUID> dokumentIds) {
        return dokumentIds.stream().filter(Objects::nonNull).distinct()
                .filter(id -> sichtbar(benutzer, id)).collect(java.util.stream.Collectors.toUnmodifiableSet());
    }
}
