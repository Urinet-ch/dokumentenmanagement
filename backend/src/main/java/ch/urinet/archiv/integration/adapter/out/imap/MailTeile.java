package ch.urinet.archiv.integration.adapter.out.imap;

import ch.urinet.archiv.gemeinsam.domain.Ursachen;
import ch.urinet.archiv.integration.application.mail.PostfachPort.Anhang;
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
import java.util.List;
import java.util.Optional;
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
    static final int STANDARD_MIME_TIEFE = 32;
    static final Duration STANDARD_ZEITGRENZE = Duration.ofSeconds(5);
    static final Duration STANDARD_HTML_ZEITGRENZE = Duration.ofMillis(500);

    private static final Logger LOG = Logger.getLogger(MailTeile.class);
    private static final Pattern SKRIPT = Pattern.compile("(?is)<(script|style|head)\\b.*?</\\1\\s*>");
    private static final Pattern UMBRUCH = Pattern.compile("(?i)<br\\s*/?>|</(p|div|tr|li|h[1-6])\\s*>");
    private static final Pattern TAG = Pattern.compile("(?s)<[^>]*>");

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
