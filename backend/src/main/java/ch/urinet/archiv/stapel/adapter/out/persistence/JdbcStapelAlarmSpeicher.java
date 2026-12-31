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
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@ApplicationScoped
public class JdbcStapelAlarmSpeicher implements StapelAlarmSpeicher {
    private final Instance<AgroalDataSource> datenquelle;

    public JdbcStapelAlarmSpeicher(Instance<AgroalDataSource> datenquelle) {
        this.datenquelle = datenquelle;
    }

    @Override
    @Transactional(Transactional.TxType.REQUIRES_NEW)
    public Optional<Instant> beanspruchen(MandantCode mandant, Befund befund) {
        String tabelle = mandant.schema() + ".alarm";
        // Ein neuer Anlass nach Ablauf des Fensters beginnt eine neue Zustellung: Ohne das Leeren von gemeldet fände der
        // Überwachungstakt einen gescheiterten Versand nicht wieder
        String sql = "update " + tabelle + " set anspruch_bis = clock_timestamp() + interval '10 minutes', "
                + "gemeldet = null "
                + "where schluessel = ? and (gemeldet is null or gemeldet <= clock_timestamp() - interval '24 hours') "
                + "and (anspruch_bis is null or anspruch_bis < clock_timestamp()) returning anspruch_bis";
        try (Connection verbindung = datenquelle.get().getConnection();
             PreparedStatement einfuegen = verbindung.prepareStatement(
                     "insert into " + tabelle + " (schluessel) values (?) on conflict (schluessel) do nothing");
             PreparedStatement anweisung = verbindung.prepareStatement(sql)) {
            einfuegen.setString(1, schluessel(befund));
            einfuegen.executeUpdate();
            anweisung.setString(1, schluessel(befund));
            try (ResultSet zeile = anweisung.executeQuery()) {
                return zeile.next() ? Optional.of(zeile.getTimestamp(1).toInstant()) : Optional.empty();
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Stapel-Alarm nicht beansprucht", e);
        }
    }

    @Override
    @Transactional(Transactional.TxType.REQUIRES_NEW)
    public void bestaetigen(MandantCode mandant, Befund befund, Instant anspruch) {
        String sql = "update " + mandant.schema() + ".alarm set gemeldet = clock_timestamp(), anspruch_bis = null "
                + "where schluessel = ? and anspruch_bis = ? and gemeldet is null";
        try (Connection verbindung = datenquelle.get().getConnection();
             PreparedStatement anweisung = verbindung.prepareStatement(sql)) {
            anweisung.setString(1, schluessel(befund));
            anweisung.setTimestamp(2, Timestamp.from(anspruch));
            if (anweisung.executeUpdate() != 1) {
                throw new IllegalStateException("Stapel-Alarmzustellung nicht bestätigt");
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Stapel-Alarmzustellung nicht bestätigt", e);
        }
    }

    @Override
    @Transactional(Transactional.TxType.REQUIRES_NEW)
    public void freigeben(MandantCode mandant, Befund befund, Instant anspruch) {
        String sql = "update " + mandant.schema() + ".alarm set anspruch_bis = null "
                + "where schluessel = ? and anspruch_bis = ? and gemeldet is null";
        try (Connection verbindung = datenquelle.get().getConnection();
             PreparedStatement anweisung = verbindung.prepareStatement(sql)) {
            anweisung.setString(1, schluessel(befund));
            anweisung.setTimestamp(2, Timestamp.from(anspruch));
            anweisung.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("Stapel-Alarm nicht freigegeben", e);
        }
    }

    @Override
    public List<Befund> offeneZustellungen(MandantCode mandant) {
        String suffix = ":" + Befund.STAPEL_ENTSCHEID_UNGUELTIG;
        String sql = "select schluessel from " + mandant.schema()
                + ".alarm where starts_with(schluessel, 'stapel:') and right(schluessel, ?) = ? "
                + "and gemeldet is null and (anspruch_bis is null or anspruch_bis < clock_timestamp())";
        try (Connection verbindung = datenquelle.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(sql)) {
            abfrage.setInt(1, suffix.length());
            abfrage.setString(2, suffix);
            try (ResultSet zeilen = abfrage.executeQuery()) {
                List<Befund> befunde = new ArrayList<>();
                while (zeilen.next()) {
                    String schluessel = zeilen.getString(1);
                    String gegenstand = schluessel.substring("stapel:".length(),
                            schluessel.length() - suffix.length());
                    UUID.fromString(gegenstand);
                    befunde.add(new Befund(Befund.Quelle.DOKUMENT, gegenstand,
                            Befund.STAPEL_ENTSCHEID_UNGUELTIG));
                }
                return List.copyOf(befunde);
            }
        } catch (SQLException | IllegalArgumentException e) {
            throw new IllegalStateException("Offene Stapel-Alarme nicht gelesen", e);
        }
    }

    private static String schluessel(Befund befund) {
        return "stapel:" + befund.gegenstand() + ":" + befund.status();
    }
}
