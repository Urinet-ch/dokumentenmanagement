package ch.urinet.archiv.stapel.application;

import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/** Begrenzt Wiederholungen einer unveränderten Scan-Datei, ohne sie aus dem Eingang zu entfernen. */
public final class ScanWiederholungen {
    private static final Duration BASIS = Duration.ofSeconds(10);
    private static final Duration MAXIMUM = Duration.ofMinutes(5);
    private final int alarmNach;
    private final Map<Path, Stand> staende = new HashMap<>();

    public ScanWiederholungen(int alarmNach) {
        if (alarmNach < 1) {
            throw new IllegalArgumentException("Die Zahl der Scan-Fehlversuche muss positiv sein");
        }
        this.alarmNach = alarmNach;
    }

    public boolean bereit(Path datei, long groesse, FileTime geaendert, Object dateischluessel, Instant jetzt) {
        Objects.requireNonNull(datei);
        Objects.requireNonNull(geaendert);
        Objects.requireNonNull(jetzt);
        Path schluessel = datei.toAbsolutePath().normalize();
        Stand stand = staende.get(schluessel);
        if (stand == null || !stand.gleich(groesse, geaendert, dateischluessel)) {
            staende.put(schluessel, new Stand(groesse, geaendert, dateischluessel, 0, Instant.MIN, false));
            return true;
        }
        return !jetzt.isBefore(stand.wiederAb());
    }

    /** Liefert nach {@code alarmNach} Fehlversuchen genau einmal {@code true}. */
    public boolean fehlgeschlagen(Path datei, long groesse, FileTime geaendert, Object dateischluessel,
                                  Instant jetzt) {
        Path schluessel = datei.toAbsolutePath().normalize();
        Stand alt = staende.get(schluessel);
        int anzahl = alt != null && alt.gleich(groesse, geaendert, dateischluessel) ? alt.versuche() + 1 : 1;
        long faktor = 1L << Math.min(anzahl - 1, 5);
        Duration pause = BASIS.multipliedBy(faktor);
        if (pause.compareTo(MAXIMUM) > 0) {
            pause = MAXIMUM;
        }
        boolean alarmieren = anzahl >= alarmNach && (alt == null || !alt.alarmiert());
        staende.put(schluessel, new Stand(groesse, geaendert, dateischluessel, anzahl,
                jetzt.plus(pause), alt != null && alt.alarmiert()));
        return alarmieren;
    }

    public void alarmiert(Path datei) {
        Path schluessel = datei.toAbsolutePath().normalize();
        Stand alt = staende.get(schluessel);
        if (alt != null) {
            staende.put(schluessel, new Stand(alt.groesse(), alt.geaendert(), alt.dateischluessel(),
                    alt.versuche(), alt.wiederAb(), true));
        }
    }

    public void erfolgreich(Path datei) {
        staende.remove(datei.toAbsolutePath().normalize());
    }

    private record Stand(long groesse, FileTime geaendert, Object dateischluessel, int versuche,
                         Instant wiederAb, boolean alarmiert) {
        boolean gleich(long andereGroesse, FileTime andereAenderung, Object andererSchluessel) {
            return groesse == andereGroesse && geaendert.equals(andereAenderung)
                    && Objects.equals(dateischluessel, andererSchluessel);
        }
    }
}
