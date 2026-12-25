package ch.urinet.archiv.sicherheit.application;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class TailnetWegTest {

    @Test
    void verlangtDasEinzelneMerkmalVomVertrauenswuerdigenPeer() {
        TailnetWeg weg = new TailnetWeg(new QuellAdresse(List.of("192.0.2.10/32")));

        assertThat(weg.istTailnet("192.0.2.10", List.of("tailnet"))).isTrue();
        assertThat(weg.istTailnet("192.0.2.10", List.of("tailnet", "tailnet"))).isFalse();
        assertThat(weg.istTailnet("192.0.2.11", List.of("tailnet"))).isFalse();
        assertThat(weg.istTailnet("192.0.2.10", List.of())).isFalse();
    }
}
