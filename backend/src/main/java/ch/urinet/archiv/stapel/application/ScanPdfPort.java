package ch.urinet.archiv.stapel.application;

import java.io.IOException;
import java.nio.file.Path;

/** Begrenzte Prüfung einer Scan-Datei ohne Übernahme ihres Namens. */
public interface ScanPdfPort {
    Pruefsumme pruefsumme(Path datei) throws IOException;

    int seiten(Path datei, long groesse, long maxGroesse, Path arbeit) throws IOException;

    record Pruefsumme(String sha256, long groesse) {
    }

    final class UngueltigesPdf extends IOException {
        private final String grund;

        public UngueltigesPdf(String grund) {
            super(grund);
            this.grund = grund;
        }

        public UngueltigesPdf(String grund, IOException ursache) {
            super(grund, ursache);
            this.grund = grund;
        }

        public String grund() {
            return grund;
        }
    }
}
