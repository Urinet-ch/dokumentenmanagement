package ch.urinet.archiv.mandant;

import io.agroal.api.AgroalDataSource;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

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

    @Test
    void ausgelieheneVerbindungStehtAufPublic() throws SQLException {
        // Mehrere Verbindungen gleichzeitig halten: Welche physische Verbindung der Pool danach ausleiht, ist
        // nicht garantiert; geprüft wird, dass jede ausgeliehene Verbindung auf public steht.
        for (int runde = 0; runde < 5; runde++) {
            List<Connection> gehalten = new ArrayList<>();
            try {
                for (int i = 0; i < 3; i++) {
                    Connection verbindung = datenbank.getConnection();
                    gehalten.add(verbindung);
                    verbindung.setSchema("information_schema");
                    assertThat(wert(verbindung, "select current_schema()")).isEqualTo("information_schema");
                }
            } finally {
                schliesse(gehalten);
            }
            try {
                for (int i = 0; i < 3; i++) {
                    Connection verbindung = datenbank.getConnection();
                    gehalten.add(verbindung);
                    assertThat(wert(verbindung, "select current_schema()")).isEqualTo("public");
                }
            } finally {
                schliesse(gehalten);
            }
        }
    }

    private static void schliesse(List<Connection> verbindungen) throws SQLException {
        SQLException fehler = null;
        for (Connection verbindung : verbindungen) {
            try {
                verbindung.close();
            } catch (SQLException e) {
                fehler = e;
            }
        }
        verbindungen.clear();
        if (fehler != null) {
            throw fehler;
        }
    }

    private static String wert(Connection verbindung, String sql) throws SQLException {
        try (Statement befehl = verbindung.createStatement(); ResultSet zeile = befehl.executeQuery(sql)) {
            zeile.next();
            return zeile.getString(1);
        }
    }
}
