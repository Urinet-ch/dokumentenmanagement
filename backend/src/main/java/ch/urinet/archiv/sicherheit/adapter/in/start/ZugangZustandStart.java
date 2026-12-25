package ch.urinet.archiv.sicherheit.adapter.in.start;

import ch.urinet.archiv.sicherheit.application.ZugangZustandCache;
import io.quarkus.runtime.StartupEvent;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;

@ApplicationScoped
public class ZugangZustandStart {

    private final ZugangZustandCache zustand;

    public ZugangZustandStart(ZugangZustandCache zustand) {
        this.zustand = zustand;
    }

    void beimStart(@Observes StartupEvent ignoriert) {
        zustand.abgleichen();
    }
}
