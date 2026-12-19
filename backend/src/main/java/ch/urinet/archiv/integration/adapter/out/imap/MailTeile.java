package ch.urinet.archiv.integration.adapter.out.imap;

import ch.urinet.archiv.gemeinsam.domain.Ursachen;
import ch.urinet.archiv.integration.application.mail.PostfachPort.Anhang;
import ch.urinet.archiv.integration.domain.mail.Absenderpruefung;
import ch.urinet.archiv.integration.domain.mail.Absenderpruefung.DmarcErgebnis;
import ch.urinet.archiv.integration.domain.mail.Absenderpruefung.Grund;
import jakarta.mail.Address;
import jakarta.mail.MessagingException;
import jakarta.mail.Multipart;
import jakarta.mail.Part;
import jakarta.mail.internet.ContentType;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import jakarta.mail.internet.MimePart;
import jakarta.mail.internet.MimeUtility;
import org.jboss.logging.Logger;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.io.UnsupportedEncodingException;
import java.nio.charset.Charset;
import java.nio.charset.IllegalCharsetNameException;
import java.nio.charset.StandardCharsets;
import java.nio.charset.UnsupportedCharsetException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.function.LongSupplier;
import java.util.regex.Pattern;

/**
 * Zerlegt eine Nachricht (MIME) in Text und Anhänge, auch in angehängten Nachrichten ({@code message/rfc822}, bis Tiefe
 * {@value #MAX_TIEFE}). Ein Anhang ist ein Teil mit Disposition {@code attachment} oder ein Teil mit Dateiname, der nicht
 * eingebettet ist. Eingebettet ist ein Teil mit Content-ID in {@code multipart/related} oder mit Disposition
 * {@code inline}. Ein eingebettetes Bild zählt als Anhang, wenn es mindestens {@code eingebettetAb} Byte gross ist (ein in
 * den Text eingefügtes Foto einer Quittung, z. B. aus Apple Mail oder Gmail); kleinere eingebettete Bilder wie das Logo
 * einer Signatur gehören zum Text der Nachricht (Spec 02, Req 1.2, 1.3). Ein Teil ohne Dateiname und ohne
 * {@code attachment} ist kein Anhang, ausser er ist ein solches grosses eingebettetes Bild. Text ist der erste
 * {@code text/plain}-Teil, der kein Anhang ist, sonst der erste solche {@code text/html}-Teil ohne Markup. Anhänge landen
 * decodiert als Dateien im Verzeichnis der Nachricht. Ein Teil, der sich nicht lesen lässt, fällt weg; die {@code .eml}
 * bleibt vollständig.
 */
final class MailTeile {

    static final int MAX_TIEFE = 5;
    static final int MAX_TEXT = 1_000_000;
    static final int MAX_AUTH_RESULTS = 8 * 1024;
    static final int STANDARD_MIME_TIEFE = 32;
    static final Duration STANDARD_ZEITGRENZE = Duration.ofSeconds(5);
    static final Duration STANDARD_HTML_ZEITGRENZE = Duration.ofMillis(500);

    private static final Logger LOG = Logger.getLogger(MailTeile.class);
    private static final Pattern SKRIPT = Pattern.compile("(?is)<(script|style|head)\\b.*?</\\1\\s*>");
    private static final Pattern UMBRUCH = Pattern.compile("(?i)<br\\s*/?>|</(p|div|tr|li|h[1-6])\\s*>");
    private static final Pattern TAG = Pattern.compile("(?s)<[^>]*>");
    private static final Pattern AUTH_KEYWORD = Pattern.compile("[A-Za-z0-9_-]+");
    private static final Pattern AUTH_ADRESSE_MIT_GLEICH = Pattern.compile(
            "[A-Za-z0-9!#$%&'*+/=?^_`{|}~-]+(?:\\.[A-Za-z0-9!#$%&'*+/=?^_`{|}~-]+)*+"
                    + "@[A-Za-z0-9](?:[A-Za-z0-9-]*[A-Za-z0-9])?"
                    + "(?:\\.[A-Za-z0-9](?:[A-Za-z0-9-]*[A-Za-z0-9])?)*+");

