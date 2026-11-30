package ch.urinet.archiv.stapel.adapter.out;

import ch.urinet.archiv.stapel.application.StapelAbschlussAusloesen;
import io.quarkus.arc.DefaultBean;
import io.quarkus.logging.Log;
import jakarta.enterprise.context.ApplicationScoped;

import java.util.UUID;

/** Übergangslösung, bis der Lebenszyklus-Auftrag aus Aufgabe 28.9 verfügbar ist. */
@DefaultBean
@ApplicationScoped
public class NoopStapelAbschlussAusloesen implements StapelAbschlussAusloesen {
    @Override
    public void stapelGetrennt(UUID stapelId) {
        Log.warnf("Stapel-Abschlussauftrag noch nicht registriert: stapel=%s", stapelId);
    }
}
