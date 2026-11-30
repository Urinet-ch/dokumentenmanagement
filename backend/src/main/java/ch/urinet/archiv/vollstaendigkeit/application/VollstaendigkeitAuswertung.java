package ch.urinet.archiv.vollstaendigkeit.application;

import ch.urinet.archiv.ki.application.chat.Lueckenbericht;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;

/**
 * Interne Auswertung; Gruppenschlüssel können Dokumentdaten enthalten und dürfen nicht als Bericht ausgegeben werden.
 */
final class VollstaendigkeitAuswertung {

    record Schluessel(String regel, int geschaeftsjahr, String art, String gruppe, String fehlend) {
        Schluessel {
            Objects.requireNonNull(regel);
            Objects.requireNonNull(art);
            Objects.requireNonNull(gruppe);
            Objects.requireNonNull(fehlend);
        }
    }

    record Begruendung(String text, String benutzer, Instant zeit) {
        Begruendung {
            if (text == null || text.isBlank() || benutzer == null || benutzer.isBlank()) {
                throw new IllegalArgumentException("Text und Benutzer der Begründung müssen angegeben sein");
            }
            Objects.requireNonNull(zeit);
        }
    }

    record Luecke(Schluessel schluessel, Begruendung begruendung) {
    }

    record Gruppe(String regel, String art, String schluessel) {
    }

    record Ergebnis(VollstaendigkeitBestand.Stand bestand, List<Luecke> luecken, boolean nichtVollstaendigGeprueft) {
        Ergebnis {
            luecken = List.copyOf(luecken);
        }

        boolean vollstaendig() {
            return bestand.geprueftUndErfuellt() && !nichtVollstaendigGeprueft
                    && luecken.stream().allMatch(luecke -> luecke.begruendung() != null);
        }
    }

    static Ergebnis auswerten(Lueckenbericht.BerichtIntern bericht, VollstaendigkeitBestand.Stand bestand,
                               Map<Schluessel, Begruendung> begruendungen) {
        List<Luecke> luecken = new ArrayList<>();
        boolean nichtVollstaendigGeprueft = bericht.kategorien().isEmpty();
        for (Lueckenbericht.KategorieIntern intern : bericht.kategorien()) {
            Lueckenbericht.Kategorie kategorie = intern.kategorie();
            if (kategorie.reihenGesamt() > kategorie.reihen().size() || kategorie.hinweis() != null
                    || kategorie.ohneZuordnung() != null && kategorie.ohneZuordnung() > 0) {
                nichtVollstaendigGeprueft = true;
            }
            for (int i = 0; i < kategorie.reihen().size(); i++) {
                Lueckenbericht.Reihe reihe = kategorie.reihen().get(i);
                if (reihe.anzahlFehlend() > reihe.fehlend().size()) {
                    nichtVollstaendigGeprueft = true;
                }
                for (String fehlend : reihe.fehlend()) {
                    Schluessel schluessel = new Schluessel(intern.regelCode(), bericht.geschaeftsjahr(), kategorie.art(),
                            intern.gruppenSchluessel().get(i), fehlend);
                    luecken.add(new Luecke(schluessel, begruendungen.get(schluessel)));
                }
            }
        }
        return new Ergebnis(bestand, luecken, nichtVollstaendigGeprueft);
    }

    /** Der Aufrufer liefert für jede interne Gruppe eine dauerhaft gleichbleibende, undurchsichtige ID. */
    static VollstaendigkeitBerichtDaten bericht(Lueckenbericht.BerichtIntern quelle,
                                                VollstaendigkeitBestand.Stand bestand,
                                                Map<Schluessel, Begruendung> begruendungen,
                                                Function<Gruppe, UUID> gruppenId,
                                                Function<Schluessel, String> lueckenId) {
        Ergebnis auswertung = auswerten(quelle, bestand, begruendungen);
        List<VollstaendigkeitBerichtDaten.Kategorie> kategorien = new ArrayList<>();
        Map<Gruppe, UUID> gruppen = new HashMap<>();
        for (Lueckenbericht.KategorieIntern intern : quelle.kategorien()) {
            String regel = intern.regelCode();
            String art = intern.kategorie().art();
            List<VollstaendigkeitBerichtDaten.Luecke> luecken = auswertung.luecken().stream()
                    .filter(l -> l.schluessel().regel().equals(regel) && l.schluessel().art().equals(art))
                    .map(l -> {
                        Schluessel schluessel = l.schluessel();
                        UUID gruppe = schluessel.gruppe().isEmpty() ? null
                                : gruppen.computeIfAbsent(new Gruppe(regel, art, schluessel.gruppe()),
                                        g -> Objects.requireNonNull(gruppenId.apply(g)));
                        Begruendung grund = l.begruendung();
                        var begruendung = grund == null ? null : new VollstaendigkeitBerichtDaten.Begruendung(
                                grund.text(), grund.benutzer(), grund.zeit());
                        return new VollstaendigkeitBerichtDaten.Luecke(
                                lueckenId.apply(schluessel), gruppe,
                                schluessel.fehlend(), begruendung);
                    }).toList();
            kategorien.add(new VollstaendigkeitBerichtDaten.Kategorie(regel, art, luecken));
        }
        return new VollstaendigkeitBerichtDaten(quelle.geschaeftsjahr(), auswertung.bestand(),
                auswertung.vollstaendig(), auswertung.nichtVollstaendigGeprueft(), kategorien);
    }

    private VollstaendigkeitAuswertung() {
    }
}
