package ch.urinet.archiv.ki.adapter.out.persistence;

import ch.urinet.archiv.dokument.application.DokumentVerarbeitungPort;
import ch.urinet.archiv.dokument.domain.DokumentStatus;
import ch.urinet.archiv.ki.application.SteuerNachlaufPort;
import jakarta.enterprise.context.ApplicationScoped;

import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Liest ausdrücklich gewählte archivierte Belege im aktuellen Mandantenschema, einschliesslich Bestandsimporten. */
@ApplicationScoped
public class PanacheSteuerNachlaufPort implements SteuerNachlaufPort {

    private final DokumentVerarbeitungPort dokumente;

    public PanacheSteuerNachlaufPort(DokumentVerarbeitungPort dokumente) {
        this.dokumente = dokumente;
    }

    @Override
    public List<ArchivierterBeleg> archivierteDokumenteLaden(Set<UUID> ids) {
        return ids.stream()
                .map(dokumente::kiStandLaden)
                .flatMap(java.util.Optional::stream)
                .filter(stand -> stand.status() == DokumentStatus.ARCHIVIERT)
                .map(stand -> new ArchivierterBeleg(stand.id(), stand.volltext(),
                        stand.eingang().atZone(java.time.ZoneId.of("Europe/Zurich")).toLocalDate()))
                .toList();
    }
}
