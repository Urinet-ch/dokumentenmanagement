package ch.urinet.archiv.steuer;

import ch.urinet.archiv.protokoll.TsaTestRessource;
import io.quarkiverse.cucumber.CucumberOptions;
import io.quarkiverse.cucumber.CucumberQuarkusTest;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;

@QuarkusTest
@QuarkusTestResource(TsaTestRessource.class)
@CucumberOptions(features = "classpath:features/steuerunterlagen/markierungen.feature",
        glue = "ch.urinet.archiv", tags = "@spec-11")
public class SteuerMarkierungenSzenarienTest extends CucumberQuarkusTest {
}
