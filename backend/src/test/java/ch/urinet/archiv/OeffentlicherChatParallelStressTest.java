package ch.urinet.archiv;

import ch.urinet.archiv.ki.KiWireMock;
import ch.urinet.archiv.protokoll.TsaTestRessource;
import ch.urinet.archiv.verarbeitung.adapter.out.ocr.WerkzeugImageTestRessource;
import io.quarkiverse.cucumber.CucumberOptions;
import io.quarkiverse.cucumber.CucumberQuarkusTest;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.common.TestResourceScope;
import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.util.Map;

/** Expliziter Stresslauf für gleichzeitige öffentliche Chatfragen; nie Teil des normalen Test- oder CI-Laufs. */
@QuarkusTest
@Tag("start-5")
@Tag("szenarien-3")
@TestProfile(OeffentlicherChatParallelStressTest.StressProfil.class)
@QuarkusTestResource(TsaTestRessource.class)
@QuarkusTestResource(KiWireMock.class)
@WithTestResource(value = WerkzeugImageTestRessource.class, scope = TestResourceScope.MATCHING_RESOURCES)
@EnabledIfSystemProperty(named = "archiv.chat.parallel-stress", matches = "true")
@CucumberOptions(features = "classpath:features", glue = "ch.urinet.archiv", tags = "@chat-parallel-stress")
public class OeffentlicherChatParallelStressTest extends CucumberQuarkusTest {

    public static class StressProfil implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of(
                    "archiv.api-token.lesen.anfragen-je-sekunde", "1000",
                    "archiv.api-token.lesen.anfragen-spitze", "1000",
                    "archiv.webseite.grenzen.lesen-je-sekunde", "1000",
                    "archiv.webseite.grenzen.lesen-spitze", "1000",
                    "archiv.webseite.chat.fragen-je-stunde-schluessel", "1000");
        }
    }
}
