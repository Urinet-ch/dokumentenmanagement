package ch.urinet.archiv.verarbeitung.adapter.out.persistence;

import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.verarbeitung.application.AbgleichAlarmQuelle;
import ch.urinet.archiv.verarbeitung.domain.Befund;
import io.agroal.api.AgroalDataSource;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import org.jboss.logging.Logger;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

@ApplicationScoped
public class JdbcAbgleichAlarmQuelle implements AbgleichAlarmQuelle {
    private static final Logger LOG = Logger.getLogger(JdbcAbgleichAlarmQuelle.class);
    private final Instance<AgroalDataSource> datenquelle;

    public JdbcAbgleichAlarmQuelle(Instance<AgroalDataSource> datenquelle) {
        this.datenquelle = datenquelle;
    }

    @Override
    public List<Befund> offene(MandantCode mandant) {
        String sql = "select split_part(a.schluessel, ':', 1), split_part(a.schluessel, ':', 2), "
                + "split_part(a.schluessel, ':', 3), a.erstmals, t.token_id, t.scope, t.ablauf, t.benutzer, t.ip, "
                + "a.schluessel "
                + "from " + mandant.schema() + ".alarm a left join " + mandant.schema()
                + ".api_token_alarm t on t.schluessel = a.schluessel "
                + "where (starts_with(a.schluessel, ?) or starts_with(a.schluessel, ?) "
                + "or starts_with(a.schluessel, ?) or starts_with(a.schluessel, ?) "
                + "or starts_with(a.schluessel, ?) or starts_with(a.schluessel, ?)) "
                + "and (a.erledigt is null or " + zugangsalarmBleibtMeldbarNachRueckstellung()
                + ") and a.gemeldet is null "
                + "order by (starts_with(a.schluessel, 'apitoken:') and t.schluessel is null), "
                + "a.erstmals, a.schluessel limit 200";
        String erledigenSql = "update " + mandant.schema() + ".alarm a set erledigt = clock_timestamp() "
                + "where a.schluessel = ? and a.erledigt is null and a.gemeldet is null "
                + "and not exists (select 1 from " + mandant.schema()
                + ".api_token_alarm t where t.schluessel = a.schluessel)";
        try (Connection verbindung = datenquelle.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(sql);
             PreparedStatement erledigen = verbindung.prepareStatement(erledigenSql)) {
            abfrage.setString(1, Befund.Quelle.ABGLEICH.praefix());
            abfrage.setString(2, Befund.Quelle.VERWALTUNGSALARM.praefix());
            abfrage.setString(3, Befund.Quelle.SCAN.praefix());
            abfrage.setString(4, Befund.Quelle.APITOKEN.praefix());
            abfrage.setString(5, Befund.Quelle.ZUGANG.praefix());
            abfrage.setString(6, Befund.Quelle.CHAT_BUDGET.praefix());
            try (ResultSet zeilen = abfrage.executeQuery()) {
                List<Befund> befunde = new ArrayList<>();
                while (zeilen.next()) {
                    Befund.Quelle quelle = switch (zeilen.getString(1)) {
                        case "abgleich" -> Befund.Quelle.ABGLEICH;
                        case "verwaltungsalarm" -> Befund.Quelle.VERWALTUNGSALARM;
                        case "scan" -> Befund.Quelle.SCAN;
                        case "apitoken" -> Befund.Quelle.APITOKEN;
                        case "zugang" -> Befund.Quelle.ZUGANG;
                        case "chat_budget" -> Befund.Quelle.CHAT_BUDGET;
                        default -> throw new IllegalStateException("Unbekannte Quelle des Verwaltungsalarms");
                    };
                    if (quelle == Befund.Quelle.APITOKEN && zeilen.getString(5) == null) {
                        erledigen.setString(1, zeilen.getString(10));
                        if (erledigen.executeUpdate() == 1) {
                            LOG.warnf("API-Token-Alarm ohne Detailzeile: mandant=%s id=%s",
                                    mandant.wert(), zeilen.getString(2));
                        }
                        continue;
                    }
                    Befund.TokenDetails token = quelle == Befund.Quelle.APITOKEN
                            ? new Befund.TokenDetails(zeilen.getString(5), zeilen.getString(6),
                            Optional.ofNullable(zeilen.getObject(7, OffsetDateTime.class)).map(OffsetDateTime::toInstant),
                            zeilen.getString(8), Optional.ofNullable(zeilen.getString(9))) : null;
                    befunde.add(new Befund(quelle, zeilen.getString(2), zeilen.getString(3),
                            zeilen.getObject(4, OffsetDateTime.class).toInstant(), token));
                }
                return List.copyOf(befunde);
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Abgleichalarme nicht gelesen", e);
        }
    }

    private static String zugangsalarmBleibtMeldbarNachRueckstellung() {
        return "starts_with(a.schluessel, 'zugang:')";
    }
}
