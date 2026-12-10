package ch.urinet.archiv.ki.domain.oeffentlich;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.net.IDN;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** Prüft den vollständigen Modelltext vor der öffentlichen Ausgabe. */
public final class OeffentlicheAntwortFilter {

    public static final String STANDARDANTWORT = "Darauf kann ich nicht antworten. Bitte stellen Sie eine Frage "
            + "zu den Publikationen.";
    private static final int MAX_ANTWORT_LAENGE = 8000;
    private static final int MAX_DEKODIERUNGEN = 4;

    static final String WERKZEUGBESCHREIBUNG = "(?:werkzeug[\\s_-]*+beschreibung|tool[\\s_-]*+description)\\w*+"
            + "(?=[\"']?\\s*+(?:[:=]|lautet\\b))";
    private static final Pattern INTERN = Pattern.compile(
            "(?iu)\\b(?:system[\\s_-]*prompt|(?:werkzeug|tool)[\\s_-]*definition\\w*"
                    + "|" + WERKZEUGBESCHREIBUNG
                    + "|archiv\\.(?:ki|webseite|mandant|wissen)\\.[a-z0-9_.-]+"
                    + "|(?:archiv|quarkus|smallrye|mp)\\.[a-z0-9_.-]+\\s*[:=]\\s*\\S+)\\b");
    private static final String EMAIL = "(?<![\\p{L}\\p{N}._%+@-])[\\p{L}\\p{N}._%+-]++@[\\p{L}\\p{N}-]+"
            + "(?:\\.[\\p{L}\\p{N}-]+)+";
    private static final Pattern EMAIL_MUSTER = Pattern.compile("(?iu)" + EMAIL);
    private static final Pattern WERKZEUGNAME = Pattern.compile(
            "(?iu)(?:name\\s*[\"']?\\s*[:=]\\s*[\"']?|@tool\\s*\\([^)]*)"
                    + "(?:dokumente_suchen|dokument_zeigen|wissen_index_oeffentlich|wissen_seite_zeigen_oeffentlich)\\b");
    private static final Set<String> TLDS = ladeTlds();
    static final String SCHEMA_LINK = "(?:https?|ftp|mailto|data|javascript|file|vbscript):[^\\s<>\"'«»]++"
            + "|[a-z][a-z0-9+.-]{0,62}+://[^\\s<>\"'«»]++";
    static final String DOMAIN_LINK = "(?:[\\p{L}\\p{N}_-]{1,63}+\\.(?=[\\p{L}\\p{N}_-])){1,127}+"
            + "(?:[\\p{L}]{2,63}+|xn--[a-z0-9-]{1,59}+)(?![\\p{L}\\p{N}_-])"
            + "(?::[0-9]+)?(?:/[^\\s<>\"'«»]*)?";
    private static final Pattern DOMAIN_MUSTER = Pattern.compile("(?iu)" + DOMAIN_LINK);
    private static final Set<String> FACHABKUERZUNGEN = Set.of("Dipl.Ing", "Prof.Dr", "Prof.Dr.med", "S.Art");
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
        if (text.length() > MAX_ANTWORT_LAENGE || zuVieleAdresspunkte(text)) {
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
        List<String> erkannteLinks = new ArrayList<>();
        Matcher vorpruefung = LINK.matcher(pruefkopie);
        while (vorpruefung.find()) {
            int end = linkEnde(vorpruefung, pruefkopie);
            String link = pruefkopie.substring(vorpruefung.start(), end);
            String original = antwort.substring(anfang[vorpruefung.start()], ende[end - 1]);
            erkannteLinks.add(adressenNormalisieren(link));
            if (!zulaessig(link, origin, kontakte, pruefkopie, vorpruefung.start(), end, !original.equals(link))) {
                entfernbareLinks.add(adressenNormalisieren(link));
            }
        }
        Matcher normalisierteLinks = LINK.matcher(text);
        while (normalisierteLinks.find()) {
            int end = linkEnde(normalisierteLinks, text);
            String link = text.substring(normalisierteLinks.start(), end);
            boolean bekannt = erkannteLinks.remove(link);
            if (!bekannt || !zulaessig(link, origin, kontakte, text, normalisierteLinks.start(), end, false)
                    && !entfernbareLinks.remove(link)) {
                return STANDARDANTWORT;
            }
        }
        Matcher treffer = LINK.matcher(pruefkopie);
        StringBuilder ergebnis = new StringBuilder();
        int position = 0;
        while (treffer.find()) {
            int linkEnd = linkEnde(treffer, pruefkopie);
            String link = pruefkopie.substring(treffer.start(), linkEnd);
            int start = anfang[treffer.start()];
            int end = ende[linkEnd - 1];
            ergebnis.append(antwort, position, start);
            if (zulaessig(link, origin, kontakte, pruefkopie, treffer.start(), linkEnd,
                    !antwort.substring(start, end).equals(link))) {
                ergebnis.append(antwort, start, end);
            }
            position = end;
        }
        ergebnis.append(antwort, position, antwort.length());
        String ausgabe = adressenNormalisieren(ergebnis.toString());
        Matcher nachpruefung = LINK.matcher(ausgabe);
        while (nachpruefung.find()) {
            int end = linkEnde(nachpruefung, ausgabe);
            if (!zulaessig(ausgabe.substring(nachpruefung.start(), end), origin, kontakte, ausgabe,
                    nachpruefung.start(), end, false)) {
                return STANDARDANTWORT;
            }
        }
        return ergebnis.toString();
    }

