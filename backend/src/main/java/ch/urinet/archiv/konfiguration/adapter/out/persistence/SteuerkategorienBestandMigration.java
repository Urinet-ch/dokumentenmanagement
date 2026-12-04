package ch.urinet.archiv.konfiguration.adapter.out.persistence;

import ch.urinet.archiv.konfiguration.domain.SteuerKonfiguration;
import ch.urinet.archiv.mandant.application.KonfigurationSeed;
import ch.urinet.archiv.mandant.application.MandantFehler;
import ch.urinet.archiv.mandant.domain.MandantCode;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.quarkus.arc.Arc;
import liquibase.change.custom.CustomTaskChange;
import liquibase.database.Database;
import liquibase.database.jvm.JdbcConnection;
import liquibase.exception.CustomChangeException;
import liquibase.exception.ValidationErrors;
import liquibase.resource.ResourceAccessor;
import org.jboss.logging.Logger;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

/** Übernimmt den mandanteneigenen Steuer-Startkatalog in die Konfiguration bestehender Mandanten. */
public class SteuerkategorienBestandMigration implements CustomTaskChange {

    private static final Logger LOG = Logger.getLogger(SteuerkategorienBestandMigration.class);
    private static final String WER = "system:migration:176-steuerkategorien";
    private static final String GRUND = "Übernahme der Steuerkategorien aus dem Mandantenseed";

    @Override
    public void execute(Database database) throws CustomChangeException {
        Connection verbindung = ((JdbcConnection) database.getConnection()).getWrappedConnection();
        try {
            MandantCode mandant = mandantLesen(verbindung);
            if (mandant == null) {
                return;
            }
            if (!mandant.schema().equals(database.getDefaultSchemaName())) {
                throw new CustomChangeException("Ungültiges Mandantenschema bei der Steuermigration");
            }

            int aktuelleVersion = aktuelleVersionLesen(verbindung);
            if (aktuelleVersion < 0) {
                return;
            }
            var seeds = Arc.container().instance(KonfigurationSeed.class).get();
            SteuerKonfiguration steuerKonfiguration;
            try {
                steuerKonfiguration = seeds.lesen(mandant).steuer();
            } catch (MandantFehler e) {
                if (e.grund() != MandantFehler.Grund.SEED_FEHLT) {
                    throw e;
                }
                LOG.warnf("Mandant %s: Steuer-Startkatalog bleibt ohne Seed leer", mandant.wert());
                return;
            }
            if (SteuerKonfiguration.LEER.equals(steuerKonfiguration)) {
                return;
            }
            ObjectMapper json = Arc.container().instance(ObjectMapper.class).get();
            String steuerJson = json.writeValueAsString(steuerKonfiguration);
            abbildErgaenzen(verbindung, steuerJson);
            int neueVersion = neuesteVersionLesen(verbindung);
            if (neueVersion != aktuelleVersion + 1) {
                throw new CustomChangeException("Steuerkonfiguration konnte nicht versioniert werden");
            }
            aenderungProtokollieren(verbindung, neueVersion);
        } catch (SQLException | JsonProcessingException | IllegalArgumentException e) {
            throw new CustomChangeException("Übernahme der Steuerkonfiguration fehlgeschlagen", e);
        }
    }

    private static MandantCode mandantLesen(Connection verbindung) throws SQLException, CustomChangeException {
        try (PreparedStatement abfrage = verbindung.prepareStatement(
                "select code from public.mandant where schema_name = current_schema()");
             ResultSet zeile = abfrage.executeQuery()) {
            if (!zeile.next()) {
                return null;
            }
            MandantCode mandant = new MandantCode(zeile.getString(1));
            if (zeile.next()) {
                throw new CustomChangeException("Mandantenschema ist mehrfach im Register eingetragen");
            }
            return mandant;
        }
    }

    /** Gibt -1 zurück, wenn ein Steuerabschnitt bereits im letzten Abbild vorhanden ist. */
    private static int aktuelleVersionLesen(Connection verbindung) throws SQLException, CustomChangeException {
        try (PreparedStatement abfrage = verbindung.prepareStatement("""
                select version, jsonb_exists(inhalt, 'steuer')
                from konfiguration_version order by version desc limit 1
                """);
             ResultSet zeile = abfrage.executeQuery()) {
            if (!zeile.next()) {
                throw new CustomChangeException("Konfigurationsversion für Steuermigration fehlt");
            }
            return zeile.getBoolean(2) ? -1 : zeile.getInt(1);
        }
    }

    private static void abbildErgaenzen(Connection verbindung, String steuer) throws SQLException {
        try (PreparedStatement einfuegen = verbindung.prepareStatement("""
                with aktuell as (
                    select version, inhalt from konfiguration_version order by version desc limit 1
                ), neu as (
                    select version + 1 as version,
                        inhalt || jsonb_build_object('version', version + 1, 'steuer', cast(? as jsonb)) as inhalt
                    from aktuell
                )
                insert into konfiguration_version (version, wer, grund, quelle, inhalt, sha256)
                select version, ?, ?, 'MIGRATION', inhalt,
                    encode(sha256(convert_to(inhalt::text, 'UTF8')), 'hex')
                from neu
                """)) {
            einfuegen.setString(1, steuer);
            einfuegen.setString(2, WER);
            einfuegen.setString(3, GRUND);
            einfuegen.executeUpdate();
        }
    }

    private static int neuesteVersionLesen(Connection verbindung) throws SQLException, CustomChangeException {
        try (PreparedStatement abfrage = verbindung.prepareStatement(
                "select version from konfiguration_version order by version desc limit 1");
             ResultSet zeile = abfrage.executeQuery()) {
            if (!zeile.next()) {
                throw new CustomChangeException("Neue Steuerkonfigurationsversion fehlt");
            }
            return zeile.getInt(1);
        }
    }

    private static void aenderungProtokollieren(Connection verbindung, int version) throws SQLException,
            CustomChangeException {
        try (PreparedStatement protokoll = verbindung.prepareStatement("""
                insert into zugriff_protokoll (benutzer, aktion, details)
                values (?, 'KONFIGURATION_AENDERN',
                    jsonb_build_object('grund', ?, 'konfiguration',
                        jsonb_build_object('version', ?, 'quelle', 'MIGRATION',
                            'aenderungen', jsonb_build_array(jsonb_build_object(
                                'pfad', 'steuer', 'alt', null, 'neu', null, 'ohneWerte', true)))))
                """)) {
            protokoll.setString(1, WER);
            protokoll.setString(2, GRUND);
            protokoll.setInt(3, version);
            if (protokoll.executeUpdate() != 1) {
                throw new CustomChangeException("Steuermigration konnte nicht protokolliert werden");
            }
        }
    }

    @Override
    public String getConfirmationMessage() {
        return "Steuerkonfiguration aus dem Mandantenseed übernommen";
    }

    @Override
    public void setUp() {
    }

    @Override
    public void setFileOpener(ResourceAccessor resourceAccessor) {
    }

    @Override
    public ValidationErrors validate(Database database) {
        return new ValidationErrors();
    }
}
