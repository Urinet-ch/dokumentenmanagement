package ch.urinet.archiv.stapel.domain;

import java.math.BigDecimal;
import java.util.Objects;

/** Ergebnis der Untersuchung einer Seite des Stapel-Originals. */
public record AnalysierteSeite(int nummer, Typ typ, TrennblattCode code, BigDecimal tintenanteil,
                              BigDecimal aufloesungDpi) {
    public enum Typ { INHALT, LEER, TRENN, ORDNER }

    public AnalysierteSeite(int nummer, Typ typ, TrennblattCode code, BigDecimal tintenanteil) {
        this(nummer, typ, code, tintenanteil, null);
    }

    public AnalysierteSeite {
        Objects.requireNonNull(typ, "typ");
        Objects.requireNonNull(tintenanteil, "tintenanteil");
        if (nummer < 1 || tintenanteil.signum() < 0 || tintenanteil.compareTo(BigDecimal.ONE) > 0
                || (aufloesungDpi != null && aufloesungDpi.signum() <= 0)
                || switch (typ) {
                    case INHALT -> false;
                    case LEER -> code != null;
                    case TRENN -> code == null || code.typ() != TrennblattCode.Typ.TRENN;
                    case ORDNER -> code == null || code.typ() != TrennblattCode.Typ.ORDNER;
                }) {
            throw new IllegalArgumentException("Ungültiges Seitenanalyse-Ergebnis");
        }
    }
    public boolean knappLeer() {
        return typ == Typ.LEER && tintenanteil.signum() > 0;
    }
}
