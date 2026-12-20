package ch.urinet.archiv.ki.domain;

import java.math.BigDecimal;

/**
 * Werte des gültigen, massgebenden Swiss QR Codes für die Dublettenregel {@code QR_KONTO_REFERENZ} (Spec 14,
 * Req 5; Objekt {@code qrCode} in {@code ki_vorschlag}). Ein ungültiger Code liefert nie Werte. {@code referenz} fehlt
 * bei Referenztyp {@code NON}. Konto und Referenz erscheinen nie in {@link #toString()}.
 */
public record QrCodeWerte(String konto, String referenztyp, String referenz, BigDecimal betrag, String waehrung) {

    @Override
    public String toString() {
        return "QrCodeWerte[referenztyp=" + referenztyp + "]";
    }
}
