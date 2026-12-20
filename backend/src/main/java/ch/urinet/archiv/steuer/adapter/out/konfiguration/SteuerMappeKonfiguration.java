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
            @ConfigProperty(name = "archiv.steuer.mappe.max-eingabedatei", defaultValue = "100MiB")
            String maxEingabedatei,
            @ConfigProperty(name = "archiv.steuer.mappe.max-eingaben", defaultValue = "500MiB")
            String maxEingaben,
            @ConfigProperty(name = "archiv.steuer.mappe.max-ausgabe", defaultValue = "500MiB") String maxAusgabe) {
        this.grenzen = new SteuerMappeGrenzen(maxDokumente, maxSeiten, bytes(maxEingabedatei),
                bytes(maxEingaben), bytes(maxAusgabe));
    }

    private static long bytes(String groesse) {
        if (groesse.endsWith("MiB")) {
            long mebibytes = Long.parseLong(groesse.substring(0, groesse.length() - 3));
            return Math.multiplyExact(mebibytes, 1024L * 1024);
        }
        return MemorySize.of(groesse).asLongValue();
    }

    @Produces
    @Singleton
    public SteuerMappeGrenzen grenzen() {
        return grenzen;
    }
}
