package ch.urinet.archiv.verarbeitung.application;

import ch.urinet.archiv.dokument.application.DublettenPruefung;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;

import ch.urinet.archiv.verarbeitung.domain.Nutzlast;

import java.util.Map;
import java.util.Optional;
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

    @Transactional(Transactional.TxType.REQUIRES_NEW)
    public void nachFehlerEinreihen(Auftrag auftrag, UUID dokumentId, long runde) {
        auftraege.offen(DublettenPruefung.TYP, Optional.empty(), true);
        if (!auftraege.nachfolgerVorhanden(auftrag, "vorgaenger")) {
            auftraege.einreihen(DublettenPruefung.TYP, new Nutzlast(Map.of(
                    VerarbeitenHandler.DOKUMENT_ID, dokumentId, "vorgaenger", auftrag.id(),
                    DublettenPruefungHandler.RUNDE, runde)));
        }
    }
}
