package ch.urinet.archiv.ki.adapter.out.persistence;

import ch.urinet.archiv.ki.application.oeffentlich.MandantBudget;
import ch.urinet.archiv.ki.domain.oeffentlich.ChatBudgetGrenzen;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.verarbeitung.domain.Befund;
import io.agroal.api.AgroalDataSource;
import io.quarkus.narayana.jta.QuarkusTransaction;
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
import java.sql.Types;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

/**
 * {@code public.mandant_budget} und {@code public.mandant_budget_reservierung} per JDBC (Spec 03, Req 6.4; Changesets
 * {@code public/012}, {@code public/250} und {@code public/251}): eine Zeile je Mandant und Monat (erster Tag, Monat in
 * {@code Europe/Zurich}) und eine Zeile je laufender Frage. Jede Methode läuft in einer kurzen Transaktion.
 * <p>
 * Reservieren und Verbrauchen sperren zuerst die Budgetzeile; dadurch entscheidet je Mandant und Monat immer nur eine
 * Transaktion, auch bei mehreren Instanzen. Ohne laufende Frage genügt ein Rest im Budget; diese Frage hat Vorrang und darf
 * ihn als einzige überschreiten. Jede weitere Frage braucht einen freien Platz und Deckung: Verbrauch, alle Reservierungen
 * und die eigene passen in Monatsbudget und Tageskontingent.
 * <p>
 * Die Reservierung ist ein Lease: Ist sie älter als {@code archiv.webseite.chat.reservierung-ablauf}, gilt sie als verwaist
 * (Absturz, Deploy oder gescheiterte Freigabe) und die nächste Frage entfernt sie. Freigabe und Verbrauch wirken nur auf die
 * eigene Kennung. {@code frage_laufend} schreibt nur noch ein Vorgänger dieser Fassung; seine laufende Frage zählt hier als
 * belegter Platz. Ohne Zeile gilt der Standard {@code archiv.webseite.chat.monatsbudget-tokens}; das Tageskontingent wird
 * daraus mit {@code archiv.webseite.chat.tagesbudget-anteil} berechnet.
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
    private final int plaetze;
    private final long bedarf;
    private final ChatBudgetGrenzen grenzen;
    private final MandantBudgetAlarmVormerker alarmVormerker;
    private final MandantCode betreiber;

    @Inject
    public JdbcMandantBudget(Instance<AgroalDataSource> datenquelle,
                             @ConfigProperty(name = "archiv.webseite.chat.monatsbudget-tokens") long standard,
                             @ConfigProperty(name = "archiv.webseite.chat.tagesbudget-anteil") BigDecimal tagesanteil,
                             @ConfigProperty(name = "archiv.ueberwachung.betrieb-mandant") String betreiber,
                             MandantBudgetAlarmVormerker alarmVormerker,
                             @ConfigProperty(name = "archiv.webseite.chat.reservierung-ablauf") Duration ablauf,
                             @ConfigProperty(name = "archiv.webseite.chat.gleichzeitig-je-mandant") int plaetze,
                             @ConfigProperty(name = "archiv.webseite.chat.reservierung-tokens") long bedarf) {
        this(datenquelle, standard, tagesanteil, Clock.systemUTC(), ablauf, plaetze, bedarf, alarmVormerker,
                new MandantCode(betreiber));
    }

    JdbcMandantBudget(Instance<AgroalDataSource> datenquelle, long standard, BigDecimal tagesanteil, Clock uhr,
                      Duration ablauf, int plaetze, long bedarf, MandantBudgetAlarmVormerker alarmVormerker, MandantCode betreiber) {
        if (standard < 0) {
            throw new IllegalArgumentException("archiv.webseite.chat.monatsbudget-tokens darf nicht negativ sein");
        }
        if (ablauf == null || ablauf.isZero() || ablauf.isNegative()) {
            throw new IllegalArgumentException("archiv.webseite.chat.reservierung-ablauf muss positiv sein");
        }
        if (plaetze < 1) {
            throw new IllegalArgumentException("archiv.webseite.chat.gleichzeitig-je-mandant muss mindestens 1 sein");
        }
        if (bedarf < 1) {
            throw new IllegalArgumentException("archiv.webseite.chat.reservierung-tokens muss mindestens 1 sein");
        }
        this.grenzen = new ChatBudgetGrenzen(tagesanteil);
        this.ablauf = ablauf;
        this.plaetze = plaetze;
        this.bedarf = bedarf;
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
    public Reservierung reservieren(MandantCode mandant) {
        return danachMelden(mandant, alarme -> reservieren(mandant, alarme));
    }

    /**
     * Führt die Arbeit in einer eigenen Transaktion aus und merkt die Alarme erst nach dem Commit vor: Das Vormerken braucht
     * eine zweite Verbindung und soll die gesperrte Budgetzeile nicht aufhalten.
     */
    private <T> T danachMelden(MandantCode mandant, Function<Set<Befund>, T> arbeit) {
        Set<Befund> alarme = new LinkedHashSet<>();
        T ergebnis = QuarkusTransaction.requiringNew().call(() -> arbeit.apply(alarme));
        alarme.forEach(befund -> vormerken(mandant, befund));
        return ergebnis;
    }

    private Reservierung reservieren(MandantCode mandant, Set<Befund> alarme) {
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
            meldeSchwellen(verbindung, mandant, monat, alarme);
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
            return platzBelegen(verbindung, mandant, monat, heute, alarme);
        } catch (SQLException e) {
            throw new IllegalStateException("Budget des Chatbots nicht reserviert", e);
        }
    }

    /** Entscheidet unter der Sperre der Budgetzeile; sie gilt bis zum Ende der Transaktion. */
    private Reservierung platzBelegen(Connection verbindung, MandantCode mandant, LocalDate monat, LocalDate heute,
                                      Set<Befund> alarme) throws SQLException {
        Instant jetzt = uhr.instant();
        Timestamp ablaufgrenze = Timestamp.from(jetzt.minus(ablauf));
        long maximum;
        long verbrauch;
        long tagesverbrauch;
        boolean vorgaengerLaeuft;
        try (PreparedStatement sperren = verbindung.prepareStatement(
                "select tokens_max, tokens_verbraucht, tages_tokens_verbraucht, frage_laufend and laufend_seit >= ? "
                        + "from public.mandant_budget where mandant = ? and monat = ? for update")) {
            sperren.setQueryTimeout(ZEITGRENZE_S);
            sperren.setTimestamp(1, ablaufgrenze);
            sperren.setString(2, mandant.wert());
            sperren.setDate(3, Date.valueOf(monat));
            try (ResultSet zeile = sperren.executeQuery()) {
                if (!zeile.next()) {
                    throw new IllegalStateException("Budget des Chatbots nicht vorhanden");
                }
                maximum = zeile.getLong(1);
                verbrauch = zeile.getLong(2);
                tagesverbrauch = zeile.getLong(3);
                vorgaengerLaeuft = zeile.getBoolean(4);
            }
        }
        try (PreparedStatement verwaiste = verbindung.prepareStatement(
                "delete from public.mandant_budget_reservierung where mandant = ? and laufend_seit < ?")) {
            verwaiste.setQueryTimeout(ZEITGRENZE_S);
            verwaiste.setString(1, mandant.wert());
            verwaiste.setTimestamp(2, ablaufgrenze);
            verwaiste.executeUpdate();
        }
        Laufende laufende = laufende(verbindung, mandant, null, ablaufgrenze, vorgaengerLaeuft);
        boolean vorrang = laufende.anzahl() == 0;
        if (vorrang && !grenzen.restVorhanden(maximum, verbrauch, tagesverbrauch)) {
            if (maximum > 0 && tagesverbrauch >= grenzen.tageskontingent(maximum)) {
                // je Mandant und Tag bleibt es bei einer Zeile (on conflict do nothing)
                alarme.add(tagesalarm(mandant, heute));
            }
            return Reservierung.abgelehnt(ReservierungsStatus.BUDGET_ERSCHOEPFT, monat);
        }
        if (!vorrang && (laufende.anzahl() >= plaetze
                || !grenzen.gedeckt(maximum, verbrauch, tagesverbrauch, laufende.tokens(), bedarf))) {
            return Reservierung.abgelehnt(ReservierungsStatus.BEREITS_LAUFEND, monat);
        }
        Reservierung reservierung = new Reservierung(ReservierungsStatus.RESERVIERT, UUID.randomUUID(), monat);
        try (PreparedStatement einfuegen = verbindung.prepareStatement(
                "insert into public.mandant_budget_reservierung (id, mandant, monat, tokens_reserviert, vorrang, "
                        + "laufend_seit) values (?, ?, ?, ?, ?, ?)")) {
            einfuegen.setQueryTimeout(ZEITGRENZE_S);
            einfuegen.setObject(1, reservierung.id());
            einfuegen.setString(2, mandant.wert());
            einfuegen.setDate(3, Date.valueOf(monat));
            einfuegen.setLong(4, bedarf);
            einfuegen.setBoolean(5, vorrang);
            einfuegen.setTimestamp(6, Timestamp.from(jetzt));
            einfuegen.executeUpdate();
        }
        return reservierung;
    }

    /** Laufende Fragen eines Mandanten (alle Monate) und die Tokens, die sie noch belegen. */
    private record Laufende(int anzahl, long tokens) {
    }

    private Laufende laufende(Connection verbindung, MandantCode mandant, UUID ausser, Timestamp ablaufgrenze,
                              boolean vorgaengerLaeuft) throws SQLException {
        try (PreparedStatement abfrage = verbindung.prepareStatement(
                "select count(*), coalesce(sum(tokens_reserviert), 0) from public.mandant_budget_reservierung "
                        + "where mandant = ? and laufend_seit >= ? and id is distinct from ?")) {
            abfrage.setQueryTimeout(ZEITGRENZE_S);
            abfrage.setString(1, mandant.wert());
            abfrage.setTimestamp(2, ablaufgrenze);
            abfrage.setObject(3, ausser, Types.OTHER);
            try (ResultSet zeile = abfrage.executeQuery()) {
                zeile.next();
                return new Laufende(zeile.getInt(1) + (vorgaengerLaeuft ? 1 : 0),
                        zeile.getLong(2) + (vorgaengerLaeuft ? bedarf : 0));
            }
        }
    }

    @Override
    @Transactional(Transactional.TxType.REQUIRES_NEW)
    public void freigeben(MandantCode mandant, Reservierung reservierung) {
        try (Connection verbindung = datenquelle.get().getConnection();
             PreparedStatement befehl = verbindung.prepareStatement(
                     "delete from public.mandant_budget_reservierung where id = ? and mandant = ?")) {
            befehl.setQueryTimeout(ZEITGRENZE_S);
            befehl.setObject(1, reservierung.id());
            befehl.setString(2, mandant.wert());
            befehl.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("Budget-Reservierung des Chatbots nicht freigegeben", e);
        }
    }

    @Override
    public boolean verbrauchen(MandantCode mandant, Reservierung reservierung, long tokens) {
        if (tokens < 0) {
            throw new IllegalArgumentException("Tokens negativ");
        }
        if (tokens == 0) {
            return true;
        }
        return danachMelden(mandant, alarme -> verbrauchen(mandant, reservierung, tokens, alarme));
    }

    private boolean verbrauchen(MandantCode mandant, Reservierung reservierung, long tokens, Set<Befund> alarme) {
        LocalDate heute = heute();
        LocalDate monat = reservierung.monat();
        Timestamp ablaufgrenze = Timestamp.from(uhr.instant().minus(ablauf));
        try (Connection verbindung = datenquelle.get().getConnection();
             PreparedStatement befehl = verbindung.prepareStatement(
                     "insert into public.mandant_budget (mandant, monat, tokens_max, tokens_verbraucht, "
                             + "tagesdatum, tages_tokens_verbraucht) values (?, ?, ?, ?, ?, ?) "
                             + "on conflict (mandant, monat) do update set "
                             + "tokens_verbraucht = public.mandant_budget.tokens_verbraucht + excluded.tokens_verbraucht, "
                             + "tages_tokens_verbraucht = case when public.mandant_budget.tagesdatum = excluded.tagesdatum "
                             + "then public.mandant_budget.tages_tokens_verbraucht + excluded.tages_tokens_verbraucht "
                             + "else excluded.tages_tokens_verbraucht end, tagesdatum = excluded.tagesdatum "
                             + "returning tokens_max, tokens_verbraucht, tages_tokens_verbraucht, "
                             + "frage_laufend and laufend_seit >= ?")) {
            befehl.setQueryTimeout(ZEITGRENZE_S);
            befehl.setString(1, mandant.wert());
            befehl.setDate(2, Date.valueOf(monat));
            befehl.setLong(3, standard);
            befehl.setLong(4, tokens);
            befehl.setDate(5, Date.valueOf(heute));
            befehl.setLong(6, tokens);
            befehl.setTimestamp(7, ablaufgrenze);
            long maximum;
            long verbrauch;
            long tagesverbrauch;
            boolean vorgaengerLaeuft;
            try (ResultSet zeile = befehl.executeQuery()) {
                if (!zeile.next()) {
                    throw new IllegalStateException("Budget des Chatbots nicht geschrieben");
                }
                maximum = zeile.getLong(1);
                verbrauch = zeile.getLong(2);
                tagesverbrauch = zeile.getLong(3);
                vorgaengerLaeuft = zeile.getBoolean(4);
            }
            boolean weiter = abziehen(verbindung, mandant, reservierung.id(), tokens, () -> grenzen.gedeckt(maximum,
                    verbrauch, tagesverbrauch,
                    laufende(verbindung, mandant, reservierung.id(), ablaufgrenze, vorgaengerLaeuft).tokens(), bedarf));
            meldeSchwellen(mandant, monat, maximum, verbrauch, alarme);
            // Budget 0 schaltet den Chat ab: kein Tagesalarm, wie bei den Monatsschwellen
            if (maximum > 0 && tagesverbrauch >= grenzen.tageskontingent(maximum)) {
                alarme.add(tagesalarm(mandant, heute));
            }
            return weiter;
        } catch (SQLException e) {
            throw new IllegalStateException("Budget des Chatbots nicht geschrieben", e);
        }
    }

    private interface Deckung {
        boolean gegeben() throws SQLException;
    }

    /**
     * Zieht den Verbrauch vom eigenen Betrag ab und sagt, ob ein weiterer Modellaufruf erlaubt ist. Er kostet mindestens so
     * viel wie der letzte (der Verlauf wächst); reicht der Betrag dafür nicht, wird er nur bei freiem Budget erneuert.
     */
    private boolean abziehen(Connection verbindung, MandantCode mandant, UUID id, long tokens, Deckung deckung)
            throws SQLException {
        try (PreparedStatement abziehen = verbindung.prepareStatement(
                "update public.mandant_budget_reservierung set tokens_reserviert = greatest(0, tokens_reserviert - ?) "
                        + "where id = ? and mandant = ? returning tokens_reserviert, vorrang")) {
            abziehen.setQueryTimeout(ZEITGRENZE_S);
            abziehen.setLong(1, tokens);
            abziehen.setObject(2, id);
            abziehen.setString(3, mandant.wert());
            try (ResultSet zeile = abziehen.executeQuery()) {
                if (!zeile.next()) {
                    return false;
                }
                if (zeile.getBoolean(2) || zeile.getLong(1) >= tokens) {
                    return true;
                }
            }
        }
        if (!deckung.gegeben()) {
            return false;
        }
        try (PreparedStatement erneuern = verbindung.prepareStatement(
                "update public.mandant_budget_reservierung set tokens_reserviert = ? where id = ? and mandant = ?")) {
            erneuern.setQueryTimeout(ZEITGRENZE_S);
            erneuern.setLong(1, bedarf);
            erneuern.setObject(2, id);
            erneuern.setString(3, mandant.wert());
            erneuern.executeUpdate();
        }
        return true;
    }

    private void meldeSchwellen(Connection verbindung, MandantCode mandant, LocalDate monat, Set<Befund> alarme)
            throws SQLException {
        try (PreparedStatement abfrage = verbindung.prepareStatement(
                "select tokens_max, tokens_verbraucht from public.mandant_budget where mandant = ? and monat = ?")) {
            abfrage.setQueryTimeout(ZEITGRENZE_S);
            abfrage.setString(1, mandant.wert());
            abfrage.setDate(2, Date.valueOf(monat));
            try (ResultSet zeile = abfrage.executeQuery()) {
                if (!zeile.next()) {
                    return;
                }
                meldeSchwellen(mandant, monat, zeile.getLong(1), zeile.getLong(2), alarme);
            }
        }
    }

    private void meldeSchwellen(MandantCode mandant, LocalDate monat, long maximum, long verbrauch,
                                Set<Befund> alarme) {
        for (int prozent : grenzen.erreichteAlarmschwellen(maximum, verbrauch)) {
            alarme.add(new Befund(Befund.Quelle.CHAT_BUDGET, mandant.wert(),
                    ChatBudgetGrenzen.alarmStatus(prozent, monat)));
        }
    }

    private static Befund tagesalarm(MandantCode mandant, LocalDate tag) {
        return new Befund(Befund.Quelle.CHAT_BUDGET, mandant.wert(), ChatBudgetGrenzen.tagesalarmStatus(tag));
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
