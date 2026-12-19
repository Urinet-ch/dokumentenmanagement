package ch.urinet.archiv.dokument.application;

import ch.urinet.archiv.dokument.application.DokumentStatusPort.Stand;
import ch.urinet.archiv.dokument.domain.Dokument;
import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Sichtregel;
import ch.urinet.archiv.verarbeitung.application.AuftragService;
import ch.urinet.archiv.verarbeitung.domain.Nutzlast;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Wiederholen (A10, Req 6.8, 6.13, 8.7; design.md «Verarbeitung»): {@code FEHLER} → {@code NEU} mit neuem Auftrag
 * {@code VERARBEITEN}, {@code ARCHIVIERUNG_FEHLER} → {@code ARCHIVIERUNG} mit neuem Auftrag {@code ARCHIVIEREN} (die
 * bestätigten Metadaten bleiben), sonst 409. Status und Auftrag in einer Transaktion.
 */
@ApplicationScoped
@Transactional
public class DokumentWiederholen {

    private final DokumentRepository repository;
    private final DokumentStatusPort status;
    private final AuftragService auftraege;
    private final DokumentEreignisse ereignisse;

    public DokumentWiederholen(DokumentRepository repository, DokumentStatusPort status, AuftragService auftraege,
                              DokumentEreignisse ereignisse) {
        this.repository = repository;
        this.status = status;
        this.auftraege = auftraege;
        this.ereignisse = ereignisse;
    }

    /** @return die neue Version des Dokuments (für das ETag) */
    public int wiederholen(Benutzer benutzer, UUID id, int erwarteteVersion) {
        return wiederholen(benutzer, Sichtregel.fuer(benutzer), id, erwarteteVersion);
    }

    /** Wiederholen überträgt zusätzlich die engere Sicht der aufrufenden Webseiten-Erfassung. */
    public int wiederholen(Benutzer benutzer, Sichtregel sichtregel, UUID id, int erwarteteVersion) {
        Dokument dokument = repository.finden(id, sichtregel)
                .orElseThrow(() -> new FachFehler(Fehlercode.NICHT_GEFUNDEN));
        if (dokument.version() != erwarteteVersion) {
            throw new FachFehler(Fehlercode.VERSION_KONFLIKT);
        }
        ereignisse.vorAenderung();
        Stand stand = status.stand(id, true).orElseThrow(() -> new FachFehler(Fehlercode.NICHT_GEFUNDEN));
        if (stand.version() != erwarteteVersion) {
            throw new FachFehler(Fehlercode.VERSION_KONFLIKT);
        }
        switch (stand.status()) {
            case FEHLER -> {
                if (!status.verarbeitungWiederholen(id, erwarteteVersion)) {
                    throw new FachFehler(Fehlercode.STATUS_KONFLIKT);
                }
                auftraege.einreihen(DokumentErfassen.VERARBEITEN,
                        new Nutzlast(Map.of(DokumentErfassen.NUTZLAST_DOKUMENT, id)));
            }
            case ARCHIVIERUNG_FEHLER -> {
                if (!status.archivierungWiederholen(id, erwarteteVersion)) {
                    throw new FachFehler(Fehlercode.STATUS_KONFLIKT);
                }
                auftraege.einreihen(DokumentBestaetigen.ARCHIVIEREN,
                        new Nutzlast(Map.of(DokumentBestaetigen.NUTZLAST_DOKUMENT, id)));
            }
            default -> throw new FachFehler(Fehlercode.STATUS_KONFLIKT);
        }
        ereignisse.geaendert(id, Set.of("status"));
        return erwarteteVersion + 1;
    }
}
