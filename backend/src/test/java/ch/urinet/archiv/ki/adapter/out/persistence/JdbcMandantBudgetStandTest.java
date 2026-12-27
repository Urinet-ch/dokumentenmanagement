package ch.urinet.archiv.ki.adapter.out.persistence;

import ch.urinet.archiv.ki.application.oeffentlich.MandantBudget;
import ch.urinet.archiv.ki.application.oeffentlich.MandantBudget.Stand;
import ch.urinet.archiv.mandant.application.MandantProvisionierung;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.verarbeitung.application.AlarmSpeicher;
import ch.urinet.archiv.verarbeitung.domain.Befund;
import io.agroal.api.AgroalDataSource;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

@QuarkusTest
class JdbcMandantBudgetStandTest {
    @Inject Instance<AgroalDataSource> datenquelle;
    @Inject MandantProvisionierung provisionierung;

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
            budget.verbrauchen(urinet, monat, 17);
            assertThat(budget.stand(urinet)).isEqualTo(new Stand(monat, 2000, 17));
            assertThat(budget.stand(vhf)).isEqualTo(new Stand(monat, 2000, 0));
        } finally {
            loeschen(monat, urinet);
        }
    }

    @Test
    void tageskontingentWirdAmNaechstenZuercherTagZurueckgesetzt() throws Exception {
        sicherstellenMandanten();
        LocalDate monat = LocalDate.of(1901, 2, 1);
        MandantCode urinet = new MandantCode("urinet");
        TestAlarme alarme = new TestAlarme();
        BigDecimal anteil = new BigDecimal("0.0333333333333333333333333333");
        JdbcMandantBudget ersterTag = budget(300, anteil,
                Clock.fixed(Instant.parse("1901-02-02T22:59:00Z"), ZoneOffset.UTC), alarme);
        JdbcMandantBudget zweiterTag = budget(300, anteil,
                Clock.fixed(Instant.parse("1901-02-02T23:00:00Z"), ZoneOffset.UTC), alarme);

        try {
            ersterTag.verbrauchen(urinet, monat, 9);
            assertThat(ersterTag.reservieren(urinet).status())
                    .isEqualTo(MandantBudget.ReservierungsStatus.BUDGET_ERSCHOEPFT);

            var reservierung = zweiterTag.reservieren(urinet);
            assertThat(reservierung.status()).isEqualTo(MandantBudget.ReservierungsStatus.RESERVIERT);
            zweiterTag.freigeben(urinet, monat);
            assertThat(tagesverbrauch(monat, urinet)).isZero();
        } finally {
            loeschen(monat, urinet);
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
            budget.verbrauchen(vhf, monat, 50);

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
            budget.verbrauchen(urinet, monat, 49);
            budget.verbrauchen(urinet, monat, 1);
            budget.verbrauchen(urinet, monat, 1);
            budget.verbrauchen(urinet, monat, 29);
            budget.verbrauchen(urinet, monat, 20);

            assertThat(alarme.schluessel).containsExactlyInAnyOrder(
                    "chat_budget:urinet:CHAT_BUDGET_50_190103",
                    "chat_budget:urinet:CHAT_BUDGET_80_190103",
                    "chat_budget:urinet:CHAT_BUDGET_100_190103");
        } finally {
            loeschen(monat, urinet);
        }
    }

    private JdbcMandantBudget budget(long maximum, BigDecimal anteil, Clock uhr, TestAlarme alarme) {
        return new JdbcMandantBudget(datenquelle, maximum, anteil, uhr, Duration.ofMinutes(5), alarme,
                new MandantCode("urinet"));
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
}
