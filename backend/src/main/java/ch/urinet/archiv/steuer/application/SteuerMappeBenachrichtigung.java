package ch.urinet.archiv.steuer.application;

import ch.urinet.archiv.mandant.domain.MandantCode;

import java.util.UUID;

public interface SteuerMappeBenachrichtigung {
    void fertig(MandantCode mandant, int steuerjahr, UUID mappeId);
}
