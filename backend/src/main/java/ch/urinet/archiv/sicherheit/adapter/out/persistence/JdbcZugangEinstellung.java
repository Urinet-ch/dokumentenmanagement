package ch.urinet.archiv.sicherheit.adapter.out.persistence;

import ch.urinet.archiv.sicherheit.application.ZugangEinstellungPort;
import ch.urinet.archiv.sicherheit.application.ZugangEinstellungPort.Aenderung;
import ch.urinet.archiv.sicherheit.application.ZugangSpeicherfehler;
import ch.urinet.archiv.sicherheit.application.ZugangVersionKonflikt;
import ch.urinet.archiv.sicherheit.domain.ZugangEinstellung;
import io.agroal.api.AgroalDataSource;
import io.quarkus.arc.InjectableInstance;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;

@ApplicationScoped
public class JdbcZugangEinstellung implements ZugangEinstellungPort {

    private final InjectableInstance<AgroalDataSource> datenbank;

    @Inject
    public JdbcZugangEinstellung(InjectableInstance<AgroalDataSource> datenbank) {
        this.datenbank = datenbank;
    }

    @Override
    public ZugangEinstellung lesen() {
        try (Connection verbindung = aktiveDatenbank().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(
                     "select version, nur_tailnet, ausnahme_webseiten, geaendert_von, geaendert_am "
                             + "from public.zugang_einstellung where id = 1");
             ResultSet zeile = abfrage.executeQuery()) {
            if (!zeile.next()) {
                throw new ZugangSpeicherfehler("Zugangseinstellung fehlt", null);
            }
            return einstellung(zeile);
        } catch (SQLException e) {
            throw new ZugangSpeicherfehler("Zugangseinstellung konnte nicht gelesen werden", e);
        }
    }

    @Override
    @Transactional
    public Aenderung aendern(int erwarteteVersion, boolean nurTailnet, boolean ausnahmeWebseiten, String benutzer) {
        try (Connection verbindung = aktiveDatenbank().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(
                     "select version, nur_tailnet, ausnahme_webseiten, geaendert_von, geaendert_am "
                             + "from public.zugang_einstellung where id = 1 for update");
             ResultSet zeile = abfrage.executeQuery()) {
            if (!zeile.next()) {
                throw new ZugangSpeicherfehler("Zugangseinstellung fehlt", null);
            }
            ZugangEinstellung aktuell = einstellung(zeile);
            if (aktuell.version() != erwarteteVersion) {
                throw new ZugangVersionKonflikt();
            }
            if (aktuell.nurTailnet() == nurTailnet && aktuell.ausnahmeWebseiten() == ausnahmeWebseiten) {
                return new Aenderung(aktuell, aktuell);
            }
            int neueVersion = aktuell.version() + 1;
            Instant zeit = Instant.now();
            try (PreparedStatement aktualisieren = verbindung.prepareStatement(
                    "update public.zugang_einstellung set nur_tailnet = ?, ausnahme_webseiten = ?, version = ?, "
                            + "geaendert_von = ?, geaendert_am = ? where id = 1")) {
                aktualisieren.setBoolean(1, nurTailnet);
                aktualisieren.setBoolean(2, ausnahmeWebseiten);
                aktualisieren.setInt(3, neueVersion);
                aktualisieren.setString(4, benutzer);
                aktualisieren.setTimestamp(5, Timestamp.from(zeit));
                if (aktualisieren.executeUpdate() != 1) {
                    throw new ZugangSpeicherfehler("Zugangseinstellung konnte nicht geändert werden", null);
                }
            }
            try (PreparedStatement verlauf = verbindung.prepareStatement(
                    "insert into public.zugang_einstellung_verlauf "
                            + "(version, nur_tailnet_vorher, ausnahme_webseiten_vorher, nur_tailnet_nachher, "
                            + "ausnahme_webseiten_nachher, geaendert_von, geaendert_am) "
                            + "values (?, ?, ?, ?, ?, ?, ?)")) {
                verlauf.setInt(1, neueVersion);
                verlauf.setBoolean(2, aktuell.nurTailnet());
                verlauf.setBoolean(3, aktuell.ausnahmeWebseiten());
                verlauf.setBoolean(4, nurTailnet);
                verlauf.setBoolean(5, ausnahmeWebseiten);
                verlauf.setString(6, benutzer);
                verlauf.setTimestamp(7, Timestamp.from(zeit));
                verlauf.executeUpdate();
            }
            return new Aenderung(aktuell, new ZugangEinstellung(neueVersion, nurTailnet, ausnahmeWebseiten,
                    Optional.of(benutzer), zeit));
        } catch (SQLException e) {
            throw new ZugangSpeicherfehler("Zugangseinstellung konnte nicht gespeichert werden", e);
        }
    }

    private AgroalDataSource aktiveDatenbank() {
        if (datenbank.listActive().isEmpty()) {
            throw new ZugangSpeicherfehler("Zugangseinstellung ist nicht verfügbar", null);
        }
        return datenbank.get();
    }

    private static ZugangEinstellung einstellung(ResultSet zeile) throws SQLException {
        Timestamp geaendertAm = zeile.getTimestamp("geaendert_am");
        if (geaendertAm == null) {
            throw new SQLException("Änderungszeit fehlt");
        }
        return new ZugangEinstellung(zeile.getInt("version"), zeile.getBoolean("nur_tailnet"),
                zeile.getBoolean("ausnahme_webseiten"), Optional.ofNullable(zeile.getString("geaendert_von")),
                geaendertAm.toInstant());
    }
}
