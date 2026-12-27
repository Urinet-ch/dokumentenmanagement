package ch.urinet.archiv.ki.adapter.out.persistence;

import ch.urinet.archiv.dokumentart.domain.Vertraulichkeit;
import ch.urinet.archiv.ki.application.SteuerVorschlagAblage;
import ch.urinet.archiv.ki.domain.SteuerVorschlag;
import ch.urinet.archiv.mandant.application.MandantAufloesung;
import ch.urinet.archiv.mandant.application.MandantVerweigert;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.steuer.application.SteuerDokumente;
import ch.urinet.archiv.steuer.application.SteuerkategorienAbfrage;
import ch.urinet.archiv.steuer.application.SteuerMarkierungen;
import ch.urinet.archiv.steuer.application.SteuerMarkierungVorschlag;
import ch.urinet.archiv.steuer.domain.SteuerBetragQuelle;
import ch.urinet.archiv.steuer.domain.SteuerKategorie;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Typed;
import jakarta.transaction.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Bridges validated KI proposals into the append-only, unconfirmed marking repository. */
@ApplicationScoped
@Typed(SteuerVorschlagAblage.class)
public class SteuerVorschlagAblageAdapter implements SteuerVorschlagAblage {

    /** {@code geaendert_von} der von der KI angelegten Markierungen. */
    static final String ERZEUGER = "KI";

    private final SteuerkategorienAbfrage kategorienAbfrage;
    private final SteuerDokumente dokumente;
    private final SteuerMarkierungVorschlag markierungen;
    private final MandantAufloesung aufloesung;

    public SteuerVorschlagAblageAdapter(SteuerkategorienAbfrage kategorienAbfrage, SteuerDokumente dokumente,
                                        SteuerMarkierungVorschlag markierungen, MandantAufloesung aufloesung) {
        this.kategorienAbfrage = kategorienAbfrage;
        this.dokumente = dokumente;
        this.markierungen = markierungen;
        this.aufloesung = aufloesung;
    }

    @Override
    public boolean steuerfunktionAktiv() {
        return kategorienAbfrage.steuerfunktionAktiv();
    }

    @Override
    public List<SteuerKategorie> aktiveKategorien() {
        return kategorienAbfrage.aktiveKategorien();
    }

    @Override
    public Optional<SteuerKategorie> aktiveKategorie(String code) {
        return kategorienAbfrage.aktiveKategorie(code);
    }

    @Override
    public Optional<Vertraulichkeit> mindestVertraulichkeit(String code) {
        return kategorienAbfrage.mindestVertraulichkeit(code);
    }

    @Override
    public List<SteuerKategorie> kategorien(MandantCode mandant) {
        if (!mandant.schema().equals(aufloesung.schema())) {
            throw new MandantVerweigert("Mandant des KI-Auftrags widerspricht dem Mandanten-Kontext");
        }
        return aktiveKategorien();
    }

    @Override
    @Transactional(Transactional.TxType.MANDATORY)
    public List<SteuerVorschlag> vorschlaegeSpeichern(UUID dokumentId, List<SteuerVorschlag> vorschlaege) {
        if (vorschlaege.isEmpty() || !steuerfunktionAktiv()) {
            return List.copyOf(vorschlaege);
        }
        SteuerDokumente.Stand dokument = dokumente.laden(dokumentId, true).orElse(null);
        if (dokument == null || !dokument.status().equals("EINGANGSKORB")
                && !dokument.status().equals("ARCHIVIERT")) {
            return List.copyOf(vorschlaege);
        }
        List<SteuerVorschlag> unvollstaendig = new ArrayList<>();
        for (SteuerVorschlag vorschlag : vorschlaege) {
            if (vorschlag.kategorieCode() == null || vorschlag.steuerjahr() == null
                    || vorschlag.betrag() == null || vorschlag.waehrung() == null
                    || !vorschlag.waehrung().matches("[A-Z]{3}")) {
                unvollstaendig.add(vorschlag);
                continue;
            }
            Optional<SteuerKategorie> kategorie = aktiveKategorie(vorschlag.kategorieCode());
            if (kategorie.isEmpty()) {
                unvollstaendig.add(vorschlag);
                continue;
            }
            BigDecimal betrag;
            try {
                betrag = vorschlag.betrag().setScale(2, RoundingMode.UNNECESSARY);
            } catch (ArithmeticException e) {
                unvollstaendig.add(vorschlag);
                continue;
            }
            if (betrag.precision() > 12) {
                unvollstaendig.add(vorschlag);
                continue;
            }
            int jahr;
            try {
                jahr = Integer.parseInt(vorschlag.steuerjahr());
            } catch (NumberFormatException e) {
                unvollstaendig.add(vorschlag);
                continue;
            }
            if (jahr < 1 || jahr > 9999) {
                unvollstaendig.add(vorschlag);
                continue;
            }
            markierungen.vorschlagen(dokumentId, new SteuerMarkierungen.Angaben(jahr, kategorie.get().code(),
                    betrag, vorschlag.waehrung(), SteuerBetragQuelle.KI_VORSCHLAG, false, null), ERZEUGER);
        }
        return List.copyOf(unvollstaendig);
    }

    @Override
    @Transactional(Transactional.TxType.MANDATORY)
    public int kiVorschlaegeVerwerfen(UUID dokumentId) {
        if (!steuerfunktionAktiv()) {
            return 0;
        }
        return markierungen.kiVorschlaegeVerwerfen(dokumentId, ERZEUGER);
    }
}
