package ch.urinet.archiv.sicherheit.adapter.out.persistence;

import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherheit.application.WebseitenMandanten;
import ch.urinet.archiv.sicherheit.domain.ApiTokenScope;
import io.agroal.api.AgroalDataSource;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.Set;

/** {@link WebseitenMandanten} aus {@code public.api_client} und {@code public.mandant}. */
@ApplicationScoped
public class JdbcWebseitenMandanten implements WebseitenMandanten {

    static final int ZEITGRENZE_S = 30;

    private final Instance<AgroalDataSource> datenquelle;

    public JdbcWebseitenMandanten(Instance<AgroalDataSource> datenquelle) {
        this.datenquelle = datenquelle;
    }

    @Override
    public Set<MandantCode> mitLeseSchluessel(Instant jetzt) {
        try (Connection verbindung = datenquelle.get().getConnection(); PreparedStatement abfrage =
                verbindung.prepareStatement("select distinct m.code from public.mandant m "
                        + "join public.api_client c on c.mandant = m.code where m.aktiv and c.aktiv and c.scope = ? "
                        + "and (c.gueltig_bis is null or c.gueltig_bis > ?) order by m.code")) {
            abfrage.setQueryTimeout(ZEITGRENZE_S);
            abfrage.setString(1, ApiTokenScope.WEBSEITE_LESEN.code());
            abfrage.setTimestamp(2, Timestamp.from(jetzt));
            Set<MandantCode> mandanten = new LinkedHashSet<>();
            try (ResultSet zeile = abfrage.executeQuery()) {
                while (zeile.next()) {
                    mandanten.add(new MandantCode(zeile.getString(1)));
                }
            }
            return mandanten;
        } catch (SQLException e) {
            throw new IllegalStateException("Mandanten mit Webseiten-Schlüssel nicht lesbar", e);
        }
    }
}