    private final Path verzeichnis;
    private final long eingebettetAb;
    private final boolean strikt;
    private final int maxMimeTiefe;
    private final long beginn;
    private final long zeitNanos;
    private final long htmlZeitNanos;
    private final LongSupplier uhr;
    private long htmlBeginn;
    private boolean htmlBereinigung;
    private final List<Anhang> anhaenge = new ArrayList<>();
    private String text;
    private String html;
    private int dateien;

    private MailTeile(Path verzeichnis, long eingebettetAb, boolean strikt, int maxMimeTiefe, Duration zeitgrenze,
                      Duration htmlZeitgrenze, LongSupplier uhr) {
        if (maxMimeTiefe < 1 || maxMimeTiefe > 64 || zeitgrenze.isZero() || zeitgrenze.isNegative()
                || htmlZeitgrenze.isZero() || htmlZeitgrenze.isNegative()) {
            throw new IllegalArgumentException("Ungültige Grenzen für die Mail-Zerlegung");
        }
        this.verzeichnis = verzeichnis;
        this.eingebettetAb = eingebettetAb;
        this.strikt = strikt;
        this.maxMimeTiefe = maxMimeTiefe;
        this.zeitNanos = zeitgrenze.toNanos();
        this.htmlZeitNanos = htmlZeitgrenze.toNanos();
        this.uhr = uhr;
        this.beginn = uhr.getAsLong();
    }

    static MailTeile lesen(MimeMessage nachricht, Path verzeichnis, long eingebettetAb) {
        return lesen(nachricht, verzeichnis, eingebettetAb, false);
    }

    static MailTeile lesen(MimeMessage nachricht, Path verzeichnis, long eingebettetAb, boolean strikt) {
        return lesen(nachricht, verzeichnis, eingebettetAb, strikt, STANDARD_MIME_TIEFE, STANDARD_ZEITGRENZE);
    }

    static MailTeile lesen(MimeMessage nachricht, Path verzeichnis, long eingebettetAb, boolean strikt,
                           int maxMimeTiefe, Duration zeitgrenze) {
        return lesen(nachricht, verzeichnis, eingebettetAb, strikt, maxMimeTiefe, zeitgrenze,
                STANDARD_HTML_ZEITGRENZE, System::nanoTime);
    }

    static MailTeile lesen(MimeMessage nachricht, Path verzeichnis, long eingebettetAb, boolean strikt,
                           int maxMimeTiefe, Duration zeitgrenze, Duration htmlZeitgrenze, LongSupplier uhr) {
        MailTeile teile = new MailTeile(verzeichnis, eingebettetAb, strikt, maxMimeTiefe, zeitgrenze,
                htmlZeitgrenze, uhr);
        try {
            teile.teil(nachricht, 0, 0, false);
            teile.text = teile.text != null ? teile.text : teile.html != null ? teile.bereinigen(teile.html) : "";
            teile.pruefen();
        } catch (StackOverflowError e) {
            throw new GrenzeUeberschritten();
        }
        return teile;
    }

    List<Anhang> anhaenge() {
        return List.copyOf(anhaenge);
    }

    String text() {
        String t = text;
        return t.length() > MAX_TEXT ? t.substring(0, MAX_TEXT) : t;
    }

    /** Die Adresse aus {@code From}, nur wenn es genau eine gültige gibt. */
    static Optional<String> absender(MimeMessage nachricht) {
        try {
            Address[] von = nachricht.getFrom();
            if (von != null && von.length == 1 && von[0] instanceof InternetAddress adresse
                    && adresse.getAddress() != null) {
                return Optional.of(adresse.getAddress());
            }
        } catch (MessagingException e) {
            LOG.debugf("Absender nicht lesbar (%s)", e.getClass().getName());
        }
        return Optional.empty();
    }

    /** Bestätigung des eigenen Empfangsservers; fremde und ältere Ergebnisse gelten nicht. */
    static boolean absenderBestaetigt(MimeMessage nachricht, String authservId) {
        return absenderpruefung(nachricht, authservId).bestaetigt();
    }

