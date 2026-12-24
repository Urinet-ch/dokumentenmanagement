package ch.urinet.archiv.sicherheit.adapter.in.job;

import ch.urinet.archiv.sicherheit.application.ZugangZustandCache;
import io.quarkus.runtime.StartupEvent;
import io.quarkus.scheduler.Scheduled;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;

@ApplicationScoped
public class ZugangZustandAbgleich {

    private final ZugangZustandCache zustand;

    public ZugangZustandAbgleich(ZugangZustandCache zustand) {
        this.zustand = zustand;
    }

    void beimStart(@Observes StartupEvent ignoriert) {
        zustand.abgleichen();
    }

    @Scheduled(every = "5s", identity = "zugang-einstellung-abgleichen",
            concurrentExecution = Scheduled.ConcurrentExecution.SKIP)
    void takt() {
        zustand.abgleichen();
    }
}
