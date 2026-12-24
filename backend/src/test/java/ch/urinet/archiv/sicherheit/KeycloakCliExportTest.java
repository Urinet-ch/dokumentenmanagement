package ch.urinet.archiv.sicherheit;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.testcontainers.containers.Container.ExecResult;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.utility.MountableFile;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

class KeycloakCliExportTest {

    private static final String CLIENT_SECRET = "cli-export-only-synthetic-secret";
    private static final String REALM = "urinet-archiv";
    private static final ObjectMapper JSON = new ObjectMapper();

    @Test
    void cliExportEnthaeltDenKonfiguriertenClientSecretWert(@TempDir Path temp) throws Exception {
        ObjectNode realm = (ObjectNode) JSON.readTree(Path.of("../deploy/keycloak/realm-export.json").toFile());
        var clients = realm.withArray("clients");
        boolean gefunden = false;
        for (var client : clients) {
            if (client instanceof ObjectNode objekt && "archiv-verwaltung".equals(objekt.path("clientId").asText())) {
                objekt.put("secret", CLIENT_SECRET);
                gefunden = true;
            }
        }
        assertThat(gefunden).isTrue();
        Path importDatei = temp.resolve("realm-export.json");
        JSON.writeValue(importDatei.toFile(), realm);

        String ablauf = """
                set -eu
                /opt/keycloak/bin/kc.sh start-dev --import-realm &
                server=$!
                while [ ! -f /tmp/export-cli-trigger ]; do sleep 0.1; done
                kill -TERM "$server"
                wait "$server" || true
                /opt/keycloak/bin/kc.sh export --dir /tmp/export-cli --realm urinet-archiv
                touch /tmp/export-cli-done
                sleep 60
                """;
        try (GenericContainer<?> keycloak = new GenericContainer<>(ExportKeycloak.image())
                .withCreateContainerCmdModifier(cmd -> cmd.withEntrypoint("sh"))
                .withCommand("-c", ablauf)
                .withEnv("KC_BOOTSTRAP_ADMIN_USERNAME", ExportKeycloak.ADMIN)
                .withEnv("KC_BOOTSTRAP_ADMIN_PASSWORD", ExportKeycloak.ADMIN_PASSWORT)
                .withEnv("GOOGLE_CLIENT_ID", "synthetische-google-client-id.apps.test")
                .withEnv("GOOGLE_CLIENT_SECRET", "synthetischer-google-testwert")
                .withEnv("ARCHIV_BASIS_URL", ExportKeycloak.PWA_TEST_URL)
                .withEnv("ARCHIV_PASSKEY_RP_ID", "localhost")
                .withCopyFileToContainer(MountableFile.forHostPath(importDatei.toAbsolutePath()),
                        "/opt/keycloak/data/import/realm-export.json")
                .withCopyFileToContainer(ExportKeycloak.passwortliste(), ExportKeycloak.PASSWORTLISTE_ZIEL)
                .withExposedPorts(8080)
                .waitingFor(Wait.forHttp("/realms/" + REALM + "/.well-known/openid-configuration")
                        .forPort(8080).forStatusCode(200).withStartupTimeout(Duration.ofMinutes(3)))) {
            keycloak.start();
            keycloak.copyFileToContainer(org.testcontainers.images.builder.Transferable.of(""),
                    "/tmp/export-cli-trigger");
            warteAufExport(keycloak);
            ExecResult secretImExport = keycloak.execInContainer("grep", "-R", "-F", "-q",
                    CLIENT_SECRET, "/tmp/export-cli");
            assertThat(secretImExport.getExitCode()).isZero();
        }
    }

    private static void warteAufExport(GenericContainer<?> keycloak) throws Exception {
        for (int versuch = 0; versuch < 600; versuch++) {
            ExecResult status = keycloak.execInContainer("/bin/sh", "-c", "test -f /tmp/export-cli-done");
            if (status.getExitCode() == 0) {
                return;
            }
            Thread.sleep(100);
        }
        throw new AssertionError("Keycloak-CLI-Export wurde nicht abgeschlossen.");
    }
}
