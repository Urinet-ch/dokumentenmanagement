package ch.urinet.archiv.benutzer.adapter.out.persistence;

import ch.urinet.archiv.benutzer.application.DienstkontoAlarm;
import ch.urinet.archiv.mandant.application.MandantAufloesung;
import ch.urinet.archiv.mandant.application.MandantRegister;
import ch.urinet.archiv.verarbeitung.domain.Befund;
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

@ApplicationScoped
public class JdbcDienstkontoAlarm implements DienstkontoAlarm {
    private static final Logger LOG = Logger.getLogger(JdbcDienstkontoAlarm.class);
    private static final String PRAEFIX = "verwaltungsalarm:" + Befund.DIENSTKONTO + ":";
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
        try (Connection verbindung = datenquelle.get().getConnection()) {
            for (String ziel : schemata) {
                // höchstens ein offener Alarm je Status: nur ein erledigter wird wieder geöffnet, und erst eine
                // Stunde nach der Erledigung (dämpft ein Wechselspiel von Erfolg und Ablehnung)
                try (PreparedStatement einfuegen = verbindung.prepareStatement(
                        "insert into " + ziel + ".alarm (schluessel) values (?) on conflict (schluessel) do update "
                                + "set erstmals = clock_timestamp(), gemeldet = null, erledigt = null, "
                                + "anspruch_bis = null where alarm.erledigt < clock_timestamp() - interval '1 hour'")) {
                    einfuegen.setString(1, PRAEFIX + ereignis);
                    einfuegen.executeUpdate();
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Dienstkonto-Alarm nicht vorgemerkt", e);
        }
    }

    @Override
    @Transactional(Transactional.TxType.REQUIRES_NEW)
    public boolean erledigen() {
        if (nurLesen && "kommando".equals(rolle)) {
            return false;
        }
        boolean wartend = false;
        try (Connection verbindung = datenquelle.get().getConnection()) {
            for (String ziel : register.aktive().stream().map(m -> m.code().schema()).toList()) {
                // nur zugestellte: ein noch nicht versandter Alarm geht trotz Erholung noch hinaus
                try (PreparedStatement aendern = verbindung.prepareStatement("update " + ziel
                        + ".alarm set erledigt = clock_timestamp() where starts_with(schluessel, ?) "
                        + "and erledigt is null and gemeldet is not null")) {
                    aendern.setString(1, PRAEFIX);
                    aendern.executeUpdate();
                }
                try (PreparedStatement offen = verbindung.prepareStatement("select exists (select 1 from " + ziel
                        + ".alarm where starts_with(schluessel, ?) and erledigt is null and gemeldet is null)")) {
                    offen.setString(1, PRAEFIX);
                    try (java.sql.ResultSet zeile = offen.executeQuery()) {
                        wartend |= zeile.next() && zeile.getBoolean(1);
                    }
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Dienstkonto-Alarme nicht erledigt", e);
        }
        return wartend;
    }
}
