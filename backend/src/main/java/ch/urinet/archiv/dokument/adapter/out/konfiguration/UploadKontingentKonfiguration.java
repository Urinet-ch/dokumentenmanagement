package ch.urinet.archiv.dokument.adapter.out.konfiguration;

import ch.urinet.archiv.dokument.application.UploadKontingent;
import io.quarkus.runtime.configuration.MemorySize;
import io.quarkus.runtime.StartupEvent;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.enterprise.inject.Produces;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.time.Clock;
import java.time.Duration;

@ApplicationScoped
public class UploadKontingentKonfiguration {

    @Produces
    @ApplicationScoped
    UploadKontingent uploadKontingent(
            @ConfigProperty(name = "archiv.upload.grenzen.anfragen-je-fenster") int anfragenJeFenster,
            @ConfigProperty(name = "archiv.upload.grenzen.import-anfragen-je-fenster") int importAnfragenJeFenster,
            @ConfigProperty(name = "archiv.upload.grenzen.bytes-je-fenster") MemorySize bytesJeFenster,
            @ConfigProperty(name = "archiv.upload.grenzen.zeitfenster") Duration zeitfenster) {
        return new UploadKontingent(new UploadKontingent.Einstellung(
                anfragenJeFenster, importAnfragenJeFenster, bytesJeFenster.asLongValue(), zeitfenster),
                Clock.systemUTC());
    }

    void beimStart(@Observes StartupEvent start, UploadKontingent kontingent) {
        kontingent.bytesJeFenster();
    }
}
