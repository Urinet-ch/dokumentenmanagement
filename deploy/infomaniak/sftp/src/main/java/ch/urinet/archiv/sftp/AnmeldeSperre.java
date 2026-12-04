package ch.urinet.archiv.sftp;

import java.net.SocketAddress;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/** Begrenzung fehlgeschlagener Schlüsselanmeldungen je Quelladresse und Benutzer. */
final class AnmeldeSperre {

    private static final String UNBEKANNT = "<unbekannt>";
    private static final Duration BEREINIGUNGSINTERVALL = Duration.ofMinutes(1);
    private final int maxFehlanmeldungen;
    private final Duration fenster;
    private final Duration sperrzeit;
    private final Clock uhr;
    private final Set<String> benutzer;
    private final Map<Versuchsschluessel, Zustand> zustaende = new HashMap<>();
    private Instant naechsteBereinigung;

    AnmeldeSperre(int maxFehlanmeldungen, Duration fenster, Duration sperrzeit, Clock uhr, Set<String> benutzer) {
        this.maxFehlanmeldungen = maxFehlanmeldungen;
        this.fenster = fenster;
        this.sperrzeit = sperrzeit;
        this.uhr = uhr;
        this.benutzer = Set.copyOf(benutzer);
        this.naechsteBereinigung = uhr.instant().plus(BEREINIGUNGSINTERVALL);
    }

    synchronized boolean gesperrt(SocketAddress adresse, String benutzer) {
        Instant jetzt = uhr.instant();
        Versuchsschluessel schluessel = schluessel(adresse, benutzer);
        Zustand zustand = zustaende.get(schluessel);
        if (zustand == null) {
            return false;
        }
        bereinigen(zustand, jetzt);
        if (zustand.versuche.isEmpty() && zustand.gesperrtBis == null) {
            zustaende.remove(schluessel);
        }
        return zustand.gesperrtBis != null && jetzt.isBefore(zustand.gesperrtBis);
    }

    synchronized void fehlgeschlagen(SocketAddress adresse, String benutzer) {
        Versuchsschluessel schluessel = schluessel(adresse, benutzer);
        Instant jetzt = uhr.instant();
        if (!jetzt.isBefore(naechsteBereinigung)) {
            bereinigenAlle(jetzt);
            naechsteBereinigung = jetzt.plus(BEREINIGUNGSINTERVALL);
        }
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
        zustaende.remove(schluessel(adresse, benutzer));
    }

    String zaehlerBenutzer(String name) {
        return name != null && name.length() <= 68 && SchluesselDatei.BENUTZER.matcher(name).matches()
                && benutzer.contains(name) ? name : UNBEKANNT;
    }

    synchronized int anzahlZustaende() {
        return zustaende.size();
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

    private Versuchsschluessel schluessel(SocketAddress adresse, String benutzer) {
        return new Versuchsschluessel(adresse(adresse), zaehlerBenutzer(benutzer));
    }

    private record Versuchsschluessel(String adresse, String benutzer) {
    }

    private static final class Zustand {
        private final ArrayDeque<Instant> versuche = new ArrayDeque<>();
        private Instant gesperrtBis;
    }
}
