package ch.urinet.archiv.ki.domain;

import java.math.BigDecimal;

/** Ergebnis der Prüfung; bei einer Längenüberschreitung werden keine Werte zerlegt. */
public record QrErgebnis(boolean gueltig, Grund grund, String konto, BigDecimal betrag, String waehrung,
                         String referenztyp, String referenz, String zahlungsempfaenger,
                         String zahlungspflichtiger, String rechnungsinformationen) {

    public enum Grund {
        QR_KOPF, QR_LAENGE, QR_KONTO, QR_WAEHRUNG, QR_REFERENZTYP, QR_REFERENZ, QR_BETRAG
    }

    @Override
    public String toString() {
        return "QrErgebnis[gueltig=" + gueltig + ", grund=" + grund + "]";
    }
}
