package ch.urinet.archiv.verarbeitung.application;

import ch.urinet.archiv.dokument.application.DublettenPruefung;
import ch.urinet.archiv.verarbeitung.domain.AuftragTyp;
import ch.urinet.archiv.verarbeitung.domain.Befund;
import jakarta.enterprise.context.ApplicationScoped;

import java.util.UUID;

/** Handler für den Vergleich der bestätigten Vorschlagsmetadaten mit Dokumenten desselben Mandanten. */
@ApplicationScoped
public class DublettenPruefungHandler implements AuftragHandler {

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
        speichern.nachFehlerEinreihen(auftrag, id);
        if (!benachrichtigung.alarm(auftrag.mandant(),
                new Befund(Befund.Quelle.DOKUMENT, id.toString(), "DUBLETTENPRUEFUNG_FEHLER"))) {
            throw new IllegalStateException("Alarm zur Dublettenprüfung nicht zugestellt: " + fehlerId);
        }
    }
}
