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
import java.sql.Statement;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@QuarkusTest
class ChatKontextMigrationTest {

    @Test
    void uebernimmtKontextdatenInJedemMandanten() throws Exception {
        var config = ConfigProvider.getConfig();
        try (Connection verbindung = DriverManager.getConnection(
                config.getValue("quarkus.datasource.jdbc.url", String.class),
                config.getValue("quarkus.datasource.username", String.class),
                config.getValue("quarkus.datasource.password", String.class))) {
            verbindung.setAutoCommit(false);
            for (int mandant = 0; mandant < 2; mandant++) {
                String schema = "test_chat_kontext_" + UUID.randomUUID().toString().replace("-", "");
                try {
                    try (Statement sql = verbindung.createStatement()) {
                        sql.execute("create schema " + schema);
                        sql.execute("set search_path to " + schema);
                        sql.execute("create table chat_gespraech (id integer primary key, verlauf_vollstaendig boolean)");
                        sql.execute("create table chat_nachricht (id integer primary key, gespraech_id integer, "
                                + "rolle text, werkzeuge jsonb, quellen jsonb, kontext_vollstaendig boolean)");
                    }
                    verbindung.commit();
                    aendern(verbindung, schema, "updateCount", "201-chat-kontext-dokumente.xml");
                    try (Statement sql = verbindung.createStatement()) {
                        sql.execute("insert into chat_gespraech values (1, true), (2, false)");
                        sql.execute("""
                                insert into chat_nachricht values
                                (1, 1, 'ASSISTENT',
                                 '[{"name":"dokument_zeigen","dokumentIds":["00000000-0000-0000-0000-000000000001"]}]',
                                 '[{"wissen":{},"dokumente":[{"link":"/dokument/00000000-0000-0000-0000-000000000002"}]}]',
                                 true, null),
                                (2, 1, 'ASSISTENT', '[]', '[]', true, null),
                                (3, 1, 'ASSISTENT', '[{"name":"kennzahl","dokumentIds":[]}]', '[]', true, null),
                                (4, 1, 'ASSISTENT', '[]', '[]', true, null),
                                (5, 2, 'ASSISTENT', '[]', '[]', true, null)
                                """);
                    }
                    verbindung.commit();
                    aendern(verbindung, schema, "updateCount", "202-chat-kontext-bestand.xml");
                    try (Statement sql = verbindung.createStatement();
                         var zeilen = sql.executeQuery("select kontext_dokumente::text from chat_nachricht order by id")) {
                        assertThat(zeilen.next()).isTrue();
                        assertThat(zeilen.getString(1)).isEqualTo("[]");
                        assertThat(zeilen.next()).isTrue();
                        assertThat(zeilen.getString(1)).contains("00000000-0000-0000-0000-000000000001",
                                "00000000-0000-0000-0000-000000000002");
                        assertThat(zeilen.next()).isTrue();
                        assertThat(zeilen.getString(1)).contains("00000000-0000-0000-0000-000000000001",
                                "00000000-0000-0000-0000-000000000002");
                        assertThat(zeilen.next()).isTrue();
                        assertThat(zeilen.getString(1)).isNull();
                        assertThat(zeilen.next()).isTrue();
                        assertThat(zeilen.getString(1)).isNull();
                        assertThat(zeilen.next()).isFalse();
                    }
                    aendern(verbindung, schema, "rollbackCount", "202-chat-kontext-bestand.xml");
                    aendern(verbindung, schema, "rollbackCount", "201-chat-kontext-dokumente.xml");
                    try (Statement sql = verbindung.createStatement();
                         var zeilen = sql.executeQuery("select kontext_dokumente::text from chat_nachricht where id = 2")) {
                        assertThat(zeilen.next()).isTrue();
                        assertThat(zeilen.getString(1)).contains("00000000-0000-0000-0000-000000000001",
                                "00000000-0000-0000-0000-000000000002");
                    }
                    aendern(verbindung, schema, "updateCount", "201-chat-kontext-dokumente.xml");
                    aendern(verbindung, schema, "updateCount", "202-chat-kontext-bestand.xml");
                    try (Statement sql = verbindung.createStatement();
                         var zeilen = sql.executeQuery("select kontext_dokumente::text from chat_nachricht where id = 2")) {
                        assertThat(zeilen.next()).isTrue();
                        assertThat(zeilen.getString(1)).contains("00000000-0000-0000-0000-000000000001",
                                "00000000-0000-0000-0000-000000000002");
                    }
                } finally {
                    verbindung.rollback();
                    try (Statement sql = verbindung.createStatement()) {
                        sql.execute("drop schema if exists " + schema + " cascade");
                    }
                    verbindung.commit();
                }
            }
        }
    }

    private static void aendern(Connection verbindung, String schema, String kommando, String changelog) throws Exception {
        var datenbank = DatabaseFactory.getInstance().findCorrectDatabaseImplementation(new JdbcConnection(verbindung));
        datenbank.setDefaultSchemaName(schema);
        datenbank.setLiquibaseSchemaName(schema);
        Scope.child(Map.of(
                Scope.Attr.resourceAccessor.name(),
                new ClassLoaderResourceAccessor(ChatKontextMigrationTest.class.getClassLoader()),
                Scope.Attr.ui.name(), new LoggerUIService()), () ->
                new CommandScope(kommando)
                        .addArgumentValue("count", 1)
                        .addArgumentValue(DbUrlConnectionArgumentsCommandStep.DATABASE_ARG, datenbank)
                        .addArgumentValue(UpdateCommandStep.CHANGELOG_FILE_ARG, "db/mandant/changesets/" + changelog)
                        .execute());
        verbindung.commit();
    }
}
