package ch.urinet.archiv.konfiguration.application;

import ch.urinet.archiv.konfiguration.domain.Konfiguration.Befund;
import ch.urinet.archiv.konfiguration.domain.SteuerKategorieStatus;
import ch.urinet.archiv.konfiguration.domain.SteuerKonfiguration;
import ch.urinet.archiv.konfiguration.domain.SteuerkategorieEinstellung;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class SteuerkategorienSchutz {

    record Erhalten(List<SteuerkategorieEinstellung> kategorien, Set<String> nichtNachvollziehbar) {
        Erhalten {
            kategorien = List.copyOf(kategorien);
            nichtNachvollziehbar = Set.copyOf(nichtNachvollziehbar);
        }
    }

    private SteuerkategorienSchutz() {
    }

    static Map<String, SteuerkategorieEinstellung> historischeKategorien(
            List<KonfigurationVersionsRepository.SteuerkategorieHistorie> historie, SteuerKonfiguration aktuell) {
        Map<String, SteuerkategorieEinstellung> kategorien = new HashMap<>();
        historie.stream().sorted(java.util.Comparator.comparingInt(
                        KonfigurationVersionsRepository.SteuerkategorieHistorie::version))
                .forEach(eintrag -> kategorien.put(eintrag.kategorie().code(), eintrag.kategorie()));
        aktuell.kategorien().forEach(kategorie -> kategorien.put(kategorie.code(), kategorie));
        return Map.copyOf(kategorien);
    }

    static Set<String> historischGeschuetzteCodes(
                                                   List<KonfigurationVersionsRepository.SteuerkategorieHistorie> historie,
                                                   SteuerKonfiguration aktuell) {
        Set<String> codes = new HashSet<>();
        historie.stream().map(KonfigurationVersionsRepository.SteuerkategorieHistorie::kategorie)
                .filter(SteuerkategorieEinstellung::besondersSchuetzenswert)
                .map(SteuerkategorieEinstellung::code).forEach(codes::add);
        aktuell.kategorien().stream().filter(SteuerkategorieEinstellung::besondersSchuetzenswert)
                .map(SteuerkategorieEinstellung::code).forEach(codes::add);
        return Set.copyOf(codes);
    }

    static Erhalten entfernteMitMarkierungenErhalten(List<SteuerkategorieEinstellung> aktuell,
                                                     List<SteuerkategorieEinstellung> ziel,
                                                     Map<String, SteuerkategorieEinstellung> historisch,
                                                     Set<String> kategorienMitMarkierungen) {
        Map<String, SteuerkategorieEinstellung> erhalten = new HashMap<>();
        ziel.forEach(kategorie -> erhalten.put(kategorie.code(), kategorie));
        Set<String> nichtNachvollziehbar = new HashSet<>();
        for (String code : kategorienMitMarkierungen) {
            if (erhalten.containsKey(code)) {
                continue;
            }
            SteuerkategorieEinstellung bisher = aktuell.stream()
                    .filter(kategorie -> kategorie.code().equals(code)).findFirst()
                    .orElse(historisch.get(code));
            if (bisher == null) {
                nichtNachvollziehbar.add(code);
                continue;
            }
            erhalten.put(code, deaktivieren(bisher));
        }
        return new Erhalten(new ArrayList<>(erhalten.values()), nichtNachvollziehbar);
    }

    static void schutzPruefen(List<Befund> befunde, Set<String> historischGeschuetzteCodes,
                              SteuerKonfiguration ziel) {
        for (SteuerkategorieEinstellung kategorie : ziel.kategorien()) {
            if (historischGeschuetzteCodes.contains(kategorie.code())
                    && !kategorie.besondersSchuetzenswert()) {
                befunde.add(new Befund(
                        "steuer.kategorien." + kategorie.code() + ".besondersSchuetzenswert",
                        "SCHUTZBEDARF_UNZULAESSIG",
                        "Der Schutz einer besonders schützenswerten Kategorie kann nicht aufgehoben werden."));
            }
        }
    }

    private static SteuerkategorieEinstellung deaktivieren(SteuerkategorieEinstellung kategorie) {
        SteuerKategorieStatus status = kategorie.besondersSchuetzenswert()
                ? SteuerKategorieStatus.GESPERRT_SCHUTZ_33_3 : SteuerKategorieStatus.INAKTIV;
        return new SteuerkategorieEinstellung(kategorie.code(), kategorie.name(), kategorie.beschreibung(),
                kategorie.bereich(), status, kategorie.mindestVertraulichkeit(),
                kategorie.besondersSchuetzenswert(), kategorie.reihenfolge(), kategorie.dokumentarten());
    }
}
