package ch.urinet.archiv.gemeinsam.adapter.in.start;

import io.smallrye.config.PropertiesConfigSource;
import io.smallrye.config.SmallRyeConfig;
import io.smallrye.config.SmallRyeConfigBuilder;
import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.assertj.core.api.Assertions.assertThat;

class WerkzeugProfilKonfigurationTest {

    @Test
    void werkzeugProfilSchaltetBeideNetzwerkschnittstellenAbUndBrauchtKeineS3Zugangsdaten() throws IOException {
        var quelle = getClass().getClassLoader().getResource("application.properties");
        SmallRyeConfig config = new SmallRyeConfigBuilder()
                .withProfile("werkzeug")
                .withSources(new PropertiesConfigSource(quelle))
                .build();

        assertThat(config.getValue("archiv.rolle", String.class)).isEqualTo("kommando");
        assertThat(config.getValue("quarkus.http.host-enabled", Boolean.class)).isFalse();
        assertThat(config.getValue("quarkus.management.host-enabled", Boolean.class)).isFalse();
        assertThat(config.getValue("archiv.kommando.api-token-aktiv", Boolean.class)).isFalse();
        assertThat(config.getValue("quarkus.s3.aws.credentials.type", String.class)).isEqualTo("anonymous");
        assertThat(config.getOptionalValue(
                "quarkus.s3.aws.credentials.static-provider.access-key-id", String.class)).isEmpty();
        assertThat(config.getOptionalValue("archiv.api-token.pepper-datei", String.class)).isEmpty();
    }
}
