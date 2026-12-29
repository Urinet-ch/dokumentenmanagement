package ch.urinet.archiv.sicherheit.application;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/** Begrenzung des Zugangsprotokolls je verifiziertem Klassifizierungstoken. */
@ApplicationScoped
public class KlassifizierungsZugangsprotokollGrenze {

    private static final Duration FENSTER = Duration.ofMinutes(1);

    private static final class Eintrag {
        private Instant fensterStart;
        private Instant zuletztGesehen;
        private int anzahl;

        private Eintrag(Instant jetzt) {
            fensterStart = jetzt;
            zuletztGesehen = jetzt;
        }
    }

    private final int maxProMinute;
    private final int maxToken;
    private final Clock uhr;
    private final Map<String, Eintrag> eintraege = new HashMap<>();

    @Inject
    public KlassifizierungsZugangsprotokollGrenze(
            @ConfigProperty(name = "archiv.klassifizierung.abholungen-pro-minute", defaultValue = "6")
            int maxProMinute,
            @ConfigProperty(name = "archiv.webseite.grenzen.max-schluessel", defaultValue = "1000")
            int maxToken) {
        this(maxProMinute, maxToken, Clock.systemUTC());
    }

    public KlassifizierungsZugangsprotokollGrenze(int maxProMinute, int maxToken, Clock uhr) {
        if (maxProMinute < 1 || maxToken < 1) {
            throw new IllegalArgumentException("Grenzen für das Klassifizierungsprotokoll müssen positiv sein");
        }
        this.maxProMinute = maxProMinute;
        this.maxToken = maxToken;
        this.uhr = uhr;
    }

    public synchronized boolean darfProtokollieren(String tokenId) {
        Instant jetzt = uhr.instant();
        Eintrag eintrag = eintraege.get(tokenId);
        if (eintrag == null) {
            bereinigen(jetzt);
            if (eintraege.size() >= maxToken) {
                return false;
            }
            eintrag = new Eintrag(jetzt);
            eintraege.put(tokenId, eintrag);
        } else if (!jetzt.isBefore(eintrag.fensterStart.plus(FENSTER))) {
            eintrag.fensterStart = jetzt;
            eintrag.anzahl = 0;
        }
        eintrag.zuletztGesehen = jetzt;
        if (eintrag.anzahl >= maxProMinute) {
            return false;
        }
        eintrag.anzahl++;
        return true;
    }

    private void bereinigen(Instant jetzt) {
        Iterator<Eintrag> iterator = eintraege.values().iterator();
        while (iterator.hasNext()) {
            if (!jetzt.isBefore(iterator.next().zuletztGesehen.plus(FENSTER))) {
                iterator.remove();
            }
        }
    }
}
