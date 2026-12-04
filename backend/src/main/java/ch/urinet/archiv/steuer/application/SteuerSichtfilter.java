package ch.urinet.archiv.steuer.application;

/** Prüft die vollständige Sicht auf das Steuerjahr vor jeder Aggregation. */
public interface SteuerSichtfilter {
    void pruefen(int steuerjahr);
}
