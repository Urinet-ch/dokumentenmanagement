package ch.urinet.archiv.importe.application.quelle;

import ch.urinet.archiv.integration.application.mail.GmailLabelKonfiguration;

/** Zusätzliche Daten für die verschlüsselten Zugänge des Quellenregisters. */
public final class QuellenBezug {

    private QuellenBezug() {
    }

    public static String allgemein(String schema, String code) {
        return "quelle:" + schema + ":" + code;
    }

    public static String gmail(String schema, String code, GmailLabelKonfiguration konfiguration) {
        var postfach = konfiguration.postfach();
        return "gmail-quelle-v1:" + schema + ":" + code + ":"
                + feld(postfach.host()) + ":" + postfach.port() + ":" + feld(postfach.benutzer());
    }

    private static String feld(String wert) {
        return wert.length() + ":" + wert;
    }
}
