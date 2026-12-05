package ch.urinet.archiv.steuer.application;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Path;
import java.util.Map;
import java.util.UUID;

public interface SteuerMappePdf {
    Ergebnis erstellen(int steuerjahr, SteuerMappeInhalt inhalt, Map<UUID, Path> dateien, OutputStream ziel,
                       Path arbeitsverzeichnis) throws IOException;

    record Ergebnis(int dokumente, int seiten) {
    }
}
