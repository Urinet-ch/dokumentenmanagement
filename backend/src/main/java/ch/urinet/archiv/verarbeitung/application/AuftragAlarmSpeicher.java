package ch.urinet.archiv.verarbeitung.application;

import ch.urinet.archiv.mandant.domain.MandantCode;

import java.util.List;
import java.util.function.Consumer;

public interface AuftragAlarmSpeicher {
    void melden(MandantCode mandant, Consumer<List<AuftragAlarm>> versenden);
}
