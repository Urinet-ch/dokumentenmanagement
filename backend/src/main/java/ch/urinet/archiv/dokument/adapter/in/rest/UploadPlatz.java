package ch.urinet.archiv.dokument.adapter.in.rest;

import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import io.quarkus.runtime.configuration.MemorySize;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

import java.io.IOException;
import java.nio.file.FileStore;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicBoolean;

@ApplicationScoped
public class UploadPlatz {
    private static final Logger LOG = Logger.getLogger(UploadPlatz.class);
    private final Path verzeichnis;
    private final long reserve;
    private final FreierPlatz freierPlatz;
    private long laufend;

    @FunctionalInterface
    interface FreierPlatz {
        long lesen() throws IOException;
    }

    @Inject
    public UploadPlatz(@ConfigProperty(name = "quarkus.http.body.uploads-directory") Path verzeichnis,
                       @ConfigProperty(name = "archiv.upload.platzreserve") MemorySize reserve) {
        this(verzeichnis, reserve.asLongValue(), () -> {
            Files.createDirectories(verzeichnis);
            return Files.getFileStore(verzeichnis).getUsableSpace();
        });
    }

    UploadPlatz(Path verzeichnis, long reserve, FreierPlatz freierPlatz) {
        this.verzeichnis = verzeichnis;
        this.reserve = reserve;
        this.freierPlatz = freierPlatz;
        if (reserve < 0) {
            throw new IllegalArgumentException("archiv.upload.platzreserve muss nichtnegativ sein");
        }
    }

    Reservierung reservieren(long bytes) {
        if (bytes < 0) {
            throw new IllegalArgumentException("Upload-Grösse muss nichtnegativ sein");
        }
        long frei;
        try {
            frei = freierPlatz.lesen();
        } catch (IOException e) {
            LOG.errorf("Upload-Speicherplatz konnte nicht geprüft werden: %s", e.getClass().getName());
            throw new FachFehler(Fehlercode.SPEICHER_NICHT_ERREICHBAR);
        }
        synchronized (this) {
            pruefen(frei, reserve, laufend, bytes);
            laufend = Math.addExact(laufend, bytes);
            return new Reservierung(bytes);
        }
    }

    synchronized long reservierteBytes() {
        return laufend;
    }

    private static void pruefen(long frei, long reserve, long laufend, long bytes) {
        if (frei < reserve || laufend > frei - reserve || bytes > frei - reserve - laufend) {
            throw new FachFehler(Fehlercode.SPEICHERPLATZ_FEHLT);
        }
    }

    final class Reservierung implements AutoCloseable {
        private final long bytes;
        private final AtomicBoolean freigegeben = new AtomicBoolean();

        private Reservierung(long bytes) {
            this.bytes = bytes;
        }

        @Override
        public void close() {
            if (freigegeben.compareAndSet(false, true)) {
                synchronized (UploadPlatz.this) {
                    laufend -= bytes;
                }
            }
        }
    }
}
