package ch.urinet.archiv.steuerunterlagen.domain;

import java.time.Instant;
import java.util.Objects;

/** Ein append-only protokollierter Stand der Steuerfreigabe eines Mandantenjahrs. */
public record Jahresfreigabe(String mandant, int jahr, String treuhaenderId, String freigegebenVon,
                             Instant freigegebenAm, String widerrufenVon, Instant widerrufenAm) {

    public Jahresfreigabe {
        Objects.requireNonNull(mandant, "mandant");
        if (!textGueltig(mandant, 40) || jahr < 1 || jahr > 9999
                || !benutzerkennungGueltig(treuhaenderId) || !benutzerkennungGueltig(freigegebenVon)
                || freigegebenAm == null
                || widerrufenVon != null && !benutzerkennungGueltig(widerrufenVon)
                || (widerrufenVon == null) != (widerrufenAm == null)) {
            throw new IllegalArgumentException("Ungültige Jahresfreigabe");
        }
    }

    public boolean aktiv() {
        return widerrufenAm == null;
    }

    public static boolean benutzerkennungGueltig(String text) {
        return textGueltig(text, 255);
    }

    private static boolean textGueltig(String text, int maxZeichen) {
        if (text == null || text.isBlank()) {
            return false;
        }
        String bereinigt = text.strip();
        return bereinigt.codePointCount(0, bereinigt.length()) <= maxZeichen;
    }
}
