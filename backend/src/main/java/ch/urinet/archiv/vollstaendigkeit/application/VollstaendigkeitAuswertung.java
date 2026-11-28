package ch.urinet.archiv.vollstaendigkeit.application;

import ch.urinet.archiv.ki.application.chat.Lueckenbericht;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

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

    private VollstaendigkeitAuswertung() {
    }
}
