package ch.urinet.archiv.ki.domain.oeffentlich;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Bereinigt Fragen und Antworten öffentlicher Chats vor dem Modellaufruf und vor dem Speichern im Gesprächsverlauf
 * (Spec 03, Req 6.5: «keine Gesprächsinhalte mit Personenbezug»). Eine Freitextfrage kann nie ganz frei von
 * Personenangaben sein; dieser Schritt ersetzt anhand fester Muster erkannte E-Mail-Adressen, Telefonnummern und
 * lange Zifferfolgen (IBAN, AHV-Nummer, Kartennummer), Web-Adressen und IP-Adressen. Abweichende Schreibweisen und
 * andere Personenangaben wie Namen können bestehen bleiben; darum bleibt die Aufbewahrung auf 90 Tage begrenzt.
 */
public final class FrageBereinigung {

    public static final String ERSETZT = "[entfernt]";
    /** Bereinigter Text höchstens so lang (Codepoints), unabhängig von der Eingabegrenze. */
    public static final int MAX_ZEICHEN = 500;

    private static final Pattern EMAIL = Pattern.compile("[\\p{L}\\p{N}._%+'-]+@[\\p{L}\\p{N}.-]+\\.[\\p{L}]{2,}");
    private static final Pattern URL = Pattern.compile("(?i)\\b(?:https?://|www\\.)\\S+");
    private static final Pattern IPV4 = Pattern.compile("\\b\\d{1,3}(?:\\.\\d{1,3}){3}\\b");
    private static final Pattern IPV6_KANDIDAT = Pattern.compile(
            "(?i)(?<![\\p{L}\\p{N}])[0-9a-f:.]+(?![\\p{L}\\p{N}])");
    private static final Pattern ZWEIDEUTIGES_KAPITEL = Pattern.compile("\\d::\\d");
    private static final int IPV6_MAX_ZEICHEN = 45;
    /** IBAN: Länderkürzel, zwei Prüfziffern, dann Gruppen (auch mit Leerzeichen). */
    private static final Pattern IBAN = Pattern.compile("(?i)\\b[A-Z]{2}\\d{2}(?:[ ]?[A-Z0-9]{2,4}){3,8}\\b");
    /** Sieben oder mehr Ziffern, auch durch Leerzeichen, Punkte, Bindestriche oder Schrägstriche getrennt, mit führendem Plus. */
    private static final Pattern ZIFFERN = Pattern.compile("(?<![\\p{L}\\p{N}])\\+?\\d(?:[ .\\-/]?\\d){6,}(?![\\p{L}\\p{N}])");

    private FrageBereinigung() {
    }

    /** Bereinigte Fassung, auf {@value #MAX_ZEICHEN} Zeichen gekürzt. */
    public static String bereinigen(String text) {
        return bereinigen(text, MAX_ZEICHEN);
    }

    /** Bereinigte Fassung, auf die angegebene Anzahl Codepoints gekürzt. */
    public static String bereinigen(String text, int maxZeichen) {
        if (maxZeichen < 0) {
            throw new IllegalArgumentException("maxZeichen darf nicht negativ sein");
        }
        text = text.replaceAll("[\\p{Cc}\\p{Cf}]", " ").replaceAll("\\s+", " ").strip();
        text = EMAIL.matcher(text).replaceAll(ERSETZT);
        text = URL.matcher(text).replaceAll(ERSETZT);
        text = IBAN.matcher(text).replaceAll(ERSETZT);
        text = ipv6Ersetzen(text);
        text = IPV4.matcher(text).replaceAll(ERSETZT);
        text = ZIFFERN.matcher(text).replaceAll(ERSETZT);
        if (text.codePointCount(0, text.length()) > maxZeichen) {
            text = text.substring(0, text.offsetByCodePoints(0, maxZeichen));
        }
        return text;
    }

    private static String ipv6Ersetzen(String text) {
        Matcher matcher = IPV6_KANDIDAT.matcher(text);
        StringBuffer bereinigt = new StringBuffer();
        while (matcher.find()) {
            String kandidat = matcher.group();
            // Satzzeichen am Rand gehören nicht zur Adresse: Punkte immer, ein Doppelpunkt nur, wenn sie sonst ungültig ist.
            int von = 0;
            int bis = kandidat.length();
            while (von < bis && kandidat.charAt(von) == '.') {
                von++;
            }
            while (bis > von && kandidat.charAt(bis - 1) == '.') {
                bis--;
            }
            int anfang = -1;
            int ende = -1;
            for (int links = 0; links <= 1 && anfang < 0 && von < bis; links++) {
                for (int rechts = 0; rechts <= 1; rechts++) {
                    if ((links == 0 || kandidat.charAt(von) == ':')
                            && (rechts == 0 || kandidat.charAt(bis - 1) == ':')
                            && ipv6Gueltig(kandidat, von + links, bis - rechts)) {
                        anfang = von + links;
                        ende = bis - rechts;
                        break;
                    }
                }
            }
            String ersatz = anfang < 0 ? kandidat
                    : kandidat.substring(0, anfang) + ERSETZT + kandidat.substring(ende);
            matcher.appendReplacement(bereinigt, Matcher.quoteReplacement(ersatz));
        }
        matcher.appendTail(bereinigt);
        return bereinigt.toString();
    }

    private static boolean ipv6Gueltig(String kandidat, int anfang, int ende) {
        if (ende - anfang > IPV6_MAX_ZEICHEN || ende - anfang < 2) {
            return false;
        }
        String adresse = kandidat.substring(anfang, ende);
        if (!adresse.contains(":") || ZWEIDEUTIGES_KAPITEL.matcher(adresse).matches()) {
            return false;
        }
        try {
            // Ein Kandidat mit Doppelpunkt wird von InetAddress numerisch geprüft, nicht per DNS aufgelöst.
            InetAddress.getByName(adresse);
            return true;
        } catch (UnknownHostException e) {
            return false;
        }
    }
}
