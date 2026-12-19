package ch.urinet.archiv.steuer.application;

import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.steuerunterlagen.domain.SteuerAktion;

import java.util.Collection;
import java.util.UUID;

/**
 * Prüft die vollständige Sicht auf ein Steuerjahr vor Abfrage und Aggregation.
 */
public interface SteuerSichtfilter {
    void pruefen(SteuerAktion aktion, int steuerjahr);

    /** Prüft die gespeicherten Quellen einer Mappe gegen die aktuelle Dokumentsicht; nicht implementiert bedeutet Nein. */
    default void dokumentePruefen(int steuerjahr, Collection<UUID> dokumentIds) {
        throw new FachFehler(Fehlercode.NICHT_ERLAUBT);
    }
}
