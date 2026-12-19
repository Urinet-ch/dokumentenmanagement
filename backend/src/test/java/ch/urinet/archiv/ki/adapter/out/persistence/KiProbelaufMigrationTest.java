package ch.urinet.archiv.ki.adapter.out.persistence;

import io.quarkus.test.junit.QuarkusTest;
import liquibase.Scope;
import liquibase.command.CommandScope;
import liquibase.command.core.UpdateCommandStep;
import liquibase.command.core.helpers.DbUrlConnectionArgumentsCommandStep;
import liquibase.database.DatabaseFactory;
import liquibase.database.jvm.JdbcConnection;
import liquibase.resource.ClassLoaderResourceAccessor;
import liquibase.ui.LoggerUIService;
import org.eclipse.microprofile.config.ConfigProvider;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@QuarkusTest
class KiProbelaufMigrationTest {

    private static final String CHANGELOG = "db/mandant/changesets/229-ki-probelauf.xml";
    private static final String RUECKWAERTS = "db/mandant/changesets/235-ki-probelauf-rueckwaerts.xml";
    private static final UUID PROBE_DOKUMENT = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID NORMALES_DOKUMENT = UUID.fromString("00000000-0000-0000-0000-000000000002");
    private static final List<String> OBJEKTE = List.of(
            "ki_probelauf", "ki_probelauf_feld", "ki_probelauf_dokument", "ki_probelauf_bewertung",
            "ki_probelauf_ereignis", "ki_probelauf_aktiv_uq", "ki_probelauf_dokument_dokument_idx");

    @Test
    void changeset229LaesstSichAnwendenZurueckrollenUndErneutAnwenden() throws Exception {
        String schema = "test_ki_probelauf_" + UUID.randomUUID().toString().replace("-", "");
        try (Connection verbindung = verbinden()) {
            verbindung.setAutoCommit(false);
            try (Statement sql = verbindung.createStatement()) {
                sql.execute("create schema " + schema);
                sql.execute("set search_path to " + schema);
                sql.execute("create table dokument (id uuid primary key, ki_vorschlag jsonb)");
            }
            verbindung.commit();
            try {
                aendern(verbindung, schema, "updateCount", CHANGELOG);
                aendern(verbindung, schema, "updateCount", RUECKWAERTS);
                verbindung.commit();
                assertThat(OBJEKTE).allSatisfy(objekt -> assertThat(vorhanden(verbindung, schema, objekt)).isTrue());
                assertThat(vorhanden(verbindung, schema, "dokument")).isTrue();
                befuellen(verbindung, schema);
                verbindung.commit();

                aendern(verbindung, schema, "rollbackCount", RUECKWAERTS);
                verbindung.commit();
                assertThat(OBJEKTE).allSatisfy(objekt -> assertThat(vorhanden(verbindung, schema, objekt)).isTrue());
                assertThat(vorschlagIstNull(verbindung, schema, PROBE_DOKUMENT)).isTrue();
                assertThat(vorschlagIstNull(verbindung, schema, NORMALES_DOKUMENT)).isFalse();
                aendern(verbindung, schema, "rollbackCount", CHANGELOG);
                verbindung.commit();
                assertThat(OBJEKTE).allSatisfy(objekt -> assertThat(vorhanden(verbindung, schema, objekt)).isFalse());
                assertThat(vorhanden(verbindung, schema, "dokument")).isTrue();
                assertThat(vorschlagIstNull(verbindung, schema, PROBE_DOKUMENT)).isTrue();
                assertThat(vorschlagIstNull(verbindung, schema, NORMALES_DOKUMENT)).isFalse();

                aendern(verbindung, schema, "updateCount", CHANGELOG);
                aendern(verbindung, schema, "updateCount", RUECKWAERTS);
                verbindung.commit();
                assertThat(OBJEKTE).allSatisfy(objekt -> assertThat(vorhanden(verbindung, schema, objekt)).isTrue());
            } finally {
                verbindung.rollback();
                try (Statement sql = verbindung.createStatement()) {
                    sql.execute("drop schema if exists " + schema + " cascade");
                }
                verbindung.commit();
            }
        }
    }

