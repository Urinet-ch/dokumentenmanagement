package ch.urinet.archiv.sicherheit.application;

import ch.urinet.archiv.gemeinsam.domain.ZuVieleAnfragen;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.net.Inet6Address;
import java.net.InetAddress;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/** Begrenzung fehlgeschlagener API-Token-Prüfungen je Quellpräfix. */
@ApplicationScoped
public class ApiTokenPruefGrenzen {

    private static final String OHNE_QUELLE = "-";
    private static final Duration AUFRAEUM_ABSTAND = Duration.ofSeconds(5);
    private static final long WARTEZEIT_MAX_SEKUNDEN = 3600;

    public record Einstellung(double proSekunde, double spitze, int maxQuellen) {
        public Einstellung {
            if (!(proSekunde > 0) || !(spitze >= 1) || maxQuellen < 1 || maxQuellen > 10000) {
                throw new IllegalArgumentException("Grenzen der API-Token-Prüfung ungültig");
            }
        }
    }

    private static final class Bucket {
        private final double spitze;
        private final double proSekunde;
        private double marken;
        private Instant stand;

        Bucket(Einstellung einstellung, Instant jetzt) {
            spitze = einstellung.spitze();
            proSekunde = einstellung.proSekunde();
            marken = spitze;
            stand = jetzt;
        }

        long wartezeitSekunden(Instant jetzt) {
            auffuellen(jetzt);
            if (marken >= 1) {
                return 0;
            }
            return Math.max(1, (long) Math.ceil((1 - marken) / proSekunde - 1e-9));
        }

        void nehmen() {
            marken -= 1;
        }

        boolean voll(Instant jetzt) {
            auffuellen(jetzt);
            return marken >= spitze;
        }

        private void auffuellen(Instant jetzt) {
            if (jetzt.isAfter(stand)) {
                double sekunden = (jetzt.toEpochMilli() - stand.toEpochMilli()) / 1000.0;
                marken = Math.min(spitze, marken + sekunden * proSekunde);
                stand = jetzt;
            }
        }
    }

    private Einstellung einstellung;
    private final Clock uhr;
    private final Map<String, Bucket> quellen = new HashMap<>();
    private Instant letzteBereinigung = Instant.EPOCH;

    @Inject
    public ApiTokenPruefGrenzen(
            @ConfigProperty(name = "archiv.api-token.grenzen.pro-sekunde") double proSekunde,
            @ConfigProperty(name = "archiv.api-token.grenzen.spitze") double spitze,
            @ConfigProperty(name = "archiv.api-token.grenzen.max-quellen") int maxQuellen) {
        this(new Einstellung(proSekunde, spitze, maxQuellen), Clock.systemUTC());
    }

    ApiTokenPruefGrenzen(Einstellung einstellung, Clock uhr) {
        this.einstellung = einstellung;
        this.uhr = uhr;
    }

    /** Aktuelle Einstellung. */
    public synchronized Einstellung einstellung() {
        return einstellung;
    }

    /** Ersetzt die Einstellung und beginnt mit leerer Tabelle; für Tests, die die Grenze gezielt senken. */
    public synchronized void einstellen(Einstellung neu) {
        this.einstellung = neu;
        quellen.clear();
    }

    /** Nur fehlgeschlagene Prüfungen nehmen eine Marke; erfolgreiche Prüfungen bleiben auch bei voller Tabelle verfügbar. */
    public synchronized void pruefen(Optional<String> quelle) {
        Instant jetzt = uhr.instant();
        String adresse = quelle.filter(wert -> !wert.isBlank()).map(String::strip).map(ApiTokenPruefGrenzen::schluessel)
                .orElse(OHNE_QUELLE);
        Bucket bucket = bucket(adresse, jetzt);
        long wartezeit = bucket.wartezeitSekunden(jetzt);
        if (wartezeit > 0) {
            throw new ZuVieleAnfragen(ZuVieleAnfragen.Grund.SCHLUESSELPRUEFUNG,
                    Math.min(wartezeit, WARTEZEIT_MAX_SEKUNDEN));
        }
        bucket.nehmen();
    }

    /** IPv6 zählt je /48; alles andere unverändert. */
    static String schluessel(String adresse) {
        if (adresse.indexOf(':') < 0 || adresse.length() > 45) {
            return adresse;
        }
        try {
            if (InetAddress.ofLiteral(adresse) instanceof Inet6Address v6) {
                return HexFormat.of().formatHex(v6.getAddress(), 0, 6) + "/48";
            }
        } catch (IllegalArgumentException e) {
            // keine Adresse: unverändert zählen
        }
        return adresse;
    }

    private Bucket bucket(String quelle, Instant jetzt) {
        Bucket vorhanden = quellen.get(quelle);
        if (vorhanden != null) {
            return vorhanden;
        }
        if (quellen.size() >= einstellung.maxQuellen()) {
            if (Duration.between(letzteBereinigung, jetzt).compareTo(AUFRAEUM_ABSTAND) >= 0) {
                letzteBereinigung = jetzt;
                quellen.values().removeIf(eintrag -> eintrag.voll(jetzt));
            }
            if (quellen.size() >= einstellung.maxQuellen()) {
                throw new ZuVieleAnfragen(ZuVieleAnfragen.Grund.SCHLUESSELPRUEFUNG, 1);
            }
        }
        Bucket neu = new Bucket(einstellung, jetzt);
        quellen.put(quelle, neu);
        return neu;
    }

    int quellen() {
        return quellen.size();
    }

    synchronized void fuerSzenarioZuruecksetzen() {
        quellen.clear();
        letzteBereinigung = Instant.EPOCH;
    }
}
