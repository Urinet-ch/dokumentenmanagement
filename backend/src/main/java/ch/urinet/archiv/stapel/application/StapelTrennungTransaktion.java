package ch.urinet.archiv.stapel.application;

import ch.urinet.archiv.dokument.application.DokumentErfassen;
import ch.urinet.archiv.dokument.application.UploadAnfrage;
import ch.urinet.archiv.dokument.domain.UploadErgebnis;
import ch.urinet.archiv.stapel.domain.StapelTrenner;
import ch.urinet.archiv.verarbeitung.application.Auftrag;
import ch.urinet.archiv.verarbeitung.application.AuftragService;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Speichert die Erfassungen, Zuordnungen und den Abschluss gemeinsam. PDF-Download und Auszugserzeugung finden davor
 * statt, damit weder die Datenbank-Sperren noch der Auftrag während der S3- und PDF-Arbeit gehalten werden.
 */
@ApplicationScoped
public class StapelTrennungTransaktion {
    private final AuftragService auftragService;
    private final StapelTrennungSpeicher speicher;
    private final StapelAbschlussAusloesen abschluss;
    private final DokumentErfassen dokumente;

    public StapelTrennungTransaktion(AuftragService auftragService, StapelTrennungSpeicher speicher,
                                     StapelAbschlussAusloesen abschluss, DokumentErfassen dokumente) {
        this.auftragService = auftragService;
        this.speicher = speicher;
        this.abschluss = abschluss;
        this.dokumente = dokumente;
    }

    @Transactional(value = Transactional.TxType.REQUIRES_NEW, rollbackOn = Exception.class)
    public boolean erfassenUndTrennen(Auftrag auftrag, UUID stapelId, StapelTrenner.Ergebnis ergebnis,
                                      List<StapelTrennungSpeichern.Auszug> auszüge,
                                      List<StapelTrennungSpeicher.Meldung> meldungen)
            throws Exception {
        speicher.zeitgrenzenSetzen();
        auftragService.anspruchSichern(auftrag);
        StapelTrennungSpeicher.Stapel stapel = speicher.laden(stapelId)
                .orElseThrow(() -> new IllegalStateException("Stapel nicht gefunden"));
        if (!"ANALYSIERT".equals(stapel.status())) {
            return false;
        }

        List<StapelTrennungSpeicher.Zuordnung> zuordnungen = new ArrayList<>();
        for (StapelTrennungSpeichern.Auszug auszug : auszüge) {
            StapelTrenner.Dokument abschnitt = auszug.dokument();
            UploadAnfrage anfrage = new UploadAnfrage(
                    List.of(new UploadAnfrage.Seite(auszug.pfad(), null, java.util.Optional.empty())),
                    false, java.util.Optional.of(StapelDokumentErzeuger.hinweis(stapelId, stapel.profil(), abschnitt)),
                    new UploadAnfrage.Erfasser("scan-" + auftrag.mandant().wert(),
                            java.util.Optional.empty(), DokumentErfassen.QUELLE_SCAN),
                    abschnitt.artHinweis(), Map.of(), false);
            List<UploadErgebnis> ergebnisse = dokumente.imKontextErfassen(anfrage);
            if (ergebnisse.size() != 1 || !(ergebnisse.getFirst() instanceof UploadErgebnis.Angenommen angenommen)) {
                if (ergebnisse.size() == 1) {
                    throw new StapelTrennungSpeichern.StapelAuszugAbgelehnt(abschnitt.seiten().getFirst());
                }
                throw new IllegalStateException("Stapel-Auszug wurde nicht als neues Dokument erfasst");
            }
            zuordnungen.add(new StapelTrennungSpeicher.Zuordnung(angenommen.id(), abschnitt.seiten()));
        }
        speicher.getrennt(stapelId, ergebnis, zuordnungen, meldungen);
        abschluss.stapelGetrennt(stapelId);
        return true;
    }

}