    private static void befuellen(Connection verbindung, String schema) throws SQLException {
        UUID lauf = UUID.randomUUID();
        try (Statement sql = verbindung.createStatement()) {
            sql.executeUpdate("insert into " + schema + ".ki_probelauf "
                    + "(id, status, max_dokumente, ablauf_zeitpunkt, konfiguration_version, gestartet_von) "
                    + "values ('" + lauf + "', 'ABGEBROCHEN', 20, now() + interval '1 day', 1, 'test')");
            sql.executeUpdate("insert into " + schema + ".dokument (id, ki_vorschlag) values ('" + PROBE_DOKUMENT
                    + "', '{\"probe\":true,\"probeLauf\":\"" + lauf + "\",\"art\":\"TESTART\"}')");
            sql.executeUpdate("insert into " + schema + ".dokument (id, ki_vorschlag) values ('" + NORMALES_DOKUMENT
                    + "', '{\"art\":\"TESTART\",\"titel\":\"normal\"}')");
            sql.executeUpdate("insert into " + schema + ".ki_probelauf_feld (lauf_id, art, feld) values ('"
                    + lauf + "', 'TESTART', 'titel')");
            sql.executeUpdate("insert into " + schema + ".ki_probelauf_dokument (lauf_id, dokument_id) values ('"
                    + lauf + "', '" + PROBE_DOKUMENT + "')");
            sql.executeUpdate("insert into " + schema
                    + ".ki_probelauf_bewertung (lauf_id, dokument_id, feld, bewertung) values ('"
                    + lauf + "', '" + PROBE_DOKUMENT + "', 'titel', 'UNVERAENDERT')");
            sql.executeUpdate("insert into " + schema
                    + ".ki_probelauf_ereignis (lauf_id, aktion, wer) values ('"
                    + lauf + "', 'GESTARTET', 'test')");
        }
    }

    private static void aendern(Connection verbindung, String schema, String kommando, String changelog) throws Exception {
        var datenbank = DatabaseFactory.getInstance().findCorrectDatabaseImplementation(new JdbcConnection(verbindung));
        datenbank.setDefaultSchemaName(schema);
        datenbank.setLiquibaseSchemaName(schema);
        Scope.child(Map.of(
                Scope.Attr.resourceAccessor.name(),
                new ClassLoaderResourceAccessor(KiProbelaufMigrationTest.class.getClassLoader()),
                Scope.Attr.ui.name(), new LoggerUIService()), () ->
                new CommandScope(kommando)
                        .addArgumentValue("count", 1)
                        .addArgumentValue(DbUrlConnectionArgumentsCommandStep.DATABASE_ARG, datenbank)
                        .addArgumentValue(UpdateCommandStep.CHANGELOG_FILE_ARG, changelog)
                        .execute());
    }

    private static boolean vorhanden(Connection verbindung, String schema, String objekt) throws SQLException {
        try (var abfrage = verbindung.prepareStatement("select to_regclass(?) is not null")) {
            abfrage.setString(1, schema + "." + objekt);
            try (ResultSet zeile = abfrage.executeQuery()) {
                assertThat(zeile.next()).isTrue();
                return zeile.getBoolean(1);
            }
        }
    }

    private static boolean vorschlagIstNull(Connection verbindung, String schema, UUID dokument) throws SQLException {
        try (var abfrage = verbindung.prepareStatement(
                "select ki_vorschlag is null from " + schema + ".dokument where id = ?")) {
            abfrage.setObject(1, dokument);
            try (ResultSet zeile = abfrage.executeQuery()) {
                assertThat(zeile.next()).isTrue();
                return zeile.getBoolean(1);
            }
        }
    }

    private static Connection verbinden() throws SQLException {
        var config = ConfigProvider.getConfig();
        return DriverManager.getConnection(config.getValue("quarkus.datasource.jdbc.url", String.class),
                config.getValue("quarkus.datasource.username", String.class),
                config.getValue("quarkus.datasource.password", String.class));
    }
}
