package ch.urinet.archiv.verarbeitung.domain;

import java.util.Optional;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Inhalt von {@code auftrag.fehler} (Req 16.7, design.md «Verarbeitung»): Art und Fehler-ID, bei einer ausdrücklich
 * wertefreien Ursache zusätzlich deren sichere Fehlerkette, z. B. {@code fehlgeschlagen fehler-id=<uuid>}.
 */
public record AuftragFehler(String art, UUID fehlerId, String ursache) {

    private static final Pattern ART = Pattern.compile("^[a-z_]{1,30}$");
    private static final Pattern TEXT = Pattern.compile(
            "^([a-z_]{1,30}) fehler-id=([0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12})"
                    + "(?: ursache=(.{1,2048}))?$");

    public AuftragFehler {
        if (art == null || !ART.matcher(art).matches()) {
            throw new IllegalArgumentException("Ungültige Fehlerart");
        }
        if (fehlerId == null) {
            throw new IllegalArgumentException("Fehler-ID fehlt");
        }
        if (ursache != null && (ursache.isBlank() || ursache.length() > 2048
                || ursache.indexOf('\r') >= 0 || ursache.indexOf('\n') >= 0)) {
            throw new IllegalArgumentException("Ungültige Fehlerursache");
        }
    }

    public static AuftragFehler neu(String art) {
        return neu(art, null);
    }

    public static AuftragFehler neu(String art, String ursache) {
        return new AuftragFehler(art, UUID.randomUUID(), ursache);
    }

    /** Leer, wenn der Text nicht die Form {@code <art> fehler-id=<uuid> [ursache=<sicherer Text>]} hat. */
    public static Optional<AuftragFehler> lesen(String text) {
        if (text == null) {
            return Optional.empty();
        }
        Matcher treffer = TEXT.matcher(text);
        return treffer.matches()
                ? Optional.of(new AuftragFehler(treffer.group(1), UUID.fromString(treffer.group(2)), treffer.group(3)))
                : Optional.empty();
    }

    public String text() {
        return art + " fehler-id=" + fehlerId + (ursache == null ? "" : " ursache=" + ursache);
    }
}
