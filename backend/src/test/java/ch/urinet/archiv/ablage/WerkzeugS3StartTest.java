package ch.urinet.archiv.ablage;

import ch.urinet.archiv.ArchivMain;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import io.quarkus.test.junit.main.Launch;
import io.quarkus.test.junit.main.LaunchResult;
import io.quarkus.test.junit.main.QuarkusMainTest;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Belegt, dass die S3-Endpunktprüfung tatsächlich als Startbeobachter ausgeführt wird. */
@Tag("start-2")
@QuarkusMainTest
@TestProfile(WerkzeugS3StartTest.UngueltigerEndpunkt.class)
class WerkzeugS3StartTest {

    public static class UngueltigerEndpunkt implements QuarkusTestProfile {
        @Override
        public String getConfigProfile() {
            return "werkzeug";
        }

        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of(
                    "quarkus.profile", "werkzeug",
                    "quarkus.s3.endpoint-override", "https://s3.example.invalid",
                    "quarkus.datasource.active", "false",
                    "quarkus.hibernate-orm.active", "false",
                    "quarkus.liquibase.migrate-at-start", "false",
                    "quarkus.scheduler.enabled", "false",
                    "archiv.db.url-pflicht", "false");
        }
    }

    @AfterAll
    static void kommandoEinstellungenEntfernen() {
        ArchivMain.KOMMANDO.keySet().forEach(System::clearProperty);
    }

    @Test
    @Launch(value = {"restore"}, exitCode = 3)
    void startBrichtWegenNichtLokalerS3AdresseAb(LaunchResult ergebnis) {
        assertThat(ergebnis.getErrorOutput())
                .contains("Mac-Werkzeug verlangt einen expliziten lokalen S3-Endpunkt");
    }
}
