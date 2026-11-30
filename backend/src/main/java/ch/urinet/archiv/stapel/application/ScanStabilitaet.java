package ch.urinet.archiv.stapel.application;

import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

/** Beobachtet Dateiattribute über mehrere Takte, bevor eine Datei übernommen werden darf. */
public final class ScanStabilitaet {
    private final Duration ruhezeit;
    private final Pattern temporaer;
    private final Map<Path, Beobachtung> beobachtungen = new HashMap<>();

    public ScanStabilitaet(Duration ruhezeit, Pattern temporaer) {
        this.ruhezeit = Objects.requireNonNull(ruhezeit, "ruhezeit");
        this.temporaer = Objects.requireNonNull(temporaer, "temporaer");
        if (ruhezeit.isNegative() || ruhezeit.isZero()) {
            throw new IllegalArgumentException("Die Ruhezeit muss positiv sein");
        }
    }

    public boolean stabil(Path pfad, long groesse, FileTime geaendert, Object dateischluessel, Instant jetzt) {
        Objects.requireNonNull(pfad, "pfad");
        Objects.requireNonNull(geaendert, "geaendert");
        Objects.requireNonNull(jetzt, "jetzt");
        if (groesse < 0 || pfad.getFileName() == null) {
            throw new IllegalArgumentException("Ungültige Dateiattribute");
        }
        String name = pfad.getFileName().toString();
        if (name.startsWith(".") || temporaer.matcher(name).matches()) {
            beobachtungen.remove(pfad);
            return false;
        }
        Beobachtung alt = beobachtungen.get(pfad);
        if (alt == null || alt.groesse() != groesse || !alt.geaendert().equals(geaendert)
                || !Objects.equals(alt.dateischluessel(), dateischluessel) || jetzt.isBefore(alt.seit())) {
            beobachtungen.put(pfad, new Beobachtung(groesse, geaendert, dateischluessel, jetzt));
            return false;
        }
        return Duration.between(alt.seit(), jetzt).compareTo(ruhezeit) >= 0;
    }

    /** Nur nach einem vollständig gelesenen Verzeichnis aufrufen. */
    public void behalten(Set<Path> vorhanden) {
        beobachtungen.keySet().retainAll(Set.copyOf(vorhanden));
    }

    private record Beobachtung(long groesse, FileTime geaendert, Object dateischluessel, Instant seit) {
    }
}
