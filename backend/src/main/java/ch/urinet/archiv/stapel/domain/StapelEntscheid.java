package ch.urinet.archiv.stapel.domain;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Was mit dem Stapel-Original geschieht, sobald seine Dokumente entschieden sind (Spec 09, Req 5.3 bis 5.5;
 * design.md «StapelAbschluss»). Reine Funktion ohne Ein- und Ausgabe.
 * <ul>
 *     <li>{@link Offen}: mindestens ein Dokument ist weder {@code ARCHIVIERT} noch {@code VERWORFEN}, oder der Stapel hat
 *     kein Dokument; das Original bleibt ohne Sperre unter {@code eingang/} (5.3). Ohne Dokument wird nichts gelöscht,
 *     weil 5.5 «alle Dokumente verworfen» verlangt und ein Stapel ohne Dokument erst geklärt werden muss.</li>
 *     <li>{@link Archivieren}: alle entschieden, mindestens eines archiviert (5.4). Gesperrt wird nur, wenn ein
 *     archiviertes Dokument einer Art mit {@code gesetzliche_pflicht} angehört, bis zum spätesten
 *     {@code aufbewahren_bis} dieser Dokumente; ist eines davon unbefristet, ist es auch das Original.</li>
 *     <li>{@link Verwerfen}: alle verworfen (5.5).</li>
 * </ul>
 */
public final class StapelEntscheid {

    private StapelEntscheid() {
    }

    /** Stand eines Dokuments für den Abschluss: {@code OFFEN} ist jeder Status ausser {@code ARCHIVIERT} und {@code VERWORFEN}. */
    public enum Stand {
        OFFEN,
        ARCHIVIERT,
        VERWORFEN
    }

    /** Ein Dokument des Stapels mit Stand und Aufbewahrung ({@code aufbewahrenBis == null}: unbefristet). */
    public record Dokument(UUID id, Stand stand, boolean gesetzlichePflicht, LocalDate aufbewahrenBis) {
        public Dokument {
            Objects.requireNonNull(id, "id");
            Objects.requireNonNull(stand, "stand");
        }

        boolean archiviert() {
            return stand == Stand.ARCHIVIERT;
        }

        boolean entschieden() {
            return stand != Stand.OFFEN;
        }
    }

    public sealed interface Ergebnis permits Offen, Archivieren, Verwerfen {
    }

    public record Offen(String grund) implements Ergebnis {
    }

    /**
     * Vorgabe für Sperre, Manifest und Prüflauf: Mit {@code gesetzlichePflicht} ist {@code aufbewahrenBis} das Ende der
     * Sperre ({@code null}: unbefristet), sonst das späteste {@code aufbewahren_bis} aller archivierten Dokumente für die
     * Sperre des Manifests ({@code null}: unbefristet).
     */
    public record Archivieren(boolean gesetzlichePflicht, LocalDate aufbewahrenBis) implements Ergebnis {
    }

    public record Verwerfen() implements Ergebnis {
    }

    public static Ergebnis entscheiden(List<Dokument> dokumente) {
        if (dokumente.isEmpty()) {
            return new Offen("ohne Dokument");
        }
        if (!dokumente.stream().allMatch(Dokument::entschieden)) {
            return new Offen("nicht alle Dokumente entschieden");
        }
        List<Dokument> archiviert = dokumente.stream().filter(Dokument::archiviert).toList();
        if (archiviert.isEmpty()) {
            return new Verwerfen();
        }
        List<Dokument> pflicht = archiviert.stream().filter(Dokument::gesetzlichePflicht).toList();
        return pflicht.isEmpty() ? new Archivieren(false, spaetestes(archiviert))
                : new Archivieren(true, spaetestes(pflicht));
    }

    /** Spätestes {@code aufbewahrenBis}; {@code null}, sobald eines unbefristet ist. */
    private static LocalDate spaetestes(List<Dokument> dokumente) {
        if (dokumente.stream().anyMatch(d -> d.aufbewahrenBis() == null)) {
            return null;
        }
        return dokumente.stream().map(Dokument::aufbewahrenBis).max(Comparator.naturalOrder()).orElseThrow();
    }
}
