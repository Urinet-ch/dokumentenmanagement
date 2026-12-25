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

    private final int maximum;
    private final Clock uhr;
    private final ConcurrentMap<String, ArrayDeque<Instant>> jeBenutzer = new ConcurrentHashMap<>();

    SitzungsZeitkontingent(int maximum, Clock uhr) {
        if (maximum < 1) {
            throw new IllegalArgumentException("SFTP-Sitzungskontingent muss positiv sein");
        }
        this.maximum = maximum;
        this.uhr = uhr;
    }

    boolean reservieren(String benutzer) {
        ArrayDeque<Instant> zeiten = jeBenutzer.computeIfAbsent(benutzer, ignored -> new ArrayDeque<>());
        synchronized (zeiten) {
            Instant jetzt = uhr.instant();
            Instant frueheste = jetzt.minus(FENSTER);
            while (!zeiten.isEmpty() && !zeiten.peekFirst().isAfter(frueheste)) {
                zeiten.removeFirst();
            }
            if (zeiten.size() >= maximum) {
                return false;
            }
            zeiten.addLast(jetzt);
            return true;
        }
    }
}
