package ch.urinet.archiv.stapel.domain;

import java.math.BigDecimal;
import java.util.Objects;

/** Fachliche Einstufung nach QR-Erkennung und Messung des Tintenanteils. */
public final class SeitenAnalyse {
    public static final BigDecimal MIN_SCHWELLE = new BigDecimal("0.001");
    public static final BigDecimal MAX_SCHWELLE = new BigDecimal("0.03");
    public static final BigDecimal MAX_TRENNBLATT_TINTENANTEIL = new BigDecimal("0.10");

    private SeitenAnalyse() {
    }

    public static AnalysierteSeite einstufen(int nummer, TrennblattCode code, BigDecimal tintenanteil,
                                            BigDecimal schwelle) {
        return einstufen(nummer, code, code != null, tintenanteil, schwelle);
    }

    public static AnalysierteSeite einstufen(int nummer, TrennblattCode code, boolean qrErkannt,
                                            BigDecimal tintenanteil, BigDecimal schwelle) {
        Objects.requireNonNull(schwelle, "schwelle");
        Objects.requireNonNull(tintenanteil, "tintenanteil");
        if (schwelle.compareTo(MIN_SCHWELLE) < 0 || schwelle.compareTo(MAX_SCHWELLE) > 0) {
            throw new IllegalArgumentException("Leerseitenschwelle ausserhalb der erlaubten Grenzen");
        }
        AnalysierteSeite.Typ typ = code != null && tintenanteil.compareTo(MAX_TRENNBLATT_TINTENANTEIL) <= 0
                ? switch (code.typ()) {
                    case TRENN -> AnalysierteSeite.Typ.TRENN;
                    case ORDNER -> AnalysierteSeite.Typ.ORDNER;
                }
                : !qrErkannt && tintenanteil.compareTo(schwelle) < 0
                        ? AnalysierteSeite.Typ.LEER : AnalysierteSeite.Typ.INHALT;
        return new AnalysierteSeite(nummer, typ, code, tintenanteil);
    }
}