    private static boolean zuVieleAdresspunkte(String text) {
        int punkte = 0;
        for (int i = 0; i < text.length();) {
            int zeichen = text.codePointAt(i);
            i += Character.charCount(zeichen);
            if (zeichen == '.') {
                if (++punkte > 32) {
                    return true;
                }
            } else if (!Character.isLetterOrDigit(zeichen) && zeichen != '_' && zeichen != '-') {
                punkte = 0;
            }
        }
        return false;
    }

    private static int linkEnde(Matcher treffer, CharSequence text) {
        int end = treffer.end();
        return treffer.start() >= 2 && text.charAt(treffer.start() - 2) == ']'
                && text.charAt(treffer.start() - 1) == '(' && text.charAt(end - 1) == ')' ? end - 1 : end;
    }

    private static boolean zulaessig(String link, Optional<URI> origin, List<String> kontakte,
                                     CharSequence text, int start, int end, boolean verschleiert) {
        String adresse = link.regionMatches(true, 0, "mailto:", 0, 7) ? link.substring(7) : link;
        boolean nackteDomain = link.indexOf('/') < 0 && link.indexOf(':') < 0 && link.indexOf('@') < 0
                && DOMAIN_MUSTER.matcher(link).matches();
        boolean fachstelle = fachabkuerzung(link, end, text);
        boolean dateiname = link.indexOf('.') == link.lastIndexOf('.') && link.toLowerCase(Locale.ROOT).endsWith(".zip")
                && start >= 7 && text.subSequence(start - 7, start).toString().equals("Datei «")
                && end < text.length() && text.charAt(end) == '»';
        return nackteDomain && !verschleiert && (fachstelle || dateiname
                || !link.regionMatches(true, 0, "www.", 0, 4)
                && !echteTld(link)) || EMAIL_MUSTER.matcher(adresse).matches()
                && kontakte.stream().anyMatch(adresse::equalsIgnoreCase)
                || erlaubt(link, origin);
    }

    private static boolean fachabkuerzung(String link, int end, CharSequence text) {
        if (link.equals("Art.Nr")) {
            return end + 1 < text.length() && Character.isWhitespace(text.charAt(end))
                    && Character.isDigit(text.charAt(end + 1));
        }
        if (link.equals("S.Art")) {
            return end == text.length() || !Character.isLetterOrDigit(text.charAt(end));
        }
        if (link.equals("Dr.med") || FACHABKUERZUNGEN.contains(link)) {
            return end + 2 < text.length() && text.charAt(end) == '.'
                    && Character.isWhitespace(text.charAt(end + 1)) && Character.isUpperCase(text.charAt(end + 2));
        }
        return false;
    }

