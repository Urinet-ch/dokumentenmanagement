package ch.urinet.archiv.gemeinsam.domain;

import java.text.Normalizer;
import java.util.Collection;
import java.util.List;

public final class Nfc {
    private Nfc() {
    }

    public static String text(String wert) {
        return wert == null ? null : Normalizer.normalize(wert, Normalizer.Form.NFC);
    }

    /** Ohne Doppel: Zwei Schreibweisen desselben Worts fallen erst nach der Normalisierung zusammen. */
    public static List<String> texte(Collection<String> werte) {
        if (werte == null) {
            return List.of();
        }
        if (werte.stream().anyMatch(java.util.Objects::isNull)) {
            throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
        }
        return werte.stream().map(Nfc::text).distinct().toList();
    }
}
