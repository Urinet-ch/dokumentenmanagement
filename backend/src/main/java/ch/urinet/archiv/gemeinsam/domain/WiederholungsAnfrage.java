package ch.urinet.archiv.gemeinsam.domain;

import java.util.Objects;
import java.util.UUID;

public record WiederholungsAnfrage(String person, String endpunkt, UUID schluessel, String inhaltSha256,
                                   UUID ergebnisId) {

    public WiederholungsAnfrage {
        if (person == null || person.isBlank() || endpunkt == null || endpunkt.isBlank()) {
            throw new IllegalArgumentException("Person und Endpunkt sind erforderlich");
        }
        Objects.requireNonNull(schluessel, "schluessel");
        Objects.requireNonNull(ergebnisId, "ergebnisId");
        if (inhaltSha256 == null || !inhaltSha256.matches("[0-9a-f]{64}")) {
            throw new IllegalArgumentException("SHA-256 der Anfrage ist ungültig");
        }
    }
}
