package ch.urinet.archiv.steuer.application;

/**
 * Prüft die vollständige Sicht auf das Steuerjahr (A32) vor Abfrage und Aggregation. Übersicht und Export verwenden
 * denselben Jahresvertrag; der Export verlangt zusätzlich A33.
 */
public interface SteuerSichtfilter {
    void pruefen(int steuerjahr);
}
