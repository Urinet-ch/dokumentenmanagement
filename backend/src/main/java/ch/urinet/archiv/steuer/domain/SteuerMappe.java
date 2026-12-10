package ch.urinet.archiv.steuer.domain;

import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

public record SteuerMappe(UUID id, int steuerjahr, SteuerMappeStatus status, String benutzer, String rolle,
                          int fortschrittDokumente, int anzahlDokumente, int seiten, Optional<Instant> erstellt,
                          Optional<Instant> fertig, Optional<Instant> gueltigBis, Optional<String> schluessel,
                          Optional<String> versionId, Optional<String> sha256, Optional<Long> groesse,
                          Optional<String> fehlermeldung) {
    public SteuerMappe {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(benutzer, "benutzer");
        Objects.requireNonNull(rolle, "rolle");
        Objects.requireNonNull(erstellt, "erstellt");
        Objects.requireNonNull(fertig, "fertig");
        Objects.requireNonNull(gueltigBis, "gueltigBis");
        Objects.requireNonNull(schluessel, "schluessel");
        Objects.requireNonNull(versionId, "versionId");
        Objects.requireNonNull(sha256, "sha256");
        Objects.requireNonNull(groesse, "groesse");
        Objects.requireNonNull(fehlermeldung, "fehlermeldung");
        if (fortschrittDokumente < 0 || anzahlDokumente < 0 || fortschrittDokumente > anzahlDokumente || seiten < 0) {
            throw new IllegalArgumentException("Ungültiger Mappenfortschritt");
        }
    }

    public SteuerMappeStatus status(Instant jetzt) {
        return status == SteuerMappeStatus.FERTIG && gueltigBis.filter(bis -> !jetzt.isBefore(bis)).isPresent()
                ? SteuerMappeStatus.ABGELAUFEN : status;
    }

    public boolean herunterladbar(Instant jetzt) {
        return status == SteuerMappeStatus.FERTIG && gueltigBis.filter(jetzt::isBefore).isPresent()
                && schluessel.isPresent() && versionId.isPresent();
    }
}
