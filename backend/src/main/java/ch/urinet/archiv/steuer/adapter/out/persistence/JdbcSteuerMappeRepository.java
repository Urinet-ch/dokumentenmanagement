package ch.urinet.archiv.steuer.adapter.out.persistence;

import ch.urinet.archiv.ablage.domain.AbgelegteDatei;
import ch.urinet.archiv.ablage.domain.SteuerMappeDatei;
import ch.urinet.archiv.mandant.application.MandantAufloesung;
import ch.urinet.archiv.steuer.application.SteuerMappeRepository;
import ch.urinet.archiv.steuer.domain.SteuerMappe;
import ch.urinet.archiv.steuer.domain.SteuerMappeStatus;
import io.agroal.api.AgroalDataSource;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

@ApplicationScoped
public class JdbcSteuerMappeRepository implements SteuerMappeRepository {
    private static final int ZEITGRENZE_S = 30;
    private static final Pattern SCHEMA = Pattern.compile("^m_[a-z0-9_]+$");
    private static final String SPALTEN = "id, steuerjahr, status, benutzer, rolle, fortschritt_dokumente, "
            + "anzahl_dokumente, seiten, erstellt, fertig, gueltig_bis, s3_schluessel, s3_version, sha256, groesse, "
            + "fehlermeldung";
    private final Instance<AgroalDataSource> datenquelle;
    private final MandantAufloesung aufloesung;

    public JdbcSteuerMappeRepository(Instance<AgroalDataSource> datenquelle, MandantAufloesung aufloesung) {
        this.datenquelle = datenquelle;
        this.aufloesung = aufloesung;
    }

    @Override
    public boolean anlegen(UUID id, int steuerjahr, String benutzer, String rolle) {
        return aendern("insert into " + schema() + ".steuer_mappe (id, steuerjahr, status, benutzer, rolle) "
                + "values (?, ?, 'OFFEN', ?, ?) on conflict do nothing", id, steuerjahr, benutzer, rolle) == 1;
    }

    @Override
    public Optional<SteuerMappe> laden(UUID id) {
        List<SteuerMappe> treffer = lesen("select " + SPALTEN + " from " + schema()
                + ".steuer_mappe where id = ?", id);
        return treffer.stream().findFirst();
    }

    @Override
    public boolean fortschritt(UUID id, int fortschrittDokumente, int anzahlDokumente) {
        return aendern("update " + schema() + ".steuer_mappe set fortschritt_dokumente = ?, anzahl_dokumente = ? "
                + "where id = ? and status = 'OFFEN'", fortschrittDokumente, anzahlDokumente, id) == 1;
    }

    @Override
    public boolean fertig(UUID id, AbgelegteDatei datei, int dokumente, int seiten) {
        if (!SteuerMappeDatei.erlaubt(datei.schluessel())) {
            throw new IllegalArgumentException("Ungültiger Schlüssel der PDF-Mappe");
        }
        return aendern("update " + schema() + ".steuer_mappe set status = 'FERTIG', "
                        + "fortschritt_dokumente = ?, anzahl_dokumente = ?, seiten = ?, s3_schluessel = ?, s3_version = ?, "
                        + "sha256 = ?, groesse = ?, fertig = zeitpunkt.zeit, "
                        + "gueltig_bis = zeitpunkt.zeit + interval '24 hours' "
                        + "from (select clock_timestamp() as zeit) zeitpunkt "
                        + "where id = ? and status = 'OFFEN'",
                dokumente, dokumente, seiten, datei.schluessel(), datei.versionId(), datei.sha256(),
                datei.groesse(), id) == 1;
    }

    @Override
    public void quellenSpeichern(UUID id, List<Quelle> quellen) {
        String sql = "insert into " + schema()
                + ".steuer_mappe_quelle (mappe_id, dokument_id, markierung_id) values (?, ?, ?)";
        try (Connection verbindung = datenquelle.get().getConnection();
             PreparedStatement befehl = verbindung.prepareStatement(sql)) {
            befehl.setQueryTimeout(ZEITGRENZE_S);
            for (Quelle quelle : quellen) {
                setzen(befehl, id, quelle.dokumentId(), quelle.markierungId());
                befehl.addBatch();
            }
            befehl.executeBatch();
        } catch (SQLException e) {
            throw new IllegalStateException("Quellen der Steuer-Mappe nicht geschrieben", e);
        }
    }

