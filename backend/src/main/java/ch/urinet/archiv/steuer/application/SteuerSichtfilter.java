package ch.urinet.archiv.steuer.application;

import ch.urinet.archiv.steuerunterlagen.domain.SteuerAktion;

/**
 * Prüft die vollständige Sicht auf ein Steuerjahr vor Abfrage und Aggregation.
 */
public interface SteuerSichtfilter {
    void pruefen(SteuerAktion aktion, int steuerjahr);
}
