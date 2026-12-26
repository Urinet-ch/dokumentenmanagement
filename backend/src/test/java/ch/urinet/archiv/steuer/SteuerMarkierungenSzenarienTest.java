package ch.urinet.archiv.steuer;

import ch.urinet.archiv.protokoll.TsaTestRessource;
import ch.urinet.archiv.verarbeitung.adapter.out.ocr.WerkzeugImageTestRessource;
import io.quarkiverse.cucumber.CucumberOptions;
import io.quarkiverse.cucumber.CucumberQuarkusTest;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import org.junit.jupiter.api.Tag;

@QuarkusTest
@Tag("start-2")
@QuarkusTestResource(TsaTestRessource.class)
@QuarkusTestResource(value = WerkzeugImageTestRessource.class, restrictToAnnotatedClass = true)
@CucumberOptions(features = "classpath:features/steuerunterlagen",
        glue = "ch.urinet.archiv", tags = "@spec-11 and not @browser and not @steuer-chat")
public class SteuerMarkierungenSzenarienTest extends CucumberQuarkusTest {
}
