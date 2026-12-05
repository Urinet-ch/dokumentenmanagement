package ch.urinet.archiv.steuer.adapter.out.persistence;

import io.quarkiverse.cucumber.CucumberOptions;
import io.quarkiverse.cucumber.CucumberQuarkusTest;
import io.quarkus.test.junit.QuarkusTest;

/** Expliziter Runner für den Reihenfolgenachweis; regulär laufen die Szenarien in SzenarienRestTest. */
@QuarkusTest
@CucumberOptions(features = "classpath:features/steuerunterlagen/steuerkategorien-konfiguration.feature",
        glue = "ch.urinet.archiv", tags = "@spec-11")
public class SteuerkategorienReihenfolgeIT extends CucumberQuarkusTest {
}
