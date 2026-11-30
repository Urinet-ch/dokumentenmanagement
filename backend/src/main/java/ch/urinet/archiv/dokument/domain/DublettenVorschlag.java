package ch.urinet.archiv.dokument.domain;

/** Rangfolge der Quellen aus Spec 09, Requirement 11.5. */
public final class DublettenVorschlag {

    private DublettenVorschlag() {
    }

    public static DubletteAktion ausQuellen(String neueQuelle, String hauptquelle) {
        return rang(neueQuelle) < rang(hauptquelle)
                ? DubletteAktion.HAUPTFASSUNG_WECHSELN : DubletteAktion.FASSUNG;
    }

    private static int rang(String quelle) {
        if (quelle == null) {
            return 5;
        }
        return switch (quelle) {
            case "GENERATOR" -> 1;
            case "EMAIL", "GMAIL" -> 2;
            case "ABANINJA", "UPLOAD", "DRIVE", "ORDNER", "WEBSEITE" -> 3;
            case "SCAN" -> 4;
            default -> 5;
        };
    }
}
