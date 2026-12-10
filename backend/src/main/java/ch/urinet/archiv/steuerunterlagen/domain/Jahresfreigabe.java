package ch.urinet.archiv.steuerunterlagen.domain;

import java.time.Instant;
import java.util.Objects;

/** Ein append-only protokollierter Stand der Steuerfreigabe eines Mandantenjahrs. */
public record Jahresfreigabe(String mandant, int jahr, String treuhaenderId, String freigegebenVon,
                             Instant freigegebenAm, String widerrufenVon, Instant widerrufenAm) {

    public Jahresfreigabe {
        Objects.requireNonNull(mandant, "mandant");
        if (mandant.isBlank() || jahr < 1 || jahr > 9999 || leer(treuhaenderId) || leer(freigegebenVon)
                || freigegebenAm == null || (widerrufenVon == null) != (widerrufenAm == null)) {
            throw new IllegalArgumentException("Ungültige Jahresfreigabe");
        }
    }

    public boolean aktiv() {
        return widerrufenAm == null;
    }

    private static boolean leer(String text) {
        return text == null || text.isBlank();
    }
}
