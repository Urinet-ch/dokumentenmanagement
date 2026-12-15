package ch.urinet.archiv.steuer.application;

import ch.urinet.archiv.steuer.domain.SteuerMappeGrenzen;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Path;
import java.util.Map;
import java.util.UUID;

public interface SteuerMappePdf {
    Ergebnis erstellen(int steuerjahr, SteuerMappeInhalt inhalt, Map<UUID, Path> dateien, OutputStream ziel,
                       Path arbeitsverzeichnis, SteuerMappeGrenzen grenzen) throws IOException;

    record Ergebnis(int dokumente, int seiten) {
    }
}
