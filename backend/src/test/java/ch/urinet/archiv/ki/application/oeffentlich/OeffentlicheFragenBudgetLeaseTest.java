package ch.urinet.archiv.ki.application.oeffentlich;

import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.gemeinsam.domain.ZuVieleAnfragen;
import ch.urinet.archiv.integration.domain.webseite.Lesezugriff;
import ch.urinet.archiv.integration.domain.webseite.Zugriffsstufe;
import ch.urinet.archiv.ki.application.chat.ChatAbbruch;
import ch.urinet.archiv.ki.domain.chat.ChatEreignis;
import ch.urinet.archiv.ki.domain.oeffentlich.OeffentlicheAusgabe;
import ch.urinet.archiv.mandant.application.MandantKontext;
import ch.urinet.archiv.mandant.domain.MandantCode;
import io.smallrye.config.SmallRyeConfigBuilder;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Platz und Budget-Reservierung einer Frage werden auf jedem Weg genau einmal und nur für sie selbst frei (Req 6.4). */
class OeffentlicheFragenBudgetLeaseTest {

    private static final MandantCode MANDANT = new MandantCode("urinet");
    private static final LocalDate MONAT = LocalDate.of(2026, 12, 1);

    private final Budget budget = new Budget();
    private final OeffentlicheGrenzen grenzen = new OeffentlicheGrenzen(10, 10, 1, 3, 8, Clock.systemUTC(), 100);

