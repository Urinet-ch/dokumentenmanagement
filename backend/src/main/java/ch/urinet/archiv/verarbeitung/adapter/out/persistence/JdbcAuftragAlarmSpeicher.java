package ch.urinet.archiv.verarbeitung.adapter.out.persistence;

import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.verarbeitung.application.AuftragAlarm;
import ch.urinet.archiv.verarbeitung.application.AuftragAlarmSpeicher;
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
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;

@ApplicationScoped
public class JdbcAuftragAlarmSpeicher implements AuftragAlarmSpeicher {
    private static final Logger LOG = Logger.getLogger(JdbcAuftragAlarmSpeicher.class);
    private static final int MAX_EINTRAEGE = 200;
    private final Instance<AgroalDataSource> datenquelle;
    private record Eintrag(long id, AuftragAlarm alarm) { }

    public JdbcAuftragAlarmSpeicher(Instance<AgroalDataSource> datenquelle) {
        this.datenquelle = datenquelle;
    }

    @Override
    public void melden(MandantCode mandant, Consumer<Buendel> versenden) {
        QuarkusTransaction.requiringNew().timeout(120).run(() -> {
            try (Connection verbindung = datenquelle.get().getConnection()) {
                aufraeumen(verbindung, mandant);
                if (!taktSperren(verbindung, mandant)) {
                    return;
                }
                List<Eintrag> eintraege = offene(verbindung, mandant);
                if (eintraege.isEmpty()) {
                    return;
                }
                long gesamtzahl;
                try (PreparedStatement zaehlen = verbindung.prepareStatement(
                        "select count(*) from public.auftrag_alarm where mandant = ? and gemeldet is null")) {
                    zaehlen.setString(1, mandant.wert());
                    try (ResultSet zeile = zaehlen.executeQuery()) {
                        zeile.next();
                        gesamtzahl = zeile.getLong(1);
                    }
                }
                versenden.accept(new Buendel(gesamtzahl, eintraege.stream().map(Eintrag::alarm).toList()));
                try (PreparedStatement markieren = verbindung.prepareStatement(
                        "update public.auftrag_alarm set gemeldet = clock_timestamp() where mandant = ? "
                                + "and id = any(?::bigint[]) and gemeldet is null");
                     PreparedStatement takt = verbindung.prepareStatement(
                             "update public.auftrag_alarm_takt set zuletzt_gemeldet = clock_timestamp() where mandant = ?")) {
                    markieren.setString(1, mandant.wert());
                    markieren.setArray(2, verbindung.createArrayOf("bigint",
                            eintraege.stream().map(Eintrag::id).toArray()));
                    if (markieren.executeUpdate() != eintraege.size()) {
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

    private void aufraeumen(Connection verbindung, MandantCode mandant) throws SQLException {
        try (PreparedStatement loeschen = verbindung.prepareStatement(
                "delete from public.auftrag_alarm where mandant = ? "
                        + "and gemeldet < clock_timestamp() - interval '90 days'")) {
            loeschen.setString(1, mandant.wert());
            loeschen.executeUpdate();
        }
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

    private List<Eintrag> offene(Connection verbindung, MandantCode mandant) throws SQLException {
        List<Eintrag> auftraege = new ArrayList<>();
        try (PreparedStatement abfrage = verbindung.prepareStatement(
                "select id, auftrag_id, typ, zeitpunkt, fehler_id from public.auftrag_alarm "
                        + "where mandant = ? and gemeldet is null order by id limit ? for update")) {
            abfrage.setString(1, mandant.wert());
            abfrage.setInt(2, MAX_EINTRAEGE);
            try (ResultSet zeile = abfrage.executeQuery()) {
                while (zeile.next()) {
                    long id = zeile.getLong("auftrag_id");
                    AuftragTyp typ;
                    try {
                        typ = new AuftragTyp(zeile.getString("typ"));
                    } catch (IllegalArgumentException e) {
                        LOG.warnf("Auftrag %d hat einen ungültigen Typ", id);
                        typ = new AuftragTyp("UNBEKANNT");
                    }
                    auftraege.add(new Eintrag(zeile.getLong("id"), new AuftragAlarm(id, typ,
                            zeile.getObject("zeitpunkt", OffsetDateTime.class).toInstant(),
                            Optional.ofNullable(zeile.getObject("fehler_id", UUID.class)))));
                }
            }
        }
        return auftraege;
    }
}
