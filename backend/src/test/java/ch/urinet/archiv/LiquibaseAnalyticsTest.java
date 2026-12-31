package ch.urinet.archiv;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

class LiquibaseAnalyticsTest {

    @Test
    void deaktiviertLiquibaseAnalyticsAuchWennDieSystemeigenschaftAktivGesetztIst() throws Exception {
        String classpath = System.getProperty("surefire.test.class.path", System.getProperty("java.class.path"));
        Process probe = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-Dliquibase.analytics.enabled=true", "-cp", classpath, LiquibaseAnalyticsProbe.class.getName())
                .redirectErrorStream(true).start();

        if (!probe.waitFor(10, TimeUnit.SECONDS)) {
            probe.destroyForcibly();
            throw new AssertionError("Liquibase-Analytics-Probe hat nicht beendet.");
        }
        String ausgabe = new String(probe.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertThat(probe.exitValue()).isZero();
        assertThat(ausgabe).contains("false");
    }
}
