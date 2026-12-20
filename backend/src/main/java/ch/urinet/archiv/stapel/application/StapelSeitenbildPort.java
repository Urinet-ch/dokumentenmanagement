package ch.urinet.archiv.stapel.application;

import java.io.IOException;
import java.nio.file.Path;

/** Erstellt eine PNG-Vorschau einer Seite des Stapel-Originals. */
public interface StapelSeitenbildPort {
    @FunctionalInterface
    interface Original {
        Path laden() throws IOException;
    }

    byte[] png(Original original, int nummer) throws IOException, InterruptedException;

    default byte[] png(Path original, int nummer) throws IOException, InterruptedException {
        return png(() -> original, nummer);
    }
}