    /** Speichert nur den geprüften Serverbezeichner und das ausgewertete DMARC-Ergebnis, nie den Kopf selbst. */
    static Absenderpruefung absenderpruefung(MimeMessage nachricht, String erwartet) {
        Optional<String> beobachtet = Optional.empty();
        DmarcErgebnis dmarc = DmarcErgebnis.NICHT_ERMITTELT;
        List<AuthErgebnis> dmarcTreffer = new ArrayList<>();
        try {
            String[] ergebnisse = nachricht.getHeader("Authentication-Results");
            if (ergebnisse == null || ergebnisse.length == 0) {
                return pruefung(Grund.ERGEBNIS_FEHLT, beobachtet, DmarcErgebnis.FEHLT);
            }
            if (ergebnisse[0].length() > MAX_AUTH_RESULTS) {
                return pruefung(Grund.ERGEBNIS_UNGUELTIG, beobachtet, DmarcErgebnis.UNGUELTIG);
            }
            Optional<List<String>> teile = authResultsTeile(ergebnisse[0]);
            if (teile.isEmpty() || teile.get().size() < 2) {
                return pruefung(Grund.ERGEBNIS_UNGUELTIG, beobachtet, DmarcErgebnis.UNGUELTIG);
            }
            beobachtet = authservIdWert(teile.get().getFirst());
            for (int i = 1; i < teile.get().size(); i++) {
                Optional<AuthErgebnis> ergebnis = authErgebnis(teile.get().get(i));
                if (ergebnis.isEmpty()) {
                    return pruefung(Grund.ERGEBNIS_UNGUELTIG, beobachtet, DmarcErgebnis.UNGUELTIG);
                }
                if (ergebnis.get().methode().equalsIgnoreCase("dmarc")) {
                    dmarcTreffer.add(ergebnis.get());
                }
            }
            if (dmarcTreffer.size() > 1) {
                return pruefung(Grund.DMARC_MEHRDEUTIG, beobachtet, DmarcErgebnis.MEHRDEUTIG);
            }
            if (dmarcTreffer.isEmpty()) {
                return pruefung(Grund.DMARC_FEHLT, beobachtet, DmarcErgebnis.FEHLT);
            }
            AuthErgebnis ergebnis = dmarcTreffer.getFirst();
            dmarc = dmarc(ergebnis.resultat());
            if (erwartet == null || erwartet.isBlank()) {
                return pruefung(Grund.AUTHSERV_ID_NICHT_KONFIGURIERT, beobachtet, dmarc);
            }
            if (beobachtet.isEmpty()) {
                return pruefung(Grund.AUTHSERV_ID_UNGUELTIG, beobachtet, dmarc);
            }
            if (!beobachtet.get().equalsIgnoreCase(erwartet.strip())) {
                return pruefung(Grund.AUTHSERV_ID_ABWEICHEND, beobachtet, dmarc);
            }
            if (absender(nachricht).isEmpty()) {
                return pruefung(Grund.ABSENDER_NICHT_EINDEUTIG, beobachtet, dmarc);
            }
            if (dmarc != DmarcErgebnis.PASS) {
                return pruefung(Grund.DMARC_NICHT_PASS, beobachtet, dmarc);
            }
            Optional<String> domain = absender(nachricht).map(MailTeile::domain).filter(d -> !d.isEmpty());
            if (domain.isEmpty()) {
                return pruefung(Grund.ABSENDER_NICHT_EINDEUTIG, beobachtet, dmarc);
            }
            Optional<String> headerFrom = ergebnis.headerFrom();
            if (headerFrom.isEmpty()) {
                return pruefung(Grund.HEADER_FROM_FEHLT, beobachtet, dmarc);
            }
            if (!domainGleich(headerFrom.get(), domain.get())) {
                return pruefung(Grund.HEADER_FROM_ABWEICHEND, beobachtet, dmarc);
            }
            return new Absenderpruefung(true, Grund.BESTAETIGT, beobachtet, dmarc);
        } catch (MessagingException e) {
            LOG.debugf("Absenderbestätigung nicht lesbar (%s)", e.getClass().getName());
            return pruefung(Grund.ERGEBNIS_UNGUELTIG, beobachtet, DmarcErgebnis.UNGUELTIG);
        }
    }

