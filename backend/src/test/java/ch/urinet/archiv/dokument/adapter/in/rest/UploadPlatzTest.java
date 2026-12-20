package ch.urinet.archiv.dokument.adapter.in.rest;

import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class UploadPlatzTest {
    @Test
    void reserviertGleichzeitigLaufendeUploads() throws Exception {
        UploadPlatz platz = new UploadPlatz(Path.of("test"), 100, () -> 1000);
        CountDownLatch start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var erster = pool.submit(() -> reservierenNach(start, platz));
            var zweiter = pool.submit(() -> reservierenNach(start, platz));
            start.countDown();
            var reservierung1 = erster.get();
            var reservierung2 = zweiter.get();
            assertThat((reservierung1 == null ? 0 : 1) + (reservierung2 == null ? 0 : 1)).isEqualTo(1);
            if (reservierung1 != null) {
                reservierung1.close();
            }
            if (reservierung2 != null) {
                reservierung2.close();
            }
        }
    }

    @Test
    void gibtBeiAbbruchUndDoppeltemFreigebenNurEinmalFrei() {
        UploadPlatz platz = new UploadPlatz(Path.of("test"), 100, () -> 1000);
        var reservierung = platz.reservieren(900);
        assertThatThrownBy(() -> platz.reservieren(1))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.SPEICHERPLATZ_FEHLT));

        reservierung.close();
        reservierung.close();
        try (var wiederverwendbar = platz.reservieren(900)) {
            assertThat(wiederverwendbar).isNotNull();
        }
    }

    @Test
    void meldetPlatzmangelMitSimuliertemDateisystem() {
        UploadPlatz platz = new UploadPlatz(Path.of("test"), 200, () -> 1000);
        assertThatThrownBy(() -> platz.reservieren(801))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.SPEICHERPLATZ_FEHLT));
    }

    private static UploadPlatz.Reservierung reservierenNach(CountDownLatch start, UploadPlatz platz)
            throws InterruptedException {
        start.await();
        try {
            return platz.reservieren(600);
        } catch (FachFehler fehler) {
            return null;
        }
    }
}
