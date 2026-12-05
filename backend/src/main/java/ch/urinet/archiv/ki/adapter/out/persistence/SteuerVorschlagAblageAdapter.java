package ch.urinet.archiv.ki.adapter.out.persistence;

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
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Bridges validated KI proposals into the append-only, unconfirmed marking repository. */
@ApplicationScoped
@Typed(SteuerVorschlagAblage.class)
public class SteuerVorschlagAblageAdapter implements SteuerVorschlagAblage {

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
    public List<SteuerKategorie> kategorien(MandantCode mandant) {
        if (!mandant.schema().equals(aufloesung.schema())) {
            throw new MandantVerweigert("Mandant des KI-Auftrags widerspricht dem Mandanten-Kontext");
        }
        return aktiveKategorien();
    }

    @Override
    @Transactional(Transactional.TxType.MANDATORY)
    public void vorschlaegeSpeichern(UUID dokumentId, List<SteuerVorschlag> vorschlaege) {
        if (vorschlaege.isEmpty() || !steuerfunktionAktiv()) {
            return;
        }
        SteuerDokumente.Stand dokument = dokumente.laden(dokumentId, true).orElse(null);
        if (dokument == null || !dokument.status().equals("EINGANGSKORB")
                && !dokument.status().equals("ARCHIVIERT")) {
            return;
        }
        for (SteuerVorschlag vorschlag : vorschlaege) {
            if (vorschlag.kategorieCode() == null || vorschlag.steuerjahr() == null
                    || vorschlag.betrag() == null || vorschlag.waehrung() == null
                    || !vorschlag.waehrung().matches("[A-Z]{3}")) {
                continue;
            }
            Optional<SteuerKategorie> kategorie = aktiveKategorie(vorschlag.kategorieCode());
            if (kategorie.isEmpty()) {
                continue;
            }
            BigDecimal betrag;
            try {
                betrag = vorschlag.betrag().setScale(2, RoundingMode.UNNECESSARY);
            } catch (ArithmeticException e) {
                continue;
            }
            if (betrag.precision() > 12) {
                continue;
            }
            int jahr;
            try {
                jahr = Integer.parseInt(vorschlag.steuerjahr());
            } catch (NumberFormatException e) {
                continue;
            }
            Integer erwartetesJahr = switch (kategorie.get().bereich()) {
                case PRIVAT -> dokument.datum() == null ? null : dokument.datum().getYear();
                case FIRMA -> dokument.geschaeftsjahr();
            };
            if (erwartetesJahr == null && !"EINGANGSKORB".equals(dokument.status())
                    || erwartetesJahr != null && jahr != erwartetesJahr) {
                continue;
            }
            markierungen.vorschlagen(dokumentId, new SteuerMarkierungen.Angaben(jahr, kategorie.get().code(),
                    betrag, vorschlag.waehrung(), SteuerBetragQuelle.KI_VORSCHLAG, false, null), "KI");
        }

    }
}
