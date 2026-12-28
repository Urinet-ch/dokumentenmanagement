package ch.urinet.archiv.ki.application.oeffentlich;

import ch.urinet.archiv.gemeinsam.domain.ZuVieleAnfragen;
import ch.urinet.archiv.integration.domain.webseite.Lesezugriff;
import ch.urinet.archiv.mandant.domain.MandantCode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Grenzen des öffentlichen Chatbots im Speicher dieser Instanz (Spec 03, Req 6.4, 15.1; design.md «Grenzen»; die Zähler
 * beginnen nach einem Neustart neu, mehrere Instanzen sind nicht vorgesehen):
 * <ul>
 *   <li>je Client (der von der Webseite übermittelte Hash, ohne Hash alle Besucher ohne Hash der Webseite zusammen)
 *       höchstens {@code archiv.webseite.chat.fragen-je-stunde} (20) Fragen in 60 Minuten,</li>
 *   <li>je Webseite höchstens {@code archiv.webseite.chat.fragen-je-stunde-schluessel} Fragen in 60 Minuten: Wer den Hash
 *       bei jeder Frage wechselt, umgeht sonst die Grenze je Client,</li>
 *   <li>gleichzeitig laufende Fragen: {@code …gleichzeitig-je-client}, {@code …gleichzeitig-je-mandant} und
 *       {@code …gleichzeitig-gesamt} (eigene Zahl, damit der öffentliche Chat den internen nie verdrängt).</li>
 * </ul>
 * Ein mit {@code LAEUFT} abgelehnter Versuch zählt im Stundenfenster des Clients (nicht der Webseite), damit Wiederholen
 * nicht unbegrenzt gratis ist; Ablehnungen wegen Stundenlimit und Budget zählen nicht. Ein Fenster hält nie mehr Einträge
 * als seine Grenze. Der Hash steht nur hier im Speicher.
 */
@ApplicationScoped
public class OeffentlicheGrenzen {

    static final Duration FENSTER = Duration.ofHours(1);
    /** {@code Retry-After}, wenn kein Platz frei ist (Client, Mandant oder Instanz). */
    static final long LAEUFT_SEKUNDEN = 5;
    private static final int AUFRAEUMEN_AB = 10_000;

    private final int jeClientProStunde;
    private final int jeSchluesselProStunde;
    private final int gleichzeitigJeClient;
    private final int gleichzeitigJeMandant;
    private final int gleichzeitigGesamt;
    private final Clock uhr;
    private final int fensterMax;
    private final Map<String, ArrayDeque<Instant>> fenster = new HashMap<>();
    private final Map<String, Integer> laufend = new HashMap<>();
    private final Map<MandantCode, Integer> laufendJeMandant = new HashMap<>();
    private Set<MandantCode> gesichert = Set.of();
    private int jeMandantWirksam;
    private Lage lage = Lage.VOLL;
    private int belegt;

    @Inject
    public OeffentlicheGrenzen(
            @ConfigProperty(name = "archiv.webseite.chat.fragen-je-stunde") int jeClientProStunde,
            @ConfigProperty(name = "archiv.webseite.chat.fragen-je-stunde-schluessel") int jeSchluesselProStunde,
            @ConfigProperty(name = "archiv.webseite.chat.gleichzeitig-je-client") int gleichzeitigJeClient,
            @ConfigProperty(name = "archiv.webseite.chat.gleichzeitig-je-mandant") int gleichzeitigJeMandant,
            @ConfigProperty(name = "archiv.webseite.chat.gleichzeitig-gesamt") int gleichzeitigGesamt) {
        this(jeClientProStunde, jeSchluesselProStunde, gleichzeitigJeClient, gleichzeitigJeMandant, gleichzeitigGesamt,
                Clock.systemUTC(), AUFRAEUMEN_AB);
    }

