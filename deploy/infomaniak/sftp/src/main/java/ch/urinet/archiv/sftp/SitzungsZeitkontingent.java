package ch.urinet.archiv.sftp;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.function.LongSupplier;

/** Begrenzung erfolgreicher Anmeldungen je Benutzer in einem gleitenden Zeitfenster. */
final class SitzungsZeitkontingent {
    private static final long FENSTER_NANOS = Duration.ofHours(1).toNanos();

    enum Ergebnis {
        RESERVIERT,
        ABGELEHNT,
        ABGELEHNT_ALARM
    }

    record Entscheidung(Ergebnis ergebnis, Optional<Instant> alarmzeit) {
    }

    private static final class Verlauf {
        private final ArrayDeque<Long> angenommen = new ArrayDeque<>();
        private Long letzterAlarm;
    }

    private final int maximum;
    private final Clock uhr;
    private final LongSupplier monotoneZeit;
    private final ConcurrentMap<String, Verlauf> jeBenutzer = new ConcurrentHashMap<>();

    SitzungsZeitkontingent(int maximum, Clock uhr) {
        this(maximum, uhr, System::nanoTime);
    }

    SitzungsZeitkontingent(int maximum, Clock uhr, LongSupplier monotoneZeit) {
        if (maximum < 1) {
            throw new IllegalArgumentException("SFTP-Sitzungskontingent muss positiv sein");
        }
        this.maximum = maximum;
        this.uhr = uhr;
        this.monotoneZeit = monotoneZeit;
    }

    Entscheidung reservieren(String benutzer) {
        Verlauf verlauf = jeBenutzer.computeIfAbsent(benutzer, ignored -> new Verlauf());
        synchronized (verlauf) {
            long jetzt = monotoneZeit.getAsLong();
            while (!verlauf.angenommen.isEmpty()
                    && jetzt - verlauf.angenommen.peekFirst() >= FENSTER_NANOS) {
                verlauf.angenommen.removeFirst();
            }
            if (verlauf.angenommen.size() >= maximum) {
                if (verlauf.letzterAlarm == null || jetzt - verlauf.letzterAlarm >= FENSTER_NANOS) {
                    verlauf.letzterAlarm = jetzt;
                    return new Entscheidung(Ergebnis.ABGELEHNT_ALARM, Optional.of(uhr.instant()));
                }
                return new Entscheidung(Ergebnis.ABGELEHNT, Optional.empty());
            }
            verlauf.angenommen.addLast(jetzt);
            return new Entscheidung(Ergebnis.RESERVIERT, Optional.empty());
        }
    }
}
