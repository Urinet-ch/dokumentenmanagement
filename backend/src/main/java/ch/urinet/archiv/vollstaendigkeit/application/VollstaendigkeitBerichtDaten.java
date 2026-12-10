package ch.urinet.archiv.vollstaendigkeit.application;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** Zur Ausgabe bestimmter Bericht ohne interne Gruppenschlüssel oder Dokumentinhalte. */
public record VollstaendigkeitBerichtDaten(int geschaeftsjahr, VollstaendigkeitBestand.Stand bestand,
                                           boolean vollstaendig, boolean nichtVollstaendigGeprueft,
                                           List<Kategorie> kategorien) {
    public VollstaendigkeitBerichtDaten {
        Objects.requireNonNull(bestand);
        kategorien = List.copyOf(kategorien);
        if (vollstaendig && (!bestand.geprueftUndErfuellt() || nichtVollstaendigGeprueft || kategorien.isEmpty()
                || kategorien.stream().flatMap(k -> k.luecken().stream()).anyMatch(l -> l.begruendung() == null))) {
            throw new IllegalArgumentException("Unvollständig geprüfter Bericht kann nicht vollständig sein");
        }
    }

    public record Kategorie(String regel, String art, List<Luecke> luecken) {
        public Kategorie {
            luecken = List.copyOf(luecken);
        }
    }

    public record Luecke(String schluessel, UUID gruppe, String wert, Begruendung begruendung) {
    }

    public record Begruendung(String text, String benutzer, Instant zeit) {
    }
}
