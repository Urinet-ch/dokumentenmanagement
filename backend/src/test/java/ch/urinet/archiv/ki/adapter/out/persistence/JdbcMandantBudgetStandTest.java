package ch.urinet.archiv.ki.adapter.out.persistence;

import ch.urinet.archiv.ki.application.oeffentlich.MandantBudget;
import ch.urinet.archiv.ki.application.oeffentlich.MandantBudget.Stand;
import ch.urinet.archiv.ki.domain.oeffentlich.ChatBudgetGrenzen;
import ch.urinet.archiv.mandant.application.MandantProvisionierung;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.verarbeitung.adapter.out.persistence.JdbcAlarmSpeicher;
import ch.urinet.archiv.verarbeitung.application.AlarmSpeicher;
import ch.urinet.archiv.verarbeitung.domain.Befund;
import io.agroal.api.AgroalDataSource;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.Config;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

@QuarkusTest
class JdbcMandantBudgetStandTest {
    @Inject Instance<AgroalDataSource> datenquelle;
    @Inject MandantProvisionierung provisionierung;
    @Inject JdbcAlarmSpeicher originaleAlarme;
    @Inject Config config;

    @Test
    void liestDenLaufendenMonatGetrenntNachMandantOhneZeileAnzulegen() throws Exception {
        for (String code : new String[] {"urinet", "vhf-gsk"}) {
            if (!imRegister(code)) {
                provisionierung.anlegen(code, null, null);
            }
        }
        LocalDate monat = LocalDate.of(1901, 2, 1);
        JdbcMandantBudget budget = budget(2000, new BigDecimal("0.05"),
                Clock.fixed(Instant.parse("1901-02-01T12:00:00Z"), ZoneOffset.UTC), new TestAlarme());
        MandantCode urinet = new MandantCode("urinet");
        MandantCode vhf = new MandantCode("vhf-gsk");

        assertThat(anzahl(monat)).isZero();
        assertThat(budget.stand(urinet)).isEqualTo(new Stand(monat, 2000, 0));
        assertThat(budget.stand(vhf)).isEqualTo(new Stand(monat, 2000, 0));
        assertThat(anzahl(monat)).isZero();
        try {
            budget.verbrauchen(urinet, ohnePlatz(monat), 17);
            assertThat(budget.stand(urinet)).isEqualTo(new Stand(monat, 2000, 17));
            assertThat(budget.stand(vhf)).isEqualTo(new Stand(monat, 2000, 0));
        } finally {
            loeschen(monat, urinet);
        }
    }

    @Test
    void tageskontingentWirdAmNaechstenZuercherTagZurueckgesetzt() throws Exception {
        sicherstellenMandanten();
        LocalDate monat = LocalDate.of(2026, 12, 1);
        MandantCode urinet = new MandantCode("urinet");
        TestAlarme alarme = new TestAlarme();
        BigDecimal anteil = new BigDecimal("0.0333333333333333333333333333");
        JdbcMandantBudget ersterTag = budget(300, anteil,
                Clock.fixed(Instant.parse("2026-12-31T22:30:00Z"), ZoneOffset.UTC), alarme);
        JdbcMandantBudget zweiterTag = budget(300, anteil,
                Clock.fixed(Instant.parse("2026-12-31T23:30:00Z"), ZoneOffset.UTC), alarme);

        // Echte Monate statt 1901: andere Tests rechnen mit der Systemuhr und können hier Zeilen hinterlassen
        loeschen(monat, urinet);
        loeschen(monat.plusMonths(1), urinet);
        try {
            ersterTag.verbrauchen(urinet, ohnePlatz(monat), 9);
            assertThat(ersterTag.reservieren(urinet).status())
                    .isEqualTo(MandantBudget.ReservierungsStatus.BUDGET_ERSCHOEPFT);

            var reservierung = zweiterTag.reservieren(urinet);
            assertThat(reservierung.status()).isEqualTo(MandantBudget.ReservierungsStatus.RESERVIERT);
            zweiterTag.freigeben(urinet, reservierung);
            assertThat(tagesverbrauch(monat, urinet)).isEqualTo(9);
            assertThat(tagesverbrauch(monat.plusMonths(1), urinet)).isZero();
        } finally {
            loeschen(monat, urinet);
            loeschen(monat.plusMonths(1), urinet);
        }
    }

