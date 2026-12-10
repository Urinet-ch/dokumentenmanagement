package ch.urinet.archiv.dokument.application;

import ch.urinet.archiv.dokument.application.DublettenRepository.Dokument;
import ch.urinet.archiv.dokument.domain.DubletteStufe;
import ch.urinet.archiv.dokument.domain.DokumentStatus;
import ch.urinet.archiv.dokument.domain.SimHash64;
import ch.urinet.archiv.verarbeitung.domain.AuftragTyp;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;

import java.util.EnumSet;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.UUID;

/** Prüft Dokumente desselben Mandanten nach einer KI-Vorschlagserstellung oder einem Generator-Import. */
@ApplicationScoped
public class DublettenPruefung {

    public static final AuftragTyp TYP = new AuftragTyp("DUBLETTEN_PRUEFUNG");
    private static final Set<DokumentStatus> PRUEFBARE_STATUS = EnumSet.of(DokumentStatus.EINGANGSKORB,
            DokumentStatus.ARCHIVIERUNG, DokumentStatus.ARCHIVIERUNG_FEHLER, DokumentStatus.ARCHIVIERT);
    private static final int SIMHASH_MAX_ABSTAND = 3;

    private final DublettenRepository repository;

    public DublettenPruefung(DublettenRepository repository) {
        this.repository = repository;
    }

    @Transactional
    public void pruefen(UUID dokumentId) {
        Optional<Dokument> aktuellOptional = repository.dokument(dokumentId);
        if (aktuellOptional.isEmpty()) {
            return;
        }
        Dokument aktuell = aktuellOptional.get();
        if (!PRUEFBARE_STATUS.contains(aktuell.status())) {
            return;
        }
        OptionalLong hash = textHash(aktuell);

        for (Dokument kandidat : repository.kandidaten(dokumentId)) {
            OptionalLong kandidatHash = textHash(kandidat);
            DublettenTreffer treffer = vergleichen(aktuell, kandidat, hash, kandidatHash);
            if (treffer != null) {
                repository.dubletteAnlegen(aktuell.id(), kandidat.id(), treffer.stufe(), treffer.regel());
            }
        }
    }

    private OptionalLong textHash(Dokument dokument) {
        if (dokument.textSimhash() != null) {
            return OptionalLong.of(dokument.textSimhash());
        }
        OptionalLong hash = SimHash64.berechnen(dokument.volltext());
        hash.ifPresent(wert -> repository.textSimhashSetzen(dokument.id(), wert));
        return hash;
    }

    private DublettenTreffer vergleichen(Dokument aktuell, Dokument kandidat, OptionalLong aktuellerHash,
                                         OptionalLong kandidatHash) {
        if (gleicheArtUndNummer(aktuell, kandidat)) {
            return new DublettenTreffer(DubletteStufe.SICHER, "ART_BELEGNUMMER_PARTNER");
        }
        if (gleicherFinanzbeleg(aktuell, kandidat)) {
            return new DublettenTreffer(DubletteStufe.WAHRSCHEINLICH, "PARTNER_DATUM_BETRAG");
        }
        if (gleicheArtOderPartner(aktuell, kandidat) && aktuellerHash.isPresent() && kandidatHash.isPresent()
                && SimHash64.abstand(aktuellerHash.getAsLong(), kandidatHash.getAsLong()) <= SIMHASH_MAX_ABSTAND) {
            return new DublettenTreffer(DubletteStufe.MOEGLICH, "SIMHASH_5WORT_SHINGLE");
        }
        return null;
    }

    private boolean gleicheArtUndNummer(Dokument links, Dokument rechts) {
        if (links.art() == null || !links.art().equals(rechts.art())
                || leer(links.belegnummer()) || leer(rechts.belegnummer())) {
            return false;
        }
        String linksNr = repository.belegnummerAufloesen(links.art(), links.belegnummer());
        String rechtsNr = repository.belegnummerAufloesen(rechts.art(), rechts.belegnummer());
        return linksNr.equals(rechtsNr) && (links.partnerId() == null || rechts.partnerId() == null
                || links.partnerId().equals(rechts.partnerId()));
    }

    private static boolean gleicherFinanzbeleg(Dokument links, Dokument rechts) {
        return links.partnerId() != null && links.partnerId().equals(rechts.partnerId())
                && links.datum() != null && links.datum().equals(rechts.datum())
                && links.betrag() != null && rechts.betrag() != null
                && links.betrag().compareTo(rechts.betrag()) == 0
                && links.waehrung() != null && links.waehrung().equals(rechts.waehrung());
    }

    private static boolean gleicheArtOderPartner(Dokument links, Dokument rechts) {
        return links.art() != null && links.art().equals(rechts.art())
                || links.partnerId() != null && links.partnerId().equals(rechts.partnerId());
    }

    private static boolean leer(String text) {
        return text == null || text.isBlank();
    }

    private record DublettenTreffer(DubletteStufe stufe, String regel) {
    }
}
