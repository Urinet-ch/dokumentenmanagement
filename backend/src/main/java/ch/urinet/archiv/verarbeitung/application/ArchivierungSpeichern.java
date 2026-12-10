package ch.urinet.archiv.verarbeitung.application;

import ch.urinet.archiv.dokument.application.DokumentArchivierungPort;
import ch.urinet.archiv.dokument.application.DokumentArchivierungPort.Archiviert;
import ch.urinet.archiv.dokument.application.DokumentArchivierungPort.Archivierungsstand;
import ch.urinet.archiv.dokument.application.DokumentEreignisse;
import ch.urinet.archiv.stapel.application.StapelAbschlussAusloesen;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Kurze Transaktionen des {@link ArchivierenHandler} (design.md «Pflichten der Handler», (2)): Jede schreibende Methode
 * sichert zuerst den Anspruch auf den Auftrag; ohne Anspruch schreibt sie nichts. Eigene Klasse, weil
 * {@code @Transactional} nur über den Proxy wirkt.
 */
@ApplicationScoped
public class ArchivierungSpeichern {

    private final DokumentArchivierungPort dokumente;
    private final DokumentEreignisse ereignisse;
    private final AuftragService auftraege;
    private final StapelAbschlussAusloesen stapelAbschluss;

    public ArchivierungSpeichern(DokumentArchivierungPort dokumente, DokumentEreignisse ereignisse,
                                 AuftragService auftraege, StapelAbschlussAusloesen stapelAbschluss) {
        this.dokumente = dokumente;
        this.ereignisse = ereignisse;
        this.auftraege = auftraege;
        this.stapelAbschluss = stapelAbschluss;
    }

    @Transactional(Transactional.TxType.REQUIRES_NEW)
    public Optional<Archivierungsstand> laden(UUID id) {
        return dokumente.laden(id);
    }

    /**
     * Hält die Archivierung fest, meldet sie mit der in dieser Transaktion gelesenen Art an {@link DokumentEreignisse}
     * (Spec 04, Req 5.1) und reiht in derselben Transaktion {@code EMBEDDING} ein (Spec 02, Req 2.1), sobald es dafür
     * einen Handler gibt, und für ein Dokument aus einem Stapel {@code STAPEL_ABSCHLUSS} (Spec 09, Req 5.4).
     *
     * @return {@code false}, wenn das Dokument nicht mehr in {@code ARCHIVIERUNG} ist (nichts geschrieben)
     */
    @Transactional(Transactional.TxType.REQUIRES_NEW)
    public boolean festhalten(Auftrag auftrag, UUID id, List<Archiviert> dateien, LocalDate sperreBis) {
        auftraege.anspruchSichern(auftrag);
        ereignisse.vorAenderung();
        if (!dokumente.festhalten(id, dateien, sperreBis)) {
            return false;
        }
        ereignisse.geaendert(id, Set.of("status"));
        ereignisse.archiviert(id, dokumente.laden(id).map(Archivierungsstand::art).orElse(null));
        if (auftraege.hatHandler(EmbeddingSpeichern.EMBEDDING)) {
            auftraege.einreihen(EmbeddingSpeichern.EMBEDDING, EmbeddingSpeichern.einzeln(id));
        }
        stapelAbschluss.dokumentEntschieden(id);
        return true;
    }

    /** Abbruch nach Req 6.4 während des Laufs: mit Anspruch. */
    @Transactional(Transactional.TxType.REQUIRES_NEW)
    public boolean fehlerSetzen(Auftrag auftrag, UUID id, String fehlertext) {
        auftraege.anspruchSichern(auftrag);
        return fehlerSetzen(id, fehlertext);
    }

    /** Für den Hook nach dem letzten Fehlversuch: der Auftrag ist schon {@code FEHLER}, darum ohne Anspruch. */
    @Transactional(Transactional.TxType.REQUIRES_NEW)
    public boolean fehlerSetzen(UUID id, String fehlertext) {
        ereignisse.vorAenderung();
        boolean geaendert = dokumente.fehlerSetzen(id, fehlertext);
        if (geaendert) {
            ereignisse.geaendert(id, Set.of("status"));
        }
        return geaendert;
    }
}
