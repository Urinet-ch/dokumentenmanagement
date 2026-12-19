package ch.urinet.archiv.verarbeitung.adapter.in.job;

import ch.urinet.archiv.ablage.domain.Stufe;
import ch.urinet.archiv.gemeinsam.adapter.in.job.VorMigrationUeberspringen;
import ch.urinet.archiv.gemeinsam.domain.Ursachen;
import ch.urinet.archiv.verarbeitung.application.AuftragAlarmUeberwachung;
import io.quarkus.scheduler.Scheduled;
import jakarta.enterprise.context.ApplicationScoped;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

import java.util.Optional;

@ApplicationScoped
public class AuftragAlarmTakt {
    private static final Logger LOG = Logger.getLogger(AuftragAlarmTakt.class);
    private final AuftragAlarmUeberwachung ueberwachung;
    private final boolean aktiv;

    public AuftragAlarmTakt(AuftragAlarmUeberwachung ueberwachung, @ConfigProperty(name = "archiv.rolle") String rolle,
                            @ConfigProperty(name = "archiv.stufe", defaultValue = "B") String stufe) {
        this.ueberwachung = ueberwachung;
        this.aktiv = WorkerRolle.aktiv(rolle) && Stufe.aus(Optional.ofNullable(stufe)) != Stufe.P;
    }

    @Scheduled(identity = "auftrag-alarm", every = "${archiv.ueberwachung.intervall}",
            concurrentExecution = Scheduled.ConcurrentExecution.SKIP,
            skipExecutionIf = VorMigrationUeberspringen.class)
    void pruefen() {
        if (aktiv) {
            try {
                ueberwachung.pruefen();
            } catch (RuntimeException e) {
                LOG.warnf("Auftragsalarm fehlgeschlagen, ursache=%s", Ursachen.kette(e));
            }
        }
    }
}
