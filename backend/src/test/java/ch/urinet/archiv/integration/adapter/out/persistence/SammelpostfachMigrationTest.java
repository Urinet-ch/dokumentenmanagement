package ch.urinet.archiv.integration.adapter.out.persistence;

import io.quarkus.test.junit.QuarkusTest;
import liquibase.Liquibase;
import liquibase.database.DatabaseFactory;
import liquibase.database.jvm.JdbcConnection;
import liquibase.resource.ClassLoaderResourceAccessor;
import org.eclipse.microprofile.config.ConfigProvider;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@QuarkusTest
class SammelpostfachMigrationTest {

    @Test
    void uebernahmeUndRollbackErhaltenListenUndPruefenKennungen() throws Exception {
        mitDatenbank((sql, migration) -> {
            sql.execute("insert into m_alpha.integration_mail values (1, array[' A@EXAMPLE.INVALID '])");
            sql.execute("insert into m_beta.integration_mail values (1, array['b@example.invalid'])");
            migration.update();
            assertThat(anzahl(sql, "select count(*) from public.mail_absender")).isEqualTo(2);
            assertThat(anzahl(sql, "select count(*) from public.mail_absender where adresse = 'a@example.invalid'"
                    + " and mandant_code = 'alpha'")).isEqualTo(1);
            sql.execute("insert into public.mail_absender (adresse, mandant_code) values ('c@example.invalid', 'alpha')");
            sql.execute("insert into public.mail_message_id (message_id_sha256, absender, mandant_code, ziel)"
                    + " values (repeat('a',64), 'a@example.invalid', 'alpha', 'ARCHIVIERT')");
            sql.getConnection().commit();
            assertThatThrownBy(() -> migration.rollback(1, null)).hasMessageContaining("235");
            sql.getConnection().rollback();
            sql.execute("delete from public.mail_message_id");
            sql.getConnection().commit();
            migration.rollback(1, null);
            assertThat(anzahl(sql, "select count(*) from m_alpha.integration_mail "
                    + "where zugelassene_absender @> array['a@example.invalid','c@example.invalid']")).isEqualTo(1);
        });
    }

    @Test
    void uebernahmeBrichtBeiKollisionOhneTeilergebnisAb() throws Exception {
        mitDatenbank((sql, migration) -> {
            sql.execute("insert into m_alpha.integration_mail values (1, array['A@example.invalid'])");
            sql.execute("insert into m_beta.integration_mail values (1, array[' a@example.invalid '])");
            assertThatThrownBy(migration::update).hasMessageContaining("235");
            assertThat(anzahl(sql, "select count(*) where to_regclass('public.mail_absender') is not null")).isZero();
        });
    }

    @Test
    void uebernahmeErfassterMailIdsIstGlobalUndRollbackErhaeltMandanteneintraege() throws Exception {
        mitDatenbank((sql, migration) -> {
            sql.execute("insert into m_alpha.mail_eingang values ('id-alt', 'A@EXAMPLE.INVALID', 'ERFASST'),"
                    + " ('id-quarantaene', 'a@example.invalid', 'QUARANTAENE')");
            sql.execute("insert into m_beta.mail_eingang values ('id-alt', 'b@example.invalid', 'ERFASST')");
            migration.update();
            assertThat(anzahl(sql, "select count(*) from public.mail_message_id")).isEqualTo(1);
            assertThat(anzahl(sql, "select count(*) from public.mail_message_id where message_id_sha256 = "
                    + "encode(sha256(convert_to('id-alt', 'UTF8')), 'hex') and mandant_code = 'alpha'"
                    + " and absender = 'a@example.invalid' and ziel = 'ARCHIVIERT'")).isEqualTo(1);
            sql.getConnection().commit();
            migration.rollback(1, null);
            assertThat(anzahl(sql, "select count(*) from m_alpha.mail_eingang")).isEqualTo(2);
            assertThat(anzahl(sql, "select count(*) from m_beta.mail_eingang")).isEqualTo(1);
        });
    }

    @Test
    void uebernahmeBrichtBeiMehrAlsZwanzigAb() throws Exception {
        mitDatenbank((sql, migration) -> {
            sql.execute("insert into m_alpha.integration_mail select 1, "
                    + "array(select 'a' || i || '@example.invalid' from generate_series(1, 21) i)");
            assertThatThrownBy(migration::update).hasMessageContaining("235");
            assertThat(anzahl(sql, "select count(*) where to_regclass('public.mail_absender') is not null")).isZero();
        });
    }

    private interface Pruefung {
        void ausfuehren(Statement sql, Liquibase migration) throws Exception;
    }

    private void mitDatenbank(Pruefung pruefung) throws Exception {
        String name = "probe_sammel_" + UUID.randomUUID().toString().replace("-", "");
        try (Connection admin = verbinden(null); Statement verwaltung = admin.createStatement()) {
            verwaltung.execute("create database " + name);
            try (Connection probe = verbinden(name); Statement sql = probe.createStatement()) {
                sql.execute("create table public.mandant (code text primary key, schema_name text not null)");
                sql.execute("insert into public.mandant values ('alpha', 'm_alpha'), ('beta', 'm_beta')");
                sql.execute("create schema m_alpha");
                sql.execute("create schema m_beta");
                sql.execute("create table m_alpha.integration_mail (id integer primary key, zugelassene_absender text[])");
                sql.execute("create table m_beta.integration_mail (id integer primary key, zugelassene_absender text[])");
                sql.execute("create table m_alpha.mail_eingang (message_id text, absender text, status text)");
                sql.execute("create table m_beta.mail_eingang (message_id text, absender text, status text)");
                var db = DatabaseFactory.getInstance().findCorrectDatabaseImplementation(new JdbcConnection(probe));
                var migration = new Liquibase("db/public/changesets/235-sammelpostfach.xml",
                        new ClassLoaderResourceAccessor(getClass().getClassLoader()), db);
                pruefung.ausfuehren(sql, migration);
            } finally {
                verwaltung.execute("drop database " + name);
            }
        }
    }

    private static long anzahl(Statement sql, String abfrage) throws SQLException {
        try (ResultSet zeile = sql.executeQuery(abfrage)) {
            assertThat(zeile.next()).isTrue();
            return zeile.getLong(1);
        }
    }

    private static Connection verbinden(String name) throws SQLException {
        var config = ConfigProvider.getConfig();
        String url = config.getValue("quarkus.datasource.jdbc.url", String.class);
        if (name != null) {
            url = url.replaceFirst("/[^/?]+(\\?|$)", "/" + name + "$1");
        }
        return DriverManager.getConnection(url, config.getValue("quarkus.datasource.username", String.class),
                config.getValue("quarkus.datasource.password", String.class));
    }
}
