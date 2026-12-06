package ch.urinet.archiv.sicherung.application;

import ch.urinet.archiv.ablage.domain.SicherungsSperre;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/** Flüchtige Zuordnung der wiederhergestellten Zielversionen zu ihren Inventarsperren. */
public final class OriginalSperren {
    private final Map<SperrpruefungDaten.Version, Optional<SicherungsSperre>> sperren = new HashMap<>();

    public void erfassen(String schluessel, String version, Optional<SicherungsSperre> sperre) {
        if (sperren.putIfAbsent(new SperrpruefungDaten.Version(schluessel, version), sperre) != null) {
            throw new IllegalStateException("Zielversion mehrfach wiederhergestellt");
        }
    }

    public Optional<SicherungsSperre> lesen(String schluessel, String version) {
        var sperre = sperren.get(new SperrpruefungDaten.Version(schluessel, version));
        if (sperre == null) {
            throw new IllegalStateException("Originalsperre für Zielversion fehlt");
        }
        return sperre;
    }
}