    private static Absenderpruefung pruefung(Grund grund, Optional<String> authservId, DmarcErgebnis dmarc) {
        return new Absenderpruefung(false, grund, authservId, dmarc);
    }

    private static DmarcErgebnis dmarc(String resultat) {
        if (resultat.equalsIgnoreCase("pass")) {
            return DmarcErgebnis.PASS;
        }
        if (resultat.equalsIgnoreCase("fail")) {
            return DmarcErgebnis.FAIL;
        }
        return DmarcErgebnis.ANDERES;
    }

    private static Optional<List<String>> authResultsTeile(String kopf) {
        List<String> teile = new ArrayList<>();
        StringBuilder aktuell = new StringBuilder();
        int kommentarTiefe = 0;
        boolean zitat = false;
        boolean escape = false;
        for (int i = 0; i < kopf.length(); i++) {
            char zeichen = kopf.charAt(i);
            if (kommentarTiefe > 0) {
                if (escape) {
                    escape = false;
                } else if (zeichen == '\\') {
                    escape = true;
                } else if (zeichen == '(') {
                    kommentarTiefe++;
                } else if (zeichen == ')') {
                    kommentarTiefe--;
                }
                continue;
            }
            if (zitat) {
                aktuell.append(zeichen);
                if (escape) {
                    escape = false;
                } else if (zeichen == '\\') {
                    escape = true;
                } else if (zeichen == '"') {
                    zitat = false;
                }
            } else if (zeichen == '"') {
                zitat = true;
                aktuell.append(zeichen);
            } else if (zeichen == '(') {
                kommentarTiefe = 1;
                aktuell.append(' ');
            } else if (zeichen == ')') {
                return Optional.empty();
            } else if (zeichen == ';') {
                teile.add(aktuell.toString());
                aktuell.setLength(0);
            } else {
                aktuell.append(zeichen);
            }
        }
        if (kommentarTiefe != 0 || zitat || escape) {
            return Optional.empty();
        }
        teile.add(aktuell.toString());
        return Optional.of(teile);
    }

    private static Optional<String> authservIdWert(String kopf) {
        Optional<List<AuthToken>> tokens = authTokens(kopf, false);
        if (tokens.isEmpty() || tokens.get().isEmpty() || tokens.get().size() > 2) {
            return Optional.empty();
        }
        String id = tokens.get().getFirst().wert();
        if (!id.matches("[A-Za-z0-9._-]{1,255}") || tokens.get().size() == 2
                && (tokens.get().get(1).zitat() || !tokens.get().get(1).wert().matches("[0-9]+"))) {
            return Optional.empty();
        }
        return Optional.of(id);
    }

