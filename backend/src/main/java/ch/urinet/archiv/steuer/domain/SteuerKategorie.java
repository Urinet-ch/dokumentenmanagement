package ch.urinet.archiv.steuer.domain;

import java.util.Objects;

public record SteuerKategorie(String code, String name, SteuerBereich bereich, String konfigurationsversion) {
    public SteuerKategorie {
        Objects.requireNonNull(code, "code");
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(bereich, "bereich");
        Objects.requireNonNull(konfigurationsversion, "konfigurationsversion");
        if (code.isBlank() || name.isBlank() || konfigurationsversion.isBlank()) {
            throw new IllegalArgumentException("Kategorieangaben fehlen");
        }
    }
}
