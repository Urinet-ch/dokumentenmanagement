package ch.urinet.archiv.sicherheit.adapter.out.persistence;

import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherheit.application.ApiTokenAlarm;
import ch.urinet.archiv.sicherheit.application.TokenQuellIp;
import ch.urinet.archiv.sicherheit.domain.ApiClient;
import ch.urinet.archiv.verarbeitung.domain.Befund;
import io.agroal.api.AgroalDataSource;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

@ApplicationScoped
public class JdbcApiTokenAlarm implements ApiTokenAlarm {
    private final Instance<AgroalDataSource> datenquelle;
    private final TokenQuellIp quellIp;

    public JdbcApiTokenAlarm(Instance<AgroalDataSource> datenquelle, TokenQuellIp quellIp) {
        this.datenquelle = datenquelle;
        this.quellIp = quellIp;
    }

    @Override
    public void vormerken(ApiClient client, Optional<String> benutzer, Instant zeit) {
        MandantCode mandant = new MandantCode(client.mandant());
        var details = new Befund.TokenDetails(client.id(), client.scope().code(), client.gueltigBis(),
                benutzer.orElse("unbekannt"), quellIp.aktuelleAdresse());
        var befund = new Befund(Befund.Quelle.APITOKEN, UUID.randomUUID().toString(),
                "TOKEN_AUSGESTELLT_GEAENDERT", zeit, details);
        try (Connection verbindung = datenquelle.get().getConnection();
             PreparedStatement alarm = verbindung.prepareStatement("insert into " + mandant.schema()
                     + ".alarm (schluessel, erstmals) values (?, ?)");
             PreparedStatement token = verbindung.prepareStatement("insert into " + mandant.schema()
                     + ".api_token_alarm (schluessel, token_id, scope, ablauf, benutzer, ip) values (?, ?, ?, ?, ?, ?)")) {
            alarm.setString(1, befund.schluessel());
            alarm.setObject(2, zeit.atOffset(ZoneOffset.UTC));
            alarm.executeUpdate();
            token.setString(1, befund.schluessel());
            token.setString(2, details.id());
            token.setString(3, details.scope());
            token.setObject(4, details.ablauf().map(t -> t.atOffset(ZoneOffset.UTC)).orElse(null));
            token.setString(5, details.benutzer());
            token.setString(6, details.ip().orElse(null));
            token.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("API-Token-Alarm nicht vorgemerkt", e);
        }
    }
}
