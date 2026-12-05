package ch.urinet.archiv.steuer.application;

import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.steuerunterlagen.domain.SteuerAktion;
import jakarta.enterprise.context.ApplicationScoped;

import java.util.List;

@ApplicationScoped
public class SteuerExport {
    private final SteuerUebersicht uebersicht;

    public SteuerExport(SteuerUebersicht uebersicht) {
        this.uebersicht = uebersicht;
    }

    public List<SteuerExportZeile> laden(int jahr, String kategorie) {
        if (jahr < 1 || jahr > 9999 || kategorie != null && (kategorie.isBlank() || kategorie.length() > 100)) {
            throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
        }
        return uebersicht.laden(jahr, SteuerAktion.A33).stream()
                .filter(zeile -> kategorie == null || kategorie.equals(zeile.kategorieCode()))
                .map(zeile -> new SteuerExportZeile(jahr, zeile.kategorieCode(), zeile.kategorieName(),
                        zeile.datum(), zeile.partner(), zeile.betrag(), zeile.waehrung(), "BESTAETIGT",
                        zeile.dokumentId(), zeile.teilbetrag(), zeile.begruendung(), zeile.kategorieSumme(),
                        zeile.jahresSumme()))
                .toList();
    }
}
