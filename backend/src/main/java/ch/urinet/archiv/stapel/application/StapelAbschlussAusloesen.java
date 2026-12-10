package ch.urinet.archiv.stapel.application;

import ch.urinet.archiv.verarbeitung.application.AuftragService;
import ch.urinet.archiv.verarbeitung.domain.Nutzlast;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;

import java.util.Map;
import java.util.UUID;

/**
 * Reiht den Auftrag {@code STAPEL_ABSCHLUSS} ein (Spec 09, design.md «StapelAbschluss»), immer in der Transaktion der
 * auslösenden Änderung, damit kein Statuswechsel ohne Auftrag bleibt. Aufrufpunkte:
 * <ul>
 *     <li>{@link #dokumentEntschieden(UUID)}: ein Dokument hat {@code ARCHIVIERT} oder {@code VERWORFEN} erreicht
 *     ({@code ArchivierungSpeichern}, {@code DokumentVerwerfen}); ohne Stapel geschieht nichts.</li>
 *     <li>{@link #stapelGetrennt(UUID)}: der Stapel hat {@code GETRENNT} erreicht, alle Dokumente sind erzeugt
 *     (Aufgabe 28.8, {@code StapelDokumentErzeuger}; ebenso «als ein Dokument übernehmen», Aufgabe 28.10).</li>
 * </ul>
 * Es wird jedes Mal eingereiht, auch wenn schon ein Auftrag für den Stapel wartet: Ein laufender Auftrag könnte die
 * Dokumente vor dem Commit dieser Änderung gelesen haben. Doppelte Aufträge sind harmlos, der Abschluss ist idempotent.
 */
@ApplicationScoped
public class StapelAbschlussAusloesen {

    private final StapelAbschlussPort stapel;
    private final AuftragService auftraege;

    public StapelAbschlussAusloesen(StapelAbschlussPort stapel, AuftragService auftraege) {
        this.stapel = stapel;
        this.auftraege = auftraege;
    }

    @Transactional(Transactional.TxType.MANDATORY)
    public void dokumentEntschieden(UUID dokumentId) {
        stapel.stapelVon(dokumentId).ifPresent(this::einreihen);
    }

    @Transactional(Transactional.TxType.MANDATORY)
    public void stapelGetrennt(UUID stapelId) {
        einreihen(stapelId);
    }

    public static Nutzlast nutzlast(UUID stapelId) {
        return new Nutzlast(Map.of(StapelAbschluss.STAPEL_ID, stapelId));
    }

    private void einreihen(UUID stapelId) {
        auftraege.einreihen(StapelAbschluss.TYP, nutzlast(stapelId));
    }
}