    @Test
    void monatsbudgetWechseltAnDerZuercherJahresgrenze() throws Exception {
        sicherstellenMandanten();
        LocalDate dezember = LocalDate.of(2026, 12, 1);
        LocalDate januar = dezember.plusMonths(1);
        MandantCode urinet = new MandantCode("urinet");
        TestAlarme alarme = new TestAlarme();
        JdbcMandantBudget endeDezember = budget(100, BigDecimal.ONE,
                Clock.fixed(Instant.parse("2026-12-31T22:30:00Z"), ZoneOffset.UTC), alarme);
        JdbcMandantBudget anfangJanuar = budget(100, BigDecimal.ONE,
                Clock.fixed(Instant.parse("2026-12-31T23:30:00Z"), ZoneOffset.UTC), alarme);
        JdbcMandantBudget januarFrueh = budget(100, BigDecimal.ONE,
                Clock.fixed(Instant.parse("2027-01-01T00:30:00Z"), ZoneOffset.UTC), alarme);

        // Echte Monate statt 1901: andere Tests rechnen mit der Systemuhr und können hier Zeilen hinterlassen
        loeschen(dezember, urinet);
        loeschen(januar, urinet);
        try {
            endeDezember.verbrauchen(urinet, ohnePlatz(dezember), 100);
            assertThat(endeDezember.stand(urinet).monat()).isEqualTo(dezember);
            assertThat(endeDezember.reservieren(urinet).status())
                    .isEqualTo(MandantBudget.ReservierungsStatus.BUDGET_ERSCHOEPFT);

            var reservierung = anfangJanuar.reservieren(urinet);
            assertThat(reservierung.status()).isEqualTo(MandantBudget.ReservierungsStatus.RESERVIERT);
            anfangJanuar.freigeben(urinet, reservierung);
            assertThat(anfangJanuar.stand(urinet)).isEqualTo(new Stand(januar, 100, 0));
            assertThat(januarFrueh.stand(urinet).monat()).isEqualTo(januar);
        } finally {
            loeschen(dezember, urinet);
            loeschen(januar, urinet);
        }
    }

    @Test
    void monatsalarmeWerdenImBetreiberMandantVorgemerkt() throws Exception {
        sicherstellenMandanten();
        LocalDate monat = LocalDate.of(1901, 4, 1);
        MandantCode vhf = new MandantCode("vhf-gsk");
        TestAlarme alarme = new TestAlarme();
        JdbcMandantBudget budget = budget(100, BigDecimal.ONE,
                Clock.fixed(Instant.parse("1901-04-02T12:00:00Z"), ZoneOffset.UTC), alarme);

        try {
            budget.verbrauchen(vhf, ohnePlatz(monat), 50);

            assertThat(alarme.schluessel).containsExactly("chat_budget:vhf-gsk:CHAT_BUDGET_50_190104");
        } finally {
            loeschen(monat, vhf);
        }
    }

    @Test
    void jedeMonatsschwelleWirdNurEinmalVorgemerkt() throws Exception {
        sicherstellenMandanten();
        LocalDate monat = LocalDate.of(1901, 3, 1);
        MandantCode urinet = new MandantCode("urinet");
        TestAlarme alarme = new TestAlarme();
        JdbcMandantBudget budget = budget(100, BigDecimal.ONE,
                Clock.fixed(Instant.parse("1901-03-02T12:00:00Z"), ZoneOffset.UTC), alarme);

        try {
            budget.verbrauchen(urinet, ohnePlatz(monat), 49);
            budget.verbrauchen(urinet, ohnePlatz(monat), 1);
            budget.verbrauchen(urinet, ohnePlatz(monat), 1);
            budget.verbrauchen(urinet, ohnePlatz(monat), 29);
            budget.verbrauchen(urinet, ohnePlatz(monat), 20);

            assertThat(alarme.schluessel).containsExactlyInAnyOrder(
                    "chat_budget:urinet:CHAT_BUDGET_50_190103",
                    "chat_budget:urinet:CHAT_BUDGET_80_190103",
                    "chat_budget:urinet:CHAT_BUDGET_100_190103",
                    "chat_budget:urinet:CHAT_BUDGET_TAG_19010302");
        } finally {
            loeschen(monat, urinet);
        }
    }

