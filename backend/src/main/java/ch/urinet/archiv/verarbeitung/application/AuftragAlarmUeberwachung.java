package ch.urinet.archiv.verarbeitung.application;

import ch.urinet.archiv.gemeinsam.domain.Ursachen;
import ch.urinet.archiv.mandant.application.MandantRegister;
import ch.urinet.archiv.mandant.domain.Mandant;
import ch.urinet.archiv.mandant.domain.MandantCode;
import jakarta.enterprise.context.ApplicationScoped;
import org.jboss.logging.Logger;

@ApplicationScoped
public class AuftragAlarmUeberwachung {
    private static final Logger LOG = Logger.getLogger(AuftragAlarmUeberwachung.class);
    private final MandantRegister register;
    private final AuftragAlarmSpeicher speicher;
    private final AuftragAlarmVersand versand;

    public AuftragAlarmUeberwachung(MandantRegister register, AuftragAlarmSpeicher speicher,
                                    AuftragAlarmVersand versand) {
        this.register = register;
        this.speicher = speicher;
        this.versand = versand;
    }

    public void pruefen() {
        for (Mandant mandant : register.aktive()) {
            MandantCode code = mandant.code();
            try {
                speicher.melden(code, auftraege -> versand.senden(code, auftraege));
            } catch (RuntimeException e) {
                LOG.warnf("Auftragsalarm für Mandant %s nicht versandt, ursache=%s", code.wert(), Ursachen.kette(e));
            }
        }
    }
}
