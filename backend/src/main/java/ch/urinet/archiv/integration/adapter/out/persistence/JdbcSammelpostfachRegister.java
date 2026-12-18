package ch.urinet.archiv.integration.adapter.out.persistence;

import ch.urinet.archiv.integration.application.mail.SammelpostfachRegister;
import ch.urinet.archiv.integration.domain.mail.Postfach;
import io.agroal.api.AgroalDataSource;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Optional;
import java.util.regex.Pattern;

/** JDBC-Zugriff auf die globale Sammelpostfach-Konfiguration. */
@ApplicationScoped
public class JdbcSammelpostfachRegister implements SammelpostfachRegister {

    private static final Pattern SCHEMA = Pattern.compile("^m_[a-z0-9_]+$");

    private final Instance<AgroalDataSource> datenquelle;

    public JdbcSammelpostfachRegister(Instance<AgroalDataSource> datenquelle) {
        this.datenquelle = datenquelle;
    }

    @Override
    public Optional<Einstellung> laden() {
        try (Connection verbindung = datenquelle.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(
                     "select host, port, benutzer, passwort_verschluesselt, aktiv "
                             + "from public.sammelpostfach where id = 1");
             ResultSet zeile = abfrage.executeQuery()) {
            if (!zeile.next()) {
                return Optional.empty();
            }
            return Optional.of(new Einstellung(new Postfach(zeile.getString(1), zeile.getInt(2), zeile.getString(3)),
                    zeile.getBytes(4), zeile.getBoolean(5)));
        } catch (SQLException e) {
            throw fehler("Sammelpostfach nicht gelesen", e);
        }
    }

    @Override
    public void kontoSperren(Postfach postfach) {
        try (Connection verbindung = datenquelle.get().getConnection();
             PreparedStatement sperre = verbindung.prepareStatement(
                     "select pg_advisory_xact_lock(hashtextextended("
                             + "'mail-postfach:' || lower(?) || ':' || ? || ':' || lower(?), 0))")) {
            sperre.setString(1, postfach.host());
            sperre.setInt(2, postfach.port());
            sperre.setString(3, postfach.benutzer());
            sperre.execute();
        } catch (SQLException e) {
            throw fehler("IMAP-Konto nicht gesperrt", e);
        }
    }

    @Override
    public boolean alsMandantenpostfachEingerichtet(Postfach postfach) {
        try (Connection verbindung = datenquelle.get().getConnection();
             PreparedStatement mandanten = verbindung.prepareStatement("select schema_name from public.mandant");
             ResultSet schemas = mandanten.executeQuery()) {
            while (schemas.next()) {
                String schema = schemas.getString(1);
                if (!SCHEMA.matcher(schema).matches()) {
                    throw new IllegalStateException("Mandantenschema für Mail-Kontoprüfung ungültig");
                }
                if (postfachPasst(verbindung, schema, postfach)) {
                    return true;
                }
            }
            return false;
        } catch (SQLException e) {
            throw fehler("Mandantenpostfächer nicht geprüft", e);
        }
    }

    private static boolean postfachPasst(Connection verbindung, String schema, Postfach postfach)
            throws SQLException {
        try (PreparedStatement vorhanden = verbindung.prepareStatement("select to_regclass(?)")) {
            vorhanden.setString(1, schema + ".integration_mail");
            try (ResultSet zeile = vorhanden.executeQuery()) {
                if (!zeile.next() || zeile.getString(1) == null) {
                    return false;
                }
            }
        }
        try (PreparedStatement abfrage = verbindung.prepareStatement(
                "select exists (select 1 from " + schema + ".integration_mail where lower(host) = lower(?) "
                        + "and port = ? and lower(benutzer) = lower(?))")) {
            abfrage.setString(1, postfach.host());
            abfrage.setInt(2, postfach.port());
            abfrage.setString(3, postfach.benutzer());
            try (ResultSet zeile = abfrage.executeQuery()) {
                return zeile.next() && zeile.getBoolean(1);
            }
        }
    }

    @Override
    public boolean alsSammelpostfachEingerichtet(Postfach postfach) {
        try (Connection verbindung = datenquelle.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(
                     "select exists (select 1 from public.sammelpostfach where lower(host) = lower(?) "
                             + "and port = ? and lower(benutzer) = lower(?))")) {
            abfrage.setString(1, postfach.host());
            abfrage.setInt(2, postfach.port());
            abfrage.setString(3, postfach.benutzer());
            try (ResultSet zeile = abfrage.executeQuery()) {
                return zeile.next() && zeile.getBoolean(1);
            }
        } catch (SQLException e) {
            throw fehler("Sammelpostfach-Konto nicht geprüft", e);
        }
    }

    @Override
    public void speichern(Postfach postfach, byte[] passwortVerschluesselt) {
        try (Connection verbindung = datenquelle.get().getConnection();
             PreparedStatement aendern = verbindung.prepareStatement(
                     "insert into public.sammelpostfach "
                             + "(id, host, port, benutzer, passwort_verschluesselt, aktiv, geaendert) "
                             + "values (1, ?, ?, ?, ?, true, clock_timestamp()) on conflict (id) do update set "
                             + "host = excluded.host, port = excluded.port, benutzer = excluded.benutzer, "
                             + "passwort_verschluesselt = excluded.passwort_verschluesselt, aktiv = true, "
                             + "geaendert = excluded.geaendert")) {
            aendern.setString(1, postfach.host());
            aendern.setInt(2, postfach.port());
            aendern.setString(3, postfach.benutzer());
            aendern.setBytes(4, passwortVerschluesselt);
            aendern.executeUpdate();
        } catch (SQLException e) {
            throw fehler("Sammelpostfach nicht gespeichert", e);
        }
    }

    @Override
    public boolean abschalten() {
        try (Connection verbindung = datenquelle.get().getConnection();
             PreparedStatement aendern = verbindung.prepareStatement(
                     "update public.sammelpostfach set aktiv = false, geaendert = clock_timestamp() where id = 1")) {
            return aendern.executeUpdate() == 1;
        } catch (SQLException e) {
            throw fehler("Sammelpostfach nicht abgeschaltet", e);
        }
    }

    private static IllegalStateException fehler(String was, SQLException e) {
        return new IllegalStateException(was + " (SQLState " + e.getSQLState() + ")",
                new SQLException((String) null, e.getSQLState()));
    }
}
