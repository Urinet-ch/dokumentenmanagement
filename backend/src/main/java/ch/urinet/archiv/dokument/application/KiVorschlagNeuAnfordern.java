package ch.urinet.archiv.dokument.application;

import ch.urinet.archiv.dokument.application.DokumentStatusPort.Stand;
import ch.urinet.archiv.dokument.application.DokumentVerarbeitungPort.KiStand;
import ch.urinet.archiv.dokument.domain.DokumentStatus;
import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.konfiguration.application.KonfigurationLesen;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Sichtregel;
import ch.urinet.archiv.verarbeitung.application.AuftragService;
import ch.urinet.archiv.verarbeitung.application.KlassifizierungVerwalten;
import ch.urinet.archiv.verarbeitung.application.VerarbeitenHandler;
import ch.urinet.archiv.verarbeitung.application.VerarbeitungSpeichern;
import ch.urinet.archiv.verarbeitung.domain.Nutzlast;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Reiht auf ausdrückliche Benutzeraktion einen neuen KI-Vorschlag ein (A10, Req 8.15). */
@ApplicationScoped
@Transactional
public class KiVorschlagNeuAnfordern {

    private final DokumentRepository repository;
    private final DokumentStatusPort status;
    private final DokumentVerarbeitungPort verarbeitung;
    private final AuftragService auftraege;
    private final KonfigurationLesen konfiguration;
    private final DokumentEreignisse ereignisse;
    private final KlassifizierungVerwalten klassifizierung;

    public KiVorschlagNeuAnfordern(DokumentRepository repository, DokumentStatusPort status,
                                   DokumentVerarbeitungPort verarbeitung, AuftragService auftraege,
                                   KonfigurationLesen konfiguration, DokumentEreignisse ereignisse,
                                   KlassifizierungVerwalten klassifizierung) {
        this.repository = repository;
        this.status = status;
        this.verarbeitung = verarbeitung;
        this.auftraege = auftraege;
        this.konfiguration = konfiguration;
        this.ereignisse = ereignisse;
        this.klassifizierung = klassifizierung;
    }

    public void anfordern(Benutzer benutzer, UUID id, int erwarteteVersion) {
        var dokument = repository.finden(id, Sichtregel.fuer(benutzer))
                .orElseThrow(() -> new FachFehler(Fehlercode.NICHT_GEFUNDEN));
        ereignisse.vorAenderung();
        Stand stand = status.stand(id, true)
                .orElseThrow(() -> new FachFehler(Fehlercode.NICHT_GEFUNDEN));
        if (stand.version() != erwarteteVersion) {
            throw new FachFehler(Fehlercode.VERSION_KONFLIKT);
        }
        KiStand kiStand = verarbeitung.kiStandLaden(id)
                .orElseThrow(() -> new FachFehler(Fehlercode.NICHT_GEFUNDEN));
        if (kiStand.version() != erwarteteVersion) {
            throw new FachFehler(Fehlercode.VERSION_KONFLIKT);
        }
        boolean lokalerVorschlag = dokument.lokalesModell() != null && !dokument.lokalesModell().isBlank()
                && !kiStand.onlineVorschlag();
        if (stand.status() != DokumentStatus.EINGANGSKORB || kiStand.status() != DokumentStatus.EINGANGSKORB
                || kiStand.bestaetigt() || kiStand.vorschlagVorhanden() && !lokalerVorschlag) {
            throw new FachFehler(Fehlercode.STATUS_KONFLIKT);
        }
        if (!konfiguration.aktuell().kiTexte().kiFreigegeben()) {
            throw new FachFehler(Fehlercode.KI_NICHT_FREIGEGEBEN);
        }
        if (!auftraege.hatHandler(VerarbeitungSpeichern.KI_VORSCHLAG)
                || auftraege.offenOderLaufendMit(VerarbeitungSpeichern.KI_VORSCHLAG,
                        VerarbeitenHandler.DOKUMENT_ID, id)) {
            throw new FachFehler(Fehlercode.STATUS_KONFLIKT);
        }
        klassifizierung.sperrenAufheben(id, benutzer);
        auftraege.einreihen(VerarbeitungSpeichern.KI_VORSCHLAG,
                new Nutzlast(Map.of(VerarbeitenHandler.DOKUMENT_ID, id,
                        VerarbeitenHandler.DOKUMENT_VERSION, erwarteteVersion,
                        VerarbeitungSpeichern.ONLINE_VORSCHLAG_ANFORDERN, true)));
    }

}
