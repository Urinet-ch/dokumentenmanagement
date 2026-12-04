package ch.urinet.archiv.ki.application;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Liefert ausschliesslich die ausdrücklich ausgewählten archivierten Belege des OD-9-B-Nachlaufs. */
public interface SteuerNachlaufPort {

    record ArchivierterBeleg(UUID id, String text, LocalDate eingang) {
    }

    /** Liefert ausschliesslich sichtbare, archivierte Dokumente des aktuellen Mandanten. */
    List<ArchivierterBeleg> archivierteDokumenteLaden(Set<UUID> ids);
}