    @Test
    void budgetNullLoestKeinenAlarmAus() throws Exception {
        sicherstellenMandanten();
        LocalDate monat = LocalDate.of(1901, 6, 1);
        MandantCode urinet = new MandantCode("urinet");
        TestAlarme alarme = new TestAlarme();
        JdbcMandantBudget budget = budget(0, BigDecimal.ONE,
                Clock.fixed(Instant.parse("1901-06-02T12:00:00Z"), ZoneOffset.UTC), alarme);

        try {
            assertThat(budget.reservieren(urinet).status())
                    .isEqualTo(MandantBudget.ReservierungsStatus.BUDGET_ERSCHOEPFT);
            budget.verbrauchen(urinet, ohnePlatz(monat), 1);
            assertThat(budget.reservieren(urinet).status())
                    .isEqualTo(MandantBudget.ReservierungsStatus.BUDGET_ERSCHOEPFT);

            assertThat(alarme.schluessel).isEmpty();
        } finally {
            loeschen(monat, urinet);
        }
    }

    @Test
    void tageskontingentAlarmiertEinmalProMandantUndZuercherTag() throws Exception {
        sicherstellenMandanten();
        LocalDate tag = LocalDate.of(1901, 5, 3);
        LocalDate monat = tag.withDayOfMonth(1);
        MandantCode urinet = new MandantCode("urinet");
        MandantCode vhf = new MandantCode("vhf-gsk");
        BigDecimal anteil = config.getValue("archiv.webseite.chat.tagesbudget-anteil", BigDecimal.class);
        long tageskontingent = new ChatBudgetGrenzen(anteil).tageskontingent(100);
        JdbcMandantBudget budget = budget(100, anteil,
                Clock.fixed(Instant.parse("1901-05-02T23:30:00Z"), ZoneOffset.UTC), originaleAlarme);
        String urinetAlarm = "chat_budget:urinet:CHAT_BUDGET_TAG_19010503";
        String vhfAlarm = "chat_budget:vhf-gsk:CHAT_BUDGET_TAG_19010503";

        try {
            alarmLoeschen(urinet, urinetAlarm);
            alarmLoeschen(urinet, vhfAlarm);
            setzeTagesbudget(monat, urinet, tag, tageskontingent - 1);
            setzeTagesbudget(monat, vhf, tag, tageskontingent - 1);

            budget.verbrauchen(urinet, ohnePlatz(monat), 1);
            budget.verbrauchen(vhf, ohnePlatz(monat), 1);
            assertThat(alarmAnzahl(urinet, urinetAlarm)).isEqualTo(1);
            assertThat(alarmAnzahl(urinet, vhfAlarm)).isEqualTo(1);

            // ab hier belegen die Zeilen den Weg über die Reservierung
            alarmLoeschen(urinet, urinetAlarm);
            alarmLoeschen(urinet, vhfAlarm);
            assertThat(budget.reservieren(urinet).status())
                    .isEqualTo(MandantBudget.ReservierungsStatus.BUDGET_ERSCHOEPFT);
            assertThat(budget.reservieren(urinet).status())
                    .isEqualTo(MandantBudget.ReservierungsStatus.BUDGET_ERSCHOEPFT);
            assertThat(budget.reservieren(vhf).status())
                    .isEqualTo(MandantBudget.ReservierungsStatus.BUDGET_ERSCHOEPFT);
            assertThat(alarmAnzahl(urinet, urinetAlarm)).isEqualTo(1);
            assertThat(alarmAnzahl(urinet, vhfAlarm)).isEqualTo(1);
        } finally {
            alarmLoeschen(urinet, urinetAlarm);
            alarmLoeschen(urinet, vhfAlarm);
            loeschen(monat, urinet);
            loeschen(monat, vhf);
        }
    }

    @Test
    void fehlgeschlageneAlarmvormerkungLaesstReservierungUndVerbrauchBestehen() throws Exception {
        sicherstellenMandanten();
        MandantCode urinet = new MandantCode("urinet");
        LocalDate heute = LocalDate.of(1901, 7, 2);
        LocalDate monat = heute.withDayOfMonth(1);
        FehlschlagendeAlarme alarme = new FehlschlagendeAlarme(datenquelle);
        JdbcMandantBudget budget = budget(100, config.getValue("archiv.webseite.chat.tagesbudget-anteil",
                BigDecimal.class), Clock.fixed(Instant.parse("1901-07-02T12:00:00Z"), ZoneOffset.UTC), alarme);

        try {
            setzeBudget(monat, urinet, 50, heute);
            var reservierung = budget.reservieren(urinet);
            assertThat(reservierung.status()).isEqualTo(MandantBudget.ReservierungsStatus.RESERVIERT);
            assertThat(reservierungLaeuft(reservierung)).isTrue();

            budget.freigeben(urinet, reservierung);
            assertThat(reservierungLaeuft(reservierung)).isFalse();
            setzeBudget(monat, urinet, 49, heute);
            budget.verbrauchen(urinet, ohnePlatz(monat), 1);
            assertThat(budget.stand(urinet).verbrauchteTokens()).isEqualTo(50);
            assertThat(alarme.vormerkungen.get()).isEqualTo(2);
            assertThat(alarme.constraintFehler.get()).isEqualTo(2);
        } finally {
            loeschen(monat, urinet);
        }
    }

