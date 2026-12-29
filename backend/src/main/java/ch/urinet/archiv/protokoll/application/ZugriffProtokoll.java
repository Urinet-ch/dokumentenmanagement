package ch.urinet.archiv.protokoll.application;

import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.protokoll.domain.ZugriffEintrag;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Driven Port: schreibt einen Eintrag ins Zugriffsprotokoll des Mandanten der Anfrage, in der laufenden Transaktion
 * (Req 10.2). Scheitert das Schreiben, wirft er; der Aufrufer rollt die Aktion zurück (Req 10.8).
 */
public interface ZugriffProtokoll {

    void schreiben(ZugriffEintrag eintrag);

    /** Schreibt eine abgewiesene Aktion unabhängig von der Transaktion der fehlerhaften Anfrage. */
    default void schreibenVerweigerung(ZugriffEintrag eintrag) {
        schreiben(eintrag);
    }

    /** Schreibt eine abgewiesene Aktion unabhängig von der Anfrage im Schema des angegebenen Mandanten. */
    default void schreibenVerweigerung(MandantCode mandant, ZugriffEintrag eintrag) {
        schreiben(mandant, eintrag);
    }

    /** Schreibt in das angegebene aktive Mandantenschema, auch ausserhalb einer Mandanten-Anfrage. */
    void schreiben(MandantCode mandant, ZugriffEintrag eintrag);

    /** Meldet einen fehlgeschlagenen Eintrag, ohne den Archivinhalt oder die Antwort zu verändern. */
    void nichtProtokolliert(UUID fehlerId, Optional<String> benutzerId, Optional<UUID> dokumentId,
                            Optional<String> aktion, RuntimeException ursache);

    /**
     * Schreibt mehrere Einträge in der laufenden Transaktion (z. B. ein Lauf und je Dokument ein Eintrag beim
     * Zusammenführen, Req 17.8); scheitert einer, wirft er, und der Aufrufer rollt alles zurück (Req 10.8).
     */
    default void schreiben(List<ZugriffEintrag> eintraege) {
        eintraege.forEach(this::schreiben);
    }
}