    OeffentlicheGrenzen(int jeClientProStunde, int jeSchluesselProStunde, int gleichzeitigJeClient,
                        int gleichzeitigJeMandant, int gleichzeitigGesamt, Clock uhr, int fensterMax) {
        if (jeClientProStunde < 1 || jeSchluesselProStunde < 1 || gleichzeitigJeClient < 1 || gleichzeitigJeMandant < 1
                || gleichzeitigGesamt < 1) {
            throw new IllegalArgumentException("archiv.webseite.chat.* (Grenzen) muss mindestens 1 sein");
        }
        if (gleichzeitigJeMandant > 1 && gleichzeitigJeClient >= gleichzeitigJeMandant) {
            throw new IllegalArgumentException("archiv.webseite.chat.gleichzeitig-je-client muss kleiner sein als "
                    + "archiv.webseite.chat.gleichzeitig-je-mandant");
        }
        if (gleichzeitigJeMandant > gleichzeitigGesamt) {
            throw new IllegalArgumentException("archiv.webseite.chat.gleichzeitig-je-mandant darf nicht grösser sein als "
                    + "archiv.webseite.chat.gleichzeitig-gesamt");
        }
        this.jeClientProStunde = jeClientProStunde;
        this.jeSchluesselProStunde = jeSchluesselProStunde;
        this.gleichzeitigJeClient = gleichzeitigJeClient;
        this.gleichzeitigJeMandant = gleichzeitigJeMandant;
        this.gleichzeitigGesamt = gleichzeitigGesamt;
        this.jeMandantWirksam = gleichzeitigJeMandant;
        this.uhr = uhr;
        this.fensterMax = fensterMax;
    }

    /** Lage der Plätze je Mandant; {@link #ordinal()} ist der Wert der Kennzahl (0, 1, 2). */
    public enum Lage {
        /** Jeder Mandant hat die eingestellte Zahl. */
        VOLL,
        /** Die Zahl je Mandant ist gekürzt, die Summe liegt unter der Gesamtgrenze. */
        GEKUERZT,
        /** Auch ein Platz je Mandant erreicht die Gesamtgrenze: Mandanten können einander verdrängen. */
        ZU_VIELE_MANDANTEN
    }

    /**
     * Teilt die Plätze auf diese Mandanten auf (SR-B1-Z7): Je Mandant gilt die eingestellte Zahl, höchstens aber so viel,
     * dass die Summe unter der Gesamtgrenze bleibt, und immer mindestens ein Platz. Läuft beim Start und danach im Takt;
     * ein Mandant, der dazwischen dazukommt, teilt sich mit anderen neuen den Rest über dieser Summe. Laufende Fragen
     * enden regulär, auch wenn die Zahl sinkt.
     */
    public synchronized Lage aufteilen(Set<MandantCode> mandanten) {
        gesichert = Set.copyOf(mandanten);
        jeMandantWirksam = gesichert.isEmpty() ? gleichzeitigJeMandant
                : Math.max(1, Math.min(gleichzeitigJeMandant, (gleichzeitigGesamt - 1) / gesichert.size()));
        if (gesichert.size() >= gleichzeitigGesamt) {
            lage = Lage.ZU_VIELE_MANDANTEN;
        } else {
            lage = jeMandantWirksam < gleichzeitigJeMandant ? Lage.GEKUERZT : Lage.VOLL;
        }
        return lage;
    }

    public synchronized Lage lage() {
        return lage;
    }

    /** Belegter Platz; genau eine der Methoden gibt ihn genau einmal frei, jeder weitere Aufruf bleibt ohne Wirkung. */
    public final class Platz {

        private final MandantCode mandant;
        private final String client;
        private final String schluessel;
        private final Instant angenommen;
        private final AtomicBoolean frei = new AtomicBoolean();

        private Platz(MandantCode mandant, String client, String schluessel, Instant angenommen) {
            this.mandant = mandant;
            this.client = client;
            this.schluessel = schluessel;
            this.angenommen = angenommen;
        }

        public void freigeben() {
            freigebenNach(() -> { });
        }

        /** Führt {@code vorher} (Freigabe der Budget-Reservierung) und die Freigabe des Platzes zusammen genau einmal aus. */
        public void freigebenNach(Runnable vorher) {
            if (frei.compareAndSet(false, true)) {
                try {
                    vorher.run();
                } finally {
                    zurueckgeben(mandant, client);
                }
            }
        }

        /** Gibt den Platz frei und nimmt die Frage aus den Stundenfenstern: eine so abgelehnte Frage zählt nicht. */
        public void verwerfen() {
            if (frei.compareAndSet(false, true)) {
                zurueckziehen(this, true);
            }
        }

        /** Wie {@link #verwerfen()}, aber der Versuch zählt im Fenster des Clients ({@code LAEUFT} aus der Reservierung). */
        public void verwerfenGezaehlt() {
            if (frei.compareAndSet(false, true)) {
                zurueckziehen(this, false);
            }
        }
    }

