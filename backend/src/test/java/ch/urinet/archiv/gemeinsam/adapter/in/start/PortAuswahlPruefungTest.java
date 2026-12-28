package ch.urinet.archiv.gemeinsam.adapter.in.start;

import ch.urinet.archiv.gemeinsam.domain.PortAuswahl;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class PortAuswahlPruefungTest {

    @Test
    @Tag("req-16.24")
    void kiStubIstNurInStufePErlaubt() {
        var ki = new PortAuswahl("KiPort", true, true, Optional.empty());

        assertThat(PortAuswahlPruefung.pruefe(List.of(ki), "P").abbrueche()).isEmpty();
        assertThat(PortAuswahlPruefung.pruefe(List.of(ki), "B").abbrueche())
                .containsExactly("KiPort: Dev-Stub ist in prod nicht zulässig");
    }

    @Test
    @Tag("req-16.24")
    void alleKiPortsDuerfenInStufePAufStubFallen() {
        var ports = List.of("KiPort", "EmbeddingPort", "RerankerPort", "ChatAgentPort").stream()
                .map(name -> new PortAuswahl(name, true, true, Optional.empty())).toList();

        assertThat(PortAuswahlPruefung.pruefe(ports, "P").abbrueche()).isEmpty();
        assertThat(PortAuswahlPruefung.pruefe(ports, "B").abbrueche()).hasSize(4);
    }

    @Test
    void andereStubsBleibenAuchInStufePUnzulaessig() {
        var ablage = new PortAuswahl("AblagePort", true, true, Optional.empty());

        assertThat(PortAuswahlPruefung.pruefe(List.of(ablage), "P").abbrueche())
                .containsExactly("AblagePort: Dev-Stub ist in prod nicht zulässig");
    }

    @Test
    void stubsSindNurImGepacktenWerkzeugkommandoZulaessig() {
        var s3 = new PortAuswahl("AblagePort", true, true, Optional.empty());
        var ki = new PortAuswahl("EmbeddingPort", true, true, Optional.empty());

        assertThat(PortAuswahlPruefung.pruefe(List.of("werkzeug"), "kommando", List.of(s3, ki), "B")
                .abbrueche()).isEmpty();
        assertThat(PortAuswahlPruefung.pruefe(List.of("werkzeug"), "api", List.of(s3, ki), "B").abbrueche())
                .hasSize(2);
        assertThat(PortAuswahlPruefung.pruefe(List.of("werkzeug"), "worker", List.of(s3, ki), "B").abbrueche())
                .hasSize(2);
        assertThat(PortAuswahlPruefung.pruefe(List.of("werkzeug", "prod"), "kommando",
                List.of(s3, ki), "B").abbrueche()).hasSize(2);
        assertThat(PortAuswahlPruefung.pruefe(List.of("werkzeug", "lokal"), "kommando",
                List.of(s3, ki), "B").abbrueche()).hasSize(2);
        assertThat(PortAuswahlPruefung.pruefe(List.of("werkzeug"), "migration",
                List.of(s3, ki), "B").abbrueche()).hasSize(2);
    }
}
