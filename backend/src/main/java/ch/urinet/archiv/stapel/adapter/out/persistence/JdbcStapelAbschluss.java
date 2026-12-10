package ch.urinet.archiv.stapel.adapter.out.persistence;

import ch.urinet.archiv.dokument.domain.DokumentStatus;
import ch.urinet.archiv.mandant.application.MandantAufloesung;
import ch.urinet.archiv.stapel.application.StapelAbschlussPort;
import ch.urinet.archiv.stapel.domain.StapelEntscheid;
import ch.urinet.archiv.stapel.domain.StapelStatus;
import io.agroal.api.AgroalDataSource;
import io.quarkus.narayana.jta.QuarkusTransaction;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;

import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * {@link StapelAbschlussPort} per JDBC wie {@code JdbcPrueflaufRegister}: Schema aus dem Mandanten-Kontext, immer
 * qualifiziert, nur in einer Transaktion (die Verbindung nimmt an ihr teil), jede Abfrage mit {@code statement_timeout}.
 * Die Vorgabe der Aufbewahrung je Dokument folgt derselben Regel wie beim Archivieren der Dokumente (unbekannte Art:
 * gesetzliche Pflicht).
 */
@ApplicationScoped
public class JdbcStapelAbschluss implements StapelAbschlussPort {

    private static final Pattern SCHEMA = Pattern.compile("^m_[a-z0-9_]+$");
    private static final String ZEITGRENZE = "select set_config('statement_timeout', '30s', true)";

    private final Instance<AgroalDataSource> datenquelle;
    private final MandantAufloesung aufloesung;

    public JdbcStapelAbschluss(Instance<AgroalDataSource> datenquelle, MandantAufloesung aufloesung) {
        this.datenquelle = datenquelle;
        this.aufloesung = aufloesung;
    }

    @Override
    public Optional<Stand> laden(UUID stapelId) {
        return laden(stapelId, false);
    }

    @Override
    public Optional<Stand> ladenUndSperren(UUID stapelId) {
        return laden(stapelId, true);
    }

    private Optional<Stand> laden(UUID stapelId, boolean sperren) {
        String schema = schema();
        try (Connection v = verbindung()) {
            StapelDaten daten;
            String sql = "select status, sha256, groesse, s3_schluessel, s3_version, empfangen, archiv_schluessel, "
                    + "archiv_version, sperre_bis, gesetzliche_pflicht, aufbewahren_bis from " + schema
                    + ".stapel where id = ?" + (sperren ? " for update" : "");
            try (PreparedStatement s = v.prepareStatement(sql)) {
                s.setObject(1, stapelId);
                try (ResultSet z = s.executeQuery()) {
                    if (!z.next()) {
                        return Optional.empty();
                    }
                    Date sperreBis = z.getDate(9);
                    Date aufbewahrenBis = z.getDate(11);
                    daten = new StapelDaten(StapelStatus.valueOf(z.getString(1)), z.getString(2), z.getLong(3),
                            z.getString(4), Optional.ofNullable(z.getString(5)), z.getTimestamp(6).toInstant(),
                            Optional.ofNullable(z.getString(7)), Optional.ofNullable(z.getString(8)),
                            sperreBis == null ? null : sperreBis.toLocalDate(), z.getBoolean(10),
                            aufbewahrenBis == null ? null : aufbewahrenBis.toLocalDate());
                }
            }
            List<StapelEntscheid.Dokument> dokumente = new ArrayList<>();
            try (PreparedStatement s = v.prepareStatement("select d.id, d.status, coalesce(a.gesetzliche_pflicht, true), "
                    + "d.aufbewahren_bis from " + schema + ".dokument d left join " + schema
                    + ".dokumentart a on a.code = d.art where d.stapel_id = ? order by d.stapel_von, d.id")) {
                s.setObject(1, stapelId);
                try (ResultSet z = s.executeQuery()) {
                    while (z.next()) {
                        Date bis = z.getDate(4);
                        dokumente.add(new StapelEntscheid.Dokument(z.getObject(1, UUID.class),
                                stand(z.getString(2)), z.getBoolean(3),
                                bis == null ? null : bis.toLocalDate()));
                    }
                }
            }
            return Optional.of(new Stand(stapelId, daten.status(), daten.sha256(), daten.groesse(),
                    daten.eingangSchluessel(), daten.eingangVersion(), daten.empfangen(), daten.archivSchluessel(),
                    daten.archivVersion(), daten.sperreBis(), daten.gesetzlichePflicht(), daten.aufbewahrenBis(),
                    dokumente));
        } catch (SQLException e) {
            throw new IllegalStateException("Stapel nicht lesbar", e);
        }
    }

    private record StapelDaten(StapelStatus status, String sha256, long groesse, String eingangSchluessel,
                               Optional<String> eingangVersion, java.time.Instant empfangen,
                               Optional<String> archivSchluessel, Optional<String> archivVersion, LocalDate sperreBis,
                               boolean gesetzlichePflicht, LocalDate aufbewahrenBis) {
    }

    /** {@code ARCHIVIERT} und {@code VERWORFEN} sind entschieden, jeder andere Status ist offen. */
    private static StapelEntscheid.Stand stand(String status) {
        return switch (DokumentStatus.valueOf(status)) {
            case ARCHIVIERT -> StapelEntscheid.Stand.ARCHIVIERT;
            case VERWORFEN -> StapelEntscheid.Stand.VERWORFEN;
            default -> StapelEntscheid.Stand.OFFEN;
        };
    }

