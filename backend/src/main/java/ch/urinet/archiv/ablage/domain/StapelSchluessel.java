package ch.urinet.archiv.ablage.domain;

import java.util.Objects;
import java.util.UUID;

/**
 * Schlüssel eines Stapel-Originals (Spec 09, design.md «Stapelverarbeitung», ADR-018): unter {@code eingang/} ohne Jahr
 * ({@code eingang/stapel/<stapelId>.pdf}), unter {@code archiv/} mit dem Jahr des Empfangs in Europe/Zurich
 * ({@code archiv/<jahr>/stapel/<stapelId>.pdf}). Der Name enthält nur die Stapel-ID, nie den Dateinamen des Scanners.
 */
public record StapelSchluessel(int jahr, UUID stapelId) {

    public StapelSchluessel {
        Objects.requireNonNull(stapelId, "stapelId");
        if (jahr < 2000 || jahr > 9999) {
            throw new IllegalArgumentException("Ungültiges Empfangsjahr: " + jahr);
        }
    }

    /** Schlüssel unter {@code eingang/}; das Jahr gehört nicht dazu. */
    public static String eingang(UUID stapelId) {
        return Ablageort.EINGANG.praefix() + "/stapel/" + Objects.requireNonNull(stapelId, "stapelId") + ".pdf";
    }

    public String eingang() {
        return eingang(stapelId);
    }

    public String archiv() {
        return Ablageort.ARCHIV.praefix() + "/" + jahr + "/stapel/" + stapelId + ".pdf";
    }
}