    private static Optional<AuthErgebnis> authErgebnis(String teil) {
        Optional<List<AuthToken>> optionalTokens = authTokens(teil, true);
        if (optionalTokens.isEmpty()) {
            return Optional.empty();
        }
        List<AuthToken> tokens = optionalTokens.get();
        if (tokens.size() < 3 || tokens.get(0).zitat() || !authKeyword(tokens.get(0).wert())) {
            return Optional.empty();
        }
        int methodGleich = 1;
        if (tokens.get(methodGleich).wert().equals("/")) {
            if (tokens.size() < 5 || tokens.get(methodGleich + 1).zitat()
                    || !tokens.get(methodGleich + 1).wert().matches("[0-9]+")) {
                return Optional.empty();
            }
            methodGleich += 2;
        }
        if (methodGleich + 1 >= tokens.size() || tokens.get(methodGleich).zitat()
                || !tokens.get(methodGleich).wert().equals("=") || tokens.get(methodGleich + 1).zitat()
                || !authKeyword(tokens.get(methodGleich + 1).wert())) {
            return Optional.empty();
        }
        String methode = tokens.get(0).wert();
        String resultat = tokens.get(methodGleich + 1).wert();
        String headerFrom = null;
        boolean eigenschaftGesehen = false;
        boolean grundGesehen = false;
        Set<String> eigenschaften = new HashSet<>();
        for (int i = methodGleich + 2; i < tokens.size();) {
            if (tokens.get(i).zitat() || !authKeyword(tokens.get(i).wert())) {
                return Optional.empty();
            }
            String name;
            int gleich;
            if (tokens.get(i).wert().equalsIgnoreCase("reason")) {
                if (eigenschaftGesehen || grundGesehen) {
                    return Optional.empty();
                }
                grundGesehen = true;
                name = "reason";
                gleich = i + 1;
            } else {
                if (i + 3 >= tokens.size() || tokens.get(i + 1).zitat()
                        || !tokens.get(i + 1).wert().equals(".") || tokens.get(i + 2).zitat()
                        || !authKeyword(tokens.get(i + 2).wert())) {
                    return Optional.empty();
                }
                name = tokens.get(i).wert() + "." + tokens.get(i + 2).wert();
                gleich = i + 3;
                eigenschaftGesehen = true;
            }
            if (gleich >= tokens.size() || tokens.get(gleich).zitat()
                    || !tokens.get(gleich).wert().equals("=")) {
                return Optional.empty();
            }
            String normalisiert = name.toLowerCase(Locale.ROOT);
            if (!eigenschaften.add(normalisiert)) {
                return Optional.empty();
            }
            Optional<AuthWert> wert = authWert(tokens, gleich + 1);
            if (wert.isEmpty()) {
                return Optional.empty();
            }
            if (name.equalsIgnoreCase("header.from")) {
                if (headerFrom != null) {
                    return Optional.empty();
                }
                headerFrom = wert.get().wert();
            }
            i = wert.get().naechsterIndex();
        }
        return Optional.of(new AuthErgebnis(methode, resultat, Optional.ofNullable(headerFrom)));
    }

    private static Optional<AuthWert> authWert(List<AuthToken> tokens, int start) {
        if (start >= tokens.size()) {
            return Optional.empty();
        }
        AuthToken erster = tokens.get(start);
        if (erster.wert().equals("=") || erster.wert().equals(".")) {
            return Optional.empty();
        }
        if (erster.zitat()) {
            if (start + 1 < tokens.size() && !tokens.get(start + 1).whitespaceVorher()) {
                return Optional.empty();
            }
            return Optional.of(new AuthWert(erster.wert(), start + 1));
        }
        StringBuilder wert = new StringBuilder();
        int i = start;
        while (i < tokens.size() && (i == start || !tokens.get(i).whitespaceVorher())) {
            AuthToken token = tokens.get(i);
            if (token.zitat()) {
                return Optional.empty();
            }
            wert.append(token.wert());
            i++;
        }
        if (wert.isEmpty() || wert.indexOf("=") >= 0
                && !AUTH_ADRESSE_MIT_GLEICH.matcher(wert).matches()) {
            return Optional.empty();
        }
        return Optional.of(new AuthWert(wert.toString(), i));
    }

    private static boolean authKeyword(String wert) {
        return AUTH_KEYWORD.matcher(wert).matches();
    }

    private static Optional<List<AuthToken>> authTokens(String teil, boolean punktTrennen) {
        List<AuthToken> tokens = new ArrayList<>();
        boolean abstand = false;
        for (int i = 0; i < teil.length();) {
            char zeichen = teil.charAt(i);
            if (Character.isWhitespace(zeichen)) {
                abstand = true;
                i++;
                continue;
            }
            if (zeichen == '"') {
                StringBuilder wert = new StringBuilder();
                boolean geschlossen = false;
                for (i++; i < teil.length(); i++) {
                    zeichen = teil.charAt(i);
                    if (zeichen == '\\') {
                        if (++i >= teil.length()) {
                            return Optional.empty();
                        }
                        wert.append(teil.charAt(i));
                    } else if (zeichen == '"') {
                        geschlossen = true;
                        i++;
                        break;
                    } else {
                        if (Character.isISOControl(zeichen) && !Character.isWhitespace(zeichen)) {
                            return Optional.empty();
                        }
                        wert.append(zeichen);
                    }
                }
                if (!geschlossen) {
                    return Optional.empty();
                }
                tokens.add(new AuthToken(wert.toString(), true, abstand));
                abstand = false;
            } else if (zeichen == '=' || punktTrennen && zeichen == '.' || zeichen == '/') {
                tokens.add(new AuthToken(String.valueOf(zeichen), false, abstand));
                abstand = false;
                i++;
            } else {
                int start = i;
                while (i < teil.length() && !Character.isWhitespace(teil.charAt(i))
                        && teil.charAt(i) != '=' && teil.charAt(i) != '"'
                        && (!punktTrennen || teil.charAt(i) != '.')) {
                    if (Character.isISOControl(teil.charAt(i))) {
                        return Optional.empty();
                    }
                    i++;
                }
                if (start == i) {
                    return Optional.empty();
                }
                tokens.add(new AuthToken(teil.substring(start, i), false, abstand));
                abstand = false;
            }
        }
        return Optional.of(tokens);
    }