    private JdbcMandantBudget budget(long maximum, BigDecimal anteil, Clock uhr, AlarmSpeicher alarme) {
        return new JdbcMandantBudget(datenquelle, maximum, anteil, uhr, Duration.ofMinutes(5), 3, 100,
                new MandantBudgetAlarmVormerker(alarme),
                new MandantCode("urinet"));
    }

    private void setzeBudget(LocalDate monat, MandantCode mandant, long verbrauch, LocalDate heute)
            throws Exception {
        try (Connection verbindung = datenquelle.get().getConnection();
             PreparedStatement befehl = verbindung.prepareStatement(
                     "insert into public.mandant_budget (mandant, monat, tokens_max, tokens_verbraucht, "
                             + "tagesdatum, tages_tokens_verbraucht, frage_laufend, laufend_seit) "
                             + "values (?, ?, 100, ?, ?, 0, false, null) on conflict (mandant, monat) do update set "
                             + "tokens_max = 100, tokens_verbraucht = excluded.tokens_verbraucht, "
                             + "tagesdatum = excluded.tagesdatum, tages_tokens_verbraucht = 0, "
                             + "frage_laufend = false, laufend_seit = null")) {
            befehl.setString(1, mandant.wert());
            befehl.setDate(2, Date.valueOf(monat));
            befehl.setLong(3, verbrauch);
            befehl.setDate(4, Date.valueOf(heute));
            befehl.executeUpdate();
        }
    }

    private void setzeTagesbudget(LocalDate monat, MandantCode mandant, LocalDate heute, long tagesverbrauch)
            throws Exception {
        try (Connection verbindung = datenquelle.get().getConnection();
             PreparedStatement befehl = verbindung.prepareStatement(
                     "insert into public.mandant_budget (mandant, monat, tokens_max, tokens_verbraucht, "
                             + "tagesdatum, tages_tokens_verbraucht, frage_laufend, laufend_seit) "
                             + "values (?, ?, 100, 0, ?, ?, false, null) on conflict (mandant, monat) do update set "
                             + "tokens_max = 100, tokens_verbraucht = 0, tagesdatum = excluded.tagesdatum, "
                             + "tages_tokens_verbraucht = excluded.tages_tokens_verbraucht, "
                             + "frage_laufend = false, laufend_seit = null")) {
            befehl.setString(1, mandant.wert());
            befehl.setDate(2, Date.valueOf(monat));
            befehl.setDate(3, Date.valueOf(heute));
            befehl.setLong(4, tagesverbrauch);
            befehl.executeUpdate();
        }
    }

    /** Verbrauch einer Frage, deren Platz schon verfallen ist: gebucht wird trotzdem. */
    private static MandantBudget.Reservierung ohnePlatz(LocalDate monat) {
        return new MandantBudget.Reservierung(MandantBudget.ReservierungsStatus.RESERVIERT, UUID.randomUUID(), monat);
    }

    private boolean reservierungLaeuft(MandantBudget.Reservierung reservierung) throws Exception {
        try (Connection verbindung = datenquelle.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(
                     "select 1 from public.mandant_budget_reservierung where id = ?")) {
            abfrage.setObject(1, reservierung.id());
            try (ResultSet zeile = abfrage.executeQuery()) {
                return zeile.next();
            }
        }
    }

    private long anzahl(LocalDate monat) throws Exception {
        try (Connection verbindung = datenquelle.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(
                     "select count(*) from public.mandant_budget where mandant in ('urinet', 'vhf-gsk') and monat = ?")) {
            abfrage.setDate(1, Date.valueOf(monat));
            try (ResultSet zeile = abfrage.executeQuery()) {
                zeile.next();
                return zeile.getLong(1);
            }
        }
    }

