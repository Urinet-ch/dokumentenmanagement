package ch.urinet.archiv.ki.domain;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Werte eines Swiss QR Codes (Req 7.11, design.md «SwissQrLeser»); {@code betrag} und {@code referenz} fehlen, wenn
 * der Code keine trägt. {@link #parse} zerlegt nicht selbst, sondern übernimmt die Werte aus {@link QrPruefung}.
 * {@code betragUngueltig} heisst, der Code trägt einen Betrag ausserhalb des Formats; der Betrag
 * bleibt dann leer und gilt als unsicher. {@code anzahl} nennt, wie viele verschiedene Codes der Beleg trägt; dieser
 * Code ist der massgebende (Spec 14, Req 4).
 */
public record QrDaten(String iban, BigDecimal betrag, String waehrung, String referenztyp, String referenz,
                      String zahlungsempfaenger, boolean betragUngueltig, QrErgebnis pruefergebnis, int anzahl) {

    /**
     * Swiss Payments Code 2.0, Betrag: höchstens 12 Zeichen, nur Ziffern mit Punkt, bis 999'999'999.99. Strenger als das
     * Format wäre «genau zwei Nachkommastellen»; angenommen wird wie im Golden-Lauf auch ein Betrag ohne oder mit einer.
     * So kommt nie ein Exponent ({@code 1E300000000}) an {@code BigDecimal} vorbei.
     */
    private static final Pattern BETRAG = Pattern.compile("\\d{1,9}(\\.\\d{1,2})?");

    public QrDaten {
        if (anzahl < 1) {
            throw new IllegalArgumentException("Ein Code zählt mindestens einmal");
        }
    }

    public QrDaten(String iban, BigDecimal betrag, String waehrung, String referenztyp, String referenz,
                   String zahlungsempfaenger, boolean betragUngueltig, QrErgebnis pruefergebnis) {
        this(iban, betrag, waehrung, referenztyp, referenz, zahlungsempfaenger, betragUngueltig, pruefergebnis, 1);
    }

    public QrDaten(String iban, BigDecimal betrag, String waehrung, String referenztyp, String referenz,
                   String zahlungsempfaenger) {
        this(iban, betrag, waehrung, referenztyp, referenz, zahlungsempfaenger, false, null, 1);
    }

    public QrDaten(String iban, BigDecimal betrag, String waehrung, String referenztyp, String referenz,
                   String zahlungsempfaenger, boolean betragUngueltig) {
        this(iban, betrag, waehrung, referenztyp, referenz, zahlungsempfaenger, betragUngueltig, null, 1);
    }

    @Override
    public String toString() {
        return "QrDaten[gueltig=" + (pruefergebnis == null ? null : pruefergebnis.gueltig())
                + ", grund=" + (pruefergebnis == null ? null : pruefergebnis.grund()) + "]";
    }

    /** Derselbe Code als massgebender unter {@code anzahl} verschiedenen Codes eines Belegs (Spec 14, Req 4). */
    public QrDaten mitAnzahl(int anzahl) {
        return new QrDaten(iban, betrag, waehrung, referenztyp, referenz, zahlungsempfaenger, betragUngueltig,
                pruefergebnis, anzahl);
    }

    static boolean betragGueltig(String text) {
        return BETRAG.matcher(text).matches();
    }

    /**
     * Werte aus dem Ergebnis der einen Zerlegung in {@link QrPruefung}. Nur Payloads mit Kopf {@code SPC} und
     * mindestens 31 Zeilen; ein ungültiger Code trägt seine Werte mit (ausser bei einer Längenüberschreitung) und ist
     * über {@link #gueltig()} erkennbar.
     */
    public static Optional<QrDaten> parse(String payload) {
        if (payload == null || !"SPC".equals(payload.lines().findFirst().orElse("").strip())
                || payload.chars().filter(c -> c == '\n').count() < 30) {
            return Optional.empty();
        }
        QrErgebnis e = QrPruefung.pruefen(payload);
        return Optional.of(new QrDaten(e.konto(), e.betrag(), e.waehrung(), e.referenztyp(), e.referenz(),
                e.zahlungsempfaenger(), e.betragUngueltig(), e));
    }

    /** Ohne Prüfergebnis (Konstruktoren ohne Prüfung) gilt der Code als gültig. */
    public boolean gueltig() {
        return pruefergebnis == null || pruefergebnis.gueltig();
    }
}
