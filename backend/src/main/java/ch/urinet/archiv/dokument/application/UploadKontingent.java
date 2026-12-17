package ch.urinet.archiv.dokument.application;

import ch.urinet.archiv.gemeinsam.domain.ZuVieleAnfragen;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Objects;

/**
 * Begrenzt Upload-Anfragen und -Bytes je verifizierter Identität und Mandant. Die Zähler gelten für diese API-Instanz
 * und beginnen nach einem Neustart neu.
 */
public class UploadKontingent {

    private static final Duration AUFRAEUM_ABSTAND = Duration.ofMinutes(1);

    public record Einstellung(int anfragenJeFenster, int importAnfragenJeFenster,
                              long bytesJeFenster, Duration zeitfenster) {
        public Einstellung {
            if (anfragenJeFenster < 1 || importAnfragenJeFenster < 1 || bytesJeFenster < 1 || zeitfenster == null
                    || zeitfenster.isNegative() || zeitfenster.isZero()) {
                throw new IllegalArgumentException("archiv.upload.grenzen.* muss positiv sein");
            }
        }
    }

    private record Schluessel(String mandant, String benutzer) {
    }

    private record Aufnahme(Instant zeitpunkt, long bytes, boolean anfrage) {
    }

    private final Einstellung einstellung;
    private final Clock uhr;
    private final Map<Schluessel, ArrayDeque<Aufnahme>> aufnahmen = new HashMap<>();
    private Instant letzteBereinigung;

    public UploadKontingent(Einstellung einstellung, Clock uhr) {
        this.einstellung = Objects.requireNonNull(einstellung);
        this.uhr = Objects.requireNonNull(uhr);
    }

    /**
     * Reserviert eine Upload-Anfrage vor dem Lesen des Multipart-Körpers. Der Bytewert umfasst den gesamten HTTP-Körper
     * und ist damit eine konservative Obergrenze für die darin abgelegten Dateien.
     */
    public synchronized void pruefen(String mandant, String benutzer, long bytes) {
        pruefen(mandant, benutzer, bytes, einstellung.anfragenJeFenster());
    }

    public synchronized void pruefenImport(String mandant, String benutzer, long bytes) {
        pruefen(mandant, benutzer, bytes, einstellung.importAnfragenJeFenster());
    }

    /** Begrenzt nur die Bytes, wenn ein Endpunkt bereits eine eigene Anfragegrenze anwendet. */
    public synchronized void pruefenBytes(String mandant, String benutzer, long bytes) {
        pruefen(mandant, benutzer, bytes, 0);
    }

    private void pruefen(String mandant, String benutzer, long bytes, int anfragegrenze) {
        if (mandant == null || mandant.isBlank() || benutzer == null || benutzer.isBlank() || bytes < 0) {
            throw new IllegalArgumentException("Identität und Upload-Grösse müssen gültig sein");
        }
        Instant jetzt = uhr.instant();
        bereinigenWennFaellig(jetzt);
        Schluessel schluessel = new Schluessel(mandant, benutzer);
        ArrayDeque<Aufnahme> vorhanden = aufnahmen.get(schluessel);
        ArrayDeque<Aufnahme> buchungen = vorhanden == null ? new ArrayDeque<>() : vorhanden;
        while (!buchungen.isEmpty() && abgelaufen(buchungen.getFirst(), jetzt)) {
            buchungen.removeFirst();
        }
        if (buchungen.isEmpty() && vorhanden != null) {
            aufnahmen.remove(schluessel);
            vorhanden = null;
        }

        long verbraucht = buchungen.stream().mapToLong(Aufnahme::bytes).sum();
        long anfragen = buchungen.stream().filter(Aufnahme::anfrage).count();
        if (!passt(anfragen, verbraucht, bytes, anfragegrenze)) {
            throw new ZuVieleAnfragen(ZuVieleAnfragen.Grund.UPLOADS,
                    wartezeit(buchungen, anfragen, verbraucht, bytes, anfragegrenze, jetzt));
        }
        buchungen.addLast(new Aufnahme(jetzt, bytes, anfragegrenze > 0));
        if (vorhanden == null) {
            aufnahmen.put(schluessel, buchungen);
        }
    }

    /** Entfernt alte Identitäten, auch wenn sie in der Zwischenzeit keine weiteren Uploads senden. */
    public synchronized void abgelaufeneEntfernen() {
        Instant jetzt = uhr.instant();
        aufnahmen.entrySet().removeIf(e -> e.getValue().stream().allMatch(a -> abgelaufen(a, jetzt)));
        letzteBereinigung = jetzt;
    }

    public long bytesJeFenster() {
        return einstellung.bytesJeFenster();
    }

    private boolean passt(long anfragen, long verbraucht, long neu, int anfragegrenze) {
        return (anfragegrenze == 0 || anfragen < anfragegrenze)
                && neu <= einstellung.bytesJeFenster() - verbraucht;
    }

    private long wartezeit(ArrayDeque<Aufnahme> buchungen, long anfragen, long verbraucht, long neu,
                           int anfragegrenze, Instant jetzt) {
        if (neu > einstellung.bytesJeFenster()) {
            return sekundenBis(jetzt.plus(einstellung.zeitfenster()), jetzt);
        }
        long verbleibendeAnfragen = anfragen;
        long verbleibendeBytes = verbraucht;
        for (Aufnahme aufnahme : buchungen) {
            if (aufnahme.anfrage()) {
                verbleibendeAnfragen--;
            }
            verbleibendeBytes -= aufnahme.bytes();
            if (passt(verbleibendeAnfragen, verbleibendeBytes, neu, anfragegrenze)) {
                return sekundenBis(aufnahme.zeitpunkt().plus(einstellung.zeitfenster()), jetzt);
            }
        }
        return sekundenBis(jetzt.plus(einstellung.zeitfenster()), jetzt);
    }

    private boolean abgelaufen(Aufnahme aufnahme, Instant jetzt) {
        return !aufnahme.zeitpunkt().plus(einstellung.zeitfenster()).isAfter(jetzt);
    }

    private static long sekundenBis(Instant frist, Instant jetzt) {
        Duration rest = Duration.between(jetzt, frist);
        if (rest.isNegative() || rest.isZero()) {
            return 1;
        }
        return Math.max(1, rest.getSeconds() + (rest.getNano() == 0 ? 0 : 1));
    }

    private void bereinigenWennFaellig(Instant jetzt) {
        if (letzteBereinigung == null || Duration.between(letzteBereinigung, jetzt).compareTo(AUFRAEUM_ABSTAND) >= 0) {
            for (Iterator<Map.Entry<Schluessel, ArrayDeque<Aufnahme>>> iterator = aufnahmen.entrySet().iterator();
                 iterator.hasNext();) {
                if (iterator.next().getValue().stream().allMatch(a -> abgelaufen(a, jetzt))) {
                    iterator.remove();
                }
            }
            letzteBereinigung = jetzt;
        }
    }
}
