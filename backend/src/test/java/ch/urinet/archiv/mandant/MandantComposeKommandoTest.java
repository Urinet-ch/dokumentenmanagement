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
import org.yaml.snakeyaml.Yaml;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.ServerSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("start-3")
@QuarkusMainTest
@TestProfile(MandantComposeKommandoTest.ProduktivKommando.class)
class MandantComposeKommandoTest {

    private static Path secrets;
    private static String port;
    private static final List<String> MIGRATION_SECRETS = List.of(
            "archiv_db_app", "archiv_db_owner", "namenssperre_salz");
    private static final List<String> OPTIONALE_SECRETS = List.of("archiv_data_key", "archiv_data_key_vorher");
    private static final List<String> S3_SECRETS = List.of("s3_app_zugang_id", "s3_app_zugang_geheimnis");
    private static final String EXPORT_ID = "00000000-0000-4000-8000-000000000001";

    public static class ProduktivKommando implements QuarkusTestProfile {
        @Override
        public String getConfigProfile() {
            return "prod";
        }

        @Override
        public Map<String, String> getConfigOverrides() {
            Map<String, String> werte = new HashMap<>();
            werte.put("smallrye.config.source.file.locations", secrets().toString());
            werte.put("archiv.secrets.pflicht", "archiv_db_app,s3_app_zugang_id,s3_app_zugang_geheimnis");
            werte.put("archiv.kommando.api-token-aktiv", "false");
            werte.put("quarkus.datasource.devservices.username", "quarkus");
            werte.put("quarkus.datasource.devservices.password", "dev-nur-test");
            werte.put("quarkus.datasource.devservices.db-name", "quarkus");
            werte.put("quarkus.datasource.devservices.port", port());
            werte.put("archiv.api-token.vertrauenswuerdige-proxies", "127.0.0.1/32");
            werte.put("quarkus.datasource.devservices.init-script-path", "db-test/rollen-aus-secrets.sql");
            werte.put("quarkus.oidc.tenant-enabled", "false");
            werte.put("quarkus.quinoa", "false");
            werte.put("archiv.tsa.dienste", "sgpki,freetsa");
            werte.put("archiv.arbeit.verzeichnis", Path.of("target", "arbeit-mandant-compose")
                    .toAbsolutePath().toString());
            werte.put("quarkus.s3.endpoint-override", "http://localhost:${archiv.entwicklung.minio-port}");
            werte.put("quarkus.s3.aws.region", "us-east-1");
            werte.put("quarkus.s3.aws.credentials.static-provider.access-key-id", "${s3_app_zugang_id}");
            werte.put("quarkus.s3.aws.credentials.static-provider.secret-access-key", "${s3_app_zugang_geheimnis}");
            return werte;
        }
    }