    @Override
    public List<Quelle> quellen(UUID id) {
        String sql = "select dokument_id, markierung_id from " + schema()
                + ".steuer_mappe_quelle where mappe_id = ? order by dokument_id, markierung_id";
        try (Connection verbindung = datenquelle.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(sql)) {
            abfrage.setQueryTimeout(ZEITGRENZE_S);
            setzen(abfrage, id);
            List<Quelle> quellen = new ArrayList<>();
            try (ResultSet zeilen = abfrage.executeQuery()) {
                while (zeilen.next()) {
                    quellen.add(new Quelle(zeilen.getObject("dokument_id", UUID.class),
                            zeilen.getObject("markierung_id", UUID.class)));
                }
            }
            return List.copyOf(quellen);
        } catch (SQLException e) {
            throw new IllegalStateException("Quellen der Steuer-Mappe nicht gelesen", e);
        }
    }

    @Override
    public boolean fehler(UUID id, String meldung) {
        return aendern("update " + schema() + ".steuer_mappe set status = 'FEHLER', fehlermeldung = ? "
                + "where id = ? and status = 'OFFEN'", meldung, id) == 1;
    }

    private String schema() {
        String schema = aufloesung.schema();
        if (!SCHEMA.matcher(schema).matches()) {
            throw new IllegalStateException("Steuer-Mappe ohne Mandantenschema");
        }
        return schema;
    }

    private int aendern(String sql, Object... werte) {
        try (Connection verbindung = datenquelle.get().getConnection();
             PreparedStatement befehl = verbindung.prepareStatement(sql)) {
            befehl.setQueryTimeout(ZEITGRENZE_S);
            setzen(befehl, werte);
            return befehl.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("Steuer-Mappe nicht geschrieben", e);
        }
    }

    private List<SteuerMappe> lesen(String sql, Object... werte) {
        try (Connection verbindung = datenquelle.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(sql)) {
            abfrage.setQueryTimeout(ZEITGRENZE_S);
            setzen(abfrage, werte);
            List<SteuerMappe> resultate = new ArrayList<>();
            try (ResultSet z = abfrage.executeQuery()) {
                while (z.next()) {
                    resultate.add(new SteuerMappe(z.getObject("id", UUID.class), z.getInt("steuerjahr"),
                            SteuerMappeStatus.valueOf(z.getString("status")), z.getString("benutzer"),
                            z.getString("rolle"), z.getInt("fortschritt_dokumente"),
                            z.getInt("anzahl_dokumente"), z.getInt("seiten"),
                            Optional.of(z.getTimestamp("erstellt").toInstant()),
                            zeit(z, "fertig"), zeit(z, "gueltig_bis"),
                            Optional.ofNullable(z.getString("s3_schluessel")),
                            Optional.ofNullable(z.getString("s3_version")), Optional.ofNullable(z.getString("sha256")),
                            optionalGroesse(z), Optional.ofNullable(z.getString("fehlermeldung"))));
                }
            }
            return resultate;
        } catch (SQLException e) {
            throw new IllegalStateException("Steuer-Mappe nicht gelesen", e);
        }
    }

    private static Optional<java.time.Instant> zeit(ResultSet z, String spalte) throws SQLException {
        Timestamp wert = z.getTimestamp(spalte);
        return Optional.ofNullable(wert).map(Timestamp::toInstant);
    }

    private static Optional<Long> optionalGroesse(ResultSet z) throws SQLException {
        long groesse = z.getLong("groesse");
        return z.wasNull() ? Optional.empty() : Optional.of(groesse);
    }

    private static void setzen(PreparedStatement befehl, Object... werte) throws SQLException {
        for (int i = 0; i < werte.length; i++) {
            if (werte[i] instanceof UUID id) {
                befehl.setObject(i + 1, id, Types.OTHER);
            } else {
                befehl.setObject(i + 1, werte[i]);
            }
        }
    }
}
