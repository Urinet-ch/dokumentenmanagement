package ch.urinet.archiv.mandant;

import ch.urinet.archiv.mandant.application.MandantProvisionierung;
import ch.urinet.archiv.mandant.domain.MandantCode;
import io.agroal.api.AgroalDataSource;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import liquibase.Liquibase;
import liquibase.database.Database;
import liquibase.database.DatabaseFactory;
import liquibase.database.jvm.JdbcConnection;
import liquibase.resource.ClassLoaderResourceAccessor;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@QuarkusTest
class SteuerMappeChangesetTest {
    private static final MandantCode MANDANT = new MandantCode("urinet");

    @Inject MandantProvisionierung provisionierung;
    @Inject Instance<AgroalDataSource> datenbank;

    @Test
    void rollbackBrichtBeiVorhandenenMappenmetadatenAb() throws Exception {
        if (wert("select count(*) from public.mandant where code = '" + MANDANT.wert() + "'").equals("0")) {
            provisionierung.anlegen(MANDANT.wert(), null, null);
        }
        UUID id = UUID.randomUUID();
        ausfuehren("insert into " + MANDANT.schema()
                + ".steuer_mappe (id, steuerjahr, status, benutzer, rolle, fehlermeldung) "
                + "values ('" + id + "', 2026, 'FEHLER', 'synthetisch', 'INHABER', 'synthetischer Fehler')");
        try {
            assertThatThrownBy(() -> rollback(MANDANT.schema()))
                    .hasMessageContaining("Rollback 180-steuer-mappe würde Mappenmetadaten verlieren");
            assertThat(wert("select count(*) from " + MANDANT.schema() + ".steuer_mappe where id = '" + id + "'"))
                    .isEqualTo("1");
        } finally {
            ausfuehren("delete from " + MANDANT.schema() + ".steuer_mappe where id = '" + id + "'");
        }
    }

    private void rollback(String schema) throws Exception {
        try (Connection verbindung = datenbank.get().getConnection()) {
            verbindung.setAutoCommit(false);
            try (Statement befehl = verbindung.createStatement()) {
                befehl.execute("set search_path to " + schema);
            }
            try {
                Database datenbankLiquibase = DatabaseFactory.getInstance()
                        .findCorrectDatabaseImplementation(new JdbcConnection(verbindung));
                datenbankLiquibase.setDefaultSchemaName(schema);
                datenbankLiquibase.setLiquibaseSchemaName(schema);
                Liquibase liquibase = new Liquibase("db/mandant/changelog.xml",
                        new ClassLoaderResourceAccessor(getClass().getClassLoader()), datenbankLiquibase);
                liquibase.getDatabaseChangeLog().getChangeSets().stream()
                        .filter(changeSet -> changeSet.getId().equals("180-steuer-mappe"))
                        .findFirst().orElseThrow().rollback(datenbankLiquibase);
            } finally {
                verbindung.rollback();
                verbindung.setAutoCommit(true);
            }
        }
    }

    private void ausfuehren(String sql) throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection(); Statement befehl = verbindung.createStatement()) {
            befehl.executeUpdate(sql);
        }
    }

    private String wert(String sql) throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection(); Statement befehl = verbindung.createStatement();
             ResultSet zeile = befehl.executeQuery(sql)) {
            assertThat(zeile.next()).isTrue();
            return zeile.getString(1);
        }
    }
}
