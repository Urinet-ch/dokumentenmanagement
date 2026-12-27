package ch.urinet.archiv.sicherheit;

import ch.urinet.archiv.SzenarienShards;
import ch.urinet.archiv.protokoll.TsaTestRessource;
import io.quarkiverse.cucumber.CucumberOptions;
import io.quarkiverse.cucumber.CucumberQuarkusTest;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import org.junit.jupiter.api.Tag;

import java.util.Map;

@Tag("start-1")
@QuarkusTest
@QuarkusTestResource(TsaTestRessource.class)
@TestProfile(LeseStreamZeitlimitSzenarienTest.KurzesLimit.class)
@CucumberOptions(features = "classpath:features/sicherheit/lesezugriff/stream-zeitlimit.feature",
        glue = "ch.urinet.archiv", tags = SzenarienShards.SHARD_5)
public class LeseStreamZeitlimitSzenarienTest extends CucumberQuarkusTest {

    public static class KurzesLimit implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of("archiv.api-token.lesen.stream-zeitlimit", "PT8S");
        }
    }
}
