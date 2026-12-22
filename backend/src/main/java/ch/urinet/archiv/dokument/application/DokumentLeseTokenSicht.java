package ch.urinet.archiv.dokument.application;

import ch.urinet.archiv.dokument.domain.DokumentStatus;
import ch.urinet.archiv.sicherheit.application.LeseTokenSicht;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Sichtregel;
import jakarta.enterprise.context.ApplicationScoped;

import java.util.UUID;

/**
 * Sicht eines Lese-Tokens auf ein einzelnes Dokument (Spec 15, Req 4.2–4.4): die Sichtregel der Rolle {@code inhaber}
 * im Schema des Mandanten der Anfrage, dazu gilt ein verworfenes Dokument als nicht vorhanden.
 */
@ApplicationScoped
public class DokumentLeseTokenSicht implements LeseTokenSicht {

    private final DokumentRepository repository;

    public DokumentLeseTokenSicht(DokumentRepository repository) {
        this.repository = repository;
    }

    @Override
    public boolean sichtbar(Benutzer inhaberSicht, UUID dokumentId) {
        return repository.finden(dokumentId, Sichtregel.fuer(inhaberSicht))
                .filter(dokument -> dokument.status() != DokumentStatus.VERWORFEN)
                .isPresent();
    }
}
