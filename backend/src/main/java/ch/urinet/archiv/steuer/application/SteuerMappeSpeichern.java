package ch.urinet.archiv.steuer.application;

import ch.urinet.archiv.ablage.domain.AbgelegteDatei;
import ch.urinet.archiv.steuer.domain.SteuerMappe;
import ch.urinet.archiv.verarbeitung.application.Auftrag;
import ch.urinet.archiv.verarbeitung.application.AuftragService;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;

import java.util.Optional;
import java.util.UUID;

/** Transaktionen für den Mappe-Auftrag; der Abschluss wird an den Anspruch des Workers gebunden. */
@ApplicationScoped
public class SteuerMappeSpeichern {
    private final SteuerMappeRepository repository;
    private final AuftragService auftraege;

    public SteuerMappeSpeichern(SteuerMappeRepository repository, AuftragService auftraege) {
        this.repository = repository;
        this.auftraege = auftraege;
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
    public boolean fertig(Auftrag auftrag, UUID id, AbgelegteDatei datei, int dokumente, int seiten) {
        auftraege.anspruchSichern(auftrag);
        return repository.fertig(id, datei, dokumente, seiten);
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