    /**
     * Nimmt eine Frage an: 429 {@code ZU_VIELE_ANFRAGEN} mit {@code grund} {@code STUNDENLIMIT} (je Client oder je Webseite)
     * bzw. {@code LAEUFT} (kein Platz für Client, Mandant oder Instanz frei) und {@code Retry-After}.
     */
    public synchronized Platz annehmen(MandantCode mandant, Lesezugriff zugriff) {
        Instant jetzt = uhr.instant();
        String schluessel = mandant.wert() + "\n" + zugriff.webseite();
        String client = schluessel + "\n" + zugriff.clientHash().orElse("-");
        if (fenster.size() > fensterMax) {
            aufraeumen(jetzt);
        }
        long wartezeit = Math.max(warten("c\n" + client, jeClientProStunde, jetzt),
                warten("w\n" + schluessel, jeSchluesselProStunde, jetzt));
        if (wartezeit > 0) {
            throw new ZuVieleAnfragen(ZuVieleAnfragen.Grund.STUNDENLIMIT, wartezeit);
        }
        if (!platzFrei(mandant, client)) {
            // ein neues Fenster nur, solange die Zahl der Fenster begrenzt bleibt; die Ablehnung gilt in jedem Fall
            if (fenster.containsKey("c\n" + client) || fenster.size() <= fensterMax) {
                zaehlen("c\n" + client, jetzt);
            }
            throw new ZuVieleAnfragen(ZuVieleAnfragen.Grund.LAEUFT, LAEUFT_SEKUNDEN);
        }
        zaehlen("c\n" + client, jetzt);
        zaehlen("w\n" + schluessel, jetzt);
        laufend.merge(client, 1, Integer::sum);
        laufendJeMandant.merge(mandant, 1, Integer::sum);
        belegt++;
        return new Platz(mandant, client, schluessel, jetzt);
    }

    /** Zahl der belegten Plätze (für Tests und Kennzahlen). */
    public synchronized int belegt() {
        return belegt;
    }

    /** Zahl der Einträge in den Stundenfenstern (für Tests). */
    synchronized int fensterEintraege() {
        return fenster.values().stream().mapToInt(ArrayDeque::size).sum();
    }

    private boolean platzFrei(MandantCode mandant, String client) {
        if (laufend.getOrDefault(client, 0) >= gleichzeitigJeClient
                || laufendJeMandant.getOrDefault(mandant, 0) >= jeMandantWirksam || belegt >= gleichzeitigGesamt) {
            return false;
        }
        if (gesichert.contains(mandant) || lage == Lage.ZU_VIELE_MANDANTEN) {
            return true;
        }
        int ungesichertBelegt = laufendJeMandant.entrySet().stream().filter(e -> !gesichert.contains(e.getKey()))
                .mapToInt(Map.Entry::getValue).sum();
        return ungesichertBelegt < gleichzeitigGesamt - gesichert.size() * jeMandantWirksam;
    }

    private void zaehlen(String name, Instant jetzt) {
        fenster.computeIfAbsent(name, k -> new ArrayDeque<>()).addLast(jetzt);
    }

    /** Entfernt abgelaufene Einträge des Fensters; gibt die Wartezeit in Sekunden zurück, 0 wenn Platz ist. */
    private long warten(String name, int grenze, Instant jetzt) {
        ArrayDeque<Instant> zeiten = fenster.get(name);
        if (zeiten == null) {
            return 0;
        }
        Instant start = jetzt.minus(FENSTER);
        while (!zeiten.isEmpty() && !zeiten.peekFirst().isAfter(start)) {
            zeiten.removeFirst();
        }
        if (zeiten.isEmpty()) {
            fenster.remove(name);
            return 0;
        }
        if (zeiten.size() < grenze) {
            return 0;
        }
        long sekunden = Duration.between(jetzt, zeiten.peekFirst().plus(FENSTER)).toSeconds() + 1;
        return Math.max(1, sekunden);
    }

    private void aufraeumen(Instant jetzt) {
        Instant start = jetzt.minus(FENSTER);
        fenster.values().removeIf(z -> z.isEmpty() || !z.peekLast().isAfter(start));
    }

    private synchronized void zurueckziehen(Platz platz, boolean auchClient) {
        zurueckgeben(platz.mandant, platz.client);
        entfernen("w\n" + platz.schluessel, platz.angenommen);
        if (auchClient) {
            entfernen("c\n" + platz.client, platz.angenommen);
        }
    }

    private void entfernen(String name, Instant angenommen) {
        ArrayDeque<Instant> zeiten = fenster.get(name);
        if (zeiten != null) {
            zeiten.removeLastOccurrence(angenommen);
            if (zeiten.isEmpty()) {
                fenster.remove(name);
            }
        }
    }

    private synchronized void zurueckgeben(MandantCode mandant, String client) {
        laufend.computeIfPresent(client, (k, n) -> n > 1 ? n - 1 : null);
        laufendJeMandant.computeIfPresent(mandant, (k, n) -> n > 1 ? n - 1 : null);
        belegt--;
    }
}
