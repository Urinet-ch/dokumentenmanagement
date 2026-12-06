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
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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

    @Test
    void verbietetFreitextUndIndiziertNurPraeziseZeitenInJedemMandanten() throws Exception {
        var config = ConfigProvider.getConfig();
        try (Connection verbindung = DriverManager.getConnection(
                config.getValue("quarkus.datasource.jdbc.url", String.class),
                config.getValue("quarkus.datasource.username", String.class),
                config.getValue("quarkus.datasource.password", String.class))) {
            verbindung.setAutoCommit(false);
            for (int mandant = 0; mandant < 2; mandant++) {
                String schema = "test_steuer_schutz_" + UUID.randomUUID().toString().replace("-", "");
                try {
                    try (Statement sql = verbindung.createStatement()) {
                        sql.execute("create schema " + schema);
                        sql.execute("set search_path to " + schema);
                        sql.execute("create table chat_steuer_bewertung (lauf_id uuid primary key, freitext text, "
                                + "zeit timestamptz not null)");
                        sql.execute("insert into chat_steuer_bewertung values "
                                + "('00000000-0000-0000-0000-000000000001', null, '2026-07-01 22:30:45+00'), "
                                + "('00000000-0000-0000-0000-000000000002', null, '2026-07-01 22:00:00+00')");
                    }
                    verbindung.commit();
                    aendern(verbindung, schema, "updateCount", "191-steuerbewertung-schutz.xml");
                    verbindung.commit();
                    try (Statement sql = verbindung.createStatement()) {
                        var savepoint = verbindung.setSavepoint();
                        assertThatThrownBy(() -> sql.execute("update chat_steuer_bewertung set freitext = 'SYNTH'"))
                                .isInstanceOfSatisfying(SQLException.class,
                                        fehler -> assertThat(fehler.getSQLState()).isEqualTo("23514"));
                        verbindung.rollback(savepoint);
                        assertThatThrownBy(() -> sql.execute("insert into chat_steuer_bewertung values "
                                + "('00000000-0000-0000-0000-000000000003', 'SYNTH', now())"))
                                .isInstanceOfSatisfying(SQLException.class,
                                        fehler -> assertThat(fehler.getSQLState()).isEqualTo("23514"));
                        verbindung.rollback(savepoint);
                        sql.execute("set enable_seqscan = off");
                        try (ResultSet plan = sql.executeQuery("explain select lauf_id from chat_steuer_bewertung "
                                + "where zeit <> (date_trunc('day', zeit at time zone 'Europe/Zurich') "
                                + "at time zone 'Europe/Zurich')")) {
                            assertThat(plan.next()).isTrue();
                            assertThat(plan.getString(1)).contains("chat_steuer_bewertung_praezise_ix");
                        }
                        try (ResultSet zeilen = sql.executeQuery("select count(*) from chat_steuer_bewertung "
                                + "where zeit <> (date_trunc('day', zeit at time zone 'Europe/Zurich') "
                                + "at time zone 'Europe/Zurich')")) {
                            assertThat(zeilen.next()).isTrue();
                            assertThat(zeilen.getInt(1)).isEqualTo(1);
                        }
                        try (ResultSet zeilen = sql.executeQuery("select count(*) from (values "
                                + "('2026-03-29 00:30:00+00'::timestamptz), "
                                + "('2026-03-29 01:30:00+00'::timestamptz), "
                                + "('2026-10-25 00:30:00+00'::timestamptz), "
                                + "('2026-10-25 01:30:00+00'::timestamptz)) t(zeit) "
                                + "where date_trunc('day', zeit, 'Europe/Zurich') <> "
                                + "(date_trunc('day', zeit at time zone 'Europe/Zurich') "
                                + "at time zone 'Europe/Zurich')")) {
                            assertThat(zeilen.next()).isTrue();
                            assertThat(zeilen.getInt(1)).isZero();
                        }
                        sql.execute("reset enable_seqscan");
                    }
                    verbindung.commit();
                    aendern(verbindung, schema, "rollbackCount", "191-steuerbewertung-schutz.xml");
                    verbindung.commit();
                    try (Statement sql = verbindung.createStatement()) {
                        assertThat(sql.executeUpdate("update chat_steuer_bewertung set freitext = 'SYNTH'"))
                                .isEqualTo(2);
                    }
                    verbindung.commit();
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

    private static void aendern(Connection verbindung, String schema, String kommando) throws Exception {
        aendern(verbindung, schema, kommando, "189-steuerbewertung-freitext-leeren.xml");
    }

    private static void aendern(Connection verbindung, String schema, String kommando, String changelog) throws Exception {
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
                                "db/mandant/changesets/" + changelog)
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
