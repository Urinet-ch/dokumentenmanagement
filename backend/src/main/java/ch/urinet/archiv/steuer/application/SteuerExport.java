package ch.urinet.archiv.steuer.application;

import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;

import java.util.List;
import java.util.Set;

@ApplicationScoped
public class SteuerExport {
    private final SteuerSichtfilter sichtfilter;
    private final SteuerkategorienAbfrage kategorien;
    private final SteuerExportAbfrage abfrage;

    public SteuerExport(SteuerSichtfilter sichtfilter, SteuerkategorienAbfrage kategorien,
                        SteuerExportAbfrage abfrage) {
        this.sichtfilter = sichtfilter;
        this.kategorien = kategorien;
        this.abfrage = abfrage;
    }

    @Transactional
    public List<SteuerExportZeile> laden(int jahr, String kategorie, Set<String> rollen) {
        if (jahr < 1 || jahr > 9999 || kategorie != null && (kategorie.isBlank() || kategorie.length() > 100)) {
            throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
        }
        sichtfilter.pruefen(jahr, rollen);
        if (!kategorien.steuerfunktionAktiv()) {
            throw new FachFehler(Fehlercode.NICHT_ERLAUBT);
        }
        return abfrage.laden(jahr, kategorie);
    }
}
