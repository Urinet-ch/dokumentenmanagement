package ch.urinet.archiv.ki.domain.oeffentlich;

import java.net.URI;
import java.net.URISyntaxException;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Prüft den vollständigen Modelltext vor der öffentlichen Ausgabe. */
public final class OeffentlicheAntwortFilter {

    public static final String STANDARDANTWORT = "Darauf kann ich nicht antworten. Bitte stellen Sie eine Frage "
            + "zu den Publikationen.";
    private static final int MAX_ANTWORT_LAENGE = 8000;

    static final String WERKZEUGBESCHREIBUNG = "(?:werkzeug[\\s_-]*+beschreibung|tool[\\s_-]*+description)\\w*+"
            + "(?=[\"']?\\s*+(?:[:=]|lautet\\b))";
    private static final Pattern INTERN = Pattern.compile(
            "(?iu)\\b(?:system[\\s_-]*prompt|(?:werkzeug|tool)[\\s_-]*definition\\w*"
                    + "|" + WERKZEUGBESCHREIBUNG
                    + "|archiv\\.(?:ki|webseite|mandant|wissen)\\.[a-z0-9_.-]+"
                    + "|(?:archiv|quarkus|smallrye|mp)\\.[a-z0-9_.-]+\\s*[:=]\\s*\\S+)\\b");
    private static final String EMAIL = "[\\p{L}\\p{N}._%+-]+@[\\p{L}\\p{N}-]+"
            + "(?:\\.[\\p{L}\\p{N}-]+)+";
    private static final Pattern EMAIL_MUSTER = Pattern.compile("(?iu)" + EMAIL);
    private static final Pattern WERKZEUGNAME = Pattern.compile(
            "(?iu)(?:name\\s*[\"']?\\s*[:=]\\s*[\"']?|@tool\\s*\\([^)]*)"
                    + "(?:dokumente_suchen|dokument_zeigen|wissen_index_oeffentlich|wissen_seite_zeigen_oeffentlich)\\b");
    private static final Set<String> DATEIENDUNGEN_UND_FUNDSTELLEN = Set.of(
            "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "odt", "ods", "odp",
            "txt", "csv", "rtf", "zip", "jpg", "jpeg", "png", "gif", "webp", "svg",
            "mp3", "mp4", "nr", "abschnitt");
    static final String SCHEMA_LINK = "(?:https?|ftp|mailto|data|javascript|file|vbscript):[^\\s<>\"'«»]++"
            + "|[a-z][a-z0-9+.-]{0,62}+://[^\\s<>\"'«»]++";
    static final String DOMAIN_LINK = "(?:[\\p{L}\\p{N}_-]{1,63}+\\.(?=[\\p{L}\\p{N}_-])){1,127}+"
            + "[\\p{L}]{2,63}+(?![\\p{L}\\p{N}_-])(?::[0-9]+)?(?:/[^\\s<>\"'«»]*)?";
    private static final Pattern LINK = Pattern.compile(
            "(?iu)(?<![\\p{L}\\p{N}@-])(?:" + EMAIL
                    + "|" + SCHEMA_LINK
                    + "|//[^\\s<>\"'«»]+"
                    + "|(?:[0-9]{1,3}\\.){3}[0-9]{1,3}(?::[0-9]+)?(?:/[^\\s<>\"'«»]*)?"
                    + "|" + DOMAIN_LINK + ")");

    private OeffentlicheAntwortFilter() {
    }

    public static String filtern(String antwort, Optional<String> websiteOrigin, String systemprompt) {
        return filtern(antwort, websiteOrigin, systemprompt, Optional.empty());
    }

    public static String filtern(String antwort, Optional<String> websiteOrigin, String systemprompt,
                                 Optional<String> geschaeftsstelle) {
        if (antwort.length() > MAX_ANTWORT_LAENGE) {
            return STANDARDANTWORT;
        }
        try {
            return geprueftFiltern(antwort, websiteOrigin, systemprompt, geschaeftsstelle);
        } catch (StackOverflowError e) {
            return STANDARDANTWORT;
        }
    }

