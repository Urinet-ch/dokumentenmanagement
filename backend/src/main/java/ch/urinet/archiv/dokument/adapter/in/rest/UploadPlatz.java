package ch.urinet.archiv.dokument.adapter.in.rest;

import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import io.quarkus.runtime.configuration.MemorySize;
import jakarta.enterprise.context.ApplicationScoped;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

import java.io.IOException;
import java.nio.file.FileStore;
import java.nio.file.Files;
import java.nio.file.Path;

@ApplicationScoped
public class UploadPlatz {
    private static final Logger LOG = Logger.getLogger(UploadPlatz.class);
    private final Path verzeichnis;
    private final long reserve;

    public UploadPlatz(@ConfigProperty(name = "quarkus.http.body.uploads-directory") Path verzeichnis,
                       @ConfigProperty(name = "archiv.upload.platzreserve") MemorySize reserve) {
        this.verzeichnis = verzeichnis;
        this.reserve = reserve.asLongValue();
        if (this.reserve < 0) {
            throw new IllegalArgumentException("archiv.upload.platzreserve muss nichtnegativ sein");
        }
    }

    void pruefen(long bytes) {
        try {
            Files.createDirectories(verzeichnis);
            pruefen(Files.getFileStore(verzeichnis), reserve, bytes);
        } catch (IOException e) {
            LOG.errorf("Upload-Speicherplatz konnte nicht geprüft werden: %s", e.getClass().getName());
            throw new FachFehler(Fehlercode.SPEICHER_NICHT_ERREICHBAR);
        }
    }

    static void pruefen(FileStore speicher, long reserve, long bytes) throws IOException {
        long frei = speicher.getUsableSpace();
        if (frei < reserve || bytes > frei - reserve) {
            throw new FachFehler(Fehlercode.SPEICHERPLATZ_FEHLT);
        }
    }
}
