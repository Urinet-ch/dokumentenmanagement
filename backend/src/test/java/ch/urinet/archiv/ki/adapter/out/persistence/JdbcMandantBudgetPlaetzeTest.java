package ch.urinet.archiv.ki.adapter.out.persistence;

import ch.urinet.archiv.ki.application.oeffentlich.MandantBudget.Reservierung;
import ch.urinet.archiv.mandant.application.MandantProvisionierung;
import ch.urinet.archiv.mandant.application.MandantVerzeichnis;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.verarbeitung.domain.Befund;
import io.agroal.api.AgroalDataSource;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static ch.urinet.archiv.ki.application.oeffentlich.MandantBudget.ReservierungsStatus.BEREITS_LAUFEND;
import static ch.urinet.archiv.ki.application.oeffentlich.MandantBudget.ReservierungsStatus.BUDGET_ERSCHOEPFT;
import static ch.urinet.archiv.ki.application.oeffentlich.MandantBudget.ReservierungsStatus.RESERVIERT;
import static org.assertj.core.api.Assertions.assertThat;

/** Plätze und Budget bei gleichzeitigen Fragen gegen PostgreSQL (Spec 03, Req 6.4, SR-B7-13); jeder Schritt in eigener Transaktion. */
@QuarkusTest
class JdbcMandantBudgetPlaetzeTest {

    private static final MandantCode URINET = new MandantCode("urinet");
    private static final MandantCode VHF = new MandantCode("vhf-gsk");
    private static final Instant BEGINN = Instant.parse("1902-02-10T12:00:00Z");
    private static final LocalDate MONAT = LocalDate.of(1902, 2, 1);

    @Inject Instance<AgroalDataSource> datenquelle;
    @Inject MandantProvisionierung provisionierung;
    @Inject MandantVerzeichnis verzeichnis;

    @BeforeEach
    void mandanten() throws SQLException {
        for (MandantCode mandant : List.of(URINET, VHF)) {
            if (verzeichnis.aktivesSchema(mandant).isEmpty()) {
                provisionierung.anlegen(mandant.wert(), null, null);
            }
        }
        aufraeumen();
    }

    @AfterEach
    void aufraeumen() throws SQLException {
        ausfuehren("delete from public.mandant_budget where monat between '1902-01-01' and '1902-12-31'");
    }

    @Test
    void gleichzeitigeReservierungenBelegenNieMehrPlaetzeAlsErlaubt() throws Exception {
        JdbcMandantBudget budget = budget(1_000_000, 3, 100, BEGINN);

        List<Reservierung> ergebnis = gleichzeitig(10, () -> reservieren(budget, URINET));

        assertThat(ergebnis).filteredOn(r -> r.status() == RESERVIERT).hasSize(3)
                .extracting(Reservierung::id).doesNotHaveDuplicates();
        assertThat(ergebnis).filteredOn(r -> r.status() == BEREITS_LAUFEND).hasSize(7);
        assertThat(reservierungen(URINET)).isEqualTo(3);
        assertThat(reservieren(budget, VHF).status()).as("anderer Mandant bleibt frei").isEqualTo(RESERVIERT);
    }

    @Test
    void gleichzeitigeReservierungenBelegenNieMehrTokensAlsImBudgetSind() throws Exception {
        JdbcMandantBudget budget = budget(1000, 10, 400, BEGINN);

        List<Reservierung> ergebnis = gleichzeitig(8, () -> reservieren(budget, URINET));

        assertThat(ergebnis).filteredOn(r -> r.status() == RESERVIERT).hasSize(2);
        assertThat(zahl("select sum(tokens_reserviert) from public.mandant_budget_reservierung where mandant = 'urinet'"))
                .isEqualTo(800);
        assertThat(zahl("select count(*) from public.mandant_budget_reservierung where mandant = 'urinet' and vorrang"))
                .isEqualTo(1);
    }

    /**
     * Viele Fragen, die mehr brauchen, als sie reserviert haben, laufen gleichzeitig, bis das Budget erschöpft ist. Die
     * Schranke gilt für jede Reihenfolge der Threads und ist dieselbe wie bei nur einer Frage auf einmal.
     */
    @Test
    void paralleleFragenUeberschreitenDasBudgetNichtStaerkerAlsEineEinzelne() throws Exception {
        long maximum = 5000;
        long jeAufruf = 100;
        int aufrufe = 9;
        JdbcMandantBudget budget = budget(maximum, 3, 300, BEGINN);

        gleichzeitig(6, () -> {
            while (true) {
                Reservierung reservierung = reservieren(budget, URINET);
                if (reservierung.status() == BUDGET_ERSCHOEPFT) {
                    return null;
                }
                if (reservierung.status() == RESERVIERT) {
                    boolean weiter = true;
                    for (int i = 0; i < aufrufe && weiter; i++) {
                        weiter = verbrauchen(budget, reservierung, jeAufruf);
                    }
                    freigeben(budget, reservierung);
                }
            }
        });

        assertThat(verbrauch(URINET)).isGreaterThanOrEqualTo(maximum).isLessThan(maximum + aufrufe * jeAufruf);
        assertThat(reservierungen(URINET)).isZero();
    }

