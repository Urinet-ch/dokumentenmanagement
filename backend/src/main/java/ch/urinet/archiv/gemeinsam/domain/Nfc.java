package ch.urinet.archiv.gemeinsam.domain;

import java.text.Normalizer;

public final class Nfc {
    private Nfc() {
    }

    public static String text(String wert) {
        return wert == null ? null : Normalizer.normalize(wert, Normalizer.Form.NFC);
    }
}
