package ch.urinet.archiv.benutzer.adapter.out.persistence;

import ch.urinet.archiv.benutzer.application.DienstkontoAlarm;
import ch.urinet.archiv.mandant.application.MandantAufloesung;
import ch.urinet.archiv.mandant.application.MandantRegister;
import io.agroal.api.AgroalDataSource;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.transaction.Transactional;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;

@ApplicationScoped
public class JdbcDienstkontoAlarm implements DienstkontoAlarm {
    private static final Logger LOG = Logger.getLogger(JdbcDienstkontoAlarm.class);
    private final Instance<AgroalDataSource> datenquelle;
    private final MandantAufloesung aufloesung;
    private final MandantRegister register;
    private final boolean nurLesen;
    private final String rolle;

    public JdbcDienstkontoAlarm(Instance<AgroalDataSource> datenquelle, MandantAufloesung aufloesung,
                               MandantRegister register,
                               @ConfigProperty(name = "archiv.kommando.nur-lesen", defaultValue = "false")
                               boolean nurLesen,
                               @ConfigProperty(name = "archiv.rolle") String rolle) {
        this.datenquelle = datenquelle;
        this.aufloesung = aufloesung;
        this.register = register;
        this.nurLesen = nurLesen;
        this.rolle = rolle;
    }

    @Override
    @Transactional(Transactional.TxType.REQUIRES_NEW)
    public void vormerken(int status) {
        String ereignis = switch (status) {
            case 401 -> "DIENSTKONTO_UNAUTORISIERT";
            case 403 -> "DIENSTKONTO_VERBOTEN";
            default -> throw new IllegalArgumentException("Kein Alarm für diesen Dienstkonto-Status");
        };
        if (nurLesen && "kommando".equals(rolle)) {
            LOG.warnf("Dienstkonto-Alarm im Nur-Lesen-Kommando nicht vorgemerkt (Kategorie: %s)", ereignis);
            return;
        }
        String schema = aufloesung.schema();
        List<String> schemata = schema.equals(MandantAufloesung.OHNE_MANDANT)
                ? register.aktive().stream().map(m -> m.code().schema()).toList()
                : List.of(schema);
        UUID id = UUID.randomUUID();
        try (Connection verbindung = datenquelle.get().getConnection()) {
            for (String ziel : schemata) {
                try (PreparedStatement einfuegen = verbindung.prepareStatement(
                        "insert into " + ziel + ".alarm (schluessel) values (?)")) {
                    einfuegen.setString(1, "verwaltungsalarm:" + id + ":" + ereignis);
                    einfuegen.executeUpdate();
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Dienstkonto-Alarm nicht vorgemerkt", e);
        }
    }
}
