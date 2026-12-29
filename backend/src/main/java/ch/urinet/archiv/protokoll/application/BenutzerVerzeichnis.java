package ch.urinet.archiv.protokoll.application;

import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.protokoll.domain.VerzeichnisEintrag;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * Driven Port: Tabelle {@code benutzer_verzeichnis} eines Mandanten (Req 10.10), nur Lesen und Einfügen. Ohne
 * {@code mandant} gilt der Mandant der Anfrage (Anmeldung oder Mandanten-Kontext), sonst der angegebene.
 */
public interface BenutzerVerzeichnis {

    /** Die zuletzt eingefügte Zeile der Kennung. */
    Optional<VerzeichnisEintrag> letzter(Optional<MandantCode> mandant, String benutzer);

    /** Der zuletzt bekannte, für Personen lesbare Name der stabilen Kennung. */
    default Optional<String> anzeigename(Optional<MandantCode> mandant, String benutzer) {
        return letzter(mandant, benutzer).flatMap(VerzeichnisEintrag::name);
    }

    /** Die zuletzt bekannten, für Personen lesbaren Namen der angegebenen Kennungen. */
    default Map<String, String> anzeigenamen(Optional<MandantCode> mandant, Set<String> benutzer) {
        Map<String, String> namen = new HashMap<>();
        for (String kennung : benutzer) {
            anzeigename(mandant, kennung).ifPresent(name -> namen.put(kennung, name));
        }
        return Map.copyOf(namen);
    }

    /** Fügt eine Zeile ein; {@code zeit} und, wo nicht angegeben, {@code gueltig_von} setzt die Datenbank. */
    void einfuegen(Optional<MandantCode> mandant, Neu neu);

    /** Alle Zeilen des Mandanten der Anfrage, je Kennung in der Reihenfolge des Einfügens. */
    List<VerzeichnisEintrag> liste();

    /**
     * Sperren der Kennung bis zum Ende der laufenden Transaktion (Review PR #88, S2): Ohne sie können gleichzeitige
     * Anfragen derselben Kennung doppelte Zeilen schreiben, und eine Aktion kann neben einem Austritt durchrutschen.
     * Die Tabelle erlaubt nur Einfügen, eine doppelte Zeile bliebe für immer.
     */
    void sperren(Optional<MandantCode> mandant, String benutzer, Sperre sperre);

    enum Sperre {
        /** jede Aktion: geteilt, Aktionen warten nicht aufeinander, aber auf einen laufenden Austritt oder Widerruf */
        AKTION,
        /** Aktion, die eine Zeile einfügt: exklusiv unter den Aktionen, die einfügen */
        EINFUEGEN,
        /** Austritt oder Widerruf: exklusiv gegenüber allen Aktionen der Kennung */
        ABSCHLUSS
    }

    /**
     * Eine neue Zeile. {@code gueltigVon} leer heisst «jetzt» (Zeit der Datenbank); {@code beenden} setzt
     * {@code gueltig_bis} auf «jetzt».
     */
    record Neu(String benutzer, Optional<String> name, Optional<String> rolle, Optional<Instant> gueltigVon,
               boolean beenden, VerzeichnisEintrag.Anlass anlass, Optional<String> erfasstVon) {

        public Neu {
            Objects.requireNonNull(benutzer, "benutzer");
            Objects.requireNonNull(name, "name");
            Objects.requireNonNull(rolle, "rolle");
            Objects.requireNonNull(gueltigVon, "gueltigVon");
            Objects.requireNonNull(anlass, "anlass");
            Objects.requireNonNull(erfasstVon, "erfasstVon");
        }
    }
}
