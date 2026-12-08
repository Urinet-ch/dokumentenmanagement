package ch.urinet.archiv.sicherheit.adapter.in.start;

import ch.urinet.archiv.sicherheit.application.ApiTokenPruefung;
import io.quarkus.runtime.StartupEvent;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;

/**
 * Berechnet beim Start den Attrappen-Hash für unbekannte Token-IDs (Req 2.5). So sind die Prüfressourcen vor der
 * ersten Anfrage initialisiert und ungültige Einstellungen brechen den Start ab.
 */
@ApplicationScoped
public class ApiTokenAttrappeBeimStart {

    void beimStart(@Observes StartupEvent start, ApiTokenPruefung pruefung) {
        pruefung.attrappeBerechnen();
    }
}
