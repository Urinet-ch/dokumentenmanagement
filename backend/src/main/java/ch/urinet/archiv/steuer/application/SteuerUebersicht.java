package ch.urinet.archiv.steuer.application;

import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.steuerunterlagen.domain.SteuerAktion;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@ApplicationScoped
public class SteuerUebersicht {
    private final SteuerSichtfilter sichtfilter;
    private final SteuerkategorienAbfrage kategorien;
    private final SteuerUebersichtAbfrage abfrage;
    private final SteuerMarkierungen markierungen;

    public SteuerUebersicht(SteuerSichtfilter sichtfilter, SteuerkategorienAbfrage kategorien,
                           SteuerUebersichtAbfrage abfrage, SteuerMarkierungen markierungen) {
        this.sichtfilter = sichtfilter;
        this.kategorien = kategorien;
        this.abfrage = abfrage;
        this.markierungen = markierungen;
    }

    @Transactional
    public List<SteuerUebersichtAbfrage.Zeile> laden(int jahr) {
        return laden(jahr, SteuerAktion.A32);
    }

    @Transactional
    public List<SteuerUebersichtAbfrage.Zeile> laden(int jahr, SteuerAktion aktion) {
        if (jahr < 1 || jahr > 9999) {
            throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
        }
        sichtfilter.pruefen(aktion, jahr);
        if (!kategorien.steuerfunktionAktiv()) {
            throw new FachFehler(Fehlercode.NICHT_ERLAUBT);
        }
        return abfrage.laden(jahr);
    }

    public boolean verfuegbar() {
        return kategorien.steuerfunktionAktiv();
    }

    @Transactional
    public void gemeinsamAendern(int jahr, List<Auswahl> auswahl, Integer neuesJahr, String kategorie,
                                 String begruendung, String benutzer) {
        if (begruendung == null || begruendung.isBlank()) {
            throw new FachFehler(Fehlercode.PFLICHTFELD_FEHLT);
        }
        if (auswahl == null || auswahl.isEmpty() || auswahl.size() > 100
                || auswahl.stream().anyMatch(a -> a == null || a.markierungId() == null || a.dokumentId() == null)
                || auswahl.stream().map(Auswahl::markierungId).distinct().count() != auswahl.size()
                || kategorie != null && (kategorie.isBlank() || kategorie.length() > 100)
                || neuesJahr != null && (neuesJahr < 1 || neuesJahr > 9999)
                || neuesJahr == null && (kategorie == null || kategorie.isBlank())) {
            throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
        }
        List<SteuerUebersichtAbfrage.Zeile> sichtbar = laden(jahr);
        if (neuesJahr != null) {
            sichtfilter.pruefen(SteuerAktion.A30, neuesJahr);
        }
        Set<Auswahl> sichtbareStaende = sichtbar.stream()
                .map(z -> new Auswahl(z.dokumentId(), z.markierungId(), z.version())).collect(Collectors.toSet());
        if (!sichtbareStaende.containsAll(auswahl)) {
            throw new FachFehler(Fehlercode.VERSION_KONFLIKT);
        }
        var nachDokument = auswahl.stream().collect(Collectors.groupingBy(Auswahl::dokumentId));
        for (UUID dokumentId : nachDokument.keySet().stream().sorted().toList()) {
            var staende = nachDokument.get(dokumentId).stream()
                    .sorted((a, b) -> a.markierungId().compareTo(b.markierungId()))
                    .map(a -> new SteuerMarkierungen.VersionierteMarkierung(a.markierungId(), a.version()))
                    .toList();
            markierungen.gemeinsamAendern(dokumentId, staende, neuesJahr, kategorie, begruendung, benutzer);
        }
    }

    public record Auswahl(UUID dokumentId, UUID markierungId, int version) {
    }
}
