package ch.urinet.archiv.verarbeitung.application;

import ch.urinet.archiv.mandant.domain.MandantCode;

import java.util.List;

public interface AuftragAlarmVersand {
    void senden(MandantCode mandant, List<AuftragAlarm> auftraege);
}
