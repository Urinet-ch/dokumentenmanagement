package ch.urinet.archiv.benutzer.application;

import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/** Zeiten aus dem Zugriffsprotokoll und der Einladung des aktuellen Mandanten. */
public interface BenutzerAktivitaet {

    record LetzteAktion(Instant zeit, String aktion) {
    }

    record Angaben(Instant einladungSeit, Instant einladungGueltigBis, LetzteAktion letzteAktion) {
    }

    Angaben lesen(String benutzer);

    default Map<String, Angaben> lesen(Collection<String> benutzer) {
        Map<String, Angaben> ergebnis = new HashMap<>();
        benutzer.stream().distinct().forEach(id -> ergebnis.put(id, Objects.requireNonNull(lesen(id))));
        return Map.copyOf(ergebnis);
    }
}