    @Test
    void nurDieFrageMitVorrangDarfDenRestUeberschreiten() throws Exception {
        JdbcMandantBudget budget = budget(1000, 3, 300, BEGINN);
        Reservierung erste = reservieren(budget, URINET);
        Reservierung zweite = reservieren(budget, URINET);

        assertThat(verbrauchen(budget, zweite, 100)).as("eigener Betrag deckt den nächsten Aufruf").isTrue();
        assertThat(verbrauchen(budget, zweite, 200)).as("freies Budget: 300 verbraucht, 300 der ersten, 300 neu").isTrue();
        assertThat(verbrauchen(budget, zweite, 300)).as("600 verbraucht, 300 der ersten: nicht mehr gedeckt").isFalse();
        assertThat(verbrauchen(budget, erste, 900)).isTrue();
        assertThat(verbrauchen(budget, erste, 900)).isTrue();

        freigeben(budget, erste);
        assertThat(reservieren(budget, URINET).status()).as("die zweite läuft noch").isEqualTo(BEREITS_LAUFEND);
        assertThat(verbrauchen(budget, zweite, 1)).as("erbt den Vorrang nicht").isFalse();
        freigeben(budget, zweite);
        assertThat(reservieren(budget, URINET).status()).isEqualTo(BUDGET_ERSCHOEPFT);
    }

    @Test
    void tageskontingentBegrenztGleichzeitigeFragenWieDasMonatsbudget() throws Exception {
        JdbcMandantBudget budget = new JdbcMandantBudget(datenquelle, 3000, new BigDecimal("0.1"), uhr(BEGINN),
                Duration.ofMinutes(5), 3, 200, ohneAlarm(), URINET);

        assertThat(reservieren(budget, URINET).status()).isEqualTo(RESERVIERT);
        assertThat(reservieren(budget, URINET).status()).as("300 am Tag, 200 belegt").isEqualTo(BEREITS_LAUFEND);
    }

    @Test
    void freigabeUndLeaseAblaufWirkenNurAufDieEigeneReservierung() throws Exception {
        JdbcMandantBudget budget = budget(1_000_000, 2, 300, BEGINN);
        Reservierung erste = reservieren(budget, URINET);
        Reservierung zweite = reservieren(budget(1_000_000, 2, 300, BEGINN.plus(Duration.ofMinutes(4))), URINET);
        assertThat(reservieren(budget, URINET).status()).isEqualTo(BEREITS_LAUFEND);

        // die erste ist nach sechs Minuten verwaist, die zweite läuft noch
        JdbcMandantBudget spaeter = budget(1_000_000, 2, 300, BEGINN.plus(Duration.ofMinutes(6)));
        Reservierung dritte = reservieren(spaeter, URINET);
        assertThat(dritte.status()).isEqualTo(RESERVIERT);
        assertThat(betrag(erste)).isNull();
        assertThat(reservieren(spaeter, URINET).status()).isEqualTo(BEREITS_LAUFEND);

        // verspätete Freigabe und verspäteter Verbrauch der ersten
        assertThat(verbrauchen(spaeter, erste, 50)).as("ohne Platz kein weiterer Modellaufruf").isFalse();
        freigeben(spaeter, erste);
        assertThat(verbrauch(URINET)).as("der Verbrauch zählt trotzdem").isEqualTo(50);
        assertThat(betrag(zweite)).isEqualTo(300);
        assertThat(betrag(dritte)).isEqualTo(300);
        assertThat(reservieren(spaeter, URINET).status()).isEqualTo(BEREITS_LAUFEND);

        freigeben(spaeter, dritte);
        freigeben(spaeter, dritte);
        assertThat(betrag(zweite)).isEqualTo(300);
        assertThat(reservierungen(URINET)).isEqualTo(1);
    }

    @Test
    void laufendeFrageEinesVorgaengersZaehltAlsPlatzBisIhrLeaseVerfaellt() throws Exception {
        JdbcMandantBudget budget = budget(1_000_000, 2, 300, BEGINN);
        freigeben(budget, reservieren(budget, URINET));
        ausfuehren("update public.mandant_budget set frage_laufend = true, laufend_seit = timestamptz '1902-02-10T11:59:00Z' "
                + "where mandant = 'urinet' and monat = '1902-02-01'");

        assertThat(reservieren(budget, URINET).status()).isEqualTo(RESERVIERT);
        assertThat(reservieren(budget, URINET).status()).isEqualTo(BEREITS_LAUFEND);
        JdbcMandantBudget spaeter = budget(1_000_000, 2, 300, BEGINN.plus(Duration.ofMinutes(4).plusSeconds(30)));
        assertThat(reservieren(spaeter, URINET).status()).isEqualTo(RESERVIERT);
        assertThat(zahl("select count(*) from public.mandant_budget where mandant = 'urinet' and monat = '1902-02-01' "
                + "and frage_laufend")).as("die Angaben des Vorgängers bleiben unberührt").isEqualTo(1);
    }

