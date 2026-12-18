package ch.urinet.archiv.ki.adapter.in.kommando;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class KiProbelaufKommandoTest {

    @Test
    void akzeptiertNurVollstaendigeAufrufeMitMandant() {
        assertThat(KiProbelaufKommando.lesen(List.of("starten", "urinet", "--wer", "test-betreiber",
                "--max", "20", "--bis", "2026-12-19T00:00:00Z"))).isPresent();
        assertThat(KiProbelaufKommando.lesen(List.of("auswerten", "urinet", "--lauf",
                "7a8a0000-0000-4000-8000-000000000001", "--json"))).isPresent();
        assertThat(KiProbelaufKommando.lesen(List.of("abbrechen", "urinet", "--lauf",
                "7a8a0000-0000-4000-8000-000000000001", "--wer", "test-betreiber"))).isPresent();
        assertThat(KiProbelaufKommando.lesen(List.of("starten", "urinet", "--wer", "test-betreiber",
                "--max", "20"))).isEmpty();
        assertThat(KiProbelaufKommando.lesen(List.of("auswerten", "urinet", "--lauf", "kein-uuid"))).isEmpty();
        assertThat(KiProbelaufKommando.lesen(List.of("starten", "unbekannt!", "--wer", "test-betreiber",
                "--max", "20", "--bis", "2026-12-19T00:00:00Z"))).isEmpty();
    }
}
