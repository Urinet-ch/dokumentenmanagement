package ch.urinet.archiv.steuer.adapter.out.konfiguration;

import ch.urinet.archiv.steuer.domain.SteuerMappeGrenzen;
import io.quarkus.runtime.configuration.MemorySize;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Produces;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import org.eclipse.microprofile.config.inject.ConfigProperty;

/** Konfiguration der Betriebsgrenzen für PDF-Steuer-Mappen. */
@ApplicationScoped
public class SteuerMappeKonfiguration {
    private final SteuerMappeGrenzen grenzen;

    @Inject
    public SteuerMappeKonfiguration(
            @ConfigProperty(name = "archiv.steuer.mappe.max-dokumente", defaultValue = "200") int maxDokumente,
            @ConfigProperty(name = "archiv.steuer.mappe.max-seiten", defaultValue = "2000") long maxSeiten,
            @ConfigProperty(name = "archiv.steuer.mappe.max-eingabedatei", defaultValue = "100M")
            MemorySize maxEingabedatei,
            @ConfigProperty(name = "archiv.steuer.mappe.max-eingaben", defaultValue = "500M")
            MemorySize maxEingaben,
            @ConfigProperty(name = "archiv.steuer.mappe.max-ausgabe", defaultValue = "500M") MemorySize maxAusgabe) {
        this.grenzen = new SteuerMappeGrenzen(maxDokumente, maxSeiten, maxEingabedatei.asLongValue(),
                maxEingaben.asLongValue(), maxAusgabe.asLongValue());
    }

    @Produces
    @Singleton
    public SteuerMappeGrenzen grenzen() {
        return grenzen;
    }
}
