package ch.urinet.archiv.stapel.domain;

/**
 * Status eines Stapels (Spec 09, design.md «Stapelverarbeitung», Changeset {@code 143-stapel-datenmodell}).
 * {@code GETRENNT} heisst: alle Dokumente des Stapels sind erzeugt (Aufgabe 28.8); erst dann entscheidet der
 * Abschluss (Aufgabe 28.9) über das Original.
 */
public enum StapelStatus {
    EMPFANGEN,
    ANALYSIERT,
    GETRENNT,
    ANGEHALTEN,
    ABGESCHLOSSEN,
    VERWORFEN
}
