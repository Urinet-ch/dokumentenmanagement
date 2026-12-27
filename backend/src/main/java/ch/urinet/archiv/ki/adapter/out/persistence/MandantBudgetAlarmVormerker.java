package ch.urinet.archiv.ki.adapter.out.persistence;

import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.verarbeitung.application.AlarmSpeicher;
import ch.urinet.archiv.verarbeitung.domain.Befund;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;

@ApplicationScoped
public class MandantBudgetAlarmVormerker {

    private final AlarmSpeicher alarme;

    public MandantBudgetAlarmVormerker(AlarmSpeicher alarme) {
        this.alarme = alarme;
    }

    @Transactional(Transactional.TxType.NOT_SUPPORTED)
    public void vormerken(MandantCode mandant, Befund befund) {
        alarme.vormerken(mandant, befund);
    }
}
