package ch.urinet.archiv.ki.application;

import ch.urinet.archiv.ki.domain.SteuerVorschlag;
import ch.urinet.archiv.verarbeitung.application.Auftrag;
import ch.urinet.archiv.verarbeitung.application.AuftragService;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;

import java.util.List;
import java.util.UUID;

/** Speichert Nachlauf-Ergebnisse als unbestätigte Vorschläge unter dem gesicherten Auftragsanspruch. */
@ApplicationScoped
public class SteuerNachlaufSpeichern {

    private final AuftragService auftraege;
    private final SteuerVorschlagAblage ablage;
    private final SteuerNachlaufPort nachlauf;

    public SteuerNachlaufSpeichern(AuftragService auftraege, SteuerVorschlagAblage ablage,
                                   SteuerNachlaufPort nachlauf) {
        this.auftraege = auftraege;
        this.ablage = ablage;
        this.nachlauf = nachlauf;
    }

    @Transactional(Transactional.TxType.REQUIRES_NEW)
    public void speichern(Auftrag auftrag, UUID dokumentId, List<SteuerVorschlag> vorschlaege, long fertigMaske) {
        auftraege.anspruchSichern(auftrag);
        if (!ablage.steuerfunktionAktiv()) {
            throw new IllegalStateException("Steuerfunktion für den Nachlauf nicht mehr freigeschaltet");
        }
        List<SteuerVorschlag> unvollstaendig = ablage.vorschlaegeSpeichern(dokumentId, vorschlaege);
        nachlauf.unvollstaendigeSpeichern(auftrag, dokumentId, unvollstaendig);
        nachlauf.fortschrittSichern(auftrag, fertigMaske);
    }
}
