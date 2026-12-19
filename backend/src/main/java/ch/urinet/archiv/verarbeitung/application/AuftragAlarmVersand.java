package ch.urinet.archiv.verarbeitung.application;

import ch.urinet.archiv.mandant.domain.MandantCode;

public interface AuftragAlarmVersand {
    void senden(MandantCode mandant, AuftragAlarmSpeicher.Buendel buendel);
}
