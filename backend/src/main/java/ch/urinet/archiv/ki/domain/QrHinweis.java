package ch.urinet.archiv.ki.domain;

/**
 * Zustand des massgebenden Swiss QR Codes im Vorschlag (Spec 14, Req 1.3, 1.7; Objekt {@code qr} in
 * {@code ki_vorschlag}). Ein ungültiger Code trägt weder Konto noch Referenz.
 */
public record QrHinweis(boolean gueltig, QrErgebnis.Grund grund, int anzahl) {
}
