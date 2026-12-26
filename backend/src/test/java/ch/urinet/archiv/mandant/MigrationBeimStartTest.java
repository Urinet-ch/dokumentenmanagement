package ch.urinet.archiv.mandant;

import io.agroal.api.AgroalDataSource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

import static org.assertj.core.api.Assertions.assertThat;

/** Der einmalige Migrationslauf bringt bestehende Mandanten-Schemas mit der Eigentümerrolle auf Stand. */
@Tag("start-4")
@QuarkusTest
// gemeinsames Profil mit MandantEigentuemerTest: ein Quarkus-Start für beide Klassen
@TestProfile(MandantEigentuemerTest.ProdRollen.class)
class MigrationBeimStartTest {

    @Inject
    AgroalDataSource datenbank;

    @Test
    void startMigriertAktiveMandanten() throws SQLException {
        try (Connection verbindung = datenbank.getConnection(); Statement befehl = verbindung.createStatement();
             ResultSet tabellen = befehl.executeQuery("select count(*) from pg_tables "
                     + "where schemaname = 'm_probe_start' and tablename in ('dokumentart', 'databasechangelog')")) {
            tabellen.next();
            assertThat(tabellen.getInt(1)).isEqualTo(2);
        }
        try (Connection verbindung = datenbank.getConnection(); Statement befehl = verbindung.createStatement();
             ResultSet eigentuemer = befehl.executeQuery("select tableowner from pg_tables "
                     + "where schemaname = 'm_probe_start' and tablename = 'databasechangelog'")) {
            assertThat(eigentuemer.next()).isTrue();
            assertThat(eigentuemer.getString(1)).isEqualTo("archiv_owner");
        }
    }
}
