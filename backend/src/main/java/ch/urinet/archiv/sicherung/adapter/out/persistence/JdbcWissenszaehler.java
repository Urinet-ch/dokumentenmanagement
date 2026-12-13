package ch.urinet.archiv.sicherung.adapter.out.persistence;

import ch.urinet.archiv.mandant.application.MandantAufloesung;
import ch.urinet.archiv.mandant.application.MandantKontext;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherung.application.Wissenszaehler;
import io.agroal.api.AgroalDataSource;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.OptionalLong;

@ApplicationScoped
public class JdbcWissenszaehler implements Wissenszaehler {
    private final Instance<AgroalDataSource> datenquelle;
    private final MandantAufloesung aufloesung;
    private final MandantKontext kontext;

    public JdbcWissenszaehler(Instance<AgroalDataSource> datenquelle, MandantAufloesung aufloesung,
                              MandantKontext kontext) {
        this.datenquelle = datenquelle;
        this.aufloesung = aufloesung;
        this.kontext = kontext;
    }

    @Override
    public Anzahl zaehlen(MandantCode mandant) {
        return kontext.mit(mandant, () -> {
            String schema = aufloesung.schema();
            if (!schema.matches("m_[a-z0-9_]+")) {
                throw new IllegalStateException("Mandantenschema ungültig");
            }
            String sql = "select (select count(*) from " + schema + ".wissensseite), "
                    + "(select count(*) from " + schema + ".wissensseite_version), "
                    + "(select count(*) from " + schema + ".dokument)";
            try (Connection verbindung = datenquelle.get().getConnection();
                 var befehl = verbindung.prepareStatement(sql);
                 var ergebnis = befehl.executeQuery()) {
                if (!ergebnis.next()) {
                    throw new IllegalStateException("Wissenszähler nicht lesbar");
                }
                return new Anzahl(ergebnis.getLong(1), ergebnis.getLong(2),
                        OptionalLong.of(ergebnis.getLong(3)));
            } catch (SQLException e) {
                throw new IllegalStateException("Wissenszähler nicht lesbar", e);
            }
        });
    }
}
