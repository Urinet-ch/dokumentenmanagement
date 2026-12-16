package ch.urinet.archiv.verarbeitung.adapter.out.persistence;

import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.verarbeitung.application.AuftragAlarm;
import ch.urinet.archiv.verarbeitung.application.AuftragAlarmSpeicher;
import ch.urinet.archiv.verarbeitung.domain.AuftragFehler;
import ch.urinet.archiv.verarbeitung.domain.AuftragTyp;
import io.agroal.api.AgroalDataSource;
import io.quarkus.narayana.jta.QuarkusTransaction;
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
import java.util.function.Consumer;

@ApplicationScoped
public class JdbcAuftragAlarmSpeicher implements AuftragAlarmSpeicher {
    private static final Logger LOG = Logger.getLogger(JdbcAuftragAlarmSpeicher.class);
    private final Instance<AgroalDataSource> datenquelle;

    public JdbcAuftragAlarmSpeicher(Instance<AgroalDataSource> datenquelle) {
        this.datenquelle = datenquelle;
    }

    @Override
    public void melden(MandantCode mandant, Consumer<List<AuftragAlarm>> versenden) {
        QuarkusTransaction.requiringNew().run(() -> {
            try (Connection verbindung = datenquelle.get().getConnection()) {
                if (!taktSperren(verbindung, mandant)) {
                    return;
                }
                List<AuftragAlarm> auftraege = offene(verbindung, mandant);
                if (auftraege.isEmpty()) {
                    return;
                }
                versenden.accept(List.copyOf(auftraege));
                try (PreparedStatement markieren = verbindung.prepareStatement(
                        "update public.auftrag set alarm_gemeldet = clock_timestamp() where mandant = ? "
                                + "and id = any(?::bigint[]) and status = 'FEHLER' and alarm_gemeldet is null");
                     PreparedStatement takt = verbindung.prepareStatement(
                             "update public.auftrag_alarm_takt set zuletzt_gemeldet = clock_timestamp() where mandant = ?")) {
                    markieren.setString(1, mandant.wert());
                    markieren.setArray(2, verbindung.createArrayOf("bigint",
                            auftraege.stream().map(AuftragAlarm::id).toArray()));
                    if (markieren.executeUpdate() != auftraege.size()) {
                        throw new IllegalStateException("Auftragsalarme nicht vollständig markiert");
                    }
                    takt.setString(1, mandant.wert());
                    if (takt.executeUpdate() != 1) {
                        throw new IllegalStateException("Auftragsalarm-Takt nicht gespeichert");
                    }
                }
            } catch (SQLException e) {
                throw JdbcAuftragSchlange.fehler("Auftragsalarme nicht gespeichert", e);
            }
        });
    }

    private boolean taktSperren(Connection verbindung, MandantCode mandant) throws SQLException {
        try (PreparedStatement anlegen = verbindung.prepareStatement(
                "insert into public.auftrag_alarm_takt (mandant) values (?) on conflict do nothing")) {
            anlegen.setString(1, mandant.wert());
            anlegen.executeUpdate();
        }
        try (PreparedStatement sperren = verbindung.prepareStatement(
                "select zuletzt_gemeldet is null or zuletzt_gemeldet <= clock_timestamp() - interval '1 hour' "
                        + "from public.auftrag_alarm_takt where mandant = ? for update skip locked")) {
            sperren.setString(1, mandant.wert());
            try (ResultSet zeile = sperren.executeQuery()) {
                return zeile.next() && zeile.getBoolean(1);
            }
        }
    }

    private List<AuftragAlarm> offene(Connection verbindung, MandantCode mandant) throws SQLException {
        List<AuftragAlarm> auftraege = new ArrayList<>();
        try (PreparedStatement abfrage = verbindung.prepareStatement(
                "select id, typ, coalesce(beendet, erstellt) as zeitpunkt, fehler from public.auftrag "
                        + "where mandant = ? and status = 'FEHLER' and alarm_gemeldet is null order by id for update")) {
            abfrage.setString(1, mandant.wert());
            try (ResultSet zeile = abfrage.executeQuery()) {
                while (zeile.next()) {
                    long id = zeile.getLong("id");
                    AuftragTyp typ;
                    try {
                        typ = new AuftragTyp(zeile.getString("typ"));
                    } catch (IllegalArgumentException e) {
                        LOG.warnf("Auftrag %d hat einen ungültigen Typ", id);
                        typ = new AuftragTyp("UNBEKANNT");
                    }
                    auftraege.add(new AuftragAlarm(id, typ,
                            zeile.getObject("zeitpunkt", OffsetDateTime.class).toInstant(),
                            AuftragFehler.lesen(zeile.getString("fehler")).map(AuftragFehler::fehlerId)));
                }
            }
        }
        return auftraege;
    }
}
