package ch.urinet.archiv.sftp;

import java.net.SocketAddress;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;

/** Begrenzung fehlgeschlagener Schlüsselanmeldungen je Quelladresse und Benutzer. */
final class AnmeldeSperre {

    private final int maxFehlanmeldungen;
    private final Duration fenster;
    private final Duration sperrzeit;
    private final Clock uhr;
    private final Map<Versuchsschluessel, Zustand> zustaende = new HashMap<>();

    AnmeldeSperre(int maxFehlanmeldungen, Duration fenster, Duration sperrzeit, Clock uhr) {
        this.maxFehlanmeldungen = maxFehlanmeldungen;
        this.fenster = fenster;
        this.sperrzeit = sperrzeit;
        this.uhr = uhr;
    }

    synchronized boolean gesperrt(SocketAddress adresse, String benutzer) {
        Instant jetzt = uhr.instant();
        bereinigenAlle(jetzt);
        Zustand zustand = zustaende.get(schluessel(adresse, benutzer));
        if (zustand == null) {
            return false;
        }
        return zustand.gesperrtBis != null && jetzt.isBefore(zustand.gesperrtBis);
    }

    synchronized void fehlgeschlagen(SocketAddress adresse, String benutzer) {
        Versuchsschluessel schluessel = schluessel(adresse, benutzer);
        Instant jetzt = uhr.instant();
        bereinigenAlle(jetzt);
        Zustand zustand = zustaende.computeIfAbsent(schluessel, ignored -> new Zustand());
        if (zustand.gesperrtBis != null && jetzt.isBefore(zustand.gesperrtBis)) {
            return;
        }
        bereinigen(zustand, jetzt);
        zustand.versuche.addLast(jetzt);
        if (zustand.versuche.size() >= maxFehlanmeldungen) {
            zustand.versuche.clear();
            zustand.gesperrtBis = jetzt.plus(sperrzeit);
        }
    }

    synchronized void erfolgreich(SocketAddress adresse, String benutzer) {
        bereinigenAlle(uhr.instant());
        zustaende.remove(schluessel(adresse, benutzer));
    }

    private void bereinigenAlle(Instant jetzt) {
        zustaende.entrySet().removeIf(eintrag -> {
            Zustand zustand = eintrag.getValue();
            bereinigen(zustand, jetzt);
            return zustand.versuche.isEmpty() && zustand.gesperrtBis == null;
        });
    }

    private void bereinigen(Zustand zustand, Instant jetzt) {
        zustand.versuche.removeIf(versuch -> !versuch.plus(fenster).isAfter(jetzt));
        if (zustand.gesperrtBis != null && !zustand.gesperrtBis.isAfter(jetzt)) {
            zustand.gesperrtBis = null;
        }
    }

    private static String adresse(SocketAddress adresse) {
        if (adresse instanceof java.net.InetSocketAddress inet && inet.getAddress() != null) {
            return inet.getAddress().getHostAddress();
        }
        return adresse == null ? "unbekannt" : adresse.toString();
    }

    private static Versuchsschluessel schluessel(SocketAddress adresse, String benutzer) {
        return new Versuchsschluessel(adresse(adresse), benutzer);
    }

    private record Versuchsschluessel(String adresse, String benutzer) {
    }

    private static final class Zustand {
        private final ArrayDeque<Instant> versuche = new ArrayDeque<>();
        private Instant gesperrtBis;
    }
}
