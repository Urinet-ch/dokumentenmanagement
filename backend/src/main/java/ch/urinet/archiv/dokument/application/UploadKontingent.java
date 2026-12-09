package ch.urinet.archiv.dokument.application;

import ch.urinet.archiv.gemeinsam.domain.ZuVieleAnfragen;
import ch.urinet.archiv.mandant.domain.MandantCode;
import io.quarkus.runtime.configuration.MemorySize;
import io.quarkus.scheduler.Scheduled;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Objects;

/**
 * Begrenzt die angenommenen Upload-Anfragen je verifizierter Identität und Mandant. Die Zähler gelten für diese
 * API-Instanz und beginnen nach einem Neustart neu.
 */
@ApplicationScoped
public class UploadKontingent {

    private static final Duration AUFRAEUM_ABSTAND = Duration.ofMinutes(1);

    public record Einstellung(int anfragenJeFenster, long bytesJeFenster, Duration zeitfenster) {
        public Einstellung {
            if (anfragenJeFenster < 1 || bytesJeFenster < 1 || zeitfenster == null
                    || zeitfenster.isNegative() || zeitfenster.isZero()) {
                throw new IllegalArgumentException("archiv.upload.grenzen.* muss positiv sein");
            }
        }
    }

    private record Schluessel(MandantCode mandant, String benutzer) {
    }

    private record Aufnahme(Instant zeitpunkt, long bytes) {
    }

    private final Einstellung einstellung;
    private final Clock uhr;
    private final Map<Schluessel, ArrayDeque<Aufnahme>> aufnahmen = new HashMap<>();
    private Instant letzteBereinigung;

    @Inject
    public UploadKontingent(
            @ConfigProperty(name = "archiv.upload.grenzen.anfragen-je-fenster") int anfragenJeFenster,
            @ConfigProperty(name = "archiv.upload.grenzen.bytes-je-fenster") MemorySize bytesJeFenster,
            @ConfigProperty(name = "archiv.upload.grenzen.zeitfenster") Duration zeitfenster) {
        this(new Einstellung(anfragenJeFenster, bytesJeFenster.asLongValue(), zeitfenster), Clock.systemUTC());
    }

    UploadKontingent(Einstellung einstellung, Clock uhr) {
        this.einstellung = Objects.requireNonNull(einstellung);
        this.uhr = Objects.requireNonNull(uhr);
    }

    /**
     * Reserviert eine Upload-Anfrage vor dem Lesen des Multipart-Körpers. Der Bytewert umfasst den gesamten HTTP-Körper
     * und ist damit eine konservative Obergrenze für die darin abgelegten Dateien.
     */
    public synchronized void pruefen(MandantCode mandant, String benutzer, long bytes) {
        Objects.requireNonNull(mandant);
        if (benutzer == null || benutzer.isBlank() || bytes < 0) {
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
        if (!passt(buchungen.size(), verbraucht, bytes)) {
            throw new ZuVieleAnfragen(ZuVieleAnfragen.Grund.UPLOADS,
                    wartezeit(buchungen, verbraucht, bytes, jetzt));
        }
        buchungen.addLast(new Aufnahme(jetzt, bytes));
        if (vorhanden == null) {
            aufnahmen.put(schluessel, buchungen);
        }
    }

    /** Entfernt alte Identitäten, auch wenn sie in der Zwischenzeit keine weiteren Uploads senden. */
    @Scheduled(every = "1m", identity = "upload-kontingent-aufraeumen")
    synchronized void abgelaufeneEntfernen() {
        Instant jetzt = uhr.instant();
        aufnahmen.entrySet().removeIf(e -> e.getValue().stream().allMatch(a -> abgelaufen(a, jetzt)));
        letzteBereinigung = jetzt;
    }

    public long bytesJeFenster() {
        return einstellung.bytesJeFenster();
    }

    private boolean passt(int anfragen, long verbraucht, long neu) {
        return anfragen < einstellung.anfragenJeFenster()
                && neu <= einstellung.bytesJeFenster() - verbraucht;
    }

    private long wartezeit(ArrayDeque<Aufnahme> buchungen, long verbraucht, long neu, Instant jetzt) {
        if (neu > einstellung.bytesJeFenster()) {
            return sekundenBis(jetzt.plus(einstellung.zeitfenster()), jetzt);
        }
        int verbleibendeAnfragen = buchungen.size();
        long verbleibendeBytes = verbraucht;
        for (Aufnahme aufnahme : buchungen) {
            verbleibendeAnfragen--;
            verbleibendeBytes -= aufnahme.bytes();
            if (passt(verbleibendeAnfragen, verbleibendeBytes, neu)) {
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
