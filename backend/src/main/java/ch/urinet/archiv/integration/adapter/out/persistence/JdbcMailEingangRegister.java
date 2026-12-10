package ch.urinet.archiv.integration.adapter.out.persistence;

import ch.urinet.archiv.integration.application.mail.MailEingangRegister;
import ch.urinet.archiv.integration.domain.mail.MailHerkunft;
import ch.urinet.archiv.integration.domain.mail.MailStatus;
import ch.urinet.archiv.integration.domain.mail.Absenderpruefung;
import ch.urinet.archiv.mandant.domain.MandantCode;
import io.agroal.api.AgroalDataSource;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Tabelle {@code mail_eingang} im Schema {@code m_<code>} per JDBC, Schema immer qualifiziert. Läuft in der
 * Transaktion der Erfassung: Agroal reiht die Verbindung in die laufende JTA-Transaktion ein, darum gilt die Zeile nur
 * zusammen mit den Dokumenten.
 */
@ApplicationScoped
public class JdbcMailEingangRegister implements MailEingangRegister {

    private final Instance<AgroalDataSource> datenquelle;

    public JdbcMailEingangRegister(Instance<AgroalDataSource> datenquelle) {
        this.datenquelle = datenquelle;
    }

    @Override
    public Optional<MailStatus> status(MandantCode mandant, String messageId) {
        try (Connection verbindung = datenquelle.get().getConnection(); PreparedStatement abfrage =
                verbindung.prepareStatement("select status from " + tabelle(mandant) + " where message_id = ?")) {
            abfrage.setString(1, messageId);
            try (ResultSet zeile = abfrage.executeQuery()) {
                return zeile.next() ? Optional.of(MailStatus.valueOf(zeile.getString(1))) : Optional.empty();
            }
        } catch (SQLException e) {
            throw JdbcMailKonfiguration.fehler("Mail-Eingang nicht gelesen", e);
        }
    }

    @Override
    public boolean eintragen(MandantCode mandant, String messageId, Optional<String> absender,
                             Optional<String> betreff, MailStatus status, MailHerkunft herkunft) {
        return eintragen(mandant, messageId, absender, betreff, status, herkunft,
                Absenderpruefung.NICHT_ERMITTELT);
    }

    @Override
    public boolean eintragen(MandantCode mandant, String messageId, Optional<String> absender,
                             Optional<String> betreff, MailStatus status, MailHerkunft herkunft,
                             Absenderpruefung absenderpruefung) {
        try (Connection verbindung = datenquelle.get().getConnection(); PreparedStatement neu =
                verbindung.prepareStatement("insert into " + tabelle(mandant) + " (message_id, absender, betreff, "
                        + "status, herkunft, absender_bestaetigt, absender_pruefung_grund, authserv_id, "
                        + "dmarc_ergebnis) values (?, ?, ?, ?, ?, ?, ?, ?, ?) on conflict (message_id) do nothing")) {
            neu.setString(1, messageId);
            neu.setString(2, absender.orElse(null));
            neu.setString(3, betreff.orElse(null));
            neu.setString(4, status.name());
            neu.setString(5, herkunft.name());
            neu.setBoolean(6, absenderpruefung.bestaetigt());
            neu.setString(7, absenderpruefung.grund().name());
            neu.setString(8, absenderpruefung.authservId().orElse(null));
            neu.setString(9, absenderpruefung.dmarcErgebnis().name());
            return neu.executeUpdate() == 1;
        } catch (SQLException e) {
            throw JdbcMailKonfiguration.fehler("Mail-Eingang nicht eingetragen", e);
        }
    }

    @Override
    public boolean ausQuarantaene(MandantCode mandant, String messageId) {
        try (Connection verbindung = datenquelle.get().getConnection(); PreparedStatement aendern =
                verbindung.prepareStatement("update " + tabelle(mandant) + " set status = 'ERFASST', "
                        + "zeit = clock_timestamp() where message_id = ? and status = 'QUARANTAENE'")) {
            aendern.setString(1, messageId);
            return aendern.executeUpdate() == 1;
        } catch (SQLException e) {
            throw JdbcMailKonfiguration.fehler("Mail nicht aus der Quarantäne genommen", e);
        }
    }

    @Override
    public boolean ausQuarantaeneGmail(MandantCode mandant, String messageId, Optional<String> absender,
                                       Optional<String> betreff) {
        try (Connection verbindung = datenquelle.get().getConnection(); PreparedStatement aendern =
                verbindung.prepareStatement("update " + tabelle(mandant) + " set status = 'ERFASST', "
                        + "herkunft = 'GMAIL_LABEL', absender = ?, betreff = ?, zeit = clock_timestamp() "
                        + "where message_id = ? and status = 'QUARANTAENE'")) {
            aendern.setString(1, absender.orElse(null));
            aendern.setString(2, betreff.orElse(null));
            aendern.setString(3, messageId);
            return aendern.executeUpdate() == 1;
        } catch (SQLException e) {
            throw JdbcMailKonfiguration.fehler("Mail nicht durch Gmail aus der Quarantäne übernommen", e);
        }
    }

    @Override
    public void dokumenteSetzen(MandantCode mandant, String messageId, List<UUID> dokumente) {
        try (Connection verbindung = datenquelle.get().getConnection(); PreparedStatement aendern =
                verbindung.prepareStatement("update " + tabelle(mandant) + " set dokument_ids = ? "
                        + "where message_id = ?")) {
            aendern.setArray(1, verbindung.createArrayOf("uuid", dokumente.toArray()));
            aendern.setString(2, messageId);
            aendern.executeUpdate();
        } catch (SQLException e) {
            throw JdbcMailKonfiguration.fehler("Dokumente des Mail-Eingangs nicht gespeichert", e);
        }
    }

    private static String tabelle(MandantCode mandant) {
        return mandant.schema() + ".mail_eingang";
    }
}
