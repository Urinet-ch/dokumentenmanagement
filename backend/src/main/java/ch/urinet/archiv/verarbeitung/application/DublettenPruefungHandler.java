package ch.urinet.archiv.verarbeitung.application;

import ch.urinet.archiv.dokument.application.DublettenPruefung;
import ch.urinet.archiv.verarbeitung.domain.AuftragTyp;
import jakarta.enterprise.context.ApplicationScoped;

import java.util.UUID;

/** Handler für den Vergleich der bestätigten Vorschlagsmetadaten mit Dokumenten desselben Mandanten. */
@ApplicationScoped
public class DublettenPruefungHandler implements AuftragHandler {

    static final String RUNDE = "runde";
    static final long MAX_NACHHOLRUNDE = 2;

    private final DublettenPruefungSpeichern speichern;
    private final InhaberBenachrichtigung benachrichtigung;

    public DublettenPruefungHandler(DublettenPruefungSpeichern speichern, InhaberBenachrichtigung benachrichtigung) {
        this.speichern = speichern;
        this.benachrichtigung = benachrichtigung;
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

    @Override
    public void nachLetztemFehlversuch(Auftrag auftrag, UUID fehlerId) {
        UUID id = auftrag.nutzlast().uuid(VerarbeitenHandler.DOKUMENT_ID)
                .orElseThrow(() -> new IllegalArgumentException("Nutzlast ohne " + VerarbeitenHandler.DOKUMENT_ID));
        long runde = Math.max(0, auftrag.nutzlast().zahl(RUNDE).orElse(0));
        if (runde >= MAX_NACHHOLRUNDE) {
            return;
        }

        long naechsteRunde = runde + 1;
        speichern.nachFehlerEinreihen(auftrag, id, naechsteRunde);
        boolean ersteOderLetzteRunde = runde == 0 || naechsteRunde == MAX_NACHHOLRUNDE;
        if (ersteOderLetzteRunde && !benachrichtigung.dublettenPruefungFehlgeschlagen(
                auftrag.mandant(), id, naechsteRunde == MAX_NACHHOLRUNDE)) {
            throw new IllegalStateException("Alarm zur Dublettenprüfung nicht zugestellt: " + fehlerId);
        }
    }
}
