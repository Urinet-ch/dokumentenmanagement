package ch.urinet.archiv;

import ch.urinet.archiv.verarbeitung.adapter.out.ocr.WerkzeugImageTestRessource;
import io.quarkiverse.cucumber.CucumberQuarkusTest;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;

/** Runner ohne feste Cucumber-Optionen für gezielte lokale Läufe. */
@QuarkusTest
@QuarkusTestResource(value = WerkzeugImageTestRessource.class, restrictToAnnotatedClass = true)
public class LokaleSzenarienIT extends CucumberQuarkusTest {
}
