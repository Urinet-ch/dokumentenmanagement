package ch.urinet.archiv.sicherheit.application;

import ch.urinet.archiv.sicherheit.domain.ZugangEinstellung;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

@ApplicationScoped
public class ZugangZustandCache {

    private static final Logger LOG = Logger.getLogger(ZugangZustandCache.class);

    private final ZugangEinstellungPort einstellungen;
    private final boolean notaus;
    private final AtomicReference<ZugangEinstellung> stand = new AtomicReference<>();

    @Inject
    public ZugangZustandCache(ZugangEinstellungPort einstellungen,
                              @ConfigProperty(name = "archiv.zugang.nur-tailnet-notaus", defaultValue = "aus")
                              String notaus) {
        this(einstellungen, notausAktiv(notaus));
    }

    public ZugangZustandCache(ZugangEinstellungPort einstellungen) {
        this(einstellungen, false);
    }

    public ZugangZustandCache(ZugangEinstellungPort einstellungen, boolean notaus) {
        this.einstellungen = einstellungen;
        this.notaus = notaus;
    }

    public Optional<ZugangEinstellung> stand() {
        return Optional.ofNullable(stand.get());
    }

    public boolean nurTailnet() {
        if (notaus) {
            return false;
        }
        ZugangEinstellung aktuell = stand.get();
        return aktuell == null || aktuell.nurTailnet();
    }

    public boolean notausAktiv() {
        return notaus;
    }

    public void veroeffentlichen(ZugangEinstellung einstellung) {
        stand.accumulateAndGet(einstellung, (aktuell, neu) ->
                aktuell == null || neu.version() >= aktuell.version() ? neu : aktuell);
    }

    public void abgleichen() {
        try {
            veroeffentlichen(einstellungen.lesen());
        } catch (ZugangSpeicherfehler e) {
            LOG.warn("Zugangseinstellung ist vorübergehend nicht verfügbar; der letzte gültige Zustand bleibt aktiv.");
        }
    }

    public static boolean notausAktiv(String wert) {
        return switch (wert) {
            case "ein" -> true;
            case "aus" -> false;
            default -> throw new IllegalStateException("archiv.zugang.nur-tailnet-notaus muss «ein» oder «aus» sein");
        };
    }
}