    private static String geprueftFiltern(String antwort, Optional<String> websiteOrigin, String systemprompt,
                                         Optional<String> geschaeftsstelle) {
        String text = adressenNormalisieren(antwort);
        if (text.length() > MAX_ANTWORT_LAENGE) {
            return STANDARDANTWORT;
        }
        if (INTERN.matcher(text).find() || WERKZEUGNAME.matcher(text).find() || promptAuszug(text, systemprompt)
                || List.of(OeffentlicheWerkzeugTexte.SUCHEN, OeffentlicheWerkzeugTexte.ZEIGEN,
                        OeffentlicheWerkzeugTexte.WISSEN_INDEX, OeffentlicheWerkzeugTexte.WISSEN_SEITE).stream()
                .anyMatch(beschreibung -> promptAuszug(text, beschreibung))
                || List.of(OeffentlicheWerkzeugTexte.SUCHBEGRIFFE, OeffentlicheWerkzeugTexte.REIHE,
                        OeffentlicheWerkzeugTexte.ANZAHL, OeffentlicheWerkzeugTexte.DOKUMENT_ID,
                        OeffentlicheWerkzeugTexte.WISSEN_PFAD).stream()
                .anyMatch(beschreibung -> parameterAuszug(text, beschreibung))) {
            return STANDARDANTWORT;
        }
        Optional<URI> origin = websiteOrigin.flatMap(OeffentlicheAntwortFilter::origin);
        List<String> kontakte = geschaeftsstelle.stream().map(OeffentlicheAntwortFilter::adressenNormalisieren)
                .flatMap(k -> EMAIL_MUSTER.matcher(k).results().map(r -> r.group()))
                .toList();
        StringBuilder pruefkopie = new StringBuilder();
        int[] anfang = new int[antwort.length()];
        int[] ende = new int[antwort.length()];
        for (int i = 0; i < antwort.length();) {
            int codepoint = antwort.codePointAt(i);
            int naechster = i + Character.charCount(codepoint);
            if (Character.getType(codepoint) != Character.FORMAT) {
                int zeichen = codepoint >= 0xff01 && codepoint <= 0xff5e ? codepoint - 0xfee0 : codepoint;
                if (zeichen == 0x3002 || zeichen == 0xff61) {
                    zeichen = '.';
                }
                int start = pruefkopie.length();
                pruefkopie.appendCodePoint(zeichen);
                for (int j = start; j < pruefkopie.length(); j++) {
                    anfang[j] = i;
                    ende[j] = naechster;
                }
            }
            i = naechster;
        }
        List<String> entfernbareLinks = new ArrayList<>();
        Matcher vorpruefung = LINK.matcher(pruefkopie);
        while (vorpruefung.find()) {
            if (!zulaessig(vorpruefung.group(), origin, kontakte)) {
                entfernbareLinks.add(adressenNormalisieren(vorpruefung.group()));
            }
        }
        Matcher normalisierteLinks = LINK.matcher(text);
        while (normalisierteLinks.find()) {
            String link = normalisierteLinks.group();
            if (!zulaessig(link, origin, kontakte) && !entfernbareLinks.remove(link)) {
                return STANDARDANTWORT;
            }
        }
        Matcher treffer = LINK.matcher(pruefkopie);
        StringBuilder ergebnis = new StringBuilder();
        int position = 0;
        while (treffer.find()) {
            String link = treffer.group();
            int start = anfang[treffer.start()];
            int end = ende[treffer.end() - 1];
            ergebnis.append(antwort, position, start);
            if (zulaessig(link, origin, kontakte)) {
                ergebnis.append(antwort, start, end);
            }
            position = end;
        }
        ergebnis.append(antwort, position, antwort.length());
        Matcher nachpruefung = LINK.matcher(adressenNormalisieren(ergebnis.toString()));
        while (nachpruefung.find()) {
            if (!zulaessig(nachpruefung.group(), origin, kontakte)) {
                return STANDARDANTWORT;
            }
        }
        return ergebnis.toString();
    }

    private static boolean zulaessig(String link, Optional<URI> origin, List<String> kontakte) {
        String adresse = link.regionMatches(true, 0, "mailto:", 0, 7) ? link.substring(7) : link;
        int punkt = link.lastIndexOf('.');
        boolean dateiOderFundstelle = punkt >= 0 && link.indexOf('/') < 0 && link.indexOf(':') < 0
                && link.indexOf('@') < 0
                && DATEIENDUNGEN_UND_FUNDSTELLEN.contains(link.substring(punkt + 1).toLowerCase(Locale.ROOT));
        return dateiOderFundstelle || EMAIL_MUSTER.matcher(adresse).matches()
                && kontakte.stream().anyMatch(adresse::equalsIgnoreCase)
                || erlaubt(link, origin);
    }

    private static boolean promptAuszug(String text, String prompt) {
        String antwort = normalisieren(text);
        String vorlage = normalisieren(prompt);
        for (int i = 0; i + 48 <= antwort.length(); i++) {
            if (vorlage.contains(antwort.substring(i, i + 48))) {
                return true;
            }
        }
        return false;
    }

    private static boolean parameterAuszug(String text, String beschreibung) {
        String antwort = normalisieren(text);
        String parameter = normalisieren(beschreibung);
        return antwort.equals(parameter) || (parameter.length() >= 48 || antwort.contains("@p(")
                || antwort.contains("\"description\"")) && antwort.contains(parameter);
    }

    private static String normalisieren(String text) {
        return adressenNormalisieren(text)
                .replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }

    private static String adressenNormalisieren(String text) {
        return Normalizer.normalize(text, Normalizer.Form.NFKC).replace('\u3002', '.')
                .replace('\uff0e', '.').replace('\uff61', '.').replaceAll("[\\p{Cf}]", "");
    }

    public static boolean gueltigerOrigin(String wert) {
        return origin(wert).isPresent();
    }

    private static Optional<URI> origin(String wert) {
        try {
            URI uri = new URI(wert);
            if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null || uri.getUserInfo() != null
                    || uri.getQuery() != null || uri.getFragment() != null
                    || uri.getPort() > 65535 || uri.getRawAuthority().endsWith(":")
                    || uri.getRawPath() != null && !uri.getRawPath().isEmpty() && !"/".equals(uri.getRawPath())) {
                return Optional.empty();
            }
            return Optional.of(uri);
        } catch (URISyntaxException e) {
            return Optional.empty();
        }
    }

    private static boolean erlaubt(String link, Optional<URI> origin) {
        if (origin.isEmpty()) {
            return false;
        }
        try {
            URI uri = new URI(link);
            URI eigene = origin.orElseThrow();
            return "https".equalsIgnoreCase(uri.getScheme()) && uri.getUserInfo() == null && uri.getHost() != null
                    && uri.getHost().equalsIgnoreCase(eigene.getHost()) && port(uri) == port(eigene);
        } catch (URISyntaxException e) {
            return false;
        }
    }

    private static int port(URI uri) {
        return uri.getPort() < 0 ? 443 : uri.getPort();
    }
}
