package ch.urinet.archiv.ki.adapter.in.start;

import ch.urinet.archiv.ki.application.oeffentlich.OeffentlicheGrenzen;
import ch.urinet.archiv.sicherheit.application.WebseitenMandanten;
import io.agroal.api.AgroalDataSource;
import io.quarkus.arc.InjectableInstance;
import io.quarkus.runtime.StartupEvent;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.enterprise.inject.Instance;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.time.Instant;
import java.util.Arrays;

/**
 * Prüft beim Start der API, dass die Plätze aller Mandanten mit Lese-Schlüssel zusammen unter der Gesamtgrenze des
 * öffentlichen Chats liegen ({@link OeffentlicheGrenzen#sichern}, SR-B1-Z7); sonst bricht der Start ab. Worker und
 * Kommandos beantworten keine öffentlichen Fragen, ohne aktive Datenquelle entfällt die Prüfung.
 */
@ApplicationScoped
public class OeffentlicheChatPlaetzePruefung {

    void beimStart(@Observes StartupEvent ereignis, @ConfigProperty(name = "archiv.rolle") String rolle,
                   InjectableInstance<AgroalDataSource> datenquelle, Instance<WebseitenMandanten> mandanten,
                   OeffentlicheGrenzen grenzen) {
        if (beantwortetFragen(rolle) && !datenquelle.listActive().isEmpty()) {
            grenzen.sichern(mandanten.get().mitLeseSchluessel(Instant.now()));
        }
    }

    static boolean beantwortetFragen(String rolle) {
        return Arrays.stream(rolle.split(",")).map(String::strip).anyMatch("api"::equals);
    }
}