    private static synchronized Path secrets() {
        if (secrets == null) {
            try {
                secrets = Files.createTempDirectory("mandant-compose-secrets-");
                Path vorlagen = Path.of("src/test/resources/secrets-test/vollstaendig");
                for (String datei : MIGRATION_SECRETS) {
                    Files.copy(vorlagen.resolve(datei), secrets.resolve(datei));
                }
                for (String datei : OPTIONALE_SECRETS) {
                    Files.createFile(secrets.resolve(datei));
                }
                s3DateienAnlegen();
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
        return secrets;
    }

    private static synchronized String port() {
        if (port == null) {
            try (ServerSocket frei = new ServerSocket(0)) {
                port = Integer.toString(frei.getLocalPort());
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
        return port;
    }

    private static void s3DateienAnlegen() throws IOException {
        Map<?, ?> compose = new Yaml().load(Files.readString(Path.of("compose-devservices.yml")));
        Map<?, ?> dienste = (Map<?, ?>) compose.get("services");
        Map<?, ?> minio = (Map<?, ?>) dienste.get("minio");
        Map<?, ?> umgebung = (Map<?, ?>) minio.get("environment");
        Files.writeString(secrets.resolve(S3_SECRETS.get(0)), umgebung.get("MINIO_ROOT_USER").toString());
        Files.writeString(secrets.resolve(S3_SECRETS.get(1)), umgebung.get("MINIO_ROOT_PASSWORD").toString());
    }

    @Test
    void datenschluesselKommandoStartetImProduktionsprofil(QuarkusMainLauncher starter) throws IOException {
        LaunchResult migration = starter.launch("datenbank", "migrieren");
        assertThat(migration.exitCode()).as(migration.getErrorOutput()).isZero();
        ArchivMain.MIGRATION.keySet().forEach(System::clearProperty);
        Path datei = secrets().resolve("archiv_data_key");
        String attrappe = Base64.getEncoder().encodeToString(new byte[32]);
        Files.writeString(datei, attrappe);
        try {
            LaunchResult ergebnis = starter.launch("datenschluessel", "neu-verschluesseln");
            assertThat(ergebnis.exitCode()).as(ergebnis.getErrorOutput()).isZero();
            assertThat(ergebnis.getOutput()).contains("Trockenlauf:", "Sammelpostfach: geprüft=")
                    .doesNotContain(attrappe);
            assertThat(ergebnis.getErrorOutput()).doesNotContain(attrappe);
        } finally {
            Files.writeString(datei, "");
        }
    }

    @Test
    void anlageUndAbbauStartenMitDenEingebundenenDateien(QuarkusMainLauncher starter)
            throws IOException, SQLException {
        LaunchResult migration = starter.launch("datenbank", "migrieren");
        assertThat(migration.exitCode()).as(migration.getErrorOutput()).isZero();
        ArchivMain.MIGRATION.keySet().forEach(System::clearProperty);

        for (String datei : S3_SECRETS) {
            Files.delete(secrets().resolve(datei));
            LaunchResult fehlend = starter.launch("mandant", "anlegen", "probe-kommando");
            assertThat(fehlend.exitCode()).isEqualTo(3);
            assertThat(fehlend.getErrorOutput()).contains(datei);
            LaunchResult abbauFehlend = starter.launch("mandant", "abbauen", "probe-kommando", "--nach-export",
                    EXPORT_ID, "--dry-run");
            assertThat(abbauFehlend.exitCode()).isEqualTo(3);
            assertThat(abbauFehlend.getErrorOutput()).contains(datei);
            s3DateienAnlegen();
        }

        LaunchResult anlage = starter.launch("mandant", "anlegen", "probe-kommando");
        assertThat(anlage.exitCode()).as(anlage.getErrorOutput()).isZero();
        assertThat(anlage.getOutput()).contains("Mandant probe-kommando angelegt");
        try (var verbindung = DriverManager.getConnection("jdbc:postgresql://localhost:" + port() + "/quarkus",
                "archiv_owner", "attrappe-owner"); var sql = verbindung.createStatement()) {
            assertThat(sql.executeUpdate("""
                    update public.mandant set aktiv = false, deaktiviert_am = now(),
                        vollexport_bestaetigt = '00000000-0000-4000-8000-000000000001',
                        abbau_wer = 'probe', abbau_grund = 'probe'
                    where code = 'probe-kommando'
                    """)).isEqualTo(1);
        }
        LaunchResult abbau = starter.launch("mandant", "abbauen", "probe-kommando", "--nach-export",
                EXPORT_ID, "--dry-run");
        assertThat(abbau.exitCode()).as(abbau.getErrorOutput()).isZero();
        assertThat(abbau.getOutput()).contains("TROCKENLAUF");
    }

    @AfterAll
    static void aufraeumen() throws IOException {
        ArchivMain.KOMMANDO.keySet().forEach(System::clearProperty);
        ArchivMain.MIGRATION.keySet().forEach(System::clearProperty);
        if (secrets != null) {
            for (String datei : MIGRATION_SECRETS) {
                Files.deleteIfExists(secrets.resolve(datei));
            }
            for (String datei : S3_SECRETS) {
                Files.deleteIfExists(secrets.resolve(datei));
            }
            for (String datei : OPTIONALE_SECRETS) {
                Files.deleteIfExists(secrets.resolve(datei));
            }
            Files.delete(secrets);
        }
    }
}
