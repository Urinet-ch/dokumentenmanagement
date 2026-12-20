package ch.urinet.archiv.ki.domain;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.Locale;
import java.util.regex.Pattern;

import static ch.urinet.archiv.ki.domain.QrErgebnis.Grund;

/** Prüfung der verwendeten Felder eines Swiss QR Codes (Spec 14, Req 1.1, 1.4 und 1.5). */
public final class QrPruefung {
    private static final int MAX_LAENGE = 997;
    private static final int[] MAX_FELD = {
            3, 4, 1, 21, 1, 70, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1,
            12, 3, 1, 70, -1, -1, -1, -1, -1, 4, 27, 140, 3, 140
    };
    private static final int[] MOD10 = {0, 9, 4, 6, 8, 2, 7, 1, 3, 5};
    private static final Pattern IBAN = Pattern.compile("(CH|LI)[0-9]{7}[A-Z0-9]{12}");
    private static final Pattern SCOR = Pattern.compile("RF[0-9]{2}[A-Z0-9]{1,21}");
    private static final Pattern QRR = Pattern.compile("[0-9]{27}");

    private QrPruefung() {
    }

    public static QrErgebnis pruefen(String payload) {
        if (payload == null) {
            return leer(Grund.QR_KOPF);
        }
        if (payload.length() > MAX_LAENGE || feldZuLang(payload)) {
            return leer(Grund.QR_LAENGE);
        }
        String[] z = new String[MAX_FELD.length];
        Arrays.fill(z, "");
        int zeile = 0;
        int start = 0;
        for (int i = 0; i <= payload.length(); i++) {
            if (i != payload.length() && payload.charAt(i) != '\n') {
                continue;
            }
            if (zeile < MAX_FELD.length && MAX_FELD[zeile] >= 0) {
                z[zeile] = payload.substring(start, i).strip();
            }
            zeile++;
            start = i + 1;
        }
        if (zeile < 31) {
            return leer(Grund.QR_KOPF);
        }
        String konto = z[3].replace(" ", "").toUpperCase(Locale.ROOT);
        String referenz = z[28];
        String betragText = z[18];
        boolean betragGueltig = betragText.isEmpty() || QrDaten.betragGueltig(betragText);
        BigDecimal betrag = betragText.isEmpty() || !betragGueltig ? null : new BigDecimal(betragText);
        Grund grund = null;
        if (!"SPC".equals(z[0]) || !z[1].matches("02[0-9]{2}") || !"1".equals(z[2])
                || !"EPD".equals(z[30]) || !adresse(z[4], false) || !adresse(z[20], true)) {
            grund = Grund.QR_KOPF;
        } else if (!IBAN.matcher(konto).matches() || !mod97(konto)) {
            grund = Grund.QR_KONTO;
        } else if (!"CHF".equals(z[19]) && !"EUR".equals(z[19])) {
            grund = Grund.QR_WAEHRUNG;
        } else {
            int iid = Integer.parseInt(konto.substring(4, 9));
            boolean qrIban = iid >= 30000 && iid <= 31999;
            if (qrIban ? !"QRR".equals(z[27]) : !("SCOR".equals(z[27]) || "NON".equals(z[27]))) {
                grund = Grund.QR_REFERENZTYP;
            } else if (("QRR".equals(z[27]) && !qrr(referenz))
                    || ("SCOR".equals(z[27]) && (!SCOR.matcher(referenz).matches() || !mod97(referenz)))
                    || ("NON".equals(z[27]) && !referenz.isEmpty())) {
                grund = Grund.QR_REFERENZ;
            } else if (!betragGueltig) {
                grund = Grund.QR_BETRAG;
            }
        }
        return new QrErgebnis(grund == null, grund, konto, betrag, z[19], z[27],
                referenz.isEmpty() ? null : referenz, z[5], z[21], zeile > 31 ? z[31] : null, !betragGueltig);
    }

    private static QrErgebnis leer(Grund grund) {
        return new QrErgebnis(false, grund, null, null, null, null, null, null, null, null, false);
    }

    private static boolean adresse(String typ, boolean optional) {
        return "S".equals(typ) || "K".equals(typ) || (optional && typ.isEmpty());
    }

    private static boolean feldZuLang(String payload) {
        int zeile = 0;
        int start = 0;
        int mitteilung = 0;
        for (int i = 0; i <= payload.length(); i++) {
            if (i != payload.length() && payload.charAt(i) != '\n') {
                continue;
            }
            if (zeile < MAX_FELD.length && MAX_FELD[zeile] >= 0) {
                String feld = payload.substring(start, i).strip();
                int laenge = zeile == 3 ? feld.replace(" ", "").length() : feld.length();
                if (laenge > MAX_FELD[zeile]) {
                    return true;
                }
                if (zeile == 29 || zeile == 31) {
                    mitteilung += laenge;
                    if (mitteilung > 140) {
                        return true;
                    }
                }
            }
            zeile++;
            start = i + 1;
        }
        return false;
    }

    private static boolean mod97(String wert) {
        int rest = 0;
        for (int i = 0; i < wert.length(); i++) {
            char c = wert.charAt((i + 4) % wert.length());
            if (c >= '0' && c <= '9') {
                rest = (rest * 10 + c - '0') % 97;
            } else {
                int zahl = c - 'A' + 10;
                rest = (rest * 100 + zahl) % 97;
            }
        }
        return rest == 1;
    }

    private static boolean qrr(String referenz) {
        if (!QRR.matcher(referenz).matches()) {
            return false;
        }
        int uebertrag = 0;
        for (int i = 0; i < 26; i++) {
            uebertrag = MOD10[(uebertrag + referenz.charAt(i) - '0') % 10];
        }
        return (10 - uebertrag) % 10 == referenz.charAt(26) - '0';
    }
}
