package ch.urinet.archiv.stapel.application;

import java.io.IOException;
import java.nio.file.Path;

/** Erstellt eine PNG-Vorschau einer Seite des Stapel-Originals. */
public interface StapelSeitenbildPort {
    byte[] png(Path original, int nummer) throws IOException, InterruptedException;
}
