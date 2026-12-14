package ch.urinet.archiv.sicherheit.adapter.in.start;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ApiTokenAttrappeBeimStartTest {

    @Test
    void deaktiviertesKommandoTokenBrauchtKeineAttrappe() {
        assertThat(ApiTokenAttrappeBeimStart.tokenRolle("kommando", false)).isFalse();
        assertThat(ApiTokenAttrappeBeimStart.tokenRolle("kommando", true)).isTrue();
        assertThat(ApiTokenAttrappeBeimStart.tokenRolle("api", false)).isTrue();
    }
}