    @Override
    public Optional<UUID> stapelVon(UUID dokumentId) {
        String schema = schema();
        try (Connection v = verbindung(); PreparedStatement s = v.prepareStatement("select stapel_id from " + schema
                + ".dokument where id = ?")) {
            s.setObject(1, dokumentId);
            try (ResultSet z = s.executeQuery()) {
                return z.next() ? Optional.ofNullable(z.getObject(1, UUID.class)) : Optional.empty();
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Stapel des Dokuments nicht lesbar", e);
        }
    }

    @Override
    public boolean archivierungBeginnen(UUID stapelId, String archivSchluessel) {
        return aendern("update " + schema() + ".stapel set archiv_schluessel = ? where id = ? and status = 'GETRENNT' "
                + "and (archiv_schluessel is null or archiv_schluessel = ?)", s -> {
            s.setString(1, archivSchluessel);
            s.setObject(2, stapelId);
            s.setString(3, archivSchluessel);
        });
    }

    @Override
    public boolean festhalten(UUID stapelId, String archivSchluessel, String archivVersion, LocalDate sperreBis,
                              boolean gesetzlichePflicht, LocalDate aufbewahrenBis, String meldung) {
        return aendern("update " + schema() + ".stapel set status = 'ABGESCHLOSSEN', abgeschlossen = clock_timestamp(), "
                + "archiv_version = ?, sperre_bis = ?, gesetzliche_pflicht = ?, aufbewahren_bis = ?, "
                + "meldungen = meldungen || jsonb_build_array(?::text) "
                + "where id = ? and status = 'GETRENNT' and archiv_schluessel = ?", s -> {
            s.setString(1, archivVersion);
            s.setObject(2, sperreBis, Types.DATE);
            s.setBoolean(3, gesetzlichePflicht);
            s.setObject(4, aufbewahrenBis, Types.DATE);
            s.setString(5, meldung);
            s.setObject(6, stapelId);
            s.setString(7, archivSchluessel);
        });
    }

    @Override
    public boolean aufbewahrungNachfuehren(UUID stapelId, LocalDate sperreBis, boolean gesetzlichePflicht,
                                           LocalDate aufbewahrenBis) {
        return aendern("update " + schema() + ".stapel set "
                + "sperre_bis = case when sperre_bis is null then ? when ? is null then sperre_bis "
                + "else greatest(sperre_bis, ?) end, "
                + "gesetzliche_pflicht = gesetzliche_pflicht or ?, "
                + "aufbewahren_bis = case when aufbewahren_bis is null or ? is null then null "
                + "else greatest(aufbewahren_bis, ?) end where id = ? and status = 'ABGESCHLOSSEN'", s -> {
            s.setObject(1, sperreBis, Types.DATE);
            s.setObject(2, sperreBis, Types.DATE);
            s.setObject(3, sperreBis, Types.DATE);
            s.setBoolean(4, gesetzlichePflicht);
            s.setObject(5, aufbewahrenBis, Types.DATE);
            s.setObject(6, aufbewahrenBis, Types.DATE);
            s.setObject(7, stapelId);
        });
    }

    @Override
    public boolean verwerfen(UUID stapelId, String meldung) {
        return aendern("update " + schema() + ".stapel set status = 'VERWORFEN', abgeschlossen = clock_timestamp(), "
                + "meldungen = meldungen || jsonb_build_array(?::text) where id = ? and status = 'GETRENNT'", s -> {
            s.setString(1, meldung);
            s.setObject(2, stapelId);
        });
    }

    @Override
    public void melden(UUID stapelId, String meldung) {
        aendern("update " + schema() + ".stapel set meldungen = meldungen || jsonb_build_array(?::text) "
                + "where id = ? and status = 'GETRENNT' and not meldungen @> jsonb_build_array(?::text)", s -> {
            s.setString(1, meldung);
            s.setObject(2, stapelId);
            s.setString(3, meldung);
        });
    }

    private boolean aendern(String sql, Parameter parameter) {
        try (Connection v = verbindung(); PreparedStatement s = v.prepareStatement(sql)) {
            parameter.setzen(s);
            return s.executeUpdate() == 1;
        } catch (SQLException e) {
            throw new IllegalStateException("Stapel nicht geändert", e);
        }
    }

    @FunctionalInterface
    private interface Parameter {
        void setzen(PreparedStatement s) throws SQLException;
    }

    private Connection verbindung() throws SQLException {
        if (!QuarkusTransaction.isActive()) {
            throw new IllegalStateException("Stapel-Abschluss nur in einer Transaktion");
        }
        Connection v = datenquelle.get().getConnection();
        try (PreparedStatement s = v.prepareStatement(ZEITGRENZE)) {
            s.execute();
        } catch (SQLException e) {
            v.close();
            throw e;
        }
        return v;
    }

    private String schema() {
        String schema = aufloesung.schema();
        if (!SCHEMA.matcher(schema).matches()) {
            throw new IllegalStateException("Stapel-Abschluss ohne Mandanten-Schema");
        }
        return schema;
    }
}
