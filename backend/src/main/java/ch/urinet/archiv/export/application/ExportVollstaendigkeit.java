package ch.urinet.archiv.export.application;

import ch.urinet.archiv.export.domain.Export;
import ch.urinet.archiv.mandant.domain.MandantCode;

import java.io.IOException;
import java.io.OutputStream;
import java.util.Objects;

/** Stellt beide Fassungen desselben Berichts für den Jahresexport bereit. */
public interface ExportVollstaendigkeit {

    @FunctionalInterface
    interface Datei {
        void schreiben(OutputStream ziel) throws IOException;
    }

    record Dateien(Datei json, Datei pdf) {
        public Dateien {
            Objects.requireNonNull(json);
            Objects.requireNonNull(pdf);
        }
    }

    Dateien erstellen(MandantCode mandant, Export export);
}
