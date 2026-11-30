package ch.urinet.archiv.verarbeitung.application;

import ch.urinet.archiv.dokument.application.DublettenPruefung;
import ch.urinet.archiv.verarbeitung.domain.AuftragTyp;
import jakarta.enterprise.context.ApplicationScoped;

import java.util.UUID;

/** Handler für den Vergleich der bestätigten Vorschlagsmetadaten mit Dokumenten desselben Mandanten. */
@ApplicationScoped
public class DublettenPruefungHandler implements AuftragHandler {

    private final DublettenPruefungSpeichern speichern;

    public DublettenPruefungHandler(DublettenPruefungSpeichern speichern) {
        this.speichern = speichern;
    }

    @Override
    public AuftragTyp typ() {
        return DublettenPruefung.TYP;
    }

    @Override
    public void ausfuehren(Auftrag auftrag) {
        UUID id = auftrag.nutzlast().uuid(VerarbeitenHandler.DOKUMENT_ID)
                .orElseThrow(() -> new IllegalArgumentException("Nutzlast ohne " + VerarbeitenHandler.DOKUMENT_ID));
        speichern.pruefen(auftrag, id);
    }
}
