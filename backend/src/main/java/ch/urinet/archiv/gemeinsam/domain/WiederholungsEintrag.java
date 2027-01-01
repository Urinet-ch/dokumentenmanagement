package ch.urinet.archiv.gemeinsam.domain;

import java.util.Objects;
import java.util.UUID;

public record WiederholungsEintrag(String inhaltSha256, UUID ergebnisId, boolean neu) {

    public WiederholungsEintrag {
        if (inhaltSha256 == null || !inhaltSha256.matches("[0-9a-f]{64}")) {
            throw new IllegalArgumentException("SHA-256 der Anfrage ist ungültig");
        }
        Objects.requireNonNull(ergebnisId, "ergebnisId");
    }
}
