package ch.urinet.archiv.stapel.application;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

/** Löst die angegebenen Originalseiten ohne Rasterung als eigenständige PDF-Datei heraus. */
public interface StapelPdfAuszug {
    void erzeugen(Path original, List<Integer> seiten, Path ziel) throws IOException;
}
