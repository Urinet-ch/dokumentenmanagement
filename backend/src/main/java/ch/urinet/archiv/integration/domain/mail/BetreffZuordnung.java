package ch.urinet.archiv.integration.domain.mail;

import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Ermittelt den möglichen Mandanten-Code aus dem Betreff (Spec 02, Req 16.2). */
public final class BetreffZuordnung {

    private static final Pattern BETREFF = Pattern.compile(
            "^\\s*(?>(?:(?:re|aw|fwd|fw|wg):\\s*)*)([a-z0-9]+(?:-[a-z0-9]+)*)(?=\\s|:|$)",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CHARACTER_CLASS);

    private BetreffZuordnung() {
    }

    /** Der Aufrufer prüft, ob der ermittelte Mandant aktiv ist. */
    public static Optional<String> mandant(String betreff) {
        if (betreff == null) {
            return Optional.empty();
        }
        Matcher treffer = BETREFF.matcher(betreff);
        return treffer.find() ? Optional.of(treffer.group(1).toLowerCase(Locale.ROOT)) : Optional.empty();
    }
}
