package ch.urinet.archiv.ki.domain;

import java.math.BigDecimal;

/**
 * Ergebnis der Prüfung; bei einer Längenüberschreitung werden keine Werte zerlegt. {@code betragUngueltig} gilt
 * unabhängig vom ersten Mangel: Der Betrag steht im Code, hat aber nicht das Format des Swiss Payments Code.
 */
public record QrErgebnis(boolean gueltig, Grund grund, String konto, BigDecimal betrag, String waehrung,
                         String referenztyp, String referenz, String zahlungsempfaenger,
                         String zahlungspflichtiger, String rechnungsinformationen, boolean betragUngueltig) {

    public enum Grund {
        QR_KOPF, QR_LAENGE, QR_KONTO, QR_WAEHRUNG, QR_REFERENZTYP, QR_REFERENZ, QR_BETRAG,
        /** Hinweis auf mehrere Codes, kein Ergebnis der Prüfung eines einzelnen Codes. */
        QR_MEHRERE
    }

    @Override
    public String toString() {
        return "QrErgebnis[gueltig=" + gueltig + ", grund=" + grund + "]";
    }
}
