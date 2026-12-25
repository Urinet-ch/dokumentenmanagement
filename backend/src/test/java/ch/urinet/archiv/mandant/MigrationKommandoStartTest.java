package ch.urinet.archiv.mandant;

import ch.urinet.archiv.ArchivMain;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import io.quarkus.test.junit.main.LaunchResult;
import io.quarkus.test.junit.main.QuarkusMainLauncher;
import io.quarkus.test.junit.main.QuarkusMainTest;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.ServerSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Das Migrationskommando startet mit den Secrets aus Compose und migriert auch bestehende Mandanten. */
@Tag("start-3")
@QuarkusMainTest
@TestProfile(MigrationKommandoStartTest.ProduktivMigration.class)
class MigrationKommandoStartTest {

    private static final String PORT = "archiv.test.migration-db-port";
    private static final String APP = "archiv_app";
    private static final String APP_PASSWORT = "synthetic-app-database-password-not-a-secret";
    private static Path secrets;

    public static class ProduktivMigration implements QuarkusTestProfile {
        @Override
        public String getConfigProfile() {
            return "prod";
        }

        @Override
        public Map<String, String> getConfigOverrides() {
            Map<String, String> werte = new HashMap<>();
            werte.put("smallrye.config.source.file.locations", secrets().toString());
            werte.put("archiv.secrets.pflicht", "archiv_db_app");
            werte.put("archiv.rolle", "migration");
            werte.put("quarkus.datasource.devservices.username", "quarkus");
            werte.put("quarkus.datasource.devservices.password", "dev-nur-test");
            werte.put("quarkus.datasource.devservices.db-name", "quarkus");
            werte.put("quarkus.datasource.devservices.port", port());
            werte.put("archiv.api-token.vertrauenswuerdige-proxies", "127.0.0.1/32");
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

    private static synchronized Path secrets() {
        if (secrets == null) {
            try {
                secrets = Files.createTempDirectory("migration-secrets-");
                Path vorlagen = Path.of("src/test/resources/secrets-test/vollstaendig");
                for (String datei : new String[]{"archiv_db_app", "archiv_db_owner", "namenssperre_salz"}) {
                    Files.copy(vorlagen.resolve(datei), secrets.resolve(datei));
                }
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
        return secrets;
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
    static void kommandoEinstellungenEntfernen() throws IOException {
        ArchivMain.KOMMANDO.keySet().forEach(System::clearProperty);
        ArchivMain.MIGRATION.keySet().forEach(System::clearProperty);
        System.clearProperty(PORT);
        if (secrets != null) {
            for (String datei : new String[]{"archiv_db_app", "archiv_db_owner", "namenssperre_salz"}) {
                Files.deleteIfExists(secrets.resolve(datei));
            }
            Files.delete(secrets);
        }
    }

    @Test
    void datenbankMigrierenFuehrtLiquibaseMitEigentuemerAus(QuarkusMainLauncher starter) throws SQLException, IOException {
        erfolgreich(starter);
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

        try (Connection verbindung = eigentuemer(); Statement sql = verbindung.createStatement()) {
            sql.execute("create schema m_probe");
            sql.execute("insert into public.mandant (code, name, schema_name, bucket) "
                    + "values ('probe', 'Probe', 'm_probe', 'probe-bucket')");
        }
        erfolgreich(starter);

        // Stand vor 200–202 nachstellen, damit der echte Migrationslauf den Backfill auf Bestand ausführt.
        try (Connection verbindung = eigentuemer(); Statement sql = verbindung.createStatement()) {
            sql.execute("drop trigger dokument_archiviert_zeit_schuetzen on m_probe.dokument");
            sql.execute("drop function m_probe.dokument_archiviert_zeit_schuetzen()");
            sql.execute("alter table m_probe.chat_nachricht drop column kontext_dokumente");
            sql.execute("delete from m_probe.databasechangelog where id in "
                    + "('200-dokument-schutz-statuswechsel', '201-chat-kontext-dokumente', '202-chat-kontext-bestand')");
            sql.execute("""
                    insert into m_probe.chat_gespraech
                        (id, benutzer, titel, erstellt, geaendert, verlauf_vollstaendig)
                    values ('00000000-0000-0000-0000-000000000001', 'probe', 'Probe', now(), now(), true)
                    """);
            sql.execute("""
                    insert into m_probe.chat_nachricht
                        (gespraech_id, rolle, inhalt, werkzeuge, quellen, status, zeit, kontext_vollstaendig)
                    values
                        ('00000000-0000-0000-0000-000000000001', 'ASSISTENT', 'Probe',
                         '[{"name":"dokument_zeigen","dokumentIds":["00000000-0000-0000-0000-000000000002"]}]',
                         '[]', 'OK', now(), true),
                        ('00000000-0000-0000-0000-000000000001', 'ASSISTENT', 'Probe',
                         '[]', '[]', 'OK', now(), true)
                    """);
        }
        erfolgreich(starter);
        try (Connection verbindung = eigentuemer(); Statement sql = verbindung.createStatement();
             ResultSet zeile = sql.executeQuery("""
                     select (select count(*) from m_probe.databasechangelog
                             where id in ('200-dokument-schutz-statuswechsel', '201-chat-kontext-dokumente',
                                          '202-chat-kontext-bestand') and exectype = 'EXECUTED'),
                            (select kontext_dokumente::text from m_probe.chat_nachricht order by id desc limit 1)
                     """)) {
            assertThat(zeile.next()).isTrue();
            assertThat(zeile.getInt(1)).isEqualTo(3);
            assertThat(zeile.getString(2)).contains("00000000-0000-0000-0000-000000000002");
        }
        Files.delete(secrets().resolve("archiv_db_owner"));
        LaunchResult ohneEigentuemer = starter.launch("datenbank", "migrieren");
        assertThat(ohneEigentuemer.exitCode()).isEqualTo(3);
        assertThat(ohneEigentuemer.getErrorOutput()).contains("Start fehlgeschlagen", "archiv_db_owner");
    }

    private static void erfolgreich(QuarkusMainLauncher starter) {
        LaunchResult ergebnis = starter.launch("datenbank", "migrieren");
        assertThat(ergebnis.exitCode()).as(ergebnis.getErrorOutput()).isZero();
        assertThat(ergebnis.getErrorOutput()).doesNotContain("Start fehlgeschlagen");
    }

    private static Connection eigentuemer() throws SQLException {
        return DriverManager.getConnection("jdbc:postgresql://localhost:" + port() + "/quarkus",
                "archiv_owner", "attrappe-owner");
    }
}
