package ch.urinet.archiv.sicherheit.application;

import ch.urinet.archiv.sicherheit.domain.ZugangEinstellung;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import io.smallrye.config.ConfigValue;
import io.smallrye.config.SmallRyeConfig;
import org.eclipse.microprofile.config.ConfigProvider;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

import java.util.Optional;

@ApplicationScoped
public class ZugangZustandCache {

    private static final Logger LOG = Logger.getLogger(ZugangZustandCache.class);

    private final ZugangEinstellungPort einstellungen;
    private final boolean notaus;
    private volatile ZugangEinstellung stand;

    @Inject
    public ZugangZustandCache(ZugangEinstellungPort einstellungen,
                              @ConfigProperty(name = "archiv.zugang.nur-tailnet-notaus", defaultValue = "aus")
                              String notaus) {
        this(einstellungen, notausAktiv(notaus, ConfigProvider.getConfig().unwrap(SmallRyeConfig.class)
                .getConfigValue("ARCHIV_NUR_TAILNET_NOTAUS")));
    }

    public ZugangZustandCache(ZugangEinstellungPort einstellungen) {
        this(einstellungen, false);
    }

    public ZugangZustandCache(ZugangEinstellungPort einstellungen, boolean notaus) {
        this.einstellungen = einstellungen;
        this.notaus = notaus;
    }

    public Optional<ZugangEinstellung> stand() {
        return Optional.ofNullable(stand);
    }

    public boolean nurTailnet() {
        if (notaus) {
            return false;
        }
        ZugangEinstellung aktuell = stand;
        return aktuell == null || aktuell.nurTailnet();
    }

    public boolean notausAktiv() {
        return notaus;
    }

    public void veroeffentlichen(ZugangEinstellung einstellung) {
        stand = einstellung;
    }

    public void abgleichen() {
        try {
            stand = einstellungen.lesen();
        } catch (ZugangSpeicherfehler e) {
            LOG.warn("Zugangseinstellung ist vorübergehend nicht verfügbar; der letzte gültige Zustand bleibt aktiv.");
        }
    }

    static boolean notausAktiv(String wert) {
        return switch (wert) {
            case "ein" -> true;
            case "aus" -> false;
            default -> throw new IllegalStateException("archiv.zugang.nur-tailnet-notaus muss «ein» oder «aus» sein");
        };
    }

    static boolean notausAktiv(String wert, ConfigValue roh) {
        if (roh != null && roh.getSourceName() != null
                && (roh.getRawValue() == null || roh.getRawValue().isBlank())) {
            throw new IllegalStateException("ARCHIV_NUR_TAILNET_NOTAUS muss «ein» oder «aus» sein");
        }
        return notausAktiv(wert);
    }
}
