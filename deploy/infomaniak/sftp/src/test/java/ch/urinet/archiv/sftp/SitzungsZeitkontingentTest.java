package ch.urinet.archiv.sftp;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;

class SitzungsZeitkontingentTest {

    @Test
    void begrenztJeBenutzerUndAlarmiertNachEinerStundeErneutMitMonotonerZeit() {
        AtomicLong monotoneZeit = new AtomicLong();
        SitzungsZeitkontingent kontingent = new SitzungsZeitkontingent(1,
                Clock.fixed(Instant.parse("2026-12-26T07:00:00Z"), ZoneOffset.UTC), monotoneZeit::get);

        assertThat(kontingent.reservieren("scan-urinet").ergebnis())
                .isEqualTo(SitzungsZeitkontingent.Ergebnis.RESERVIERT);
        assertThat(kontingent.reservieren("scan-urinet").ergebnis())
                .isEqualTo(SitzungsZeitkontingent.Ergebnis.ABGELEHNT_ALARM);
        assertThat(kontingent.reservieren("scan-urinet").ergebnis())
                .isEqualTo(SitzungsZeitkontingent.Ergebnis.ABGELEHNT);
        assertThat(kontingent.reservieren("scan-test").ergebnis())
                .isEqualTo(SitzungsZeitkontingent.Ergebnis.RESERVIERT);

        monotoneZeit.addAndGet(Duration.ofHours(1).toNanos());

        assertThat(kontingent.reservieren("scan-urinet").ergebnis())
                .isEqualTo(SitzungsZeitkontingent.Ergebnis.RESERVIERT);
        SitzungsZeitkontingent.Entscheidung folgeAlarm = kontingent.reservieren("scan-urinet");
        assertThat(folgeAlarm.ergebnis()).isEqualTo(SitzungsZeitkontingent.Ergebnis.ABGELEHNT_ALARM);
        assertThat(folgeAlarm.alarmzeit()).isEqualTo(Instant.parse("2026-12-26T07:00:00Z"));
    }
}
