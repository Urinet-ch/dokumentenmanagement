package ch.urinet.archiv.mandant;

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

/** Scheitert schon der Start (falscher Zugang für den Eigentümer), endet das Admin-Kommando mit 3, nicht mit 1. */
@Tag("start-3")
@QuarkusMainTest
@TestProfile(MandantKommandoStartfehlerTest.FalscherEigentuemer.class)
class MandantKommandoStartfehlerTest {

    public static class FalscherEigentuemer implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of(
                    "quarkus.liquibase.username", "kein_eigentuemer",
                    "quarkus.liquibase.password", "falsch",
                    "quarkus.keycloak.devservices.enabled", "false",
                    "quarkus.oidc.tenant-enabled", "false",
                    "quarkus.compose.devservices.enabled", "false",
                    "quarkus.s3.aws.credentials.static-provider.access-key-id", "attrappe-schluessel-id",
                    "quarkus.s3.aws.credentials.static-provider.secret-access-key", "attrappe-geheimnis");
        }
    }

    @AfterAll
    static void kommandoEinstellungenEntfernen() {
        ArchivMain.KOMMANDO.keySet().forEach(System::clearProperty);
    }

    @Test
    @Launch(value = {"mandant", "anlegen", "probe-startfehler"}, exitCode = 3)
    void startfehler(LaunchResult ergebnis) {
        // Klasse und SQLState der Grundursache, nicht die Treibermeldung mit dem Benutzernamen (SR-B14-08)
        assertThat(ergebnis.getErrorOutput()).contains("Start fehlgeschlagen", "sqlstate=")
                .doesNotContain("kein_eigentuemer", "MANDANT_EXISTIERT");
    }
}
