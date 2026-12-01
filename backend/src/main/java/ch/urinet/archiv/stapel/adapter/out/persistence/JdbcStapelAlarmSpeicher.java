package ch.urinet.archiv.stapel.adapter.out.persistence;

import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.stapel.application.StapelAlarmSpeicher;
import ch.urinet.archiv.verarbeitung.domain.Befund;
import io.agroal.api.AgroalDataSource;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.transaction.Transactional;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;

@ApplicationScoped
public class JdbcStapelAlarmSpeicher implements StapelAlarmSpeicher {
    private final Instance<AgroalDataSource> datenquelle;

    public JdbcStapelAlarmSpeicher(Instance<AgroalDataSource> datenquelle) {
        this.datenquelle = datenquelle;
    }

    @Override
    @Transactional(Transactional.TxType.REQUIRES_NEW)
    public boolean beanspruchen(MandantCode mandant, Befund befund) {
        String sql = "insert into " + mandant.schema() + ".alarm (schluessel, gemeldet) "
                + "values (?, clock_timestamp()) on conflict (schluessel) do update "
                + "set gemeldet = clock_timestamp() "
                + "where alarm.gemeldet is null or alarm.gemeldet <= clock_timestamp() - interval '24 hours'";
        try (Connection verbindung = datenquelle.get().getConnection();
             PreparedStatement anweisung = verbindung.prepareStatement(sql)) {
            anweisung.setString(1, "stapel:" + befund.gegenstand() + ":" + befund.status());
            return anweisung.executeUpdate() == 1;
        } catch (SQLException e) {
            throw new IllegalStateException("Stapel-Alarm nicht beansprucht", e);
        }
    }
}
