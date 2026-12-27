package ch.urinet.archiv.sicherheit.application;

import ch.urinet.archiv.ablage.domain.DateiStrom;
import ch.urinet.archiv.gemeinsam.domain.ZuVieleAnfragen;
import ch.urinet.archiv.integration.application.webseite.DateiPlaetze;
import ch.urinet.archiv.integration.application.webseite.StreamLauf;
import ch.urinet.archiv.integration.application.webseite.StreamWaechter;
import ch.urinet.archiv.integration.application.webseite.WebseitenGrenzen;
import ch.urinet.archiv.integration.application.webseite.WebseitenGrenzenKennzahl;
import ch.urinet.archiv.integration.domain.webseite.Grenzklasse;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Status;
import jakarta.transaction.Synchronization;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.time.Clock;
import java.time.Duration;
import java.util.Objects;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Grenzen je Lese-Token (Spec 15, Req 7.1, 7.2, OD-12): dieselben Bausteine und Startwerte wie die Lese-Schlüssel der
 * Webseiten-Schnittstelle (Spec 03, design.md «Grenzen» und «Dateiauslieferung und Stream»), aber eine eigene Instanz
 * mit eigenen Zählern und eigenen Konfigurationsschlüsseln {@code archiv.api-token.lesen.*}, damit eine spätere
 * Anpassung die Webseiten nicht berührt und eine Webseite kein Lese-Token verdrängt (und umgekehrt).
 * <ul>
 *   <li>Anfragen: jeder Aufruf eines Lese-Endpunkts nimmt eine Marke aus dem Bucket «Anfragen» des Tokens; die Suche
 *       ({@link ErlaubtLesen#suche()}, Volltext und hybrid) zusätzlich eine aus dem strengeren Bucket «Suche». Gezählt
 *       wird je Principal {@code token:<id>}; Ablehnung mit 429 {@code ZU_VIELE_ANFRAGEN}, {@code Retry-After} und
 *       {@code grund} {@code ANFRAGEN} bzw. {@code SUCHE} ({@link WebseitenGrenzen}).</li>
 *   <li>Streams: höchstens {@code streams-je-token} gleichzeitig je Token und {@code streams-gesamt} für alle
 *       Lese-Tokens dieser Instanz, ohne Warten (429 {@code grund=LAEUFT}, {@code Retry-After: 5}); die Datei geht in
 *       Blöcken von 64 KiB ({@link StreamLauf}, ADR-010), Leerlauf und Gesamtdauer geben einen hängenden Platz frei.</li>
 * </ul>
 * Die Zähler liegen im Speicher der Instanz (eine Instanz, wie bei den Webseiten); nach einem Neustart sind alle
 * Buckets voll.
 */
@ApplicationScoped
public class LeseTokenGrenzen {

    private static final Duration MAX_STREAM_DAUER = Duration.ofMinutes(60);

    private final WebseitenGrenzen anfragen;
    private final DateiPlaetze plaetze;
    private final StreamWaechter waechter;
    private final Duration leerlauf;
    private final Duration zeitlimit;
    private final LeseTokenGrenzenKennzahl kennzahl;

    /** Werte der Grenzen; Spitzen mindestens 1, Raten über 0, Plätze mindestens 1. */
    public record Einstellung(double anfragenJeSekunde, double anfragenSpitze, double sucheJeSekunde,
                              double sucheSpitze, int maxTokens, int streamsJeToken, int streamsGesamt,
                              Duration streamLeerlauf, Duration streamZeitlimit) {
    }

    @Inject
    public LeseTokenGrenzen(
            @ConfigProperty(name = "archiv.api-token.lesen.anfragen-je-sekunde") double anfragenJeSekunde,
            @ConfigProperty(name = "archiv.api-token.lesen.anfragen-spitze") double anfragenSpitze,
            @ConfigProperty(name = "archiv.api-token.lesen.suche-je-sekunde") double sucheJeSekunde,
            @ConfigProperty(name = "archiv.api-token.lesen.suche-spitze") double sucheSpitze,
            @ConfigProperty(name = "archiv.api-token.lesen.max-tokens") int maxTokens,
            @ConfigProperty(name = "archiv.api-token.lesen.streams-je-token") int streamsJeToken,
            @ConfigProperty(name = "archiv.api-token.lesen.streams-gesamt") int streamsGesamt,
            @ConfigProperty(name = "archiv.api-token.lesen.stream-leerlauf") Duration streamLeerlauf,
            @ConfigProperty(name = "archiv.api-token.lesen.stream-zeitlimit") Duration streamZeitlimit,
            LeseTokenGrenzenKennzahl kennzahl, StreamWaechter waechter) {
        this(new Einstellung(anfragenJeSekunde, anfragenSpitze, sucheJeSekunde, sucheSpitze, maxTokens,
                streamsJeToken, streamsGesamt, streamLeerlauf, streamZeitlimit), Clock.systemUTC(), kennzahl, waechter);
    }

    public LeseTokenGrenzen(Einstellung e, Clock uhr, LeseTokenGrenzenKennzahl kennzahl, StreamWaechter waechter) {
        Objects.requireNonNull(kennzahl, "kennzahl");
        if (e.streamLeerlauf().isZero() || e.streamLeerlauf().isNegative() || e.streamZeitlimit().isZero()
                || e.streamZeitlimit().isNegative()) {
            throw new IllegalArgumentException("archiv.api-token.lesen.stream-* müssen positiv sein");
        }
        if (e.streamZeitlimit().compareTo(MAX_STREAM_DAUER) > 0) {
            throw new IllegalArgumentException("archiv.api-token.lesen.stream-zeitlimit darf höchstens 60 Minuten betragen");
        }
        try {
            // Erfassung, Uploads und Prüfdatei gibt es für Lese-Tokens nicht; die Werte sind nur gültige Platzhalter
            this.anfragen = new WebseitenGrenzen(new WebseitenGrenzen.Einstellung(e.anfragenJeSekunde(),
                    e.anfragenSpitze(), e.sucheJeSekunde(), e.sucheSpitze(), e.anfragenJeSekunde(), e.anfragenSpitze(),
                    1, 1, 1, e.maxTokens()), uhr, new WebseitenGrenzenKennzahl() {
                        @Override
                        public void abgelehnt(ZuVieleAnfragen.Grund grund) {
                            kennzahl.abgelehnt(grund);
                        }

                        @Override
                        public void ausgefallen() {
                            kennzahl.ausgefallen();
                        }
                    });
            this.plaetze = new DateiPlaetze(e.streamsGesamt(), e.streamsJeToken());
        } catch (IllegalArgumentException ungueltig) {
            throw new IllegalArgumentException("archiv.api-token.lesen.* ungültig: Spitzen und Plätze mindestens 1, "
                    + "Raten über 0");
        }
        this.waechter = waechter;
        this.leerlauf = e.streamLeerlauf();
        this.zeitlimit = e.streamZeitlimit();
        this.kennzahl = kennzahl;
    }

    /**
     * Nimmt eine Anfrage des Tokens an oder wirft 429 {@code ZU_VIELE_ANFRAGEN}; eine abgelehnte Anfrage kostet keine
     * Marke. Ein Fehler der Prüfung selbst lässt die Anfrage durch (wie bei den Webseiten; die Anmeldung davor bleibt
     * fail closed).
     */
    public void pruefen(String token, boolean suche) {
        anfragen.pruefen(token, suche ? Grenzklasse.SUCHE : Grenzklasse.LESEN);
    }

    /**
     * Reserviert einen Stream-Platz des Tokens, öffnet erst dann die Datei und gibt einen {@link StreamLauf} zurück, der
     * Datei und Platz nach dem Senden, beim Abbruch des Clients oder nach einem Zeitlimit freigibt. Ohne freien Platz
     * kommt sofort 429 {@code grund=LAEUFT} mit {@code Retry-After: 5}, bevor die Datei geöffnet ist; scheitert das
     * Öffnen, ist der Platz wieder frei.
     *
     * @param oeffnen              öffnet die Datei (Sichtprüfung und Speicher), erst nach der Reservierung
     * @param strom                 der geöffnete Datenstrom des Ergebnisses von {@code oeffnen}
     * @param verbindungSchliessen verwirft die Verbindung zum Client, wenn ein Zeitlimit abläuft
     */
    public <T> Gestartet<T> streamen(String token, Supplier<T> oeffnen, Function<T, DateiStrom> strom,
                                     Runnable verbindungSchliessen) {
        DateiPlaetze.Platz platz;
        try {
            platz = plaetze.reservieren(token);
        } catch (ZuVieleAnfragen e) {
            kennzahl.abgelehnt(e.grund());
            throw e;
        }
        boolean uebergeben = false;
        try {
            T geoeffnet = oeffnen.get();
            DateiStrom datei = strom.apply(geoeffnet);
            try {
                StreamLauf lauf = new StreamLauf(datei, platz, leerlauf, zeitlimit, waechter.zeitgeber(),
                        verbindungSchliessen);
                uebergeben = true;
                return new Gestartet<>(geoeffnet, lauf);
            } catch (RuntimeException e) {
                datei.abbrechen();
                throw e;
            }
        } finally {
            if (!uebergeben) {
                platz.close();
            }
        }
    }

    /**
     * Synchronisation für die Transaktion mit dem Protokolleintrag {@code HERUNTERLADEN}: Wird sie nicht festgeschrieben
     * (Protokollausfall, 500), beginnt das Senden nie; dann gibt sie Platz und Speicherverbindung sofort frei, statt
     * auf den Leerlauf zu warten.
     */
    public static Synchronization freigabeOhneCommit(StreamLauf lauf) {
        Objects.requireNonNull(lauf, "lauf");
        return new Synchronization() {
            @Override
            public void beforeCompletion() {
                // nichts vor dem Commit
            }

            @Override
            public void afterCompletion(int status) {
                if (status != Status.STATUS_COMMITTED) {
                    lauf.abbrechen();
                }
            }
        };
    }

    /** Ein gestarteter Stream: das Ergebnis des Öffnens (z. B. für den Dateinamen) und der laufende Stream. */
    public record Gestartet<T>(T geoeffnet, StreamLauf lauf) {
    }

    /** Belegte Stream-Plätze aller Lese-Tokens (Tests und Betrieb). */
    public int belegteStreams() {
        return plaetze.belegt();
    }

    /** Belegte Stream-Plätze eines Tokens. */
    public int belegteStreams(String token) {
        return plaetze.belegt(token);
    }
}
