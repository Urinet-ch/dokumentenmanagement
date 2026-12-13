package ch.urinet.archiv.dokument.application;

import ch.urinet.archiv.mandant.domain.MandantCode;

public interface GeschaeftsjahrRichtlinie {
    boolean folgtBelegdatum(MandantCode mandant);
}
