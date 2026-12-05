package ch.urinet.archiv.gemeinsam.adapter.in.rest;

import io.smallrye.config.SmallRyeConfigBuilder;
import org.eclipse.microprofile.config.Config;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SicherheitsHeaderRouteTest {

    @Test
    void kommandomodusBenoetigtKeineOidcKonfigurationUndRegistriertKeineRoute() {
        Config config = new SmallRyeConfigBuilder().withDefaultValues(Map.of(
                "archiv.rolle", "kommando", "quarkus.http.host-enabled", "false")).build();

        new SicherheitsHeaderRoute(config).einrichten(null);
    }

    @Test
    void dienstOhneOidcKonfigurationWirdAbgelehnt() {
        Config config = new SmallRyeConfigBuilder().withDefaultValues(Map.of("archiv.rolle", "api")).build();
        assertThatThrownBy(() -> new SicherheitsHeaderRoute(config).einrichten(null))
                .isInstanceOf(java.util.NoSuchElementException.class);
    }

    @Test
    void kommandomodusMitHttpBenoetigtOidcKonfiguration() {
        Config config = new SmallRyeConfigBuilder().withDefaultValues(Map.of("archiv.rolle", "kommando")).build();
        assertThatThrownBy(() -> new SicherheitsHeaderRoute(config).einrichten(null))
                .isInstanceOf(java.util.NoSuchElementException.class);
    }

    @Test
    void contentSecurityPolicyBeschraenktRessourcenAufArchivUndIdentitaetsdienst() {
        String richtlinie = SicherheitsHeaderRoute.contentSecurityPolicy(
                "https://auth.example.invalid/realms/archiv");

        assertThat(richtlinie)
                .contains("default-src 'self'")
                .contains("object-src 'none'")
                .contains("script-src 'self'")
                .contains("style-src 'self' 'unsafe-inline'")
                .contains("img-src 'self' data: blob:")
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
