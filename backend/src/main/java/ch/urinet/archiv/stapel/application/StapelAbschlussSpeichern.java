package ch.urinet.archiv.stapel.application;

import ch.urinet.archiv.stapel.domain.StapelEntscheid;
import ch.urinet.archiv.stapel.domain.StapelStatus;
import ch.urinet.archiv.verarbeitung.application.Auftrag;
import ch.urinet.archiv.verarbeitung.application.AuftragService;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;

import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

/**
 * Kurze Transaktionen des {@link StapelAbschluss} (Spec 01, design.md «Pflichten der Handler», (2)): Jede schreibende
 * Methode sichert zuerst den Anspruch auf den Auftrag; ohne Anspruch schreibt sie nichts. Eigene Klasse, weil
 * {@code @Transactional} nur über den Proxy wirkt.
 */
@ApplicationScoped
public class StapelAbschlussSpeichern {

    private final StapelAbschlussPort stapel;
    private final AuftragService auftraege;

    public StapelAbschlussSpeichern(StapelAbschlussPort stapel, AuftragService auftraege) {
        this.stapel = stapel;
        this.auftraege = auftraege;
    }

    @Transactional(Transactional.TxType.REQUIRES_NEW)
    public Optional<StapelAbschlussPort.Stand> laden(UUID id) {
        return stapel.laden(id);
    }

    @Transactional(Transactional.TxType.REQUIRES_NEW)
    public boolean archivierungBeginnen(Auftrag auftrag, UUID id, String archivSchluessel) {
        auftraege.anspruchSichern(auftrag);
        return stapel.archivierungBeginnen(id, archivSchluessel);
    }

    @Transactional(Transactional.TxType.REQUIRES_NEW)
    public boolean festhalten(Auftrag auftrag, UUID id, String archivSchluessel, String archivVersion,
                              LocalDate sperreBis, boolean gesetzlichePflicht, LocalDate aufbewahrenBis,
                              String meldung) {
        auftraege.anspruchSichern(auftrag);
        Optional<StapelAbschlussPort.Stand> stand = stapel.ladenUndSperren(id);
        if (stand.isEmpty() || stand.get().status() != StapelStatus.GETRENNT) {
            return false;
        }
        if (!new StapelEntscheid.Archivieren(gesetzlichePflicht, aufbewahrenBis)
                .equals(StapelEntscheid.entscheiden(stand.get().dokumente()))) {
            throw new IllegalStateException("Aufbewahrung des Stapels während des Abschlusses geändert");
        }
        return stapel.festhalten(id, archivSchluessel, archivVersion, sperreBis, gesetzlichePflicht, aufbewahrenBis,
                meldung);
    }

    @Transactional(Transactional.TxType.REQUIRES_NEW)
    public boolean verwerfen(Auftrag auftrag, UUID id, String meldung) {
        auftraege.anspruchSichern(auftrag);
        return stapel.verwerfen(id, meldung);
    }

    /** Für den Hook nach dem letzten Fehlversuch: der Auftrag ist schon {@code FEHLER}, darum ohne Anspruch. */
    @Transactional(Transactional.TxType.REQUIRES_NEW)
    public void melden(UUID id, String meldung) {
        stapel.melden(id, meldung);
    }
}
