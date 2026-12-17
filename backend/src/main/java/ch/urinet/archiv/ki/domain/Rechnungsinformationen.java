package ch.urinet.archiv.ki.domain;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.Optional;

/**
 * Ausgewertete Swico-Rechnungsinformationen S1. Ungültige oder fehlende Werte bleiben leer; andere Tags werden
 * nicht übernommen.
 */
public record Rechnungsinformationen(String belegnummer, LocalDate belegdatum, String uid, LocalDate faelligkeit) {

    // Zehn Jahre begrenzen Zahlungsfristen auf einen plausiblen Zeitraum.
    private static final int MAX_TAGE = 3650;

    @Override
    public String toString() {
        return "Rechnungsinformationen[belegnummerVorhanden=" + (belegnummer != null)
                + ", belegdatumVorhanden=" + (belegdatum != null)
                + ", uidVorhanden=" + (uid != null)
                + ", faelligkeitVorhanden=" + (faelligkeit != null) + "]";
    }

    /**
     * Zerlegt die Tags in einem Durchlauf. Ein wiederholtes ausgewertetes Tag ist nicht eindeutig und bleibt leer.
     * Die Prüfung des Rechnungsbetrags und die Übernahme in den Vorschlag erfolgen ausserhalb dieser Funktion.
     */
    public static Optional<Rechnungsinformationen> parse(String text) {
        if (text == null || !text.startsWith("//S1/")) {
            return Optional.empty();
        }

        String[] werte = new String[4];
        boolean[] gesehen = new boolean[4];
        int position = 4;
        while (position < text.length()) {
            if (!tagAn(text, position)) {
                position++;
                continue;
            }
            int tag = (text.charAt(position + 1) - '0') * 10 + text.charAt(position + 2) - '0';
            int index = switch (tag) {
                case 10 -> 0;
                case 11 -> 1;
                case 30 -> 2;
                case 40 -> 3;
                default -> -1;
            };
            position += 4;
            StringBuilder wert = index >= 0 ? new StringBuilder() : null;
            boolean gueltig = true;
            while (position < text.length() && !tagAn(text, position)) {
                char zeichen = text.charAt(position++);
                if (zeichen == '\\') {
                    if (position == text.length()) {
                        gueltig = false;
                        break;
                    }
                    zeichen = text.charAt(position++);
                    if (zeichen != '/' && zeichen != '\\') {
                        gueltig = false;
                    }
                } else if (zeichen == '/') {
                    gueltig = false;
                }
                if (wert != null) {
                    wert.append(zeichen);
                }
            }
            if (index >= 0) {
                if (gesehen[index]) {
                    werte[index] = null;
                } else {
                    gesehen[index] = true;
                    String bereinigt = wert.toString().strip();
                    werte[index] = gueltig && !bereinigt.isEmpty() ? bereinigt : null;
                }
            }
        }

        LocalDate datum = datum(werte[1]);
        Integer tage = tage(werte[3]);
        LocalDate faellig = datum != null && tage != null ? datum.plusDays(tage) : null;
        return Optional.of(new Rechnungsinformationen(werte[0], datum, uid(werte[2]), faellig));
    }

    private static boolean tagAn(String text, int position) {
        return position + 3 < text.length() && text.charAt(position) == '/'
                && ziffer(text.charAt(position + 1)) && ziffer(text.charAt(position + 2))
                && text.charAt(position + 3) == '/';
    }

    private static boolean ziffer(char zeichen) {
        return zeichen >= '0' && zeichen <= '9';
    }

    private static LocalDate datum(String wert) {
        if (wert == null || wert.length() != 6) {
            return null;
        }
        for (int i = 0; i < wert.length(); i++) {
            if (!ziffer(wert.charAt(i))) {
                return null;
            }
        }
        int jahr = 2000 + zahl(wert, 0);
        int monat = zahl(wert, 2);
        int tag = zahl(wert, 4);
        try {
            return LocalDate.of(jahr, monat, tag);
        } catch (DateTimeException e) {
            return null;
        }
    }

    private static int zahl(String wert, int position) {
        return (wert.charAt(position) - '0') * 10 + wert.charAt(position + 1) - '0';
    }

    private static String uid(String wert) {
        if (wert == null || wert.length() != 9 || wert.equals("000000000")) {
            return null;
        }
        int[] gewichte = {5, 4, 3, 2, 7, 6, 5, 4};
        int summe = 0;
        for (int i = 0; i < wert.length(); i++) {
            if (!ziffer(wert.charAt(i))) {
                return null;
            }
            if (i < gewichte.length) {
                summe += (wert.charAt(i) - '0') * gewichte[i];
            }
        }
        int pruefziffer = 11 - summe % 11;
        if (pruefziffer == 11) {
            pruefziffer = 0;
        }
        if (pruefziffer == 10 || pruefziffer != wert.charAt(8) - '0') {
            return null;
        }
        return "CHE-" + wert.substring(0, 3) + "." + wert.substring(3, 6) + "." + wert.substring(6);
    }

    private static Integer tage(String wert) {
        if (wert == null) {
            return null;
        }
        int start = 0;
        while (start < wert.length()) {
            int ende = wert.indexOf(';', start);
            if (ende < 0) {
                ende = wert.length();
            }
            int doppelpunkt = start;
            while (doppelpunkt < ende && wert.charAt(doppelpunkt) != ':') {
                doppelpunkt++;
            }
            if (doppelpunkt > start && doppelpunkt < ende && nullProzent(wert, start, doppelpunkt)) {
                int tage = 0;
                boolean gueltig = doppelpunkt + 1 < ende;
                for (int i = doppelpunkt + 1; i < ende; i++) {
                    char zeichen = wert.charAt(i);
                    if (!ziffer(zeichen) || tage > (MAX_TAGE - (zeichen - '0')) / 10) {
                        gueltig = false;
                        break;
                    }
                    tage = tage * 10 + zeichen - '0';
                }
                if (gueltig) {
                    return tage;
                }
            }
            start = ende + 1;
        }
        return null;
    }

    private static boolean nullProzent(String wert, int start, int ende) {
        boolean punkt = false;
        boolean zifferVorhanden = false;
        for (int i = start; i < ende; i++) {
            char zeichen = wert.charAt(i);
            if (zeichen == '.' && !punkt && i > start && i + 1 < ende) {
                punkt = true;
            } else if (zeichen == '0') {
                zifferVorhanden = true;
            } else {
                return false;
            }
        }
        return zifferVorhanden;
    }
}
