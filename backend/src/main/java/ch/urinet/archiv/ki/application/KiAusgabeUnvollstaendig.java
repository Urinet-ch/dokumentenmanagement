package ch.urinet.archiv.ki.application;

import ch.urinet.archiv.gemeinsam.domain.WertefreieMeldung;

/** Einmalige Wiederholung endete ebenfalls an der Erfassungsausgabegrenze. */
public final class KiAusgabeUnvollstaendig extends RuntimeException implements WertefreieMeldung {

    public KiAusgabeUnvollstaendig() {
        super("KI-Ausgabe nach einmaliger Wiederholung unvollständig");
    }
}