    private record AuthErgebnis(String methode, String resultat, Optional<String> headerFrom) {
    }

    private record AuthWert(String wert, int naechsterIndex) {
    }

    private record AuthToken(String wert, boolean zitat, boolean whitespaceVorher) {
    }

    private static String domain(String adresse) {
        int trenner = adresse.lastIndexOf('@');
        return trenner < 0 ? "" : adresse.substring(trenner + 1).strip().toLowerCase(Locale.ROOT);
    }

    private static boolean domainGleich(String wert, String domain) {
        return wert.equalsIgnoreCase(domain);
    }

    static String betreff(MimeMessage nachricht) {
        try {
            return nachricht.getSubject();
        } catch (MessagingException e) {
            return null;
        }
    }

    private void teil(Part teil, int tiefe, int mimeTiefe, boolean inRelated) {
        pruefen();
        if (mimeTiefe > maxMimeTiefe) {
            throw new GrenzeUeberschritten();
        }
        try {
            if (teil.isMimeType("multipart/*")) {
                Multipart teile = (Multipart) teil.getContent();
                boolean related = teil.isMimeType("multipart/related");
                for (int i = 0; i < teile.getCount(); i++) {
                    pruefen();
                    teil(teile.getBodyPart(i), tiefe, mimeTiefe + 1, related);
                }
                pruefen();
                return;
            }
            if (teil.isMimeType("message/rfc822") && tiefe < MAX_TIEFE && teil.getContent() instanceof Part innen) {
                teil(innen, tiefe + 1, mimeTiefe + 1, false);
                return;
            }
            Optional<String> name = name(teil);
            if (anhang(teil, name, inRelated)) {
                anhaenge.add(new Anhang(speichern(teil), name));
            } else if (eingebettet(teil, inRelated) && teil.isMimeType("image/*")) {
                Path datei = speichern(teil);
                if (Files.size(datei) >= eingebettetAb) {
                    anhaenge.add(new Anhang(datei, name));
                } else {
                    Files.delete(datei);
                }
            } else if (teil.isMimeType("text/plain") && text == null) {
                text = inhalt(teil);
            } else if (teil.isMimeType("text/html") && html == null) {
                html = inhalt(teil);
            }
            pruefen();
        } catch (GrenzeUeberschritten e) {
            throw e;
        } catch (MessagingException | IOException | RuntimeException e) {
            if (strikt) {
                throw new IllegalStateException("Gmail-Nachricht enthält einen nicht lesbaren Teil", e);
            }
            LOG.infof("Mail-Eingang: ein Teil der Nachricht ist nicht lesbar und fällt weg, ursache=%s",
                    Ursachen.ketteMitMeldung(e));
        }
    }

    /** Anhang oder Teil des Textes; Regel siehe Klassenkommentar. */
    static boolean anhang(Part teil, Optional<String> name, boolean inRelated) throws MessagingException {
        String disposition = teil.getDisposition();
        if (Part.ATTACHMENT.equalsIgnoreCase(disposition)) {
            return true;
        }
        return name.isPresent() && !eingebettet(teil, inRelated);
    }

    static boolean eingebettet(Part teil, boolean inRelated) throws MessagingException {
        return teil instanceof MimePart mime && mime.getContentID() != null
                && (inRelated || Part.INLINE.equalsIgnoreCase(teil.getDisposition()));
    }

