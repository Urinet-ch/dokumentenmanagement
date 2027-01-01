package ch.urinet.archiv.gemeinsam.adapter.in.rest;

import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;

import java.util.UUID;

/** Liest den Kopf {@code Idempotency-Key} einer wiederholbaren Anfrage (Spec 01, Requirement 17.18). */
public final class Idempotenzkopf {
    private Idempotenzkopf() {
    }

    /** Schlüssel der Anfrage oder {@code null} ohne Kopf; nur die vollständige UUID-Schreibweise gilt. */
    public static UUID schluessel(String wert) {
        if (wert == null) {
            return null;
        }
        try {
            UUID schluessel = UUID.fromString(wert);
            if (schluessel.toString().equalsIgnoreCase(wert)) {
                return schluessel;
            }
        } catch (IllegalArgumentException e) {
            // gleiche Antwort wie bei einer verkürzten Schreibweise
        }
        throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
    }
}
