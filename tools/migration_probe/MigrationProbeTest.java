package ch.urinet.archiv.gemeinsam;

import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import io.quarkus.test.junit.QuarkusTest;
import liquibase.Scope;
import liquibase.command.CommandScope;
import liquibase.command.core.UpdateCommandStep;
import liquibase.command.core.helpers.DbUrlConnectionArgumentsCommandStep;
import liquibase.database.Database;
import liquibase.database.DatabaseFactory;
import liquibase.database.jvm.JdbcConnection;
import liquibase.resource.ClassLoaderResourceAccessor;
import liquibase.ui.LoggerUIService;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

@QuarkusTest
@TestProfile(MigrationProbeTest.ProbeProfil.class)
class MigrationProbeTest {

    private static final String JDBC = System.getProperty("archiv.migration.probe.jdbc-url");
    private static final String PROBE_URL = JDBC.replace(
            "ApplicationName=archiv-migration-probe",
            "ApplicationName=archiv-migration-probe-lock-sampler");
    private static final ClassLoaderResourceAccessor RESOURCES =
            new ClassLoaderResourceAccessor(MigrationProbeTest.class.getClassLoader());

    @Test
    void sperrenmessungBeendetSamplerUndBehaltStaerksteSperre() throws Exception {
        CountDownLatch ersteMessung = new CountDownLatch(1);
        AtomicInteger messungen = new AtomicInteger();
        SperrenMessung sperren = new SperrenMessung(() -> {
            messungen.incrementAndGet();
            ersteMessung.countDown();
        });

        sperren.start();
        assertThat(ersteMessung.await(2, TimeUnit.SECONDS)).isTrue();
        long start = System.nanoTime();
        sperren.stop();
        long stopDauerMillis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
        int nachStop = messungen.get();
        TimeUnit.MILLISECONDS.sleep(60);

        assertThat(stopDauerMillis).isLessThan(1_500);
        assertThat(messungen.get()).isEqualTo(nachStop);
        sperren.sperreBeobachtet("RowExclusiveLock");
        sperren.sperreBeobachtet("AccessExclusiveLock");
        sperren.sperreBeobachtet("AccessShareLock");
        assertThat(sperren.strongestLockMode()).isEqualTo("AccessExclusiveLock");
    }