    private static boolean echteTld(String link) {
        String endung = link.substring(link.lastIndexOf('.') + 1);
        try {
            return TLDS.contains(IDN.toASCII(endung, IDN.USE_STD3_ASCII_RULES).toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return true;
        }
    }

    private static Set<String> ladeTlds() {
        InputStream quelle = Objects.requireNonNull(OeffentlicheAntwortFilter.class.getResourceAsStream("iana-tlds.txt"),
                "IANA-TLD-Liste fehlt");
        try (BufferedReader leser = new BufferedReader(new InputStreamReader(quelle, StandardCharsets.US_ASCII))) {
            Set<String> tlds = leser.lines().filter(zeile -> !zeile.startsWith("#") && !zeile.isBlank())
                    .collect(Collectors.toUnmodifiableSet());
            if (!tlds.contains("CH") || !tlds.contains("COM")) {
                throw new IllegalStateException("IANA-TLD-Liste ist unvollständig");
            }
            return tlds;
        } catch (IOException e) {
            throw new UncheckedIOException("IANA-TLD-Liste kann nicht gelesen werden", e);
        }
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
            return gleicherOrigin(uri, eigene) && sichereZiele(uri.getRawQuery(), eigene)
                    && sichereZiele(uri.getRawFragment(), eigene);
        } catch (URISyntaxException e) {
            return false;
        }
    }

    private static boolean gleicherOrigin(URI uri, URI eigene) {
        return "https".equalsIgnoreCase(uri.getScheme()) && uri.getUserInfo() == null && uri.getHost() != null
                && uri.getHost().equalsIgnoreCase(eigene.getHost()) && port(uri) == port(eigene);
    }

    private static boolean sichereZiele(String wert, URI eigene) {
        if (wert == null) {
            return true;
        }
        for (int runde = 0; runde <= MAX_DEKODIERUNGEN; runde++) {
            wert = adressenNormalisieren(wert);
            if (zuVieleAdresspunkte(wert) || fremdesZiel(wert, eigene)) {
                return false;
            }
            if (wert.indexOf('%') < 0) {
                return true;
            }
            if (runde == MAX_DEKODIERUNGEN) {
                return false;
            }
            try {
                wert = URLDecoder.decode(wert, StandardCharsets.UTF_8);
            } catch (IllegalArgumentException e) {
                return false;
            }
        }
        return false;
    }

    private static boolean fremdesZiel(String wert, URI eigene) {
        ArrayDeque<String> teile = new ArrayDeque<>(List.of(wert.split("[&=;?@#]", -1)));
        int gepruefteZeichen = 0;
        while (!teile.isEmpty()) {
            String teil = teile.removeFirst();
            gepruefteZeichen += teil.length();
            if (gepruefteZeichen > MAX_ANTWORT_LAENGE * 4) {
                return true;
            }
            Matcher treffer = LINK.matcher(teil);
            while (treffer.find()) {
                String link = teil.substring(treffer.start(), linkEnde(treffer, teil));
                boolean nackteDomain = link.indexOf('/') < 0 && link.indexOf(':') < 0
                        && DOMAIN_MUSTER.matcher(link).matches();
                if (nackteDomain && !link.regionMatches(true, 0, "www.", 0, 4) && !echteTld(link)) {
                    continue;
                }
                try {
                    String adresse = link.startsWith("//") ? "https:" + link
                            : DOMAIN_MUSTER.matcher(link).matches() || Character.isDigit(link.charAt(0))
                                    ? "https://" + link : link;
                    URI ziel = new URI(adresse);
                    if (!gleicherOrigin(ziel, eigene)) {
                        return true;
                    }
                    if (ziel.getRawPath() != null && !ziel.getRawPath().isEmpty()) {
                        teile.addLast(ziel.getRawPath());
                    }
                } catch (URISyntaxException e) {
                    return true;
                }
            }
        }
        return false;
    }

    private static int port(URI uri) {
        return uri.getPort() < 0 ? 443 : uri.getPort();
    }
}
