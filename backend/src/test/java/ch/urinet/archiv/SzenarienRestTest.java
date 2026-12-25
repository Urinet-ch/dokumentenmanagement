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

/**
 * Java-Runner für die Backend-Szenarien unter {@code features/<fachbereich>/} (tech.md, Tests und Qualität).
 * Die Zeitstempeldienste ({@link TsaTestRessource}) gelten global für alle Quarkus-Tests im Profil {@code test}.
 * Szenarien mit {@code @browser} laufen mit Cucumber.js + Playwright gegen den Prod-Build (frontend/cucumber.mjs).
 * Shard 2 ({@link SzenarienShards#SHARD_2}): alle Szenarien ohne {@link SzenarienShards#ABGRENZUNG} und ohne
 * {@link SzenarienShards#ABGRENZUNG_REST}, auch solche ohne Spec-Tag; diese laufen in {@link SzenarienTest} bzw.
 * {@link SzenarienRest2Test}.
 */
@QuarkusTest
@Tag("szenarien-2")
@QuarkusTestResource(TsaTestRessource.class)
@QuarkusTestResource(KiWireMock.class)
@WithTestResource(value = WerkzeugImageTestRessource.class, scope = TestResourceScope.MATCHING_RESOURCES)
@CucumberOptions(features = "classpath:features", glue = "ch.urinet.archiv",
        tags = SzenarienShards.SHARD_2)
public class SzenarienRestTest extends CucumberQuarkusTest {

    public static void main(String[] args) {
        runMain(SzenarienRestTest.class, args);
    }
}
