package ch.urinet.archiv.dokument.application;

import ch.urinet.archiv.mandant.domain.MandantCode;

public interface GeschaeftsjahrRichtlinie {
    boolean folgtBelegdatum(MandantCode mandant);

    default int geschaeftsjahrFestlegen(MandantCode mandant, Integer angegeben, int vorgeschlagen) {
        if (folgtBelegdatum(mandant) || angegeben == null) {
            return vorgeschlagen;
        }
        return angegeben;
    }
}
