package ch.urinet.archiv.protokoll;

import ch.urinet.archiv.protokoll.adapter.in.kommando.ManifestKommando;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ManifestKommandoArgumenteTest {

    @Test
    void datumsspanneMussAufsteigendSein() {
        assertThat(ManifestKommando.lesen(List.of("pruefen", "2026-01-01", "2026-01-02"))).isPresent();
        assertThat(ManifestKommando.lesen(List.of("pruefen", "2026-01-02", "2026-01-01"))).isEmpty();
    }
}
