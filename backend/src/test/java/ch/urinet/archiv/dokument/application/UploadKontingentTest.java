package ch.urinet.archiv.dokument.application;

import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.gemeinsam.domain.ZuVieleAnfragen;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class UploadKontingentTest {

    private static final String URINET = "urinet";
    private static final String VHF = "vhf-gsk";

    private static final class Uhr extends Clock {
        private Instant jetzt = Instant.parse("2026-12-09T08:00:00Z");

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return jetzt;
        }

        void vor(Duration dauer) {
            jetzt = jetzt.plus(dauer);
        }
    }

    private final Uhr uhr = new Uhr();

    @Test
    void bytesKnappUnterUndGenauAufDerGrenzeWerdenAngenommenUndDarueber429() {
        UploadKontingent kontingent = new UploadKontingent(
                new UploadKontingent.Einstellung(5, 20, 10, Duration.ofHours(1)), uhr);
        kontingent.pruefen(URINET, "benutzer-1", 9);
        kontingent.pruefen(URINET, "benutzer-1", 1);

        assertThatThrownBy(() -> kontingent.pruefen(URINET, "benutzer-1", 1))
                .isInstanceOfSatisfying(ZuVieleAnfragen.class, e -> {
                    assertThat(e.code()).isEqualTo(Fehlercode.ZU_VIELE_ANFRAGEN);
                    assertThat(e.grund()).isEqualTo(ZuVieleAnfragen.Grund.UPLOADS);
                    assertThat(e.wartezeitSekunden()).isEqualTo(3600);
                });
    }

    @Test
    void anfragenJeStundeSindBegrenztUndAndereBenutzerUndMandantenBleibenUnabhaengig() {
        UploadKontingent kontingent = new UploadKontingent(
                new UploadKontingent.Einstellung(2, 20, 100, Duration.ofHours(1)), uhr);
        kontingent.pruefen(URINET, "benutzer-1", 10);
        kontingent.pruefen(URINET, "benutzer-1", 10);

        assertThatThrownBy(() -> kontingent.pruefen(URINET, "benutzer-1", 1))
                .isInstanceOfSatisfying(ZuVieleAnfragen.class, e -> {
                    assertThat(e.grund()).isEqualTo(ZuVieleAnfragen.Grund.UPLOADS);
                    assertThat(e.wartezeitSekunden()).isEqualTo(3600);
                });
        kontingent.pruefen(URINET, "benutzer-2", 100);
        kontingent.pruefen(VHF, "benutzer-1", 100);
    }

    @Test
    void bytesOhneAnfragekontingentSindGetrenntBegrenzt() {
        UploadKontingent kontingent = new UploadKontingent(
                new UploadKontingent.Einstellung(1, 20, 10, Duration.ofHours(1)), uhr);
        kontingent.pruefenBytes(URINET, "webseite", 3);
        kontingent.pruefenBytes(URINET, "webseite", 3);
        kontingent.pruefen(URINET, "webseite", 4);

        assertThatThrownBy(() -> kontingent.pruefenBytes(URINET, "webseite", 1))
                .isInstanceOfSatisfying(ZuVieleAnfragen.class,
                        e -> assertThat(e.grund()).isEqualTo(ZuVieleAnfragen.Grund.UPLOADS));
        assertThatThrownBy(() -> kontingent.pruefen(URINET, "webseite", 1))
                .isInstanceOfSatisfying(ZuVieleAnfragen.class,
                        e -> assertThat(e.grund()).isEqualTo(ZuVieleAnfragen.Grund.UPLOADS));
    }

    @Test
    void freigegebenesFensterkontingentKannNachAblaufWiederVerwendetWerden() {
        UploadKontingent kontingent = new UploadKontingent(
                new UploadKontingent.Einstellung(1, 20, 10, Duration.ofHours(1)), uhr);
        kontingent.pruefen(URINET, "benutzer-1", 10);
        uhr.vor(Duration.ofMinutes(59).plusSeconds(59));

        assertThatThrownBy(() -> kontingent.pruefen(URINET, "benutzer-1", 1))
                .isInstanceOfSatisfying(ZuVieleAnfragen.class,
                        e -> assertThat(e.wartezeitSekunden()).isEqualTo(1));
        uhr.vor(Duration.ofSeconds(1));
        kontingent.pruefen(URINET, "benutzer-1", 10);
    }

    @Test
    void ungueltigeStartwerteWerdenAbgewiesen() {
        assertThatThrownBy(() -> new UploadKontingent.Einstellung(0, 20, 10, Duration.ofHours(1)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new UploadKontingent.Einstellung(1, 0, 10, Duration.ofHours(1)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new UploadKontingent.Einstellung(1, -1, 10, Duration.ofHours(1)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new UploadKontingent.Einstellung(1, 20, 0, Duration.ofHours(1)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new UploadKontingent.Einstellung(1, 20, 10, Duration.ZERO))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void importGrenzeUndWartezeitGeltenGetrenntJeMandant() {
        UploadKontingent kontingent = new UploadKontingent(
                new UploadKontingent.Einstellung(1, 3, 100, Duration.ofHours(1)), uhr);
        kontingent.pruefenImport(URINET, "token", 1);
        uhr.vor(Duration.ofMinutes(10));
        kontingent.pruefenImport(URINET, "token", 1);
        kontingent.pruefenImport(URINET, "token", 1);
        kontingent.pruefenImport(VHF, "token", 1);
        assertThatThrownBy(() -> kontingent.pruefenImport(URINET, "token", 1))
                .isInstanceOfSatisfying(ZuVieleAnfragen.class,
                        e -> assertThat(e.wartezeitSekunden()).isEqualTo(3000));
        uhr.vor(Duration.ofMinutes(50));
        kontingent.pruefenImport(URINET, "token", 1);
    }

    @Test
    void importUnterliegtDemselbenBytekontingent() {
        UploadKontingent kontingent = new UploadKontingent(
                new UploadKontingent.Einstellung(1, 3, 10, Duration.ofHours(1)), uhr);
        kontingent.pruefenImport(URINET, "token", 6);
        kontingent.pruefenImport(URINET, "token", 4);
        assertThatThrownBy(() -> kontingent.pruefenImport(URINET, "token", 1))
                .isInstanceOfSatisfying(ZuVieleAnfragen.class,
                        e -> assertThat(e.wartezeitSekunden()).isEqualTo(3600));
    }
}
