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
import java.sql.Statement;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@QuarkusTest
class ChatSteuerBewertungMigrationTest {

    @Test
    void leertFreitextInJedemMandantenUndErhaeltBewertungBeimRollback() throws Exception {
        var config = ConfigProvider.getConfig();
        try (Connection verbindung = DriverManager.getConnection(
                config.getValue("quarkus.datasource.jdbc.url", String.class),
                config.getValue("quarkus.datasource.username", String.class),
                config.getValue("quarkus.datasource.password", String.class))) {
            verbindung.setAutoCommit(false);
            for (int mandant = 0; mandant < 2; mandant++) {
                String schema = "test_steuer_bewertung_" + UUID.randomUUID().toString().replace("-", "");
                try {
                    try (Statement sql = verbindung.createStatement()) {
                        sql.execute("create schema " + schema);
                        sql.execute("set search_path to " + schema);
                        sql.execute("create table chat_steuer_bewertung (sterne integer, freitext text)");
                        sql.execute("insert into chat_steuer_bewertung values (2, 'SYNTH-TEXT'), (4, null)");
                    }
                    verbindung.commit();
                    aendern(verbindung, schema, "updateCount");
                    verbindung.commit();
                    pruefen(verbindung, schema);
                    aendern(verbindung, schema, "rollbackCount");
                    verbindung.commit();
                    pruefen(verbindung, schema);
                } finally {
                    try (Statement sql = verbindung.createStatement()) {
                        sql.execute("drop schema if exists " + schema + " cascade");
                    }
                    verbindung.commit();
                }
            }
        }
    }

    private static void aendern(Connection verbindung, String schema, String kommando) throws Exception {
        var datenbank = DatabaseFactory.getInstance().findCorrectDatabaseImplementation(new JdbcConnection(verbindung));
        datenbank.setDefaultSchemaName(schema);
        datenbank.setLiquibaseSchemaName(schema);
        Scope.child(Map.of(
                Scope.Attr.resourceAccessor.name(),
                new ClassLoaderResourceAccessor(ChatSteuerBewertungMigrationTest.class.getClassLoader()),
                Scope.Attr.ui.name(), new LoggerUIService()), () ->
                new CommandScope(kommando)
                        .addArgumentValue("count", 1)
                        .addArgumentValue(DbUrlConnectionArgumentsCommandStep.DATABASE_ARG, datenbank)
                        .addArgumentValue(UpdateCommandStep.CHANGELOG_FILE_ARG,
                                "db/mandant/changesets/189-steuerbewertung-freitext-leeren.xml")
                        .execute());
    }

    private static void pruefen(Connection verbindung, String schema) throws Exception {
        try (Statement sql = verbindung.createStatement();
             ResultSet zeilen = sql.executeQuery("select sterne, freitext from " + schema
                     + ".chat_steuer_bewertung order by sterne")) {
            assertThat(zeilen.next()).isTrue();
            assertThat(zeilen.getInt("sterne")).isEqualTo(2);
            assertThat(zeilen.getString("freitext")).isNull();
            assertThat(zeilen.next()).isTrue();
            assertThat(zeilen.getInt("sterne")).isEqualTo(4);
            assertThat(zeilen.getString("freitext")).isNull();
            assertThat(zeilen.next()).isFalse();
        }
    }
}
