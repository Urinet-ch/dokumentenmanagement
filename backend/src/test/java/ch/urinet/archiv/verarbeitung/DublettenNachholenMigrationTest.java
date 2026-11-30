package ch.urinet.archiv.verarbeitung;

import io.agroal.api.AgroalDataSource;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import liquibase.Liquibase;
import liquibase.database.DatabaseFactory;
import liquibase.database.jvm.JdbcConnection;
import liquibase.resource.ClassLoaderResourceAccessor;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;

import static org.assertj.core.api.Assertions.assertThat;

@QuarkusTest
class DublettenNachholenMigrationTest {

    @Inject
    Instance<AgroalDataSource> datenbank;

    @Test
    void reihtAlteFehlerJeMandantEinUndLaesstFolgeauftraegeBeimRollbackBestehen() throws Exception {
        try (Connection verbindung = datenbank.get().getConnection(); Statement sql = verbindung.createStatement()) {
            sql.execute("create schema probe_dubletten_nachholen");
            try {
                sql.execute("set search_path to probe_dubletten_nachholen");
                sql.execute("""
                        create table auftrag (id bigserial primary key, mandant text, typ text,
                            nutzlast jsonb, status text not null default 'OFFEN')
                        """);
                sql.execute("""
                        insert into auftrag (mandant, typ, nutzlast, status) values
                        ('urinet', 'DUBLETTEN_PRUEFUNG',
                         '{"dokumentId":"00000000-0000-0000-0000-000000000001"}', 'FEHLER'),
                        ('vhf-gsk', 'DUBLETTEN_PRUEFUNG',
                         '{"dokumentId":"00000000-0000-0000-0000-000000000001"}', 'FEHLER'),
                        ('urinet', 'DUBLETTEN_PRUEFUNG', '{"dokumentId":"ungueltig"}', 'FEHLER'),
                        ('urinet', 'ANDERER_TYP',
                         '{"dokumentId":"00000000-0000-0000-0000-000000000001"}', 'FEHLER')
                        """);
                var ziel = DatabaseFactory.getInstance()
                        .findCorrectDatabaseImplementation(new JdbcConnection(verbindung));
                ziel.setDefaultSchemaName("probe_dubletten_nachholen");
                ziel.setLiquibaseSchemaName("probe_dubletten_nachholen");
                var liquibase = new Liquibase("db/public/changesets/046-dublettenpruefung-nachholen.xml",
                        new ClassLoaderResourceAccessor(getClass().getClassLoader()), ziel);
                liquibase.update();
                assertThat(folgeauftraege(sql)).isEqualTo(2);
                liquibase.rollback(1, null);
                assertThat(folgeauftraege(sql)).isEqualTo(2);
                liquibase.update();
                assertThat(folgeauftraege(sql)).isEqualTo(2);
            } finally {
                sql.execute("reset search_path");
                sql.execute("drop schema probe_dubletten_nachholen cascade");
            }
        }
    }

    private static long folgeauftraege(Statement sql) throws Exception {
        try (ResultSet zeile = sql.executeQuery("""
                select count(*) from auftrag neu join auftrag alt
                  on neu.mandant = alt.mandant and neu.nutzlast ->> 'vorgaenger' = cast(alt.id as text)
                where neu.typ = 'DUBLETTEN_PRUEFUNG' and neu.status = 'OFFEN'
                  and neu.nutzlast ->> 'dokumentId' = alt.nutzlast ->> 'dokumentId'
                """)) {
            zeile.next();
            return zeile.getLong(1);
        }
    }
}