    @Test
    void alarmeWerdenErstNachDemCommitVorgemerkt() throws Exception {
        List<Long> sichtbar = new ArrayList<>();
        var vormerker = new MandantBudgetAlarmVormerker(null) {
            @Override
            public void vormerken(MandantCode mandant, Befund befund) {
                // eigene Verbindung: sieht den Verbrauch nur nach dem Commit und fände die Zeile sonst gesperrt
                try {
                    sichtbar.add(zahl("select tokens_verbraucht from public.mandant_budget where mandant = 'urinet' "
                            + "and monat = '1902-02-01' for update nowait"));
                } catch (SQLException e) {
                    throw new IllegalStateException(e);
                }
            }
        };
        var budget = new JdbcMandantBudget(datenquelle, 100, BigDecimal.ONE, uhr(BEGINN), Duration.ofMinutes(5), 3, 10,
                vormerker, URINET);

        Reservierung reservierung = budget.reservieren(URINET);
        budget.verbrauchen(URINET, reservierung, 60);

        assertThat(sichtbar).containsExactly(60L);
    }

    private JdbcMandantBudget budget(long maximum, int plaetze, long bedarf, Instant jetzt) {
        return new JdbcMandantBudget(datenquelle, maximum, BigDecimal.ONE, uhr(jetzt), Duration.ofMinutes(5), plaetze,
                bedarf, ohneAlarm(), URINET);
    }

    private static Clock uhr(Instant jetzt) {
        return Clock.fixed(jetzt, ZoneOffset.UTC);
    }

    private static MandantBudgetAlarmVormerker ohneAlarm() {
        return new MandantBudgetAlarmVormerker(null) {
            @Override
            public void vormerken(MandantCode mandant, Befund befund) {
                // die Alarme belegt JdbcMandantBudgetStandTest
            }
        };
    }

    // Die Freigabe hat am von Hand erzeugten Adapter keinen Interceptor; die Transaktion je Aufruf setzt der Test.

    private static Reservierung reservieren(JdbcMandantBudget budget, MandantCode mandant) {
        return QuarkusTransaction.requiringNew().call(() -> budget.reservieren(mandant));
    }

    private static boolean verbrauchen(JdbcMandantBudget budget, Reservierung reservierung, long tokens) {
        return QuarkusTransaction.requiringNew().call(() -> budget.verbrauchen(URINET, reservierung, tokens));
    }

    private static void freigeben(JdbcMandantBudget budget, Reservierung reservierung) {
        QuarkusTransaction.requiringNew().run(() -> budget.freigeben(URINET, reservierung));
    }

    private static <T> List<T> gleichzeitig(int anzahl, Callable<T> arbeit) throws Exception {
        CyclicBarrier start = new CyclicBarrier(anzahl);
        try (ExecutorService threads = Executors.newFixedThreadPool(anzahl)) {
            List<Future<T>> laufend = new ArrayList<>();
            for (int i = 0; i < anzahl; i++) {
                laufend.add(threads.submit(() -> {
                    start.await(30, TimeUnit.SECONDS);
                    return arbeit.call();
                }));
            }
            List<T> ergebnis = new ArrayList<>();
            for (Future<T> f : laufend) {
                ergebnis.add(f.get(60, TimeUnit.SECONDS));
            }
            return ergebnis;
        }
    }

    private long reservierungen(MandantCode mandant) throws SQLException {
        return zahl("select count(*) from public.mandant_budget_reservierung where mandant = '" + mandant.wert() + "'");
    }

    private long verbrauch(MandantCode mandant) throws SQLException {
        return zahl("select tokens_verbraucht from public.mandant_budget where mandant = '" + mandant.wert()
                + "' and monat = '" + MONAT + "'");
    }

    private Long betrag(Reservierung reservierung) throws SQLException {
        return zahl("select tokens_reserviert from public.mandant_budget_reservierung where id = '" + reservierung.id() + "'");
    }

    private Long zahl(String sql) throws SQLException {
        try (Connection verbindung = datenquelle.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(sql); ResultSet zeile = abfrage.executeQuery()) {
            return zeile.next() ? zeile.getLong(1) : null;
        }
    }

    private void ausfuehren(String sql) throws SQLException {
        try (Connection verbindung = datenquelle.get().getConnection();
             PreparedStatement befehl = verbindung.prepareStatement(sql)) {
            befehl.executeUpdate();
        }
    }
}