    public static class ProbeProfil implements QuarkusTestProfile {
        @Override
        public String getConfigProfile() {
            return "test";
        }

        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.ofEntries(
                    Map.entry("quarkus.datasource.jdbc.url", JDBC),
                    Map.entry("quarkus.datasource.username", "postgres"),
                    Map.entry("quarkus.datasource.password", ""),
                    Map.entry("quarkus.datasource.devservices.enabled", "false"),
                    Map.entry("quarkus.s3.aws.credentials.static-provider.access-key-id", "probe-access-key"),
                    Map.entry("quarkus.s3.aws.credentials.static-provider.secret-access-key", "probe-secret-key"),
                    Map.entry("quarkus.liquibase.migrate-at-start", "false"),
                    Map.entry("quarkus.hibernate-orm.schema-management.strategy", "none"),
                    Map.entry("quarkus.keycloak.devservices.enabled", "false"),
                    Map.entry("quarkus.oidc.tenant-enabled", "false"),
                    Map.entry("quarkus.compose.devservices.enabled", "false"),
                    Map.entry("quarkus.scheduler.enabled", "false"),
                    Map.entry("archiv.rolle", "worker"),
                    Map.entry("quarkus.quinoa.enabled", "false"));
        }
    }

    @Test
    void migrationenAusfuehren() throws Exception {
        String scope = System.getProperty("archiv.migration.probe.scope");
        List<String> schemas = switch (scope) {
            case "public" -> List.of("public");
            case "mandanten" -> List.of("m_probe_a", "m_probe_b");
            case "alle" -> List.of("public", "m_probe_a", "m_probe_b");
            default -> throw new IllegalArgumentException("Unbekannter Probeumfang");
        };
        List<String> changesets = new ArrayList<>();
        for (String schema : schemas) {
            String changelog = schema.equals("public")
                    ? "db/public/changelog.xml" : "db/mandant/changelog.xml";
            changesets.addAll(migrieren(schema, changelog));
        }
        System.out.println("MIGRATION_PROBE_COUNT|" + changesets.size());
    }

    private static List<String> migrieren(String schema, String changelog) throws Exception {
        assertThat(schema).matches("[a-z0-9_]+");
        List<String> gelaufen = new ArrayList<>();
        while (true) {
            Set<String> vorher = ausgefuehrte(schema);
            SperrenMessung sperren = new SperrenMessung();
            long start = System.nanoTime();
            sperren.start();
            try (Connection connection = verbindung(JDBC);
                 Statement statement = connection.createStatement()) {
                statement.execute("set search_path to " + schema);
                Database database = DatabaseFactory.getInstance()
                        .findCorrectDatabaseImplementation(new JdbcConnection(connection));
                database.setDefaultSchemaName(schema);
                database.setLiquibaseSchemaName(schema);
                Scope.child(Map.of(
                        Scope.Attr.resourceAccessor.name(), RESOURCES,
                        Scope.Attr.ui.name(), new LoggerUIService()), () ->
                        new CommandScope("updateCount")
                                .addArgumentValue(DbUrlConnectionArgumentsCommandStep.DATABASE_ARG, database)
                                .addArgumentValue(UpdateCommandStep.CHANGELOG_FILE_ARG, changelog)
                                .addArgumentValue("count", 1)
                                .execute());
            } finally {
                sperren.stop();
            }
            long dauer = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
            Set<String> nachher = ausgefuehrte(schema);
            nachher.removeAll(vorher);
            if (nachher.isEmpty()) {
                System.out.println("MIGRATION_PROBE_NOOP|" + schema + "|" + dauer);
                break;
            }
            assertThat(nachher).as("Pro Update genau ein Changeset in %s", schema).hasSize(1);
            String ausgefuehrt = nachher.iterator().next();
            String[] teile = ausgefuehrt.split("\\|", -1);
            assertThat(teile).hasSize(3);
            String bericht = "MIGRATION_PROBE_CHANGESET|" + schema + "|" + teile[0] + "|"
                    + teile[1] + "|" + dauer + "|" + sperren.samples() + "|"
                    + sperren.maxGranted() + "|" + sperren.maxWaiting() + "|"
                    + sperren.maxRelations() + "|" + sperren.strongestLockMode();
            System.out.println(bericht);
            gelaufen.add(bericht);
        }
        return gelaufen;
    }

    private static Set<String> ausgefuehrte(String schema) throws SQLException {
        Set<String> ids = new HashSet<>();
        try (Connection connection = verbindung(JDBC);
             var tables = connection.getMetaData().getTables(null, schema, "databasechangelog", null)) {
            if (!tables.next()) {
                return ids;
            }
            try (Statement statement = connection.createStatement();
                 ResultSet rows = statement.executeQuery(
                         "select id, filename, author from " + schema + ".databasechangelog")) {
                while (rows.next()) {
                    ids.add(rows.getString(1) + "|" + rows.getString(2) + "|" + rows.getString(3));
                }
            }
        }
        return ids;
    }

    private static Connection verbindung(String url) throws SQLException {
        return DriverManager.getConnection(url, "postgres", "");
    }

    private static final class SperrenMessung {
        private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor();
        private final Runnable messung;
        private final AtomicInteger samples = new AtomicInteger();
        private final AtomicInteger granted = new AtomicInteger();
        private final AtomicInteger waiting = new AtomicInteger();
        private final AtomicInteger relations = new AtomicInteger();
        private final AtomicReference<RuntimeException> failure = new AtomicReference<>();
        private final AtomicReference<String> strongestLockMode =
                new AtomicReference<>("nicht erfasst");

        SperrenMessung() {
            this.messung = this::probe;
        }

        SperrenMessung(Runnable messung) {
            this.messung = messung;
        }

        void start() {
            scheduler.scheduleAtFixedRate(messung, 0, 20, TimeUnit.MILLISECONDS);
        }

        private void probe() {
            String query = """
                    select count(*) filter (where l.granted),
                           count(*) filter (where not l.granted),
                           count(distinct l.relation) filter (where l.granted)
                    from pg_locks l
                    join pg_stat_activity a using (pid)
                    where a.application_name = 'archiv-migration-probe'
                    """;
            String staerksteSperre = """
                    select l.mode
                    from pg_locks l
                    join pg_stat_activity a using (pid)
                    where a.application_name = 'archiv-migration-probe'
                      and l.locktype = 'relation'
                      and l.granted
                    order by case l.mode
                        when 'AccessShareLock' then 1
                        when 'RowShareLock' then 2
                        when 'RowExclusiveLock' then 3
                        when 'ShareUpdateExclusiveLock' then 4
                        when 'ShareLock' then 5
                        when 'ShareRowExclusiveLock' then 6
                        when 'ExclusiveLock' then 7
                        when 'AccessExclusiveLock' then 8
                        else 0
                    end desc
                    limit 1
                    """;
            try (Connection connection = verbindung(PROBE_URL);
                 Statement statement = connection.createStatement()) {
                try (ResultSet row = statement.executeQuery(query)) {
                    if (row.next()) {
                        samples.incrementAndGet();
                        granted.accumulateAndGet(row.getInt(1), Math::max);
                        waiting.accumulateAndGet(row.getInt(2), Math::max);
                        relations.accumulateAndGet(row.getInt(3), Math::max);
                    }
                }
                try (ResultSet row = statement.executeQuery(staerksteSperre)) {
                    if (row.next()) {
                        String mode = row.getString(1);
                        sperreBeobachtet(mode);
                    }
                }
            } catch (SQLException e) {
                failure.compareAndSet(null,
                        new IllegalStateException("PostgreSQL-Sperren konnten nicht gemessen werden", e));
            }
        }

        private void sperreBeobachtet(String mode) {
            strongestLockMode.updateAndGet(current ->
                    sperrstufe(mode) > sperrstufe(current) ? mode : current);
        }

        void stop() throws InterruptedException {
            scheduler.shutdown();
            if (!scheduler.awaitTermination(2, TimeUnit.SECONDS)) {
                scheduler.shutdownNow();
                if (!scheduler.awaitTermination(2, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("Die Sperrenmessung wurde nicht beendet.");
                }
            }
            if (failure.get() != null) {
                throw failure.get();
            }
        }

        private static int sperrstufe(String mode) {
            return switch (mode) {
                case "AccessShareLock" -> 1;
                case "RowShareLock" -> 2;
                case "RowExclusiveLock" -> 3;
                case "ShareUpdateExclusiveLock" -> 4;
                case "ShareLock" -> 5;
                case "ShareRowExclusiveLock" -> 6;
                case "ExclusiveLock" -> 7;
                case "AccessExclusiveLock" -> 8;
                default -> 0;
            };
        }

        int samples() {
            return samples.get();
        }

        int maxGranted() {
            return granted.get();
        }

        int maxWaiting() {
            return waiting.get();
        }

        int maxRelations() {
            return relations.get();
        }

        String strongestLockMode() {
            return strongestLockMode.get();
        }
    }
}
