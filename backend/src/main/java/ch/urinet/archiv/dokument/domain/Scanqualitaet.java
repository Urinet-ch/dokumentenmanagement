package ch.urinet.archiv.dokument.domain;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Bewertet die vorhandenen Messwerte und den seitenweise getrennten OCR-Text. */
public final class Scanqualitaet {
    private Scanqualitaet() {
    }

    public record Seite(int nummer, boolean inhalt, BigDecimal aufloesungDpi) {
        public Seite {
            if (nummer < 1 || (aufloesungDpi != null && aufloesungDpi.signum() <= 0)) {
                throw new IllegalArgumentException("Ungültige Seitenmessung");
            }
        }
    }

    public record Vermerk(int seite, Grund grund, BigDecimal wert) {
    }

    public enum Grund { AUFLOESUNG, WENIG_ZEICHEN }

    public static List<Vermerk> pruefen(List<Seite> seiten, String volltext, BigDecimal dpiSchwelle,
                                        int zeichenSchwelle) {
        Objects.requireNonNull(volltext, "volltext");
        if (dpiSchwelle == null || dpiSchwelle.signum() <= 0 || zeichenSchwelle < 1) {
            throw new IllegalArgumentException("Ungültige Qualitätsschwellen");
        }
        String[] texte = volltext.split("\f", -1);
        List<Vermerk> vermerke = new ArrayList<>();
        for (Seite seite : seiten) {
            if (!seite.inhalt()) {
                continue;
            }
            if (seite.aufloesungDpi() != null && seite.aufloesungDpi().compareTo(dpiSchwelle) < 0) {
                vermerke.add(new Vermerk(seite.nummer(), Grund.AUFLOESUNG, seite.aufloesungDpi()));
            }
            String text = seite.nummer() <= texte.length ? texte[seite.nummer() - 1] : "";
            long zeichen = text.codePoints().filter(c -> !Character.isWhitespace(c) && c != 0).count();
            if (zeichen < zeichenSchwelle) {
                vermerke.add(new Vermerk(seite.nummer(), Grund.WENIG_ZEICHEN, BigDecimal.valueOf(zeichen)));
            }
        }
        return List.copyOf(vermerke);
    }
}
