package ch.urinet.archiv.protokoll.application;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ProtokollZeilenSerialisierungTest {

    @Test
    void manifestiertZwölfHistorientabellen() {
        assertThat(ProtokollZeilenSerialisierung.tabellen()).hasSize(12);
    }
}