    private Path speichern(Part teil) throws MessagingException, IOException {
        Path datei = verzeichnis.resolve("anhang-" + (++dateien));
        try (InputStream ein = teil.getInputStream(); var aus = Files.newOutputStream(datei)) {
            byte[] puffer = new byte[8192];
            int gelesen;
            while ((gelesen = ein.read(puffer)) != -1) {
                pruefen();
                aus.write(puffer, 0, gelesen);
            }
        }
        return datei;
    }

    private static Optional<String> name(Part teil) throws MessagingException {
        String name = teil.getFileName();
        if (name == null || name.isBlank()) {
            return Optional.empty();
        }
        try {
            return Optional.of(MimeUtility.decodeText(name));
        } catch (UnsupportedEncodingException e) {
            return Optional.of(name);
        }
    }

    private String inhalt(Part teil) throws MessagingException, IOException {
        Charset zeichensatz = StandardCharsets.UTF_8;
        try {
            String name = new ContentType(teil.getContentType()).getParameter("charset");
            if (name != null) {
                zeichensatz = Charset.forName(MimeUtility.javaCharset(name));
            }
        } catch (IllegalCharsetNameException | UnsupportedCharsetException e) {
            LOG.debug("Mail-Eingang: unbekannter Zeichensatz, UTF-8 wird verwendet");
        }
        try (Reader ein = new InputStreamReader(teil.getInputStream(), zeichensatz)) {
            StringBuilder inhalt = new StringBuilder();
            char[] puffer = new char[8192];
            while (inhalt.length() < MAX_TEXT) {
                pruefen();
                int gelesen = ein.read(puffer, 0, Math.min(puffer.length, MAX_TEXT - inhalt.length()));
                if (gelesen == -1) {
                    break;
                }
                inhalt.append(puffer, 0, gelesen);
            }
            return inhalt.toString();
        }
    }

    static String ohneMarkup(String html) {
        return new MailTeile(Path.of("."), 0, false, STANDARD_MIME_TIEFE, STANDARD_ZEITGRENZE, STANDARD_HTML_ZEITGRENZE,
                System::nanoTime).bereinigen(html.substring(0, Math.min(html.length(), MAX_TEXT)));
    }

    private String bereinigen(String html) {
        htmlBeginn = uhr.getAsLong();
        htmlBereinigung = true;
        String t = ersetzen(SKRIPT, html, " ");
        t = ersetzen(UMBRUCH, t, "\n");
        t = ersetzen(TAG, t, "");
        t = t.replace("&nbsp;", " ").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"")
                .replace("&#39;", "'").replace("&amp;", "&");
        t = ersetzen(Pattern.compile("[ \\t]+"), t, " ");
        t = ersetzen(Pattern.compile(" ?\n ?"), t, "\n");
        return ersetzen(Pattern.compile("\\n{3,}"), t, "\n\n").strip();
    }

    private String ersetzen(Pattern muster, String text, String ersatz) {
        pruefen();
        String ergebnis = muster.matcher(new TextMitFrist(text)).replaceAll(ersatz);
        pruefen();
        return ergebnis;
    }

    private void pruefen() {
        long jetzt = uhr.getAsLong();
        if (jetzt - beginn >= zeitNanos || htmlBereinigung && jetzt - htmlBeginn >= htmlZeitNanos) {
            throw new GrenzeUeberschritten();
        }
    }

    static final class GrenzeUeberschritten extends RuntimeException {
        GrenzeUeberschritten() {
            super("Grenze der Mail-Zerlegung überschritten");
        }
    }

    private final class TextMitFrist implements CharSequence {
        private final String wert;
        private int zugriffe;

        private TextMitFrist(String wert) {
            this.wert = wert;
        }

        @Override public int length() { return wert.length(); }

        @Override public char charAt(int index) {
            if (++zugriffe % 1024 == 0) {
                pruefen();
            }
            return wert.charAt(index);
        }

        @Override public CharSequence subSequence(int start, int end) {
            return new TextMitFrist(wert.substring(start, end));
        }

        @Override public String toString() { return wert; }
    }
}
