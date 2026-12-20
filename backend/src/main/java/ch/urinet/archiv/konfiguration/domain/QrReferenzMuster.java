package ch.urinet.archiv.konfiguration.domain;

import java.util.Set;
import java.util.regex.Pattern;

/** Syntaxprüfung für QRR-Muster, die die benannten Gruppen {@code jahr} und {@code nr} liefern. */
public final class QrReferenzMuster {

    private QrReferenzMuster() {
    }

    public static boolean gueltig(String muster) {
        if (!BelegnummerMuster.gueltig(muster)) {
            return false;
        }
        return Pattern.compile(muster).namedGroups().keySet().containsAll(Set.of("jahr", "nr"));
    }
}
