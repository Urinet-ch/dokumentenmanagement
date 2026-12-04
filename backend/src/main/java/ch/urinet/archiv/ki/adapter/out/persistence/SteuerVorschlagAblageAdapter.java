package ch.urinet.archiv.ki.adapter.out.persistence;

import ch.urinet.archiv.ki.application.SteuerVorschlagAblage;
import ch.urinet.archiv.ki.domain.SteuerVorschlag;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.steuer.application.SteuerDokumente;
import ch.urinet.archiv.steuer.application.SteuerkategorienAbfrage;
import ch.urinet.archiv.steuer.application.SteuerMarkierungRepository;
import ch.urinet.archiv.steuer.domain.SteuerBereich;
import ch.urinet.archiv.steuer.domain.SteuerBetragQuelle;
import ch.urinet.archiv.steuer.domain.SteuerKategorie;
import ch.urinet.archiv.steuer.domain.SteuerMarkierung;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Typed;
import jakarta.transaction.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Bridges validated KI proposals into the append-only, unconfirmed marking repository. */
@ApplicationScoped
@Typed(SteuerVorschlagAblage.class)
@Transactional(Transactional.TxType.MANDATORY)
public class SteuerVorschlagAblageAdapter implements SteuerVorschlagAblage {

    private final SteuerkategorienAbfrage kategorienAbfrage;
    private final SteuerDokumente dokumente;
    private final SteuerMarkierungRepository markierungen;

    public SteuerVorschlagAblageAdapter(SteuerkategorienAbfrage kategorienAbfrage, SteuerDokumente dokumente,
                                        SteuerMarkierungRepository markierungen) {
        this.kategorienAbfrage = kategorienAbfrage;
        this.dokumente = dokumente;
        this.markierungen = markierungen;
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
        return aktiveKategorien();
    }

    @Override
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
            if (erwartetesJahr == null || jahr != erwartetesJahr) {
                continue;
            }
            SteuerMarkierung markierung = SteuerMarkierung.neu(UUID.randomUUID(), dokumentId, jahr, kategorie.get(),
                    betrag, vorschlag.waehrung(), SteuerBetragQuelle.KI_VORSCHLAG, false, null,
                    "KI", Instant.now());
            markierungen.anlegen(markierung);
        }
    }
}
