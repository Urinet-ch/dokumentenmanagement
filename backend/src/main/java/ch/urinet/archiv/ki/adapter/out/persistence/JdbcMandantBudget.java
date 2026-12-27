package ch.urinet.archiv.ki.adapter.out.persistence;

import ch.urinet.archiv.ki.application.oeffentlich.MandantBudget;
import ch.urinet.archiv.ki.domain.oeffentlich.ChatBudgetGrenzen;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.verarbeitung.domain.Befund;
import io.agroal.api.AgroalDataSource;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

/**
 * {@code public.mandant_budget} per JDBC (Spec 03, Req 6.4; Changesets {@code public/012} und {@code public/038}): eine
 * Zeile je Mandant und Monat
 * (erster Tag, Monat in {@code Europe/Zurich}). Verbrauchen ist ein einziger {@code insert … on conflict do update}, damit
 * gleichzeitige Fragen nichts verlieren. Eine bedingte Aktualisierung reserviert atomar den einzigen laufenden Platz des
 * Monats; jede Anweisung läuft in einer kurzen Transaktion. Die Reservierung ist ein Lease: {@code laufend_seit} hält den
 * Beginn, und eine Reservierung, die älter ist als {@code archiv.webseite.chat.reservierung-ablauf}, gilt als verwaist
 * (Absturz, Deploy oder gescheiterte Freigabe) und wird von der nächsten Frage übernommen. Ohne Zeile gilt der Standard
 * {@code archiv.webseite.chat.monatsbudget-tokens}; das Tageskontingent wird daraus mit
 * {@code archiv.webseite.chat.tagesbudget-anteil} berechnet.
 */
@ApplicationScoped
public class JdbcMandantBudget implements MandantBudget {

    static final int ZEITGRENZE_S = 10;
    private static final ZoneId ZUERICH = ZoneId.of("Europe/Zurich");
    private static final Logger LOG = Logger.getLogger(JdbcMandantBudget.class);

    private final Instance<AgroalDataSource> datenquelle;
    private final long standard;
    private final Clock uhr;
    private final Duration ablauf;
    private final ChatBudgetGrenzen grenzen;
    private final MandantBudgetAlarmVormerker alarmVormerker;
    private final MandantCode betreiber;

    @Inject
    public JdbcMandantBudget(Instance<AgroalDataSource> datenquelle,
                             @ConfigProperty(name = "archiv.webseite.chat.monatsbudget-tokens") long standard,
                             @ConfigProperty(name = "archiv.webseite.chat.tagesbudget-anteil") BigDecimal tagesanteil,
                             @ConfigProperty(name = "archiv.ueberwachung.betrieb-mandant") String betreiber,
                             MandantBudgetAlarmVormerker alarmVormerker,
                             @ConfigProperty(name = "archiv.webseite.chat.reservierung-ablauf") Duration ablauf) {
        this(datenquelle, standard, tagesanteil, Clock.systemUTC(), ablauf, alarmVormerker,
                new MandantCode(betreiber));
    }

    JdbcMandantBudget(Instance<AgroalDataSource> datenquelle, long standard, BigDecimal tagesanteil, Clock uhr,
                      Duration ablauf, MandantBudgetAlarmVormerker alarmVormerker, MandantCode betreiber) {
        if (standard < 0) {
            throw new IllegalArgumentException("archiv.webseite.chat.monatsbudget-tokens darf nicht negativ sein");
        }
        if (ablauf == null || ablauf.isZero() || ablauf.isNegative()) {
            throw new IllegalArgumentException("archiv.webseite.chat.reservierung-ablauf muss positiv sein");
        }
        this.grenzen = new ChatBudgetGrenzen(tagesanteil);
        this.ablauf = ablauf;
        this.datenquelle = datenquelle;
        this.standard = standard;
        this.uhr = uhr;
        this.alarmVormerker = alarmVormerker;
        this.betreiber = betreiber;
    }

