package ch.urinet.archiv.verarbeitung;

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

import static org.assertj.core.api.Assertions.assertThat;

@QuarkusTest
class AuftragAlarmMigrationTest {
    @Test
    void migrationUndStatuswechselOhneZusatzrechte() throws Exception {
        String suffix = Long.toHexString(System.nanoTime());
        String name = "probe_alarm_" + suffix;
        String rolle = "probe_alarm_rolle_" + suffix;
        try (Connection admin = verbinden(null); Statement sql = admin.createStatement()) {
            sql.execute("create database " + name);
            try {
                sql.execute("create role " + rolle);
                try (Connection probe = verbinden(name); Statement befehl = probe.createStatement()) {
                    befehl.execute("create table public.mandant (code text primary key)");
                    befehl.execute("insert into public.mandant values ('urinet'), ('vhf-gsk')");
                    befehl.execute("""
                            create table public.auftrag (id bigint primary key, mandant text, typ text,
                                status text, beendet timestamptz, fehler text)
                            """);
                    befehl.execute("""
                            insert into public.auftrag values
                                (1, 'urinet', 'TEST', 'FEHLER', null, null),
                                (2, 'vhf-gsk', 'TEST', 'FEHLER', null, null),
                                (3, 'urinet', 'TEST', 'OFFEN', null, null),
                                (4, 'vhf-gsk', 'TEST', 'OFFEN', null, null)
                            """);
                    var datenbank = DatabaseFactory.getInstance()
                            .findCorrectDatabaseImplementation(new JdbcConnection(probe));
                    var liquibase = new Liquibase("db/public/changesets/230-auftrag-alarm.xml",
                            new ClassLoaderResourceAccessor(getClass().getClassLoader()), datenbank);
                    liquibase.update();

                    assertThat(anzahl(befehl, "select count(*) from public.auftrag_alarm")).isZero();
                    assertThat(anzahl(befehl, """
                            select count(*) from pg_proc p join pg_class t on t.oid = 'public.auftrag_alarm'::regclass
                            where p.oid = 'public.auftrag_alarm_neuer_fehler()'::regprocedure
                              and p.proowner = t.relowner and p.prosecdef
                              and p.proconfig @> array['search_path=pg_catalog, public, pg_temp']
                            """)).isEqualTo(1);
                    befehl.execute("grant usage on schema public to " + rolle);
                    befehl.execute("grant select (id), update (status) on public.auftrag to " + rolle);
                    assertThat(anzahl(befehl, "select count(*) where has_function_privilege('" + rolle
                            + "', 'public.auftrag_alarm_neuer_fehler()', 'EXECUTE')")).isZero();
                    assertThat(anzahl(befehl, "select count(*) where has_table_privilege('" + rolle
                            + "', 'public.auftrag_alarm', 'INSERT')")).isZero();
                    befehl.execute("set role " + rolle);
                    try {
                        assertThat(befehl.executeUpdate("update public.auftrag set status = 'FEHLER' where id in (3, 4)"))
                                .isEqualTo(2);
                    } finally {
                        befehl.execute("reset role");
                    }
                    assertThat(anzahl(befehl, "select count(*) from public.auftrag_alarm where auftrag_id in (3, 4)"))
                            .isEqualTo(2);
                }
            } finally {
                sql.execute("drop database " + name);
                sql.execute("drop role if exists " + rolle);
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
