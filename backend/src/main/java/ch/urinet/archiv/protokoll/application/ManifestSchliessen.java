package ch.urinet.archiv.protokoll.application;

import ch.urinet.archiv.verarbeitung.application.Auftrag;

import java.time.Instant;

/** Schliesst das aktuelle Manifestfenster bis zu einem festen Zeitpunkt. */
public interface ManifestSchliessen {

    void schliessen(Auftrag auftrag, Instant bis);
}
