package ch.urinet.archiv.verarbeitung.application;

import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.verarbeitung.application.KlassifizierungPort.Grenze;

/** Driven Port für erreichte Abholungs- und Sperrgrenzen. */
public interface KlassifizierungGrenzeKennzahl {

    void erreicht(MandantCode mandant, Grenze grenze);
}
