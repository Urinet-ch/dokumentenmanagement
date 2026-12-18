package ch.urinet.archiv.integration.domain.mail;

import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Erkennt für die Gegenprobe einen möglichen Mandanten-Code im Betreff (Spec 02, Req 16.3). */
public final class BetreffZuordnung {

    private static final Pattern LEERRAUM = Pattern.compile("\\s*", Pattern.UNICODE_CHARACTER_CLASS);
    private static final Pattern PRAEFIX = Pattern.compile(
            "(?:re|aw|fwd|fw|wg):\\s*",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CHARACTER_CLASS);
    private static final Pattern WORT = Pattern.compile("[a-z0-9-]+(?=\\s|:|$)",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CHARACTER_CLASS);
    private static final Pattern CODE = Pattern.compile("[a-z0-9]+(?:-[a-z0-9]+)*");
    private static final int MAX_CODE_LAENGE = 40;

    private BetreffZuordnung() {
    }

    /** Der Aufrufer prüft, ob der ermittelte Mandant aktiv ist. */
    public static Optional<String> mandant(String betreff) {
        if (betreff == null || !betreff.chars().allMatch(c -> c < 128)) {
            return Optional.empty();
        }
        Matcher leerraum = LEERRAUM.matcher(betreff);
        leerraum.lookingAt();
        int position = leerraum.end();
        Matcher praefix = PRAEFIX.matcher(betreff);
        while (praefix.region(position, betreff.length()).lookingAt()) {
            position = praefix.end();
        }
        Matcher wort = WORT.matcher(betreff).region(position, betreff.length());
        if (!wort.lookingAt() || wort.end() - position > MAX_CODE_LAENGE) {
            return Optional.empty();
        }
        String code = wort.group().toLowerCase(Locale.ROOT);
        return CODE.matcher(code).matches() ? Optional.of(code) : Optional.empty();
    }
}
