package ch.urinet.archiv.sicherheit.adapter.in.start;

import ch.urinet.archiv.sicherheit.application.ApiTokenPruefung;
import io.quarkus.runtime.StartupEvent;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.util.Arrays;

/**
 * Berechnet beim Start den Attrappen-Hash für unbekannte Token-IDs (Req 2.5). So sind die Prüfressourcen vor der
 * ersten Anfrage initialisiert und ungültige Einstellungen brechen den Start ab.
 */
@ApplicationScoped
public class ApiTokenAttrappeBeimStart {

    @ConfigProperty(name = "archiv.rolle")
    String rollen;

    @ConfigProperty(name = SecretPruefung.KOMMANDO_API_TOKEN_AKTIV, defaultValue = "true")
    boolean kommandoApiTokenAktiv;

    void beimStart(@Observes StartupEvent start, ApiTokenPruefung pruefung) {
        if (tokenRolle(rollen, kommandoApiTokenAktiv)) {
            pruefung.attrappeBerechnen();
        }
    }

    static boolean tokenRolle(String rollen, boolean kommandoApiTokenAktiv) {
        return Arrays.stream(rollen.split(",")).map(String::trim)
                .anyMatch(rolle -> rolle.equals("api")
                        || (rolle.equals("kommando") && kommandoApiTokenAktiv));
    }
}
