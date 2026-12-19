package ch.urinet.archiv.verarbeitung.adapter.out.persistence;

import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.verarbeitung.application.AuftragSchlange;
import ch.urinet.archiv.verarbeitung.application.PrueflaufHandler;
import ch.urinet.archiv.verarbeitung.application.PrueflaufSperre;
import io.agroal.api.AgroalDataSource;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Optional;

@ApplicationScoped
public class JdbcPrueflaufSperre implements PrueflaufSperre {

    private final Instance<AgroalDataSource> datenquelle;

    public JdbcPrueflaufSperre(Instance<AgroalDataSource> datenquelle) {
        this.datenquelle = datenquelle;
    }

    @Override
    public Optional<Sperre> versuchen(MandantCode mandant) {
        String schluessel = AuftragSchlange.typSperrschluessel(mandant, PrueflaufHandler.TYP);
        Connection verbindung = null;
        try {
            verbindung = datenquelle.get().getConnection();
            verbindung.setAutoCommit(true);
            if (!abfrage(verbindung, "select pg_try_advisory_lock(hashtextextended(?, 0))", schluessel)) {
                verbindung.close();
                return Optional.empty();
            }
            Connection gehalten = verbindung;
            return Optional.of(() -> freigeben(gehalten, schluessel));
        } catch (SQLException e) {
            abbrechen(verbindung, e);
            throw new IllegalStateException("Prüflaufsperre nicht gesetzt", e);
        }
    }

    private static void freigeben(Connection verbindung, String schluessel) {
        try {
            if (!abfrage(verbindung, "select pg_advisory_unlock(hashtextextended(?, 0))", schluessel)) {
                throw new SQLException("Prüflaufsperre nicht gehalten");
            }
            verbindung.close();
        } catch (SQLException e) {
            abbrechen(verbindung, e);
            throw new IllegalStateException("Prüflaufsperre nicht freigegeben", e);
        }
    }

    private static boolean abfrage(Connection verbindung, String sql, String schluessel) throws SQLException {
        try (PreparedStatement abfrage = verbindung.prepareStatement(sql)) {
            abfrage.setQueryTimeout(5);
            abfrage.setString(1, schluessel);
            try (ResultSet zeile = abfrage.executeQuery()) {
                if (!zeile.next()) {
                    throw new SQLException("Prüflaufsperre ohne Ergebnis");
                }
                return zeile.getBoolean(1);
            }
        }
    }

    private static void abbrechen(Connection verbindung, SQLException ursache) {
        if (verbindung != null) {
            try {
                verbindung.abort(Runnable::run);
            } catch (SQLException e) {
                ursache.addSuppressed(e);
            }
            try {
                verbindung.close();
            } catch (SQLException e) {
                ursache.addSuppressed(e);
            }
        }
    }
}
