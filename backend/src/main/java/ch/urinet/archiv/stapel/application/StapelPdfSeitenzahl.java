package ch.urinet.archiv.stapel.application;

import java.io.IOException;
import java.nio.file.Path;

/** Liefert die Seitenzahl des unveränderten Stapel-Originals. */
public interface StapelPdfSeitenzahl {
    int lesen(Path original) throws IOException;
}
