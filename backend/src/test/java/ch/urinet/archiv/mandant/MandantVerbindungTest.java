package ch.urinet.archiv.mandant;

import io.agroal.api.AgroalDataSource;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.RepeatedTest;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Ein Mandanten-Schema bleibt nicht an einer Pool-Verbindung hängen (design.md «Mandant»): Quarkus setzt den Mandanten
 * per {@code Connection.setSchema}, Agroal setzt es bei der Rückgabe nicht zurück; {@code PublicSchemaBeimAusleihen}
 * stellt beim nächsten Ausleihen wieder {@code public} ein.
 */
@QuarkusTest
class MandantVerbindungTest {

    @Inject
    AgroalDataSource datenbank;

    @RepeatedTest(50)
    void ausgelieheneVerbindungStehtAufPublic() throws SQLException {
        Set<Integer> pidsPhase1 = new HashSet<>();
        Set<Integer> pidsPhase2 = new HashSet<>();
        for (int runde = 0; runde < 5; runde++) {
            List<Connection> verbindungen = new ArrayList<>();
            try {
                for (int i = 0; i < 3; i++) {
                    Connection verbindung = datenbank.getConnection();
                    verbindungen.add(verbindung);
                    verbindung.setSchema("information_schema");
                    assertThat(wert(verbindung, "select current_schema()")).isEqualTo("information_schema");
                    pidsPhase1.add(Integer.parseInt(wert(verbindung, "select pg_backend_pid()::text")));
                }
            } finally {
                for (Connection verbindung : verbindungen) {
                    verbindung.close();
                }
            }
        }
        for (int runde = 0; runde < 5; runde++) {
            List<Connection> verbindungen = new ArrayList<>();
            try {
                for (int i = 0; i < 3; i++) {
                    Connection verbindung = datenbank.getConnection();
                    verbindungen.add(verbindung);
                    assertThat(wert(verbindung, "select current_schema()")).isEqualTo("public");
                    pidsPhase2.add(Integer.parseInt(wert(verbindung, "select pg_backend_pid()::text")));
                }
            } finally {
                for (Connection verbindung : verbindungen) {
                    verbindung.close();
                }
            }
        }
        assertThat(pidsPhase2).containsAnyElementsOf(pidsPhase1);
    }

    private static String wert(Connection verbindung, String sql) throws SQLException {
        try (Statement befehl = verbindung.createStatement(); ResultSet zeile = befehl.executeQuery(sql)) {
            zeile.next();
            return zeile.getString(1);
        }
    }
}
