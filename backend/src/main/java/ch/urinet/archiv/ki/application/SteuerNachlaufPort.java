package ch.urinet.archiv.ki.application;

import ch.urinet.archiv.verarbeitung.application.Auftrag;
import ch.urinet.archiv.mandant.domain.MandantCode;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Liefert ausschliesslich die ausdrücklich ausgewählten archivierten Belege des OD-9-B-Nachlaufs. */
public interface SteuerNachlaufPort {

    record ArchivierterBeleg(UUID id, String text, LocalDate eingang) {
    }

    record Fortschritt(String status, int abgeschlossen, int gesamt, boolean fortsetzbar) {
    }

    /** Liefert ausschliesslich sichtbare, archivierte Dokumente des aktuellen Mandanten. */
    List<ArchivierterBeleg> archivierteDokumenteLaden(Set<UUID> ids);

    /** Speichert den erledigten Auswahlindex in derselben Transaktion wie die Vorschläge. */
    default void fortschrittSichern(Auftrag auftrag, long maske) {
        throw new UnsupportedOperationException();
    }

    /** Status ohne Dokument-IDs oder Inhalte; die Auftragszeile wird nach Mandant und Typ gefiltert. */
    default java.util.Optional<Fortschritt> fortschritt(long auftragId, MandantCode mandant) {
        throw new UnsupportedOperationException();
    }

    /** Nimmt ausschliesslich einen wegen Budget ausgeschöpften Nachlauf wieder auf. */
    default boolean wiederaufnehmen(long auftragId, MandantCode mandant) {
        throw new UnsupportedOperationException();
    }
}
