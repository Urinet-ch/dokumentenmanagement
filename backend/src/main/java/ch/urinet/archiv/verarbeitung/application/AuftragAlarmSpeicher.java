package ch.urinet.archiv.verarbeitung.application;

import ch.urinet.archiv.mandant.domain.MandantCode;

import java.util.List;
import java.util.function.Consumer;

public interface AuftragAlarmSpeicher {
    record Buendel(long gesamtzahl, List<AuftragAlarm> auftraege) { }

    void melden(MandantCode mandant, Consumer<Buendel> versenden);
}
