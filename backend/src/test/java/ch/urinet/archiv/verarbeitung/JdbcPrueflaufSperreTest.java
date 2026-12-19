package ch.urinet.archiv.verarbeitung;

import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.verarbeitung.application.AuftragSchlange;
import ch.urinet.archiv.verarbeitung.application.PrueflaufHandler;
import ch.urinet.archiv.verarbeitung.application.PrueflaufSperre;
import io.agroal.api.AgroalDataSource;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@QuarkusTest
class JdbcPrueflaufSperreTest {

    private static final MandantCode ERSTER = new MandantCode("urinet");
    private static final MandantCode ZWEITER = new MandantCode("vhf-gsk");

    @Inject
    PrueflaufSperre sperre;

    @Inject
    AuftragSchlange schlange;

    @Inject
    AgroalDataSource datenquelle;

    private final ExecutorService threads = Executors.newSingleThreadExecutor();

    @AfterEach
    void aufraeumen() {
        threads.shutdownNow();
    }

    @Test
    void sperrtGegenPlanungUndLaesstAnderenMandantenUnberuehrt() throws Exception {
        CountDownLatch gestartet = new CountDownLatch(1);
        Future<?> planung;
        try (PrueflaufSperre.Sperre gehalten = sperre.versuchen(ERSTER).orElseThrow()) {
            assertThat(sperre.versuchen(ERSTER)).isEmpty();
            try (PrueflaufSperre.Sperre andere = sperre.versuchen(ZWEITER).orElseThrow()) {
                assertThat(andere).isNotNull();
            }
            planung = threads.submit(() -> QuarkusTransaction.requiringNew().run(() -> {
                gestartet.countDown();
                schlange.typSperren(ERSTER, PrueflaufHandler.TYP);
            }));
            assertThat(gestartet.await(5, TimeUnit.SECONDS)).isTrue();
            assertThatThrownBy(() -> planung.get(300, TimeUnit.MILLISECONDS)).isInstanceOf(TimeoutException.class);
        }
        planung.get(10, TimeUnit.SECONDS);
        try (PrueflaufSperre.Sperre erneut = sperre.versuchen(ERSTER).orElseThrow()) {
            assertThat(erneut).isNotNull();
        }
    }

    @Test
    void laufendePlanungBlockiertDenManuellenStart() throws Exception {
        CountDownLatch gesperrt = new CountDownLatch(1);
        CountDownLatch weiter = new CountDownLatch(1);
        Future<?> planung = threads.submit(() -> QuarkusTransaction.requiringNew().run(() -> {
            schlange.typSperren(ERSTER, PrueflaufHandler.TYP);
            gesperrt.countDown();
            try {
                if (!weiter.await(5, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("Planung nicht freigegeben");
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(e);
            }
        }));
        try {
            assertThat(gesperrt.await(5, TimeUnit.SECONDS)).isTrue();
            assertThat(sperre.versuchen(ERSTER)).isEmpty();
        } finally {
            weiter.countDown();
        }
        planung.get(10, TimeUnit.SECONDS);
    }

    @Test
    void verloreneSperrverbindungMeldetFehlerUndGibtSperreFrei() throws Exception {
        PrueflaufSperre.Sperre gehalten = sperre.versuchen(ERSTER).orElseThrow();
        String schluessel = AuftragSchlange.typSperrschluessel(ERSTER, PrueflaufHandler.TYP);
        try (Connection steuerung = datenquelle.getConnection();
             PreparedStatement suchen = steuerung.prepareStatement(
                     "select pid from pg_locks where locktype = 'advisory' and granted "
                             + "and database = (select oid from pg_database where datname = current_database()) "
                             + "and classid = ((hashtextextended(?, 0) >> 32) & 4294967295)::oid "
                             + "and objid = (hashtextextended(?, 0) & 4294967295)::oid and objsubid = 1")) {
            suchen.setString(1, schluessel);
            suchen.setString(2, schluessel);
            int pid;
            try (ResultSet zeile = suchen.executeQuery()) {
                assertThat(zeile.next()).isTrue();
                pid = zeile.getInt(1);
                assertThat(zeile.next()).isFalse();
            }
            try (PreparedStatement beenden = steuerung.prepareStatement("select pg_terminate_backend(?)")) {
                beenden.setInt(1, pid);
                try (ResultSet zeile = beenden.executeQuery()) {
                    assertThat(zeile.next() && zeile.getBoolean(1)).isTrue();
                }
            }
        }
        assertThatThrownBy(gehalten::close).isInstanceOf(IllegalStateException.class);
        try (PrueflaufSperre.Sperre erneut = sperre.versuchen(ERSTER).orElseThrow()) {
            assertThat(erneut).isNotNull();
        }
    }
}
