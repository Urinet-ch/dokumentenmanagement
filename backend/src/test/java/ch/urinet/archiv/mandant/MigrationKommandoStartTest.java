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

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.ServerSocket;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Ende-zu-Ende: das Migrationskommando spielt den öffentlichen Changelog mit dem Eigentümer ein. */
@Tag("start-3")
@QuarkusMainTest
@TestProfile(MigrationKommandoStartTest.ProduktivMigration.class)
class MigrationKommandoStartTest {

    private static final String PORT = "archiv.test.migration-db-port";
    private static final String APP = "archiv_app";
    private static final String APP_PASSWORT = "synthetic-app-database-password-not-a-secret";

    public static class ProduktivMigration implements QuarkusTestProfile {
        @Override
        public String getConfigProfile() {
            return "prod";
        }

        @Override
        public Map<String, String> getConfigOverrides() {
            Map<String, String> werte = new HashMap<>();
            werte.put("smallrye.config.source.file.locations",
                    Path.of("src/test/resources/secrets-test/vollstaendig").toAbsolutePath().toString());
            werte.put("archiv.rolle", "migration");
            werte.put("quarkus.datasource.devservices.username", "quarkus");
            werte.put("quarkus.datasource.devservices.password", "dev-nur-test");
            werte.put("quarkus.datasource.devservices.db-name", "quarkus");
            werte.put("quarkus.datasource.devservices.port", port());
            werte.put("quarkus.datasource.devservices.init-script-path", "db-test/rollen-aus-secrets.sql");
            werte.put("quarkus.oidc.tenant-enabled", "false");
            werte.put("quarkus.quinoa", "false");
            werte.put("quarkus.compose.devservices.enabled", "false");
            werte.put("archiv.tsa.dienste", "sgpki,freetsa");
            werte.put("archiv.arbeit.verzeichnis", Path.of("target", "arbeit-migration-kommando")
                    .toAbsolutePath().toString());
            return werte;
        }
    }

    private static synchronized String port() {
        String port = System.getProperty(PORT);
        if (port == null) {
            try (ServerSocket frei = new ServerSocket(0)) {
                port = String.valueOf(frei.getLocalPort());
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            System.setProperty(PORT, port);
        }
        return port;
    }

    @AfterAll
    static void kommandoEinstellungenEntfernen() {
        ArchivMain.KOMMANDO.keySet().forEach(System::clearProperty);
        System.clearProperty(PORT);
    }

    @Test
    @Launch(value = {"datenbank", "migrieren"}, exitCode = 0)
    void datenbankMigrierenFuehrtLiquibaseMitEigentuemerAus(LaunchResult ergebnis) throws SQLException {
        assertThat(ergebnis.getErrorOutput()).doesNotContain("Start fehlgeschlagen");
        try (Connection verbindung = DriverManager.getConnection(
                "jdbc:postgresql://localhost:" + port() + "/quarkus", APP, APP_PASSWORT);
             Statement befehl = verbindung.createStatement();
             ResultSet status = befehl.executeQuery("select count(*), "
                     + "(select tableowner from pg_tables where schemaname = 'public' "
                     + "and tablename = 'databasechangelog') from public.databasechangelog")) {
            assertThat(status.next()).isTrue();
            assertThat(status.getLong(1)).isPositive();
            assertThat(status.getString(2)).isEqualTo("archiv_owner");
        }
    }
}
