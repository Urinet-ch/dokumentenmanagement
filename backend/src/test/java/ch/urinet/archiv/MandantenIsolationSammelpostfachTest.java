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
import org.junit.jupiter.api.Tag;

/** GreenMail-Nachweise zur Mandantentrennung des Sammelpostfachs (Requirement 16.8). */
@QuarkusTest
@Tag("start-3")
@Tag("MandantenIsolationIT")
@QuarkusTestResource(TsaTestRessource.class)
@QuarkusTestResource(KiWireMock.class)
@WithTestResource(value = WerkzeugImageTestRessource.class, scope = TestResourceScope.MATCHING_RESOURCES)
@CucumberOptions(features = "classpath:features/sicherheit/mandanten-sammelpostfach.feature",
        glue = "ch.urinet.archiv", tags = "@MandantenIsolationIT")
public class MandantenIsolationSammelpostfachTest extends CucumberQuarkusTest {

    public static void main(String[] args) {
        runMain(MandantenIsolationSammelpostfachTest.class, args);
    }
}
