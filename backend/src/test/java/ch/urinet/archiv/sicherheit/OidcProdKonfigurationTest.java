package ch.urinet.archiv.sicherheit;

import io.smallrye.config.PropertiesConfigSource;
import io.smallrye.config.SmallRyeConfigBuilder;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("spec-16")
class OidcProdKonfigurationTest {

    @Test
    void prodVerwendetInterneEndpunkteUndPrueftDenOeffentlichenIssuer() throws IOException {
        var config = new SmallRyeConfigBuilder().withProfile("prod").addDefaultInterceptors()
                .withSources(new PropertiesConfigSource(
                        getClass().getClassLoader().getResource("application.properties")))
                .build();

        assertThat(config.getValue("quarkus.oidc.auth-server-url", String.class))
                .isEqualTo("http://kc-intern:8080/realms/urinet-archiv");
        assertThat(config.getValue("quarkus.oidc.discovery-enabled", boolean.class)).isFalse();
        assertThat(config.getValue("quarkus.oidc.jwks-path", String.class))
                .isEqualTo("protocol/openid-connect/certs");
        assertThat(config.getValue("quarkus.oidc.health.enabled", boolean.class)).isFalse();
        assertThat(config.getValue("archiv.oidc.jwks-bereitschaft.enabled", boolean.class)).isTrue();
        assertThat(config.getValue("quarkus.oidc.token.issuer", String.class))
                .isEqualTo(config.getValue("archiv.oidc.public-issuer", String.class))
                .endsWith("/realms/urinet-archiv");
        assertThat(config.getValue("quarkus.smallrye-openapi.security-scheme", String.class)).isEqualTo("oidc");
        assertThat(config.getValue("quarkus.smallrye-openapi.oidc-open-id-connect-url", String.class))
                .isEqualTo(config.getValue("archiv.oidc.public-issuer", String.class)
                        + "/.well-known/openid-configuration");
    }
}
