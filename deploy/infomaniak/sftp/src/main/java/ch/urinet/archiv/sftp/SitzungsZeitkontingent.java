package ch.urinet.archiv.sftp;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/** Begrenzung erfolgreicher Anmeldungen je Benutzer in einem gleitenden Zeitfenster. */
final class SitzungsZeitkontingent {
    private static final Duration FENSTER = Duration.ofHours(1);

    enum Ergebnis {
        RESERVIERT,
        ABGELEHNT,
        ABGELEHNT_ALARM
    }

    private static final class Verlauf {
        private final ArrayDeque<Instant> angenommen = new ArrayDeque<>();
        private Instant letzterAlarm;
    }

    private final int maximum;
    private final Clock uhr;
    private final ConcurrentMap<String, Verlauf> jeBenutzer = new ConcurrentHashMap<>();

    SitzungsZeitkontingent(int maximum, Clock uhr) {
        if (maximum < 1) {
            throw new IllegalArgumentException("SFTP-Sitzungskontingent muss positiv sein");
        }
        this.maximum = maximum;
        this.uhr = uhr;
    }

    Ergebnis reservieren(String benutzer) {
        Verlauf verlauf = jeBenutzer.computeIfAbsent(benutzer, ignored -> new Verlauf());
        synchronized (verlauf) {
            Instant jetzt = uhr.instant();
            Instant frueheste = jetzt.minus(FENSTER);
            while (!verlauf.angenommen.isEmpty() && !verlauf.angenommen.peekFirst().isAfter(frueheste)) {
                verlauf.angenommen.removeFirst();
            }
            if (verlauf.angenommen.size() >= maximum) {
                if (verlauf.letzterAlarm == null || !jetzt.isBefore(verlauf.letzterAlarm.plus(FENSTER))) {
                    verlauf.letzterAlarm = jetzt;
                    return Ergebnis.ABGELEHNT_ALARM;
                }
                return Ergebnis.ABGELEHNT;
            }
            verlauf.angenommen.addLast(jetzt);
            return Ergebnis.RESERVIERT;
        }
    }
}
