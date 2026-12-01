package ch.urinet.archiv.stapel.application;

import ch.urinet.archiv.mandant.domain.MandantCode;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/** Vom Betreiber festgelegte Zuordnung eines SFTP-Benutzerverzeichnisses zum Mandanten. */
public final class ScanVerzeichnisse {
    private ScanVerzeichnisse() {
    }

    public static Map<String, MandantCode> lesen(String konfiguration) {
        Objects.requireNonNull(konfiguration, "konfiguration");
        Map<String, MandantCode> zuordnung = new LinkedHashMap<>();
        if (konfiguration.isBlank()) {
            return Map.of();
        }
        for (String eintrag : konfiguration.split(",", -1)) {
            String[] teile = eintrag.trim().split("=", -1);
            if (teile.length != 2 || !teile[0].matches("scan-[a-z0-9]+(?:-[a-z0-9]+)*")) {
                throw new IllegalArgumentException("Ungültige Scan-Verzeichniszuordnung");
            }
            MandantCode mandant = new MandantCode(teile[1].trim());
            if (!teile[0].equals("scan-" + mandant.wert())) {
                throw new IllegalArgumentException("Scan-Verzeichnis und Mandant stimmen nicht überein");
            }
            if (zuordnung.putIfAbsent(teile[0], mandant) != null) {
                throw new IllegalArgumentException("Scan-Verzeichnis mehrfach zugeordnet");
            }
        }
        return Map.copyOf(zuordnung);
    }
}