    @Test
    void bereinigteLeerfrageBelegtWederGrenzeNochBudget() {
        var dienst = dienst(null, Executors.newCachedThreadPool());

        assertThatThrownBy(() -> dienst.annehmen(MANDANT, zugriff("a"), "\u200B", Optional.empty()))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.ANFRAGE_UNGUELTIG));

        assertThat(grenzen.belegt()).isZero();
        assertThat(budget.reservierungen.get()).isZero();
    }

    @Test
    void gesamtzeitgrenzenAbbruchGibtNurDieEigeneReservierungFrei() throws Exception {
        var andere = budget.reservieren(MANDANT);
        var annahme = annahme("a");
        var dienst = dienst((a, ausgabe, abbruch) -> ausgabe.accept(new ChatEreignis.Ausfall("Zeitueberschreitung")),
                Executors.newCachedThreadPool());
        var ausgaben = new CopyOnWriteArrayList<OeffentlicheAusgabe>();
        var fertig = new CountDownLatch(1);

        dienst.starten(annahme, ausgaben::add, new ChatAbbruch(), fertig::countDown);

        assertThat(fertig.await(5, TimeUnit.SECONDS)).isTrue();
        assertThat(ausgaben).singleElement().isInstanceOf(OeffentlicheAusgabe.Fehler.class);
        assertThat(budget.freigegeben).containsExactly(annahme.anfrage().reservierung().id());
        assertThat(budget.freigegeben).doesNotContain(andere.id());
        assertThat(grenzen.belegt()).isZero();
        dienst.beenden();
    }

    @Test
    void kannKeinThreadEntstehenWerdenPlatzUndReservierungFrei() {
        for (Throwable ursache : List.of(new OutOfMemoryError("synthetisch"),
                new java.util.concurrent.RejectedExecutionException("synthetisch"))) {
            budget.freigegeben.clear();
            var annahme = annahme("a");
            var dienst = dienst((a, ausgabe, abbruch) -> {
                throw new AssertionError("Der Agent läuft nicht an");
            }, ohneThread(ursache));
            var ausgaben = new ArrayList<OeffentlicheAusgabe>();
            var ende = new AtomicInteger();

            dienst.starten(annahme, ausgaben::add, new ChatAbbruch(), () -> {
                assertThat(grenzen.belegt()).as("der Transport endet erst nach der Freigabe").isZero();
                ende.incrementAndGet();
            });

            assertThat(ausgaben).singleElement().isInstanceOf(OeffentlicheAusgabe.Fehler.class);
            assertThat(ende).hasValue(1);
            dienst.freigeben(annahme);
            assertThat(budget.freigegeben).containsExactly(annahme.anfrage().reservierung().id());
            assertThat(grenzen.belegt()).isZero();
        }
    }

    @Test
    void scheitertEinSchrittNachDerReservierungWerdenPlatzUndReservierungFrei() {
        // ohne Gesprächsspeicher scheitert die Annahme nach Platz und Reservierung
        var dienst = dienst(null, Executors.newCachedThreadPool());

        assertThatThrownBy(() -> dienst.annehmen(MANDANT, zugriff("a"), "Synthetische Frage", Optional.empty()))
                .isInstanceOf(NullPointerException.class);

        assertThat(budget.freigegeben).hasSize(1);
        assertThat(grenzen.belegt()).isZero();
        assertThatThrownBy(() -> dienst.wissenAnnehmen(MANDANT, zugriff("a"), "Synthetische Frage"))
                .isInstanceOf(NullPointerException.class);
        assertThat(budget.freigegeben).hasSize(2);
        assertThat(grenzen.belegt()).isZero();
        dienst.beenden();
    }

    @Test
    void ablehnungDerReservierungGibtDenPlatzFreiUndZaehltNurBeiLaeuft() {
        var dienst = dienst(null, Executors.newCachedThreadPool());
        budget.ablehnung = MandantBudget.ReservierungsStatus.BUDGET_ERSCHOEPFT;
        assertThatThrownBy(() -> dienst.annehmen(MANDANT, zugriff("a"), "Synthetische Frage", Optional.empty()))
                .isInstanceOfSatisfying(FachFehler.class, e -> assertThat(e.code()).isEqualTo(Fehlercode.BUDGET));
        assertThat(grenzen.fensterEintraege()).isZero();

        budget.ablehnung = MandantBudget.ReservierungsStatus.BEREITS_LAUFEND;
        assertThatThrownBy(() -> dienst.annehmen(MANDANT, zugriff("a"), "Synthetische Frage", Optional.empty()))
                .isInstanceOfSatisfying(ZuVieleAnfragen.class,
                        e -> assertThat(e.grund()).isEqualTo(ZuVieleAnfragen.Grund.LAEUFT));
        assertThat(grenzen.fensterEintraege()).isEqualTo(1);
        assertThat(grenzen.belegt()).isZero();
        assertThat(budget.freigegeben).as("nichts reserviert, nichts freigegeben").isEmpty();
        dienst.beenden();
    }

    private OeffentlicheFragen.Annahme annahme(String client) {
        var zugriff = zugriff(client);
        var platz = grenzen.annehmen(MANDANT, zugriff);
        var anfrage = new OeffentlicheAnfrage(MANDANT, zugriff, budget.reservieren(MANDANT), "Probe",
                "Synthetische Frage", List.of());
        return new OeffentlicheFragen.Annahme(UUID.randomUUID(), anfrage, "Synthetische Frage", platz);
    }

    private static Lesezugriff zugriff(String client) {
        return new Lesezugriff("probe", Zugriffsstufe.OEFFENTLICH, Zugriffsstufe.OEFFENTLICH,
                Optional.of(client.repeat(64)));
    }

    private OeffentlicheFragen dienst(OeffentlicherChatAgentPort agent, ExecutorService ausfuehrung) {
        var kontext = new MandantKontext(null, null, null) {
            @Override
            public void mit(MandantCode mandant, Runnable arbeit) {
                arbeit.run();
            }
        };
        return new OeffentlicheFragen(agent, grenzen, budget, null, null, null, null, null, null, null,
                null, kontext, null, new SmallRyeConfigBuilder().build(), 500, ausfuehrung);
    }

    private static ExecutorService ohneThread(Throwable ursache) {
        return new java.util.concurrent.AbstractExecutorService() {
            @Override
            public void execute(Runnable arbeit) {
                if (ursache instanceof Error e) {
                    throw e;
                }
                throw (RuntimeException) ursache;
            }

            @Override
            public void shutdown() {
            }

            @Override
            public List<Runnable> shutdownNow() {
                return List.of();
            }

            @Override
            public boolean isShutdown() {
                return false;
            }

            @Override
            public boolean isTerminated() {
                return false;
            }

            @Override
            public boolean awaitTermination(long dauer, TimeUnit einheit) {
                return true;
            }
        };
    }

    private static final class Budget implements MandantBudget {
        private final List<UUID> freigegeben = new CopyOnWriteArrayList<>();
        private final AtomicInteger reservierungen = new AtomicInteger();
        private ReservierungsStatus ablehnung;

        @Override
        public Stand stand(MandantCode mandant) {
            return new Stand(MONAT, 100, 0);
        }

        @Override
        public Reservierung reservieren(MandantCode mandant) {
            reservierungen.incrementAndGet();
            return ablehnung != null ? Reservierung.abgelehnt(ablehnung, MONAT)
                    : new Reservierung(ReservierungsStatus.RESERVIERT, UUID.randomUUID(), MONAT);
        }

        @Override
        public void freigeben(MandantCode mandant, Reservierung reservierung) {
            assertThat(mandant).isEqualTo(MANDANT);
            freigegeben.add(reservierung.id());
        }

        @Override
        public boolean verbrauchen(MandantCode mandant, Reservierung reservierung, long tokens) {
            throw new AssertionError("Bei einem Zeitgrenzen-Abbruch wird kein Verbrauch gebucht");
        }
    }
}
