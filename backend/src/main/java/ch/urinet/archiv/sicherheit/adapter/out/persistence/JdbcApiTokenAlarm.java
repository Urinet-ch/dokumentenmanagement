package ch.urinet.archiv.sicherheit.adapter.out.persistence;

import ch.urinet.archiv.ablage.domain.Stufe;
import ch.urinet.archiv.gemeinsam.domain.Ursachen;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherheit.application.ApiTokenAlarm;
import ch.urinet.archiv.sicherheit.domain.ApiClient;
import ch.urinet.archiv.verarbeitung.application.Ueberwachung;
import ch.urinet.archiv.verarbeitung.domain.Befund;
import io.agroal.api.AgroalDataSource;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Event;
import jakarta.enterprise.event.Observes;
import jakarta.enterprise.event.TransactionPhase;
import jakarta.enterprise.inject.Instance;
import jakarta.transaction.Transactional;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

@ApplicationScoped
public class JdbcApiTokenAlarm implements ApiTokenAlarm {
    private static final Logger LOG = Logger.getLogger(JdbcApiTokenAlarm.class);
    private final Instance<AgroalDataSource> datenquelle;
    private final Event<Ereignis> ereignisse;
    private final Ueberwachung ueberwachung;
    private final Stufe stufe;

    record Ereignis(MandantCode mandant, Befund befund) { }

    public JdbcApiTokenAlarm(Instance<AgroalDataSource> datenquelle, Event<Ereignis> ereignisse,
                             Ueberwachung ueberwachung,
                             @ConfigProperty(name = "archiv.stufe", defaultValue = "B") String stufe) {
        this.datenquelle = datenquelle;
        this.ereignisse = ereignisse;
        this.ueberwachung = ueberwachung;
        this.stufe = Stufe.aus(Optional.ofNullable(stufe));
    }

    @Override
    public void vormerken(ApiClient client, Optional<String> benutzer, Instant zeit) {
        MandantCode mandant = new MandantCode(client.mandant());
        var details = new Befund.TokenDetails(client.id(), client.scope().code(), client.gueltigBis(),
                benutzer.orElse("unbekannt"));
        var befund = new Befund(Befund.Quelle.APITOKEN, UUID.randomUUID().toString(),
                "TOKEN_AUSGESTELLT_GEAENDERT", zeit, details);
        try (Connection verbindung = datenquelle.get().getConnection();
             PreparedStatement alarm = verbindung.prepareStatement("insert into " + mandant.schema()
                     + ".alarm (schluessel, erstmals) values (?, ?)");
             PreparedStatement token = verbindung.prepareStatement("insert into " + mandant.schema()
                     + ".api_token_alarm (schluessel, token_id, scope, ablauf, benutzer) values (?, ?, ?, ?, ?)")) {
            alarm.setString(1, befund.schluessel());
            alarm.setObject(2, zeit.atOffset(ZoneOffset.UTC));
            alarm.executeUpdate();
            token.setString(1, befund.schluessel());
            token.setString(2, details.id());
            token.setString(3, details.scope());
            token.setObject(4, details.ablauf().map(t -> t.atOffset(ZoneOffset.UTC)).orElse(null));
            token.setString(5, details.benutzer());
            token.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("API-Token-Alarm nicht vorgemerkt", e);
        }
        ereignisse.fire(new Ereignis(mandant, befund));
    }

    @Transactional(Transactional.TxType.REQUIRES_NEW)
    void nachCommit(@Observes(during = TransactionPhase.AFTER_SUCCESS) Ereignis ereignis) {
        if (stufe == Stufe.P) {
            return;
        }
        try {
            ueberwachung.sofortMelden(ereignis.mandant(), ereignis.befund());
        } catch (RuntimeException e) {
            LOG.warnf("API-Token-Alarm für Mandant %s wird erneut versucht, ursache=%s",
                    ereignis.mandant().wert(), Ursachen.kette(e));
        }
    }
}