    @Override
    @Transactional
    public Stand stand(MandantCode mandant) {
        LocalDate monat = monat();
        try (Connection verbindung = datenquelle.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(
                     "select tokens_max, tokens_verbraucht from public.mandant_budget where mandant = ? and monat = ?")) {
            abfrage.setQueryTimeout(ZEITGRENZE_S);
            abfrage.setString(1, mandant.wert());
            abfrage.setDate(2, Date.valueOf(monat));
            try (ResultSet zeile = abfrage.executeQuery()) {
                return zeile.next() ? new Stand(monat, zeile.getLong(1), zeile.getLong(2))
                        : new Stand(monat, standard, 0);
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Budgetstand des Chatbots nicht lesbar", e);
        }
    }

    @Override
    @Transactional(Transactional.TxType.REQUIRES_NEW)
    public Reservierung reservieren(MandantCode mandant) {
        LocalDate monat = monat();
        LocalDate heute = heute();
        try (Connection verbindung = datenquelle.get().getConnection();
             PreparedStatement anlegen = verbindung.prepareStatement(
                     "insert into public.mandant_budget (mandant, monat, tokens_max, tokens_verbraucht) "
                             + "values (?, ?, ?, 0) on conflict (mandant, monat) do nothing")) {
            anlegen.setQueryTimeout(ZEITGRENZE_S);
            anlegen.setString(1, mandant.wert());
            anlegen.setDate(2, Date.valueOf(monat));
            anlegen.setLong(3, standard);
            anlegen.executeUpdate();
            // Eine Senkung von tokens_max kann eine Schwelle ohne neuen Verbrauch überschreiten.
            meldeSchwellen(verbindung, mandant, monat);
            try (PreparedStatement tageswechsel = verbindung.prepareStatement(
                    "update public.mandant_budget set tagesdatum = ?, tages_tokens_verbraucht = 0 "
                            + "where mandant = ? and monat = ? and tagesdatum is distinct from ?")) {
                tageswechsel.setDate(1, Date.valueOf(heute));
                tageswechsel.setString(2, mandant.wert());
                tageswechsel.setDate(3, Date.valueOf(monat));
                tageswechsel.setDate(4, Date.valueOf(heute));
                tageswechsel.setQueryTimeout(ZEITGRENZE_S);
                tageswechsel.executeUpdate();
            }
            try (PreparedStatement reservieren = verbindung.prepareStatement(
                    "update public.mandant_budget set frage_laufend = true, laufend_seit = ? where mandant = ? "
                            + "and monat = ? and tokens_verbraucht < tokens_max "
                            + "and tages_tokens_verbraucht < case when tokens_max = 0 then 0 "
                            + "else greatest(1, floor(tokens_max * ?)::bigint) end "
                            + "and (not frage_laufend or laufend_seit is null or laufend_seit < ?)");
                 PreparedStatement abfrage = verbindung.prepareStatement(
                         "select frage_laufend, tokens_verbraucht >= tokens_max, tokens_max > 0 "
                                 + "and tages_tokens_verbraucht >= greatest(1, floor(tokens_max * ?)::bigint) "
                                 + "from public.mandant_budget "
                                 + "where mandant = ? and monat = ?")) {
                for (int versuch = 0; versuch < 2; versuch++) {
                    Instant jetzt = uhr.instant();
                    reservieren.setQueryTimeout(ZEITGRENZE_S);
                    reservieren.setTimestamp(1, Timestamp.from(jetzt));
                    reservieren.setString(2, mandant.wert());
                    reservieren.setDate(3, Date.valueOf(monat));
                    reservieren.setBigDecimal(4, grenzen.tagesanteil());
                    reservieren.setTimestamp(5, Timestamp.from(jetzt.minus(ablauf)));
                    if (reservieren.executeUpdate() == 1) {
                        return new Reservierung(ReservierungsStatus.RESERVIERT, monat);
                    }
                    abfrage.setQueryTimeout(ZEITGRENZE_S);
                    abfrage.setBigDecimal(1, grenzen.tagesanteil());
                    abfrage.setString(2, mandant.wert());
                    abfrage.setDate(3, Date.valueOf(monat));
                    try (ResultSet zeile = abfrage.executeQuery()) {
                        if (!zeile.next()) {
                            throw new IllegalStateException("Budget des Chatbots nicht vorhanden");
                        }
                        if (zeile.getBoolean(1)) {
                            return new Reservierung(ReservierungsStatus.BEREITS_LAUFEND, monat);
                        }
                        boolean monatsbudgetErschoepft = zeile.getBoolean(2);
                        boolean tagesbudgetErschoepft = zeile.getBoolean(3);
                        if (monatsbudgetErschoepft || tagesbudgetErschoepft) {
                            if (tagesbudgetErschoepft) {
                                // je Mandant und Tag bleibt es bei einer Zeile (on conflict do nothing)
                                meldeTagesalarm(mandant, heute);
                            }
                            return new Reservierung(ReservierungsStatus.BUDGET_ERSCHOEPFT, monat);
                        }
                    }
                }
            }
            return new Reservierung(ReservierungsStatus.BEREITS_LAUFEND, monat);
        } catch (SQLException e) {
            throw new IllegalStateException("Budget des Chatbots nicht reserviert", e);
        }
    }

    @Override
    @Transactional(Transactional.TxType.REQUIRES_NEW)
    public void freigeben(MandantCode mandant, LocalDate monat) {
        try (Connection verbindung = datenquelle.get().getConnection();
             PreparedStatement befehl = verbindung.prepareStatement(
                     "update public.mandant_budget set frage_laufend = false, laufend_seit = null "
                             + "where mandant = ? and monat = ? and frage_laufend")) {
            befehl.setQueryTimeout(ZEITGRENZE_S);
            befehl.setString(1, mandant.wert());
            befehl.setDate(2, Date.valueOf(monat));
            befehl.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("Budget-Reservierung des Chatbots nicht freigegeben", e);
        }
    }

    @Override
    @Transactional(Transactional.TxType.REQUIRES_NEW)
    public void verbrauchen(MandantCode mandant, LocalDate monat, long tokens) {
        if (tokens < 0) {
            throw new IllegalArgumentException("Tokens negativ");
        }
        if (tokens == 0) {
            return;
        }
        LocalDate heute = heute();
        try (Connection verbindung = datenquelle.get().getConnection();
             PreparedStatement befehl = verbindung.prepareStatement(
                     "insert into public.mandant_budget (mandant, monat, tokens_max, tokens_verbraucht, "
                             + "tagesdatum, tages_tokens_verbraucht) values (?, ?, ?, ?, ?, ?) "
                             + "on conflict (mandant, monat) do update set "
                             + "tokens_verbraucht = public.mandant_budget.tokens_verbraucht + excluded.tokens_verbraucht, "
                             + "tages_tokens_verbraucht = case when public.mandant_budget.tagesdatum = excluded.tagesdatum "
                             + "then public.mandant_budget.tages_tokens_verbraucht + excluded.tages_tokens_verbraucht "
                             + "else excluded.tages_tokens_verbraucht end, tagesdatum = excluded.tagesdatum "
                             + "returning tokens_max, tokens_verbraucht, tages_tokens_verbraucht")) {
            befehl.setQueryTimeout(ZEITGRENZE_S);
            befehl.setString(1, mandant.wert());
            befehl.setDate(2, Date.valueOf(monat));
            befehl.setLong(3, standard);
            befehl.setLong(4, tokens);
            befehl.setDate(5, Date.valueOf(heute));
            befehl.setLong(6, tokens);
            try (ResultSet zeile = befehl.executeQuery()) {
                if (!zeile.next()) {
                    throw new IllegalStateException("Budget des Chatbots nicht geschrieben");
                }
                long maximum = zeile.getLong(1);
                meldeSchwellen(mandant, monat, maximum, zeile.getLong(2));
                // Budget 0 schaltet den Chat ab: kein Tagesalarm, wie bei den Monatsschwellen
                if (maximum > 0 && zeile.getLong(3) >= grenzen.tageskontingent(maximum)) {
                    meldeTagesalarm(mandant, heute);
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Budget des Chatbots nicht geschrieben", e);
        }
    }

    private void meldeSchwellen(Connection verbindung, MandantCode mandant, LocalDate monat) throws SQLException {
        try (PreparedStatement abfrage = verbindung.prepareStatement(
                "select tokens_max, tokens_verbraucht from public.mandant_budget where mandant = ? and monat = ?")) {
            abfrage.setQueryTimeout(ZEITGRENZE_S);
            abfrage.setString(1, mandant.wert());
            abfrage.setDate(2, Date.valueOf(monat));
            try (ResultSet zeile = abfrage.executeQuery()) {
                if (!zeile.next()) {
                    return;
                }
                meldeSchwellen(mandant, monat, zeile.getLong(1), zeile.getLong(2));
            }
        }
    }

    private void meldeSchwellen(MandantCode mandant, LocalDate monat, long maximum, long verbrauch) {
        for (int prozent : grenzen.erreichteAlarmschwellen(maximum, verbrauch)) {
            Befund befund = new Befund(Befund.Quelle.CHAT_BUDGET, mandant.wert(),
                    ChatBudgetGrenzen.alarmStatus(prozent, monat));
            vormerken(mandant, befund);
        }
    }

    private void meldeTagesalarm(MandantCode mandant, LocalDate tag) {
        vormerken(mandant, new Befund(Befund.Quelle.CHAT_BUDGET, mandant.wert(),
                ChatBudgetGrenzen.tagesalarmStatus(tag)));
    }

    private void vormerken(MandantCode mandant, Befund befund) {
        try {
            alarmVormerker.vormerken(betreiber, befund);
        } catch (RuntimeException e) {
            LOG.warnf("Chat-Budget-Alarm für Mandant %s konnte nicht vorgemerkt werden (%s)",
                    mandant.wert(), e.getClass().getName());
        }
    }

    private LocalDate monat() {
        return LocalDate.now(uhr.withZone(ZUERICH)).withDayOfMonth(1);
    }

    private LocalDate heute() {
        return LocalDate.now(uhr.withZone(ZUERICH));
    }
}
