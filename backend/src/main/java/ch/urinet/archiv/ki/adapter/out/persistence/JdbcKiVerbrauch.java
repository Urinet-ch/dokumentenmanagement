package ch.urinet.archiv.ki.adapter.out.persistence;

import ch.urinet.archiv.ki.application.KiPort;
import ch.urinet.archiv.ki.application.KiVerbrauchPort;
import ch.urinet.archiv.mandant.application.MandantAufloesung;
import io.agroal.api.AgroalDataSource;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.transaction.Transactional;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Schreibt je Aufruf des Sprachmodells eine Zeile in {@code m_<code>.ki_verbrauch} des Mandanten aus dem Kontext
 * (design.md «KI», {@code KiVerbrauch}; Schema immer qualifiziert). Eigene Transaktion, damit der Verbrauch auch dann
 * bleibt, wenn der Auftrag danach scheitert. Nur Zweck, Modell und Tokens, nie Inhalte.
 */
@ApplicationScoped
public class JdbcKiVerbrauch implements KiVerbrauchPort {

    private static final Pattern SCHEMA = Pattern.compile("^m_[a-z0-9_]+$");

    private final Instance<AgroalDataSource> datenquelle;
    private final MandantAufloesung aufloesung;

    public JdbcKiVerbrauch(Instance<AgroalDataSource> datenquelle, MandantAufloesung aufloesung) {
        this.datenquelle = datenquelle;
        this.aufloesung = aufloesung;
    }

    @Override
    @Transactional(Transactional.TxType.REQUIRES_NEW)
    public void erfassen(String zweck, KiPort.Verbrauch verbrauch) {
        erfassen(zweck, verbrauch, null);
    }

    @Override
    @Transactional(Transactional.TxType.REQUIRES_NEW)
    public void erfassen(String zweck, KiPort.Verbrauch verbrauch, UUID ingestEntwurfId) {
        String schema = aufloesung.schema();
        if (!SCHEMA.matcher(schema).matches()) {
            throw new IllegalStateException("KI-Verbrauch ohne Mandanten-Schema");
        }
        String sql = "insert into " + schema + ".ki_verbrauch "
                + "(zweck, modell, tokens_ein, tokens_aus, ingest_entwurf_id) values (?, ?, ?, ?, ?)";
        try (Connection verbindung = datenquelle.get().getConnection();
             PreparedStatement einfuegen = verbindung.prepareStatement(sql)) {
            einfuegen.setString(1, zweck);
            einfuegen.setString(2, verbrauch.modell());
            einfuegen.setInt(3, (int) Math.min(Integer.MAX_VALUE, Math.max(0, verbrauch.tokensEin())));
            einfuegen.setInt(4, (int) Math.min(Integer.MAX_VALUE, Math.max(0, verbrauch.tokensAus())));
            einfuegen.setObject(5, ingestEntwurfId);
            einfuegen.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("KI-Verbrauch nicht geschrieben", e);
        }
    }

    @Override
    public long tokensSeit(String zweck, Instant seit) {
        if (!KiVerbrauchPort.STEUER_NACHLAUF.equals(zweck)) {
            throw new IllegalArgumentException("Nur der Steuer-Nachlauf darf sein Budget abfragen");
        }
        String schema = aufloesung.schema();
        if (!SCHEMA.matcher(schema).matches()) {
            throw new IllegalStateException("KI-Verbrauch ohne Mandanten-Schema");
        }
        String sql = "select least(coalesce(sum(tokens_ein::numeric + tokens_aus::numeric), 0), "
                + "9223372036854775807)::bigint from " + schema
                + ".ki_verbrauch where zweck = ? and zeit >= ?";
        try (Connection verbindung = datenquelle.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(sql)) {
            abfrage.setQueryTimeout(5);
            abfrage.setString(1, zweck);
            abfrage.setObject(2, seit.atOffset(ZoneOffset.UTC));
            try (var ergebnis = abfrage.executeQuery()) {
                if (!ergebnis.next()) {
                    throw new IllegalStateException("KI-Verbrauchsabfrage ohne Ergebnis");
                }
                return ergebnis.getLong(1);
            }
        } catch (SQLException e) {
            throw new IllegalStateException("KI-Verbrauch nicht abgefragt", e);
        }
    }
}
