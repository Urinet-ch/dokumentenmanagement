package ch.urinet.archiv.dokument.adapter.in.job;

import ch.urinet.archiv.dokument.application.UploadKontingent;
import ch.urinet.archiv.gemeinsam.adapter.in.job.VorMigrationUeberspringen;
import io.quarkus.scheduler.Scheduled;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

@ApplicationScoped
public class UploadKontingentAufraeumer {

    private final UploadKontingent kontingent;

    @Inject
    public UploadKontingentAufraeumer(UploadKontingent kontingent) {
        this.kontingent = kontingent;
    }

    @Scheduled(every = "1m", identity = "upload-kontingent-aufraeumen",
            skipExecutionIf = VorMigrationUeberspringen.class)
    void abgelaufeneEntfernen() {
        kontingent.abgelaufeneEntfernen();
    }
}
