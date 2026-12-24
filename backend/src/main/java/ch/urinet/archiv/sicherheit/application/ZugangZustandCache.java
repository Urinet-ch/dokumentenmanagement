package ch.urinet.archiv.sicherheit.application;

import ch.urinet.archiv.sicherheit.domain.ZugangEinstellung;
import jakarta.enterprise.context.ApplicationScoped;
import org.jboss.logging.Logger;

import java.util.Optional;

@ApplicationScoped
public class ZugangZustandCache {

    private static final Logger LOG = Logger.getLogger(ZugangZustandCache.class);

    private final ZugangEinstellungPort einstellungen;
    private volatile ZugangEinstellung stand;

    public ZugangZustandCache(ZugangEinstellungPort einstellungen) {
        this.einstellungen = einstellungen;
    }

    public Optional<ZugangEinstellung> stand() {
        return Optional.ofNullable(stand);
    }

    public boolean nurTailnet() {
        ZugangEinstellung aktuell = stand;
        return aktuell == null || aktuell.nurTailnet();
    }

    public void veroeffentlichen(ZugangEinstellung einstellung) {
        stand = einstellung;
    }

    public void abgleichen() {
        try {
            stand = einstellungen.lesen();
        } catch (ZugangSpeicherfehler e) {
            stand = null;
            LOG.error("Zugangseinstellung ist nicht verfügbar; die Filterprüfung bleibt geschlossen.", e);
        }
    }
}
