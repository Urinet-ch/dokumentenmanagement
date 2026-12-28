package ch.urinet.archiv.ki.application.oeffentlich;

import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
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
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OeffentlicheFragenBudgetLeaseTest {

    private static final MandantCode MANDANT = new MandantCode("urinet");
    private static final LocalDate MONAT = LocalDate.of(2026, 12, 1);

    @Test
    void bereinigteLeerfrageBelegtWederGrenzeNochBudget() {
        var budget = new Budget();
        var grenzen = new OeffentlicheGrenzen(10, 10, 1, 1, Clock.systemUTC());
        var zugriff = new Lesezugriff("probe", Zugriffsstufe.OEFFENTLICH, Zugriffsstufe.OEFFENTLICH,
                Optional.of("a".repeat(64)));
        var dienst = new OeffentlicheFragen(null, grenzen, budget, null, null, null, null, null, null, null,
                null, new MandantKontext(null, null, null), null, new SmallRyeConfigBuilder().build(), 500);

        assertThatThrownBy(() -> dienst.annehmen(MANDANT, zugriff, "\u200B", Optional.empty()))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.ANFRAGE_UNGUELTIG));

        assertThat(grenzen.belegt()).isZero();
        assertThat(budget.reserviert.get()).isFalse();
    }

    @Test
    void gesamtzeitgrenzenAbbruchGibtDieBudgetReservierungFrei() throws Exception {
        var budget = new Budget();
        assertThat(budget.reservieren(MANDANT).status()).isEqualTo(MandantBudget.ReservierungsStatus.RESERVIERT);
        var grenzen = new OeffentlicheGrenzen(10, 10, 1, 1, Clock.systemUTC());
        var zugriff = new Lesezugriff("probe", Zugriffsstufe.OEFFENTLICH, Zugriffsstufe.OEFFENTLICH,
                Optional.of("a".repeat(64)));
        var platz = grenzen.annehmen(MANDANT, zugriff);
        var anfrage = new OeffentlicheAnfrage(MANDANT, zugriff, MONAT, "Probe", "Synthetische Frage", List.of());
        var annahme = new OeffentlicheFragen.Annahme(UUID.randomUUID(), anfrage, "Synthetische Frage", platz);
        var kontext = new MandantKontext(null, null, null) {
            @Override
            public void mit(MandantCode mandant, Runnable arbeit) {
                arbeit.run();
            }
        };
        OeffentlicherChatAgentPort agent = (a, ausgabe, abbruch) -> {
            ausgabe.accept(new ChatEreignis.Ausfall("Zeitueberschreitung"));
        };
        var dienst = new OeffentlicheFragen(agent, grenzen, budget, null, null, null, null, null, null, null,
                null, kontext, null, new SmallRyeConfigBuilder().build(), 500);
        var ausgaben = new CopyOnWriteArrayList<OeffentlicheAusgabe>();
        var fertig = new CountDownLatch(1);

        dienst.starten(annahme, ausgaben::add, new ChatAbbruch(), fertig::countDown);

        assertThat(fertig.await(5, TimeUnit.SECONDS)).isTrue();
        assertThat(ausgaben).singleElement().isInstanceOf(OeffentlicheAusgabe.Fehler.class);
        assertThat(budget.reserviert.get()).isFalse();
        assertThat(grenzen.belegt()).isZero();
    }

    private static final class Budget implements MandantBudget {
        private final AtomicBoolean reserviert = new AtomicBoolean();

        @Override
        public Stand stand(MandantCode mandant) {
            return new Stand(MONAT, 100, 0);
        }

        @Override
        public Reservierung reservieren(MandantCode mandant) {
            reserviert.set(true);
            return new Reservierung(ReservierungsStatus.RESERVIERT, MONAT);
        }

        @Override
        public void freigeben(MandantCode mandant, LocalDate monat) {
            assertThat(mandant).isEqualTo(MANDANT);
            assertThat(monat).isEqualTo(MONAT);
            reserviert.set(false);
        }

        @Override
        public void verbrauchen(MandantCode mandant, LocalDate monat, long tokens) {
            throw new AssertionError("Bei einem Zeitgrenzen-Abbruch wird kein Verbrauch gebucht");
        }
    }
}
