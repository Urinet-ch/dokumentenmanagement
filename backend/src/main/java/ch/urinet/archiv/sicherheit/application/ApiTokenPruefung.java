package ch.urinet.archiv.sicherheit.application;

import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Ursachen;
import ch.urinet.archiv.sicherheit.domain.ApiClient;
import ch.urinet.archiv.sicherheit.domain.ApiToken;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Prüft ein API-Token bei jeder Anfrage: Lookup über die ID, dann der Geheimnisvergleich. Für Webseiten-Schlüssel darf
 * ein pro Prozess zufällig geschlüsselter HMAC den Vergleich für eine begrenzte Zeit ersetzen (Req 12.8).
 * <p>
 * Invariante gegen Timing: Auch für eine unbekannte ID läuft genau ein Vergleich, gegen einen festen Attrappen-Hash.
 * Sonst verriete die Antwortzeit, welche IDs es gibt. Der Vergleich läuft immer vor der Prüfung von {@code aktiv}.
 * Die Attrappe entsteht beim Start ({@link #attrappeBerechnen()}), nicht bei der ersten Anfrage, und zwar über die
 * {@link HashSperre}: So entsteht auch die Sperre beim Start, und ungültige Einstellungen brechen ihn ab.
 * <p>
 * Prüfungen historischer Werte laufen über die {@link HashSperre}; aktuelle HMAC-Vergleiche benötigen keinen Platz.
 * Auch die Attrappe nimmt denselben Vergleichspfad.
 * <p>
 * {@code zuletzt} wird höchstens einmal pro Minute und Token nachgeführt; ein Fehler dabei bricht die Anfrage nicht ab
 * und wird nur mit ID und Ursachen-Kette (Klassennamen, SQLState) geloggt, nie mit Meldungen.
 */
@ApplicationScoped
public class ApiTokenPruefung {

    static final int CACHE_MAX = 1000;
    static final Duration DROSSEL = Duration.ofMinutes(1);
    private static final SecureRandom ZUFALL = new SecureRandom();
    private static final Logger LOG = Logger.getLogger(ApiTokenPruefung.class);

    private final ApiClientRegister register;
    private final GeheimnisHasher hasher;
    private final SchluesselEreignisProtokoll ereignisse;
    private final ApiTokenPruefGrenzen pruefGrenzen;
    private final PruefCacheSignierer cacheSignierer;
    private final UnbekannteSchluesselIdMeldung unbekannteIdMeldung;
    private final Clock uhr;
    private final HashSperre sperre;
    private final Duration cacheDauer;
    private final Map<String, CacheEintrag> pruefCache = new ConcurrentHashMap<>();
    private final Map<String, Instant> zuletztGemeldet = new ConcurrentHashMap<>();
    private volatile String attrappe;

    @Inject
    public ApiTokenPruefung(ApiClientRegister register, GeheimnisHasher hasher, HashSperre sperre,
                           ApiTokenPruefGrenzen pruefGrenzen, PruefCacheSignierer cacheSignierer,
                           @ConfigProperty(name = "archiv.webseite.pruef-cache", defaultValue = "PT5M")
                           Duration cacheDauer, SchluesselEreignisProtokoll ereignisse,
                           UnbekannteSchluesselIdMeldung unbekannteIdMeldung) {
        this(register, hasher, Clock.systemUTC(), sperre, pruefGrenzen, cacheDauer, cacheSignierer, ereignisse,
                unbekannteIdMeldung);
    }

    ApiTokenPruefung(ApiClientRegister register, GeheimnisHasher hasher, Clock uhr, HashSperre sperre,
                     PruefCacheSignierer cacheSignierer, SchluesselEreignisProtokoll ereignisse,
                     UnbekannteSchluesselIdMeldung unbekannteIdMeldung) {
        this(register, hasher, uhr, sperre, testGrenzen(uhr), Duration.ofMinutes(5), cacheSignierer, ereignisse,
                unbekannteIdMeldung);
    }

    ApiTokenPruefung(ApiClientRegister register, GeheimnisHasher hasher, Clock uhr, HashSperre sperre,
                     Duration cacheDauer, PruefCacheSignierer cacheSignierer,
                     SchluesselEreignisProtokoll ereignisse, UnbekannteSchluesselIdMeldung unbekannteIdMeldung) {
        this(register, hasher, uhr, sperre, testGrenzen(uhr), cacheDauer, cacheSignierer, ereignisse,
                unbekannteIdMeldung);
    }

    ApiTokenPruefung(ApiClientRegister register, GeheimnisHasher hasher, Clock uhr, HashSperre sperre,
                     ApiTokenPruefGrenzen pruefGrenzen, PruefCacheSignierer cacheSignierer,
                     SchluesselEreignisProtokoll ereignisse, UnbekannteSchluesselIdMeldung unbekannteIdMeldung) {
        this(register, hasher, uhr, sperre, pruefGrenzen, Duration.ofMinutes(5), cacheSignierer, ereignisse,
                unbekannteIdMeldung);
    }

    ApiTokenPruefung(ApiClientRegister register, GeheimnisHasher hasher, Clock uhr, HashSperre sperre,
                     ApiTokenPruefGrenzen pruefGrenzen, Duration cacheDauer, PruefCacheSignierer cacheSignierer,
                     SchluesselEreignisProtokoll ereignisse, UnbekannteSchluesselIdMeldung unbekannteIdMeldung) {
        this.register = register;
        this.hasher = hasher;
        this.ereignisse = ereignisse;
        this.pruefGrenzen = pruefGrenzen;
        this.cacheSignierer = cacheSignierer;
        this.unbekannteIdMeldung = unbekannteIdMeldung;
        this.uhr = uhr;
        this.sperre = sperre;
        if (cacheDauer == null || cacheDauer.isNegative() || cacheDauer.isZero()) {
            throw new IllegalArgumentException("archiv.webseite.pruef-cache muss grösser als null sein");
        }
        this.cacheDauer = cacheDauer;
    }

    /**
     * Aktiver Eintrag, wenn ID und Geheimnis passen; sonst leer (unbekannt, falsches Geheimnis, widerrufen).
     *
     * @throws FachFehler {@code UEBERLASTET}, wenn innerhalb der Wartezeit kein Platz für den Vergleich frei wird
     */
    public Optional<ApiClient> pruefen(ApiToken token) {
        return pruefen(token, Optional.empty());
    }

    public Optional<ApiClient> pruefen(ApiToken token, Optional<String> quelle) {
        return pruefen(token, quelle, true);
    }

    public Optional<ApiClient> pruefen(ApiToken token, Optional<String> quelle, boolean letzteVerwendungNachfuehren) {
        Optional<ApiClientRegister.Zugang> zugang = register.finden(token.id());
        if (zugang.isEmpty()) {
            String attrappeHash = attrappeBerechnen();
            boolean passt = pruefenMitSperre(token.geheimnis(), attrappeHash);
            if (!passt) {
                unbekannteIdMeldung.abgelehnt(quelle);
                pruefGrenzen.pruefen(quelle);
            }
            return Optional.empty();
        }
        ApiClient client = zugang.get().client();
        Instant jetzt = uhr.instant();
        boolean nutzbar = client.aktiv() && client.gueltigBis().filter(bis -> !bis.isAfter(jetzt)).isEmpty();
        boolean passt = cacheTreffer(client, token.geheimnis());
        boolean ausCache = passt;
        if (!passt) {
            String gespeicherterHash = zugang.get().hash();
            java.util.function.Supplier<Boolean> vergleichen = () -> {
                boolean stimmt = hasher.pruefen(token.geheimnis(), gespeicherterHash);
                if (stimmt && nutzbar && hasher.erneuerungNoetig(gespeicherterHash)) {
                    register.hashErsetzen(client.id(), gespeicherterHash, hasher.hashen(token.geheimnis()));
                }
                return stimmt;
            };
            passt = hasher.benoetigtSperre(gespeicherterHash)
                    ? sperre.ausfuehren(vergleichen) : vergleichen.get();
            if (!passt) {
                pruefGrenzen.pruefen(quelle);
            }
        }
        if (!passt || !nutzbar) {
            SchluesselEreignisProtokoll.Pruefgrund grund = !passt
                    ? SchluesselEreignisProtokoll.Pruefgrund.GEHEIMNIS_UNGUELTIG
                    : !client.aktiv() ? SchluesselEreignisProtokoll.Pruefgrund.WIDERRUFEN
                    : SchluesselEreignisProtokoll.Pruefgrund.ABGELAUFEN;
            ereignisse.pruefungFehlgeschlagen(client, grund, quelle);
            return Optional.empty();
        }
        // Nur nach erfolgreicher Prüfung einschreiben; der Ablauf ist absolut und wird nicht verlängert.
        if (!ausCache && client.scope().webseitenSchluessel()) {
            cacheEinschreiben(client.id(), new CacheEintrag(cacheSignierer.signieren(token.geheimnis()),
                    jetzt.plus(cacheDauer)), jetzt);
        }
        if (letzteVerwendungNachfuehren) {
            zuletztNachfuehren(client.id());
        }
        return Optional.of(client);
    }

    public void letzteVerwendungNachfuehren(String id) {
        if (ApiToken.gueltigeId(id)) {
            zuletztNachfuehren(id);
        }
    }

    /** Höchstens {@value #CACHE_MAX} Einträge: Ist der Cache voll, fliegen die abgelaufenen raus, sonst wird nicht gecacht. */
    private void cacheEinschreiben(String id, CacheEintrag eintrag, Instant jetzt) {
        if (pruefCache.size() >= CACHE_MAX && !pruefCache.containsKey(id)) {
            pruefCache.values().removeIf(e -> !e.ablauf().isAfter(jetzt));
            if (pruefCache.size() >= CACHE_MAX) {
                return;
            }
        }
        pruefCache.put(id, eintrag);
    }

    private boolean cacheTreffer(ApiClient client, String geheimnis) {
        if (!client.scope().webseitenSchluessel()) {
            return false;
        }
        CacheEintrag eintrag = pruefCache.get(client.id());
        if (eintrag == null) {
            return false;
        }
        if (!eintrag.ablauf().isAfter(uhr.instant())) {
            pruefCache.remove(client.id(), eintrag);
            return false;
        }
        return MessageDigest.isEqual(eintrag.geheimnisHmac(), cacheSignierer.signieren(geheimnis));
    }

    private void zuletztNachfuehren(String id) {
        Instant jetzt = uhr.instant();
        AtomicBoolean faellig = new AtomicBoolean();
        zuletztGemeldet.compute(id, (schluessel, letzte) -> {
            if (letzte != null && letzte.plus(DROSSEL).isAfter(jetzt)) {
                return letzte;
            }
            faellig.set(true);
            return jetzt;
        });
        if (!faellig.get()) {
            return;
        }
        try {
            register.zuletztSetzen(id, jetzt);
        } catch (RuntimeException e) {
            LOG.warnf("Letzte Verwendung des API-Tokens nicht nachgeführt: id=%s ursache=%s", id,
                    Ursachen.kette(e));
        }
    }

    /**
     * Berechnet beim Start den Hash eines zufälligen Geheimnisses, das niemand kennt.
     * Ohne Start (Unit-Tests) holt {@link #pruefen} das einmal nach.
     */
    public String attrappeBerechnen() {
        String wert = attrappe;
        if (wert == null) {
            synchronized (this) {
                wert = attrappe;
                if (wert == null) {
                    String geheimnis = ApiToken.neu(ZUFALL).geheimnis();
                    wert = sperre.ausfuehren(() -> hasher.hashen(geheimnis));
                    attrappe = wert;
                }
            }
        }
        return wert;
    }

    private record CacheEintrag(byte[] geheimnisHmac, Instant ablauf) {
    }

    private boolean pruefenMitSperre(String geheimnis, String hash) {
        return hasher.benoetigtSperre(hash)
                ? sperre.ausfuehren(() -> hasher.pruefen(geheimnis, hash))
                : hasher.pruefen(geheimnis, hash);
    }

    private static ApiTokenPruefGrenzen testGrenzen(Clock uhr) {
        return new ApiTokenPruefGrenzen(new ApiTokenPruefGrenzen.Einstellung(1_000_000, 1_000_000, 10000), uhr);
    }
}
