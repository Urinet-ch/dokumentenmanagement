package ch.urinet.archiv.steuer.application;

import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.steuerunterlagen.domain.SteuerAktion;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

@ApplicationScoped
public class SteuerUebersicht {
    public static final int SEITENGROESSE = 100;
    public static final int EXPORTGRENZE = 5_000;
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
    public Seite seite(int jahr, int seite) {
        if (seite < 0 || seite > (Integer.MAX_VALUE - SEITENGROESSE) / SEITENGROESSE) {
            throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
        }
        pruefen(jahr, SteuerAktion.A32);
        var daten = abfrage.seite(jahr, seite * SEITENGROESSE, SEITENGROESSE + 1);
        var zeilen = daten.zeilen();
        boolean weitere = zeilen.size() > SEITENGROESSE;
        return new Seite(weitere ? zeilen.subList(0, SEITENGROESSE) : zeilen,
                daten.summen(), seite, weitere);
    }

    @Transactional
    public List<SteuerUebersichtAbfrage.Zeile> exportieren(int jahr, String kategorie) {
        pruefen(jahr, SteuerAktion.A33);
        var zeilen = abfrage.laden(jahr, kategorie, 0, EXPORTGRENZE + 1);
        if (zeilen.size() > EXPORTGRENZE) {
            throw new FachFehler(Fehlercode.STEUER_UEBERSICHT_ZU_GROSS);
        }
        return zeilen;
    }

    private void pruefen(int jahr, SteuerAktion aktion) {
        if (jahr < 1 || jahr > 9999) {
            throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
        }
        sichtfilter.pruefen(aktion, jahr);
        if (!kategorien.steuerfunktionAktiv()) {
            throw new FachFehler(Fehlercode.NICHT_ERLAUBT);
        }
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
        pruefen(jahr, SteuerAktion.A32);
        sichtfilter.pruefen(SteuerAktion.A30, jahr);
        List<SteuerUebersichtAbfrage.Zeile> sichtbar = abfrage.auswahl(jahr,
                auswahl.stream().map(Auswahl::markierungId).toList());
        if (neuesJahr != null) {
            sichtfilter.pruefen(SteuerAktion.A30, neuesJahr);
        }
        Map<UUID, SteuerUebersichtAbfrage.Zeile> sichtbareMarkierungen = sichtbar.stream()
                .collect(Collectors.toMap(SteuerUebersichtAbfrage.Zeile::markierungId, z -> z, (a, b) -> a));
        for (Auswahl eintrag : auswahl) {
            var stand = sichtbareMarkierungen.get(eintrag.markierungId());
            if (stand == null || !stand.dokumentId().equals(eintrag.dokumentId())) {
                throw new FachFehler(Fehlercode.NICHT_GEFUNDEN);
            }
            if (stand.version() != eintrag.version()) {
                throw new FachFehler(Fehlercode.VERSION_KONFLIKT);
            }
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

    public record Seite(List<SteuerUebersichtAbfrage.Zeile> zeilen, List<SteuerUebersichtAbfrage.Summe> summen,
                        int seite, boolean weitere) {
    }
}
