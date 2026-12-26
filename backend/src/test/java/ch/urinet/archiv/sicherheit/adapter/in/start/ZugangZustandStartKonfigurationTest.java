package ch.urinet.archiv.sicherheit.adapter.in.start;

import io.smallrye.config.PropertiesConfigSource;
import io.smallrye.config.SmallRyeConfigBuilder;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ZugangZustandStartKonfigurationTest {

    @Test
    @Tag("spec-16")
    @Tag("req-10.2")
    void leererNotausUmgebungswertWirdNichtDurchDenStandardErsetzt() {
        for (String wert : new String[] {"", " "}) {
            var config = new SmallRyeConfigBuilder()
                    .withSources(new PropertiesConfigSource(Map.of("ARCHIV_NUR_TAILNET_NOTAUS", wert), "test"))
                    .build();
            var roh = config.getConfigValue("ARCHIV_NUR_TAILNET_NOTAUS");

            assertThatThrownBy(() -> ZugangZustandStart.notausAktiv("aus", roh))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("ARCHIV_NUR_TAILNET_NOTAUS");
        }
    }
}
