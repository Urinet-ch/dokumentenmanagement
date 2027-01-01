package ch.urinet.archiv.gemeinsam.adapter.out.persistence;

import ch.urinet.archiv.gemeinsam.application.MandantSchemaPort;
import ch.urinet.archiv.gemeinsam.application.WiederholungsRegister;
import ch.urinet.archiv.gemeinsam.domain.WiederholungsAnfrage;
import ch.urinet.archiv.gemeinsam.domain.WiederholungsEintrag;
import io.agroal.api.AgroalDataSource;
import io.quarkus.narayana.jta.QuarkusTransaction;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import java.util.regex.Pattern;

@ApplicationScoped
public class JdbcWiederholungsRegister implements WiederholungsRegister {

    private static final Pattern SCHEMA = Pattern.compile("^m_[a-z0-9_]+$");
    private static final int VERSUCHE = 3;

    private final Instance<AgroalDataSource> datenquelle;
    private final MandantSchemaPort mandantSchema;

    public JdbcWiederholungsRegister(Instance<AgroalDataSource> datenquelle, MandantSchemaPort mandantSchema) {
        this.datenquelle = datenquelle;
        this.mandantSchema = mandantSchema;
    }

    @Override
    public WiederholungsEintrag reservieren(WiederholungsAnfrage anfrage, Instant abgelaufenVor) {
        if (!QuarkusTransaction.isActive()) {
            throw new IllegalStateException("Wiederholungsreservierung nur in einer Transaktion");
        }
        String tabelle = tabelle();
        String einfuegenSql = "insert into " + tabelle
                + " (person, endpunkt, schluessel, inhalt_sha256, ergebnis_id) values (?, ?, ?, ?, ?) "
                + "on conflict (person, endpunkt, schluessel) do nothing returning inhalt_sha256, ergebnis_id";
        String erneuernSql = "update " + tabelle + " set inhalt_sha256 = ?, ergebnis_id = ?, erstellt = clock_timestamp() "
                + "where person = ? and endpunkt = ? and schluessel = ? and erstellt < ? "
                + "returning inhalt_sha256, ergebnis_id";
        String lesenSql = "select inhalt_sha256, ergebnis_id from " + tabelle
                + " where person = ? and endpunkt = ? and schluessel = ?";

        try (Connection verbindung = datenquelle.get().getConnection()) {
            for (int versuch = 0; versuch < VERSUCHE; versuch++) {
                try (PreparedStatement einfuegen = verbindung.prepareStatement(einfuegenSql)) {
                    einfuegen.setString(1, anfrage.person());
                    einfuegen.setString(2, anfrage.endpunkt());
                    einfuegen.setObject(3, anfrage.schluessel());
                    einfuegen.setString(4, anfrage.inhaltSha256());
                    einfuegen.setObject(5, anfrage.ergebnisId());
                    try (ResultSet zeile = einfuegen.executeQuery()) {
                        if (zeile.next()) {
                            return eintrag(zeile, true);
                        }
                    }
                }

                try (PreparedStatement erneuern = verbindung.prepareStatement(erneuernSql)) {
                    erneuern.setString(1, anfrage.inhaltSha256());
                    erneuern.setObject(2, anfrage.ergebnisId());
                    erneuern.setString(3, anfrage.person());
                    erneuern.setString(4, anfrage.endpunkt());
                    erneuern.setObject(5, anfrage.schluessel());
                    erneuern.setObject(6, abgelaufenVor.atOffset(ZoneOffset.UTC));
                    try (ResultSet zeile = erneuern.executeQuery()) {
                        if (zeile.next()) {
                            return eintrag(zeile, true);
                        }
                    }
                }

                try (PreparedStatement lesen = verbindung.prepareStatement(lesenSql)) {
                    lesen.setString(1, anfrage.person());
                    lesen.setString(2, anfrage.endpunkt());
                    lesen.setObject(3, anfrage.schluessel());
                    try (ResultSet zeile = lesen.executeQuery()) {
                        if (zeile.next()) {
                            return eintrag(zeile, false);
                        }
                    }
                }
            }
            throw new IllegalStateException("Idempotenzschlüssel konnte nicht reserviert werden");
        } catch (SQLException e) {
            throw new IllegalStateException("Idempotenzschlüssel nicht reserviert", e);
        }
    }

    @Override
    public int abgelaufeneLoeschen(Instant grenze) {
        String sql = "delete from " + tabelle() + " where erstellt < ?";
        try (Connection verbindung = datenquelle.get().getConnection();
             PreparedStatement loeschen = verbindung.prepareStatement(sql)) {
            loeschen.setObject(1, grenze.atOffset(ZoneOffset.UTC));
            return loeschen.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("Abgelaufene Idempotenzschlüssel nicht gelöscht", e);
        }
    }

    @Override
    public void inhaltErsetzen(UUID ergebnisId, String inhaltSha256) {
        String sql = "update " + tabelle() + " set inhalt_sha256 = ? where ergebnis_id = ?";
        try (Connection verbindung = datenquelle.get().getConnection();
             PreparedStatement aendern = verbindung.prepareStatement(sql)) {
            aendern.setString(1, inhaltSha256);
            aendern.setObject(2, ergebnisId);
            aendern.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("Prüfsumme des Idempotenzschlüssels nicht ersetzt", e);
        }
    }

    private String tabelle() {
        String schema = mandantSchema.schema();
        if (!SCHEMA.matcher(schema).matches()) {
            throw new IllegalStateException("Idempotenzschlüssel ohne Mandantenschema");
        }
        return schema + ".wiederholungs_schutz";
    }

    private static WiederholungsEintrag eintrag(ResultSet zeile, boolean neu) throws SQLException {
        return new WiederholungsEintrag(zeile.getString("inhalt_sha256"),
                zeile.getObject("ergebnis_id", UUID.class), neu);
    }
}
