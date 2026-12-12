package ch.urinet.archiv.verarbeitung;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Collection;
import java.util.HashSet;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

public final class AuftragRestPruefung {
    private AuftragRestPruefung() {
    }

    public static Set<Long> bestand(DataSource datenbank) throws SQLException {
        Set<Long> ids = new HashSet<>();
        try (Connection c = datenbank.getConnection();
             Statement s = c.createStatement();
             ResultSet rs = s.executeQuery("select id from public.auftrag")) {
            while (rs.next()) {
                ids.add(rs.getLong(1));
            }
        }
        return ids;
    }

    public static void keineNeuen(DataSource datenbank, Set<Long> vorher) throws SQLException {
        Set<Long> rest = bestand(datenbank);
        rest.removeAll(vorher);
        assertThat(rest).as("Nach dem Test verbliebene Aufträge").isEmpty();
    }

    public static void loeschen(DataSource datenbank, Collection<Long> ids) throws SQLException {
        try (Connection c = datenbank.getConnection();
             PreparedStatement s = c.prepareStatement("delete from public.auftrag where id = ?")) {
            for (long id : ids) {
                s.setLong(1, id);
                s.executeUpdate();
            }
        }
    }
}
