package ch.urinet.archiv.gemeinsam.adapter.in.rest;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SicherheitsHeaderRouteTest {

    @Test
    void contentSecurityPolicyBeschraenktRessourcenAufArchivUndIdentitaetsdienst() {
        String richtlinie = SicherheitsHeaderRoute.contentSecurityPolicy(
                "https://auth.example.invalid/realms/archiv");

        assertThat(richtlinie)
                .contains("default-src 'self'")
                .contains("object-src 'none'")
                .contains("script-src 'self'")
                .contains("style-src 'self' 'unsafe-inline'")
                .contains("connect-src 'self' https://auth.example.invalid")
                .contains("frame-src 'self' https://auth.example.invalid")
                .doesNotContain("realms/archiv")
                .doesNotContain("script-src 'unsafe-inline'")
                .doesNotContain("*");
    }

    @Test
    void contentSecurityPolicyLehntUnsichereIdentitaetsdienstAdressenAb() {
        assertThatThrownBy(() -> SicherheitsHeaderRoute.contentSecurityPolicy("file:///tmp/realm"))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> SicherheitsHeaderRoute.contentSecurityPolicy(
                "https://benutzer@auth.example.invalid/realm"))
                .isInstanceOf(IllegalStateException.class);
    }
}
