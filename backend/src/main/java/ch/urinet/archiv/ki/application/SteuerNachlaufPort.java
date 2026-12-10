package ch.urinet.archiv.ki.application;

import ch.urinet.archiv.verarbeitung.application.Auftrag;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.ki.domain.SteuerVorschlag;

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

    record VorschlagStand(int position, SteuerVorschlag vorschlag, UUID markierungId) {
    }

    record UnvollstaendigesErgebnis(long auftragId, List<VorschlagStand> vorschlaege) {
        public UnvollstaendigesErgebnis {
            vorschlaege = List.copyOf(vorschlaege);
        }
    }

    enum VorschlagZustand { FEHLT, OFFEN, BEARBEITET }

    /** Liefert ausschliesslich sichtbare, archivierte Dokumente des aktuellen Mandanten. */
    List<ArchivierterBeleg> archivierteDokumenteLaden(Set<UUID> ids);

    /** Sichert nicht als Markierung speicherbare Positionen zusammen mit dem Auftragsfortschritt. */
    default void unvollstaendigeSpeichern(Auftrag auftrag, UUID dokumentId, List<SteuerVorschlag> vorschlaege) {
        throw new UnsupportedOperationException();
    }

    default List<UnvollstaendigesErgebnis> unvollstaendigeLaden(UUID dokumentId) {
        throw new UnsupportedOperationException();
    }

    /** Sperrt das Ergebnis bis zum Ende der Transaktion und prüft die Position und ihre Bearbeitung. */
    default VorschlagZustand vorschlagVerriegeln(long auftragId, UUID dokumentId, int position) {
        throw new UnsupportedOperationException();
    }

    /** Verknüpft die menschliche Korrektur unveränderlich mit dem ursprünglichen Vorschlag. */
    default void korrekturSpeichern(long auftragId, UUID dokumentId, int position, UUID markierungId) {
        throw new UnsupportedOperationException();
    }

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
