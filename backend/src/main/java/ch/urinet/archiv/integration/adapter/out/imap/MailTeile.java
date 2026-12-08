package ch.urinet.archiv.integration.adapter.out.imap;

import ch.urinet.archiv.gemeinsam.domain.Ursachen;
import ch.urinet.archiv.integration.application.mail.PostfachPort.Anhang;
import jakarta.mail.Address;
import jakarta.mail.MessagingException;
import jakarta.mail.Multipart;
import jakarta.mail.Part;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import jakarta.mail.internet.MimePart;
import jakarta.mail.internet.MimeUtility;
import org.jboss.logging.Logger;

import java.io.IOException;
import java.io.InputStream;
import java.io.UnsupportedEncodingException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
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

    private static final Logger LOG = Logger.getLogger(MailTeile.class);
    private static final Pattern SKRIPT = Pattern.compile("(?is)<(script|style|head)\\b.*?</\\1\\s*>");
    private static final Pattern UMBRUCH = Pattern.compile("(?i)<br\\s*/?>|</(p|div|tr|li|h[1-6])\\s*>");
    private static final Pattern TAG = Pattern.compile("(?s)<[^>]*>");
    private static final Pattern ERGEBNIS_PASS = Pattern.compile("(?i)^\\s*(?:dmarc|dkim)\\s*=\\s*pass\\b");
    private static final Pattern D_DOMAIN = Pattern.compile("(?i)(?:^|\\s)header\\.d=([^\\s;]+)");
    private static final Pattern FROM_DOMAIN = Pattern.compile("(?i)(?:^|\\s)header\\.from=([^\\s;]+)");

    private final Path verzeichnis;
    private final long eingebettetAb;
    private final boolean strikt;
    private final List<Anhang> anhaenge = new ArrayList<>();
    private String text;
    private String html;
    private int dateien;

    private MailTeile(Path verzeichnis, long eingebettetAb, boolean strikt) {
        this.verzeichnis = verzeichnis;
        this.eingebettetAb = eingebettetAb;
        this.strikt = strikt;
    }

    static MailTeile lesen(MimeMessage nachricht, Path verzeichnis, long eingebettetAb) {
        return lesen(nachricht, verzeichnis, eingebettetAb, false);
    }

    static MailTeile lesen(MimeMessage nachricht, Path verzeichnis, long eingebettetAb, boolean strikt) {
        MailTeile teile = new MailTeile(verzeichnis, eingebettetAb, strikt);
        teile.teil(nachricht, 0, false);
        return teile;
    }

    List<Anhang> anhaenge() {
        return List.copyOf(anhaenge);
    }

    String text() {
        String t = text != null ? text : html != null ? ohneMarkup(html) : "";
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
        if (authservId == null || authservId.isBlank()) {
            return false;
        }
        Optional<String> absender = absender(nachricht);
        if (absender.isEmpty()) {
            return false;
        }
        String domain = domain(absender.get());
        if (domain.isEmpty()) {
            return false;
        }
        try {
            String[] ergebnisse = nachricht.getHeader("Authentication-Results");
            if (ergebnisse == null || ergebnisse.length == 0) {
                return false;
            }
            String[] teile = ergebnisse[0].split(";", -1);
            if (teile.length < 2 || !teile[0].strip().equalsIgnoreCase(authservId.strip())) {
                return false;
            }
            for (int i = 1; i < teile.length; i++) {
                String ergebnis = teile[i].strip();
                if (!ERGEBNIS_PASS.matcher(ergebnis).find()) {
                    continue;
                }
                Matcher from = FROM_DOMAIN.matcher(ergebnis);
                if (ergebnis.regionMatches(true, 0, "dmarc=", 0, 6)
                        && from.find() && domainGleich(from.group(1), domain)) {
                    return true;
                }
                Matcher dkim = D_DOMAIN.matcher(ergebnis);
                if (ergebnis.regionMatches(true, 0, "dkim=", 0, 5)
                        && dkim.find() && domainGleich(dkim.group(1), domain)) {
                    return true;
                }
            }
        } catch (MessagingException e) {
            LOG.debugf("Absenderbestätigung nicht lesbar (%s)", e.getClass().getName());
        }
        return false;
    }

    private static String domain(String adresse) {
        int trenner = adresse.lastIndexOf('@');
        return trenner < 0 ? "" : adresse.substring(trenner + 1).strip().toLowerCase(Locale.ROOT);
    }

    private static boolean domainGleich(String wert, String domain) {
        String normalisiert = wert.strip();
        if (normalisiert.length() >= 2 && normalisiert.startsWith("\"") && normalisiert.endsWith("\"")) {
            normalisiert = normalisiert.substring(1, normalisiert.length() - 1);
        }
        return normalisiert.equalsIgnoreCase(domain);
    }

    static String betreff(MimeMessage nachricht) {
        try {
            return nachricht.getSubject();
        } catch (MessagingException e) {
            return null;
        }
    }

    private void teil(Part teil, int tiefe, boolean inRelated) {
        try {
            if (teil.isMimeType("multipart/*")) {
                Multipart teile = (Multipart) teil.getContent();
                boolean related = teil.isMimeType("multipart/related");
                for (int i = 0; i < teile.getCount(); i++) {
                    teil(teile.getBodyPart(i), tiefe, related);
                }
                return;
            }
            if (teil.isMimeType("message/rfc822") && tiefe < MAX_TIEFE && teil.getContent() instanceof Part innen) {
                teil(innen, tiefe + 1, false);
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
        try (InputStream ein = teil.getInputStream()) {
            Files.copy(ein, datei);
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

    private static String inhalt(Part teil) throws MessagingException, IOException {
        try {
            Object inhalt = teil.getContent();
            if (inhalt instanceof String s) {
                return s;
            }
        } catch (UnsupportedEncodingException e) {
            // unbekannter Zeichensatz: unten als UTF-8 lesen
        }
        try (InputStream ein = teil.getInputStream()) {
            return new String(ein.readNBytes(MAX_TEXT), StandardCharsets.UTF_8);
        }
    }

    static String ohneMarkup(String html) {
        String t = SKRIPT.matcher(html).replaceAll(" ");
        t = UMBRUCH.matcher(t).replaceAll("\n");
        t = TAG.matcher(t).replaceAll("");
        return t.replace("&nbsp;", " ").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"")
                .replace("&#39;", "'").replace("&amp;", "&").replaceAll("[ \\t]+", " ").replaceAll(" ?\n ?", "\n")
                .replaceAll("\\n{3,}", "\n\n")
                .strip();
    }
}
