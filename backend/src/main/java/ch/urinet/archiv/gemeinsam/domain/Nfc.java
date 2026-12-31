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
        return werte == null ? List.of() : werte.stream().map(Nfc::text).distinct().toList();
    }
}
