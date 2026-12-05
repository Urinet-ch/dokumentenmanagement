package ch.urinet.archiv.dokument.application;

import ch.urinet.archiv.sicherheit.application.SichtregelAnwendung;
import ch.urinet.archiv.sicherheit.application.Sichtbarkeit;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import jakarta.enterprise.context.ApplicationScoped;

import java.util.UUID;

/**
 * Sichtbarkeit für die Rechteprüfung (404 vor 403, design.md «Sicherheit») nach der {@link Sichtregel}: im Schema des
 * Mandanten der Anfrage, darum ist ein Dokument eines anderen Mandanten nie sichtbar (Req 1.4).
 */
@ApplicationScoped
public class DokumentSichtbarkeit implements Sichtbarkeit {

    private final DokumentRepository repository;
    private final SichtregelAnwendung sichtregeln;

    public DokumentSichtbarkeit(DokumentRepository repository, SichtregelAnwendung sichtregeln) {
        this.repository = repository;
        this.sichtregeln = sichtregeln;
    }

    @Override
    public boolean sichtbar(Benutzer benutzer, UUID dokumentId) {
        return repository.sichtbar(dokumentId, sichtregeln.fuer(benutzer));
    }
}
