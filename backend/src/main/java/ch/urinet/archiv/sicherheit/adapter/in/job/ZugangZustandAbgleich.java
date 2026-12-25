package ch.urinet.archiv.sicherheit.adapter.in.job;

import ch.urinet.archiv.gemeinsam.adapter.in.job.VorMigrationUeberspringen;
import ch.urinet.archiv.sicherheit.application.ZugangZustandCache;
import io.quarkus.scheduler.Scheduled;
import jakarta.enterprise.context.ApplicationScoped;

@ApplicationScoped
public class ZugangZustandAbgleich {

    private final ZugangZustandCache zustand;

    public ZugangZustandAbgleich(ZugangZustandCache zustand) {
        this.zustand = zustand;
    }

    @Scheduled(every = "5s", identity = "zugang-einstellung-abgleichen",
            concurrentExecution = Scheduled.ConcurrentExecution.SKIP,
            skipExecutionIf = VorMigrationUeberspringen.class)
    void takt() {
        zustand.abgleichen();
    }
}
