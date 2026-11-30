package ch.urinet.archiv.verarbeitung.application;

import ch.urinet.archiv.dokument.application.DublettenPruefung;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;

import java.util.UUID;

/** Kurze Transaktion des Dublettenhandlers; ohne Anspruch werden keine Treffer gespeichert. */
@ApplicationScoped
public class DublettenPruefungSpeichern {

    private final AuftragService auftraege;
    private final DublettenPruefung pruefung;

    public DublettenPruefungSpeichern(AuftragService auftraege, DublettenPruefung pruefung) {
        this.auftraege = auftraege;
        this.pruefung = pruefung;
    }

    @Transactional(Transactional.TxType.REQUIRES_NEW)
    public void pruefen(Auftrag auftrag, UUID dokumentId) {
        auftraege.anspruchSichern(auftrag);
        pruefung.pruefen(dokumentId);
    }
}
