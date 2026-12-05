package ch.urinet.archiv.steuer.application;

import ch.urinet.archiv.ablage.domain.AbgelegteDatei;
import ch.urinet.archiv.protokoll.domain.ProtokollAktion;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import ch.urinet.archiv.steuer.domain.SteuerMappe;
import ch.urinet.archiv.verarbeitung.application.Auftrag;
import ch.urinet.archiv.verarbeitung.application.AuftragService;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;

import java.util.Optional;
import java.util.List;
import java.util.UUID;

/** Transaktionen für den Mappe-Auftrag; der Abschluss wird an den Anspruch des Workers gebunden. */
@ApplicationScoped
public class SteuerMappeSpeichern {
    private final SteuerMappeRepository repository;
    private final AuftragService auftraege;
    private final SteuerMappeProtokoll protokoll;

    public SteuerMappeSpeichern(SteuerMappeRepository repository, AuftragService auftraege,
                                SteuerMappeProtokoll protokoll) {
        this.repository = repository;
        this.auftraege = auftraege;
        this.protokoll = protokoll;
    }

    @Transactional(Transactional.TxType.REQUIRES_NEW)
    public Optional<SteuerMappe> laden(UUID id) {
        return repository.laden(id);
    }

    @Transactional(Transactional.TxType.REQUIRES_NEW)
    public boolean fortschritt(Auftrag auftrag, UUID id, int fortschritt, int anzahl) {
        auftraege.anspruchSichern(auftrag);
        return repository.fortschritt(id, fortschritt, anzahl);
    }

    @Transactional(Transactional.TxType.REQUIRES_NEW)
    public boolean fertig(Auftrag auftrag, SteuerMappe mappe, AbgelegteDatei datei, int dokumente, int seiten,
                          List<SteuerMappeRepository.Quelle> quellen) {
        auftraege.anspruchSichern(auftrag);
        if (!repository.fertig(mappe.id(), datei, dokumente, seiten)) {
            return false;
        }
        repository.quellenSpeichern(mappe.id(), quellen);
        protokoll.schreiben(new Benutzer(mappe.benutzer(), Rolle.valueOf(mappe.rolle())), mappe.steuerjahr(),
                mappe.id(), ProtokollAktion.EXPORTIEREN, "QUELLEN", quellen, Optional.empty());
        return true;
    }

    @Transactional(Transactional.TxType.REQUIRES_NEW)
    public boolean abbrechen(Auftrag auftrag, UUID id, String meldung) {
        auftraege.anspruchSichern(auftrag);
        return repository.fehler(id, meldung);
    }

    @Transactional(Transactional.TxType.REQUIRES_NEW)
    public boolean fehlgeschlagen(UUID id, String meldung) {
        return repository.fehler(id, meldung);
    }
}
