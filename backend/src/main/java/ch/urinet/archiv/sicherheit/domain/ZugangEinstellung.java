package ch.urinet.archiv.sicherheit.domain;

import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

public record ZugangEinstellung(int version, boolean nurTailnet, boolean ausnahmeWebseiten,
                                Optional<String> geaendertVon, Instant geaendertAm) {
    public ZugangEinstellung {
        if (version < 0) {
            throw new IllegalArgumentException("Version darf nicht negativ sein");
        }
        Objects.requireNonNull(geaendertVon);
        Objects.requireNonNull(geaendertAm);
    }
}
