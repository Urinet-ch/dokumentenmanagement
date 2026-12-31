package ch.urinet.archiv.stapel.adapter.out.persistence;

import ch.urinet.archiv.mandant.application.MandantProvisionierung;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.stapel.application.StapelAlarmSpeicher;
import ch.urinet.archiv.verarbeitung.application.AlarmSpeicher;
import ch.urinet.archiv.verarbeitung.domain.Befund;
import io.agroal.api.AgroalDataSource;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@QuarkusTest
class JdbcStapelAlarmSpeicherTest {
    private static final MandantCode URINET = new MandantCode("urinet");
    private static final MandantCode VHF = new MandantCode("vhf-gsk");

    @Inject StapelAlarmSpeicher speicher;
    @Inject AlarmSpeicher ueberwachung;
    @Inject MandantProvisionierung provisionierung;
    @Inject AgroalDataSource datenquelle;

    @Test
    void fensterUeberstehtRollbackUndUeberwachungUndTrenntMandantenUndBefunde() throws Exception {
        vorbereiten(URINET);
        vorbereiten(VHF);
        Befund erster = befund(UUID.randomUUID(), Befund.STAPEL_ENTSCHEID_UNGUELTIG);
        Befund andererStapel = befund(UUID.randomUUID(), Befund.STAPEL_ENTSCHEID_UNGUELTIG);
        Befund andererBefund = befund(UUID.fromString(erster.gegenstand()), "ANDERER_BEFUND");

        assertThatThrownBy(() -> QuarkusTransaction.requiringNew().run(() -> {
            assertThat(speicher.beanspruchen(URINET, erster)).isPresent();
            throw new IllegalStateException("Rollback");
        })).isInstanceOf(IllegalStateException.class);
        ueberwachung.abgleichen(URINET, Befund.Quelle.DOKUMENT, List.of());
        assertThat(speicher.beanspruchen(URINET, erster)).isEmpty();
        assertThat(speicher.beanspruchen(VHF, erster)).isPresent();
        assertThat(speicher.beanspruchen(URINET, andererStapel)).isPresent();
        assertThat(speicher.beanspruchen(URINET, andererBefund)).isPresent();

        try (Connection verbindung = datenquelle.getConnection();
             PreparedStatement aendern = verbindung.prepareStatement(
                     "update m_urinet.alarm set gemeldet = clock_timestamp() - interval '24 hours', "
                             + "anspruch_bis = null "
                             + "where schluessel = ?")) {
            aendern.setString(1, "stapel:" + erster.gegenstand() + ":" + erster.status());
            assertThat(aendern.executeUpdate()).isEqualTo(1);
        }
        var erneuterAnspruch = speicher.beanspruchen(URINET, erster).orElseThrow();
        assertThat(speicher.offeneZustellungen(URINET)).isEmpty();
        speicher.bestaetigen(URINET, erster, erneuterAnspruch);
        assertThat(speicher.beanspruchen(URINET, erster)).isEmpty();
    }

    @Test
    void fehlversandGibtAnspruchFuerDenWiederkehrendenLaufFrei() throws Exception {
        vorbereiten(URINET);
        Befund befund = befund(UUID.randomUUID(), Befund.STAPEL_ENTSCHEID_UNGUELTIG);

        Optional<java.time.Instant> anspruch = speicher.beanspruchen(URINET, befund);
        assertThat(anspruch).isPresent();
        assertThat(speicher.offeneZustellungen(URINET)).isEmpty();

        speicher.freigeben(URINET, befund, anspruch.orElseThrow());

        assertThat(speicher.offeneZustellungen(URINET)).containsExactly(befund);
        assertThat(speicher.offeneZustellungen(VHF)).isEmpty();
        Optional<java.time.Instant> wiederholung = speicher.beanspruchen(URINET, befund);
        assertThat(wiederholung).isPresent();
        assertThat(speicher.offeneZustellungen(URINET)).isEmpty();
        speicher.bestaetigen(URINET, befund, wiederholung.orElseThrow());
        assertThat(speicher.beanspruchen(URINET, befund)).isEmpty();
    }

    @Test
    void fehlversandNachAblaufDesFenstersWirdEbenfallsWiederholt() throws Exception {
        vorbereiten(URINET);
        Befund befund = befund(UUID.randomUUID(), Befund.STAPEL_ENTSCHEID_UNGUELTIG);
        speicher.bestaetigen(URINET, befund, speicher.beanspruchen(URINET, befund).orElseThrow());
        try (Connection verbindung = datenquelle.getConnection();
             PreparedStatement aendern = verbindung.prepareStatement(
                     "update m_urinet.alarm set gemeldet = clock_timestamp() - interval '24 hours' "
                             + "where schluessel = ?")) {
            aendern.setString(1, "stapel:" + befund.gegenstand() + ":" + befund.status());
            assertThat(aendern.executeUpdate()).isEqualTo(1);
        }
        assertThat(speicher.offeneZustellungen(URINET)).as("ohne neuen Anlass keine Zustellung").isEmpty();

        var anspruch = speicher.beanspruchen(URINET, befund).orElseThrow();
        speicher.freigeben(URINET, befund, anspruch);

        assertThat(speicher.offeneZustellungen(URINET)).containsExactly(befund);
        speicher.bestaetigen(URINET, befund, speicher.beanspruchen(URINET, befund).orElseThrow());
        assertThat(speicher.offeneZustellungen(URINET)).isEmpty();
    }

    @Test
    void konkurrierendeAnspruecheWerdenNurEinmalErteilt() throws Exception {
        vorbereiten(URINET);
        Befund befund = befund(UUID.randomUUID(), Befund.STAPEL_ENTSCHEID_UNGUELTIG);
        CountDownLatch start = new CountDownLatch(1);
        CompletableFuture<Boolean> eins = CompletableFuture.supplyAsync(() -> beanspruchen(start, befund));
        CompletableFuture<Boolean> zwei = CompletableFuture.supplyAsync(() -> beanspruchen(start, befund));
        start.countDown();
        assertThat(List.of(eins.get(30, TimeUnit.SECONDS), zwei.get(30, TimeUnit.SECONDS)))
                .containsExactlyInAnyOrder(true, false);
    }

    private boolean beanspruchen(CountDownLatch start, Befund befund) {
        try {
            if (!start.await(30, TimeUnit.SECONDS)) {
                throw new IllegalStateException("Start der Test-Worker überschritten");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Test-Worker unterbrochen", e);
        }
        return speicher.beanspruchen(URINET, befund).isPresent();
    }

    private static Befund befund(UUID stapel, String status) {
        return new Befund(Befund.Quelle.DOKUMENT, stapel.toString(), status);
    }

    private void vorbereiten(MandantCode code) throws Exception {
        try (Connection verbindung = datenquelle.getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement("select 1 from public.mandant where code = ?")) {
            abfrage.setString(1, code.wert());
            try (ResultSet zeile = abfrage.executeQuery()) {
                if (!zeile.next()) {
                    provisionierung.anlegen(code.wert(), null, null);
                }
            }
        }
    }
}
