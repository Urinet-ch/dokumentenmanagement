package ch.urinet.archiv.gemeinsam.adapter.in.start;

import ch.urinet.archiv.gemeinsam.adapter.in.job.VorMigrationUeberspringen;
import io.quarkus.scheduler.Scheduled;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

@ApplicationScoped
public class UploadResteAufraeumen {

    private static final Logger LOG = Logger.getLogger(UploadResteAufraeumen.class);

    @Inject
    @ConfigProperty(name = "quarkus.http.body.uploads-directory")
    Path uploadVerzeichnis;

    @Inject
    @ConfigProperty(name = "archiv.arbeit.rest-alter")
    Duration restAlter;

    @Scheduled(every = "15m", identity = "abgebrochene-uploads-aufraeumen",
            skipExecutionIf = VorMigrationUeberspringen.class)
    void uploadResteAufraeumen() {
        Instant grenze = Clock.systemUTC().instant().minus(restAlter);
        ArbeitsverzeichnisAufraeumen.Ergebnis ergebnis =
                ArbeitsverzeichnisAufraeumen.uploadResteAufraeumen(uploadVerzeichnis, grenze);
        if (ergebnis.geloescht() > 0 || ergebnis.fehler() > 0) {
            LOG.infof("Upload-Reste aufgeräumt: %d Dateien gelöscht, %d nicht löschbar",
                    ergebnis.geloescht(), ergebnis.fehler());
        }
    }
}
