package ch.urinet.archiv;

import ch.urinet.archiv.verarbeitung.adapter.out.ocr.WerkzeugImageTestRessource;
import io.quarkiverse.cucumber.CucumberQuarkusTest;
import io.quarkus.test.common.TestResourceScope;
import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import org.junit.jupiter.api.Tag;

/** Runner ohne feste Cucumber-Optionen für gezielte lokale Läufe. */
@QuarkusTest
@Tag("start-4")
@WithTestResource(value = WerkzeugImageTestRessource.class, scope = TestResourceScope.MATCHING_RESOURCES)
public class LokaleSzenarienIT extends CucumberQuarkusTest {
}