    private long tagesverbrauch(LocalDate monat, MandantCode mandant) throws Exception {
        try (Connection verbindung = datenquelle.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(
                     "select tages_tokens_verbraucht from public.mandant_budget where mandant = ? and monat = ?")) {
            abfrage.setString(1, mandant.wert());
            abfrage.setDate(2, Date.valueOf(monat));
            try (ResultSet zeile = abfrage.executeQuery()) {
                assertThat(zeile.next()).isTrue();
                return zeile.getLong(1);
            }
        }
    }

    private long alarmAnzahl(MandantCode mandant, String schluessel) throws Exception {
        try (Connection verbindung = datenquelle.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(
                     "select count(*) from " + mandant.schema() + ".alarm where schluessel = ?")) {
            abfrage.setString(1, schluessel);
            try (ResultSet zeile = abfrage.executeQuery()) {
                zeile.next();
                return zeile.getLong(1);
            }
        }
    }

    private void alarmLoeschen(MandantCode mandant, String schluessel) throws Exception {
        try (Connection verbindung = datenquelle.get().getConnection();
             PreparedStatement befehl = verbindung.prepareStatement(
                     "delete from " + mandant.schema() + ".alarm where schluessel = ?")) {
            befehl.setString(1, schluessel);
            befehl.executeUpdate();
        }
    }

    private void loeschen(LocalDate monat, MandantCode mandant) throws Exception {
        try (Connection verbindung = datenquelle.get().getConnection();
             PreparedStatement loeschen = verbindung.prepareStatement(
                     "delete from public.mandant_budget where mandant = ? and monat = ?")) {
            loeschen.setString(1, mandant.wert());
            loeschen.setDate(2, Date.valueOf(monat));
            loeschen.executeUpdate();
        }
    }

    private void sicherstellenMandanten() {
        for (String code : new String[] {"urinet", "vhf-gsk"}) {
            try {
                if (!imRegister(code)) {
                    provisionierung.anlegen(code, null, null);
                }
            } catch (Exception e) {
                throw new IllegalStateException("Mandant nicht vorbereitet", e);
            }
        }
    }

    private boolean imRegister(String code) throws Exception {
        try (Connection verbindung = datenquelle.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement("select 1 from public.mandant where code = ?")) {
            abfrage.setString(1, code);
            try (ResultSet zeile = abfrage.executeQuery()) {
                return zeile.next();
            }
        }
    }

    private static class TestAlarme implements AlarmSpeicher {
        private final Set<String> schluessel = new HashSet<>();

        @Override
        public void abgleichen(MandantCode mandant, Befund.Quelle quelle, Collection<Befund> befunde) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void vormerken(MandantCode mandant, Befund befund) {
            assertThat(mandant.wert()).isEqualTo("urinet");
            schluessel.add(befund.schluessel());
        }

        @Override
        public Optional<Instant> beanspruchen(MandantCode mandant, Befund befund) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void bestaetigen(MandantCode mandant, Befund befund, Instant anspruch) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void freigeben(MandantCode mandant, Befund befund, Instant anspruch) {
            throw new UnsupportedOperationException();
        }
    }

    private static class FehlschlagendeAlarme extends JdbcAlarmSpeicher {
        private final Instance<AgroalDataSource> datenquelle;
        private final AtomicInteger vormerkungen = new AtomicInteger();
        private final AtomicInteger constraintFehler = new AtomicInteger();

        private FehlschlagendeAlarme(Instance<AgroalDataSource> datenquelle) {
            super(datenquelle);
            this.datenquelle = datenquelle;
        }

        @Override
        public void vormerken(MandantCode mandant, Befund befund) {
            vormerkungen.incrementAndGet();
            try (Connection verbindung = datenquelle.get().getConnection();
                 PreparedStatement befehl = verbindung.prepareStatement(
                         "insert into " + mandant.schema() + ".alarm (schluessel) values ('ungueltig')")) {
                befehl.executeUpdate();
                throw new AssertionError("Ungültiger Alarmschlüssel wurde angenommen");
            } catch (SQLException e) {
                if ("23514".equals(e.getSQLState())) {
                    constraintFehler.incrementAndGet();
                }
                throw new IllegalStateException("Alarm nicht vorgemerkt", e);
            }
        }

    }
}
