package ch.urinet.archiv.steuer.adapter.out.persistence;

import ch.urinet.archiv.mandant.application.MandantAufloesung;
import ch.urinet.archiv.steuer.application.SteuerMappeInhalt;
import ch.urinet.archiv.steuer.application.SteuerMappeQuelle;
import ch.urinet.archiv.steuer.domain.SteuerMappeGrenzen;
import io.agroal.api.AgroalDataSource;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

/** Liest die aktuelle, bestätigte Markierung und ihre archivierte PDF/A-Fassung im Mandantenschema. */
@ApplicationScoped
public class JdbcSteuerMappeQuelle implements SteuerMappeQuelle {
    private static final int ZEITGRENZE_S = 30;
    private static final Pattern SCHEMA = Pattern.compile("^m_[a-z0-9_]+$");
    private final Instance<AgroalDataSource> datenquelle;
    private final MandantAufloesung aufloesung;

    public JdbcSteuerMappeQuelle(Instance<AgroalDataSource> datenquelle, MandantAufloesung aufloesung) {
        this.datenquelle = datenquelle;
        this.aufloesung = aufloesung;
    }

    @Override
    public SteuerMappeInhalt laden(int steuerjahr) {
        String schema = aufloesung.schema();
        if (!SCHEMA.matcher(schema).matches()) {
            throw new IllegalStateException("Steuer-Mappe ohne Mandantenschema");
        }
        String sql = """
                with aktuell as (
                    select distinct on (m.id) m.id as markierung_id, m.dokument_id, v.steuerjahr,
                           v.kategorie_code, v.kategorie_name, v.betrag_uebernommen, v.waehrung, v.status
                    from %s.steuer_markierung m
                    join %s.steuer_markierung_version v on v.markierung_id = m.id
                    order by m.id, v.version desc
                )
                select a.markierung_id, a.dokument_id, a.kategorie_code, a.kategorie_name, a.betrag_uebernommen,
                       a.waehrung, d.datum, d.partner_name, d.seiten, d.s3_pdfa, d.s3_version_pdfa,
                       d.sha256_pdfa, d.pdfa_fehlt
                from aktuell a
                join %s.dokument d on d.id = a.dokument_id
                where a.steuerjahr = ? and a.status = 'BESTAETIGT' and d.status = 'ARCHIVIERT'
                order by a.kategorie_code, d.datum nulls last, d.id, a.markierung_id
                """.formatted(schema, schema, schema);
        Map<UUID, BelegAufbau> belege = new LinkedHashMap<>();
        try (Connection verbindung = datenquelle.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(sql)) {
            abfrage.setQueryTimeout(ZEITGRENZE_S);
            abfrage.setInt(1, steuerjahr);
            try (ResultSet zeilen = abfrage.executeQuery()) {
                while (zeilen.next()) {
                    UUID dokumentId = zeilen.getObject("dokument_id", UUID.class);
                    String schluessel = zeilen.getString("s3_pdfa");
                    String versionId = zeilen.getString("s3_version_pdfa");
                    String sha256 = zeilen.getString("sha256_pdfa");
                    int seiten = zeilen.getInt("seiten");
                    boolean seitenFehlen = zeilen.wasNull();
                    if (zeilen.getBoolean("pdfa_fehlt") || schluessel == null || versionId == null || sha256 == null) {
                        throw new SteuerMappeGrenzen.Ueberschritten(SteuerMappeGrenzen.Grund.PDF_A_FEHLT);
                    }
                    if (seitenFehlen || seiten < 1) {
                        throw new IllegalStateException("Archivierte PDF/A-Datei ohne Seitenzahl");
                    }
                    BelegAufbau beleg = belege.computeIfAbsent(dokumentId, id -> new BelegAufbau(id,
                            zeilenDatum(zeilen), zeilenPartner(zeilen), seiten, schluessel, versionId, sha256));
                    if (beleg.seiten != seiten || !beleg.schluessel.equals(schluessel)
                            || !beleg.versionId.equals(versionId) || !beleg.sha256.equals(sha256)) {
                        throw new IllegalStateException("Markierungen eines Dokuments verweisen auf verschiedene PDF/A-Dateien");
                    }
                    beleg.markierungen.add(new SteuerMappeInhalt.Markierung(
                            zeilen.getObject("markierung_id", UUID.class),
                            zeilen.getString("kategorie_code"), zeilen.getString("kategorie_name"),
                            zeilen.getBigDecimal("betrag_uebernommen"), zeilen.getString("waehrung").strip()));
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Steuermarkierungen für die PDF-Mappe nicht gelesen", e);
        }
        List<SteuerMappeInhalt.Beleg> liste = belege.values().stream().map(BelegAufbau::fertig).toList();
        return new SteuerMappeInhalt(liste);
    }

    private static LocalDate zeilenDatum(ResultSet zeilen) {
        try {
            return zeilen.getObject("datum", LocalDate.class);
        } catch (SQLException e) {
            throw new IllegalStateException("Belegdatum der PDF-Mappe nicht gelesen", e);
        }
    }

    private static String zeilenPartner(ResultSet zeilen) {
        try {
            return zeilen.getString("partner_name");
        } catch (SQLException e) {
            throw new IllegalStateException("Partner der PDF-Mappe nicht gelesen", e);
        }
    }

    private static final class BelegAufbau {
        private final UUID id;
        private final LocalDate datum;
        private final String partner;
        private final int seiten;
        private final String schluessel;
        private final String versionId;
        private final String sha256;
        private final List<SteuerMappeInhalt.Markierung> markierungen = new ArrayList<>();

        private BelegAufbau(UUID id, LocalDate datum, String partner, int seiten, String schluessel, String versionId,
                            String sha256) {
            this.id = id;
            this.datum = datum;
            this.partner = partner;
            this.seiten = seiten;
            this.schluessel = schluessel;
            this.versionId = versionId;
            this.sha256 = sha256;
        }

        private SteuerMappeInhalt.Beleg fertig() {
            return new SteuerMappeInhalt.Beleg(id, datum, partner, seiten, schluessel, versionId, sha256,
                    markierungen);
        }
    }
}
