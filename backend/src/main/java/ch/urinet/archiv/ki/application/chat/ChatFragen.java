package ch.urinet.archiv.ki.application.chat;

import ch.urinet.archiv.gemeinsam.application.WiederholungsSchutz;
import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.gemeinsam.domain.Ursachen;
import ch.urinet.archiv.gemeinsam.domain.ZuVieleAnfragen;
import ch.urinet.archiv.ki.application.WissenschatZugang;
import ch.urinet.archiv.ki.domain.chat.ChatAntwort;
import ch.urinet.archiv.ki.domain.chat.ChatAusgabe;
import ch.urinet.archiv.ki.domain.chat.ChatDurchgang;
import ch.urinet.archiv.ki.domain.chat.ChatEreignis;
import ch.urinet.archiv.ki.domain.chat.ChatNachricht;
import ch.urinet.archiv.ki.domain.chat.ChatStatus;
import ch.urinet.archiv.ki.domain.chat.Chatmodus;
import ch.urinet.archiv.ki.domain.chat.Fragegrenze;
import ch.urinet.archiv.ki.domain.chat.VerlaufEintrag;
import ch.urinet.archiv.mandant.application.MandantEinstellungen;
import ch.urinet.archiv.mandant.application.MandantKontext;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.protokoll.domain.IpAdresse;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Sichtregel;
import jakarta.annotation.PreDestroy;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Status;
import jakarta.transaction.Synchronization;
import jakarta.transaction.Transactional;
import jakarta.transaction.TransactionSynchronizationRegistry;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/**
 * Eine Frage an den Chat (Spec 02, Aufgabe 7.3, Req 3.8, 5.4, 5.5; design.md «Vertrag Welle 7»). Kurze Transaktionen
 * statt einer über den Stream:
 * <ol>
 *   <li>{@link #annehmen}: in einer Transaktion Frage prüfen (400), Gespräch prüfen (404), Rate-Limit aus
 *       gespeicherten Fragen und inhaltsfreien Limit-Einträgen (429) und Platz in {@link ChatGrenzen} (429),
 *       dann Gespräch anlegen und die Frage ohne Inhalt zählen. Jede angenommene Frage zählt auch bei Abbruch.</li>
 *   <li>{@link #starten}: der Agent läuft auf einem eigenen Thread im {@link MandantKontext} des Anfragenden, mit
 *       Mandant, Benutzer und Sichtregel aus der Anmeldung, festgehalten in {@link ChatAnfrage}; der Thread hat keinen
 *       Request-Kontext, und {@code MandantKontext} verbietet einen Kontext in laufender Transaktion. Während der Agent
 *       auf das Modell wartet, ist keine Datenbankverbindung offen.</li>
 *   <li>danach Frage und Antwort atomar speichern, ausser wenn ein Steuerwerkzeug verwendet wurde.</li>
 * </ol>
 * Frage, Antwort, Titel und Werkzeugparameter erscheinen nie im Log, nur IDs, Zahlen und Klassennamen (Spec 01,
 * Req 16.7).
 */
@ApplicationScoped
public class ChatFragen {

    public static final int MAX_FRAGE = 2_000;
    public static final int VERLAUF = 10;
    /** Wortlaut bei Ausfall des Agenten (design.md «Error Handling»). */
    public static final String NICHT_VERFUEGBAR = "Der Chat ist im Moment nicht verfügbar. Die Suche funktioniert weiterhin.";
    /** Ende der Wiedergabe einer Antwort, die beim ersten Versuch abgebrochen wurde. */
    public static final String ABGEBROCHEN =
            "Die Antwort wurde abgebrochen. Bitte stellen Sie die Frage erneut, um eine neue Antwort zu erhalten.";
    /** {@code Retry-After}, wenn schon eine Frage des Benutzers oder die Höchstzahl der Instanz läuft. */
    static final long LAEUFT_SCHON_SEKUNDEN = 5;
    private static final String ENDPUNKT = "POST /api/v1/chat";

    private static final Logger LOG = Logger.getLogger(ChatFragen.class);

    private final ChatAgentPort agent;
    private final ChatSpeicher speicher;
    private final ChatGrenzen grenzen;
    private final MandantKontext kontext;
    private final MandantEinstellungen einstellungen;
    private final WissenschatZugang wissenschat;
    private final ChatVerlauf chatVerlauf;
    private final TransactionSynchronizationRegistry transaktionen;
    private final WiederholungsSchutz wiederholungen;
    private final int fragenJeStunde;
    private final Clock uhr = Clock.systemUTC();
    // je Frage ein Thread; die Zahl begrenzt ChatGrenzen (archiv.chat.gleichzeitig-gesamt)
    private final ExecutorService ausfuehrung = Executors.newThreadPerTaskExecutor(
            Thread.ofPlatform().name("chat-", 0).daemon().factory());

    @Inject
    public ChatFragen(ChatAgentPort agent, ChatSpeicher speicher, ChatGrenzen grenzen, MandantKontext kontext,
                      MandantEinstellungen einstellungen, WissenschatZugang wissenschat, ChatVerlauf chatVerlauf,
                      TransactionSynchronizationRegistry transaktionen, WiederholungsSchutz wiederholungen,
                      @ConfigProperty(name = "archiv.chat.fragen-je-stunde") int fragenJeStunde) {
        if (fragenJeStunde < 1) {
            throw new IllegalArgumentException("archiv.chat.fragen-je-stunde muss mindestens 1 sein");
        }
        this.agent = agent;
        this.speicher = speicher;
        this.grenzen = grenzen;
        this.kontext = kontext;
        this.einstellungen = einstellungen;
        this.wissenschat = wissenschat;
        this.chatVerlauf = chatVerlauf;
        this.transaktionen = transaktionen;
        this.wiederholungen = wiederholungen;
        this.fragenJeStunde = fragenJeStunde;
    }

    /** Ergebnis von {@link #annehmen}: neue Frage oder gespeicherter Stand eines wiederholten Versuchs. */
    public sealed interface Aufnahme {
    }

    /**
     * Angenommene Frage: Gespräch, Anfrage an den Agenten und belegter Platz (bis {@link #starten} ihn freigibt).
     * {@code wiederholungId} ist {@code null} ohne Idempotenzschlüssel. Sie ist bewusst nicht die Lauf-ID: Über diese
     * liesse sich sonst die Bewertung einer Steuerantwort länger als heute einer Person zuordnen.
     */
    public record Annahme(UUID gespraechId, UUID laufId, Instant frageZeit, ChatAnfrage anfrage, ChatGrenzen.Platz platz,
                          List<UUID> kontextDokumente, UUID wiederholungId) implements Aufnahme {
    }

    /** Gespeicherte Antwort mit der heutigen Sicht auf ihre Quellen, wie beim Öffnen des Gesprächs. */
    public record Wiederholung(UUID gespraechId, ChatNachricht antwort, Optional<ChatEreignis.Ende> tokens,
                               Set<UUID> sichtbareDokumente, boolean wissen) implements Aufnahme {
        public Wiederholung {
            sichtbareDokumente = Set.copyOf(sichtbareDokumente);
        }
    }

    /** Frage nach Trim mit 1 bis {@value #MAX_FRAGE} Zeichen, sonst 400 {@code ANFRAGE_UNGUELTIG} ohne den Wert. */
    public static String frage(String roh) {
        String text = roh == null ? "" : roh.strip();
        int laenge = text.codePointCount(0, text.length());
        if (laenge < 1 || laenge > MAX_FRAGE) {
            throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
        }
        return text;
    }

    /**
     * Nimmt die Frage an (Schritt a). Reihenfolge der Ablehnungen: 400, 404 (fremdes oder unbekanntes Gespräch, auch
     * eines anderen Benutzers desselben Mandanten), 403 (Gespräch im Modus {@code WISSEN} ohne Recht A15), 429 Budget
     * der Wissensbasis erschöpft (nur Modus {@code WISSEN}, Requirement 13.6 und 21.7), 429 Rate-Limit, 429
     * Gleichzeitigkeit. Der Modus stammt aus dem gespeicherten Gespräch, nie aus der Frage; ohne Gespräch beginnt ein
     * Gespräch im Modus {@code ARCHIV}. Der Platz wird frei, wenn die
     * Transaktion nicht festgeschrieben wird.
     * <p>
     * Mit {@code schluessel} (Spec 01, Req 17.18) ergibt derselbe Versuch nach der Prüfung von Gespräch und Recht, aber vor
     * Budget und Rate-Limit, seinen gespeicherten Stand. Anderer Inhalt oder kein gespeicherter Stand ergibt 409, eine
     * noch laufende Frage 429.
     */
    @Transactional
    public Aufnahme annehmen(Benutzer benutzer, MandantCode mandant, Optional<IpAdresse> ip, String frage,
                             Optional<UUID> gespraechId, Optional<UUID> schluessel) {
        String text = frage(frage);
        speicher.benutzerSperren(benutzer.id());
        Chatmodus modus = Chatmodus.ARCHIV;
        if (gespraechId.isPresent()) {
            modus = speicher.gespraechSperren(gespraechId.get(), benutzer.id())
                    .orElseThrow(() -> new FachFehler(Fehlercode.NICHT_GEFUNDEN));
        }
        boolean wissen = wissenschat.freigeschaltet(mandant);
        if (modus == Chatmodus.WISSEN) {
            if (!wissen) {
                // Spec 04, Req 22.6: Gespräch im Modus WISSEN nicht fortsetzen, vor Recht und Budget
                throw new FachFehler(Fehlercode.WISSEN_NICHT_FREIGESCHALTET);
            }
            wissenschat.rechtPruefen(benutzer);
        }
        UUID wiederholungId = null;
        if (schluessel.isPresent()) {
            WiederholungsSchutz.Reservierung reservierung = wiederholungen.starten(benutzer.id(), ENDPUNKT,
                    schluessel.get(), inhalt(text, gespraechId), UUID.randomUUID());
            if (!reservierung.neu()) {
                return wiederholung(benutzer, mandant, reservierung.ergebnisId(), wissen);
            }
            wiederholungId = reservierung.ergebnisId();
        }
        if (modus == Chatmodus.WISSEN) {
            wissenschat.budgetPruefen();
        }
        Instant jetzt = uhr.instant();
        Optional<Instant> grenze = speicher.grenzFrage(benutzer.id(), jetzt.minus(Fragegrenze.FENSTER), fragenJeStunde);
        if (grenze.isPresent()) {
            throw new ZuVieleAnfragen(ZuVieleAnfragen.Grund.STUNDENLIMIT, Fragegrenze.wartezeitSekunden(grenze.get(), jetzt));
        }
        ChatGrenzen.Platz platz = grenzen.belegen(mandant, benutzer.id())
                .orElseThrow(() -> new ZuVieleAnfragen(ZuVieleAnfragen.Grund.LAEUFT, LAEUFT_SCHON_SEKUNDEN));
        transaktionen.registerInterposedSynchronization(new Synchronization() {
            @Override
            public void beforeCompletion() {
            }

            @Override
            public void afterCompletion(int status) {
                if (status != Status.STATUS_COMMITTED) {
                    platz.freigeben();
                }
            }
        });
        UUID id = gespraechId.orElseGet(UUID::randomUUID);
        if (gespraechId.isEmpty()) {
            speicher.gespraechAnlegen(id, benutzer.id(), ChatGespraecheAnlegen.TITEL_NEU, modus, jetzt);
        }
        // Spec 04, Req 22.7: ohne Freischaltung gehen Antworten aus Wissenswerkzeugen nicht erneut an das Modell
        ChatVerlauf.ModellVerlauf modellVerlauf = chatVerlauf.fuerModell(benutzer, id, VERLAUF, wissen);
        UUID laufId = UUID.randomUUID();
        speicher.frageRegistrieren(laufId, id, benutzer.id(), jetzt);
        ChatAnfrage anfrage = new ChatAnfrage(mandant, benutzer, Sichtregel.fuer(benutzer), ip,
                einstellungen.lesen(mandant).name(), text, modellVerlauf.verlauf(),
                modellVerlauf.geseheneDokumente(), modellVerlauf.nummerierteTreffer(), modus);
        return new Annahme(id, laufId, jetzt, anfrage, platz, modellVerlauf.kontextDokumente(), wiederholungId);
    }

    /** Alles, was die Antwort bestimmt: Gespräch und bereinigte Frage. */
    private static byte[] inhalt(String frage, Optional<UUID> gespraechId) {
        return (gespraechId.map(UUID::toString).orElse("") + "\n" + frage).getBytes(StandardCharsets.UTF_8);
    }

    private Wiederholung wiederholung(Benutzer benutzer, MandantCode mandant, UUID wiederholungId, boolean wissen) {
        Optional<WiederholteAntwort> gespeichert = speicher.wiederholteAntwort(wiederholungId, benutzer.id());
        if (gespeichert.isEmpty()) {
            ChatGrenzen.Platz platz = grenzen.belegen(mandant, benutzer.id())
                    .orElseThrow(() -> new ZuVieleAnfragen(ZuVieleAnfragen.Grund.LAEUFT, LAEUFT_SCHON_SEKUNDEN));
            try {
                // Mit eigenem Platz läuft die erste Frage nicht mehr; sie kann seit dem ersten Lesen gespeichert haben
                gespeichert = speicher.wiederholteAntwort(wiederholungId, benutzer.id());
            } finally {
                platz.freigeben();
            }
        }
        WiederholteAntwort fund = gespeichert.orElseThrow(() -> new FachFehler(Fehlercode.STATUS_KONFLIKT));
        ChatVerlauf.SichtbarerVerlauf verlauf = chatVerlauf.gespraech(benutzer, fund.gespraechId());
        ChatNachricht antwort = verlauf.gespraech().nachrichten().stream()
                .filter(n -> n.id() == fund.nachrichtId()).findFirst()
                .orElseThrow(() -> new FachFehler(Fehlercode.STATUS_KONFLIKT));
        return new Wiederholung(fund.gespraechId(), antwort, fund.tokens(), verlauf.sichtbareDokumente(), wissen);
    }

    /**
     * Startet den Durchgang auf einem eigenen Thread und gibt die Ausgaben in Reihenfolge an {@code strom} (Schritte b
     * und c); nach {@link ChatAusgabe.Fertig} oder {@link ChatAusgabe.Fehler} kommt nichts mehr. Nicht in einer
     * laufenden Transaktion aufrufen; gibt den Platz der Annahme in jedem Fall frei.
     */
    public void starten(Annahme annahme, Consumer<ChatAusgabe> strom, ChatAbbruch abbruch) {
        Consumer<ChatAusgabe> einmalig = einmalig(strom);
        UUID id = annahme.gespraechId();
        try {
            ausfuehrung.execute(() -> {
                try {
                    kontext.mit(annahme.anfrage().mandant(), () -> durchgang(annahme, einmalig, abbruch));
                } catch (RuntimeException e) {
                    LOG.errorf("Chat-Durchgang für Gespräch %s gescheitert, ursache=%s", id, Ursachen.kette(e));
                    einmalig.accept(new ChatAusgabe.Fehler(NICHT_VERFUEGBAR, id));
                } finally {
                    annahme.platz().freigeben();
                }
            });
        } catch (RejectedExecutionException e) {
            annahme.platz().freigeben();
            LOG.errorf("Chat-Durchgang für Gespräch %s nicht gestartet, ursache=%s", id, Ursachen.kette(e));
            einmalig.accept(new ChatAusgabe.Fehler(NICHT_VERFUEGBAR, id));
        }
    }

    private void durchgang(Annahme annahme, Consumer<ChatAusgabe> strom, ChatAbbruch abbruch) {
        UUID id = annahme.gespraechId();
        ChatDurchgang durchgang = new ChatDurchgang();
        AtomicBoolean steuer = new AtomicBoolean();
        AtomicBoolean steuerVorgemerkt = new AtomicBoolean();
        try {
            agent.beantworten(annahme.anfrage(), ereignis -> {
                boolean steuerEreignis = ereignis instanceof ChatEreignis.WerkzeugStart start
                        && WerkzeugAuswahl.STEUER_UEBERSICHT.equals(start.name())
                        || ereignis instanceof ChatEreignis.WerkzeugErgebnis ergebnis
                        && WerkzeugAuswahl.STEUER_UEBERSICHT.equals(ergebnis.name());
                if (steuerEreignis) {
                    synchronized (steuer) {
                        steuer.set(true);
                        if (!steuerVorgemerkt.get()) {
                            kontext.mit(annahme.anfrage().mandant(),
                                    () -> speicher.steuerwerkzeugVormerken(id, annahme.laufId()));
                            steuerVorgemerkt.set(true);
                            if (ereignis instanceof ChatEreignis.WerkzeugErgebnis && !abbruch.gesetzt()) {
                                // Bei überschrittener Rundengrenze gibt es keinen Werkzeugstart.
                                strom.accept(new ChatAusgabe.Werkzeug(WerkzeugAuswahl.STEUER_UEBERSICHT));
                            }
                        }
                    }
                }
                // nach dem Abbruch zählt nichts mehr, auch kein Ende
                if (!abbruch.gesetzt()) {
                    durchgang.aufnehmen(Objects.requireNonNull(ereignis, "ereignis"), e -> weitergeben(e, strom));
                }
            }, abbruch);
        } catch (RuntimeException e) {
            durchgang.ausfallen(e.getClass().getSimpleName());
            LOG.warnf("Chat-Agent für Gespräch %s mit Ausnahme beendet, ursache=%s", id, Ursachen.kette(e));
        }
        ChatAntwort antwort = durchgang.antwort(abbruch.gesetzt()).mitExportdaten(
                durchgang.zeitBisErstemTextMs(), agent.modellkennung().orElse(null),
                agent.systempromptVersion(annahme.anfrage().modus()).orElse(null))
                .mitKontextDokumente(annahme.kontextDokumente());
        if (antwort.status() == ChatStatus.FEHLER) {
            LOG.warnf("Chat-Agent für Gespräch %s ausgefallen, grund=%s", id, durchgang.ausfallgrund().orElse("-"));
        }
        Long nachrichtId = null;
        try {
            if (!steuer.get()) {
                nachrichtId = speicher.durchgangSpeichern(annahme.laufId(), id, annahme.anfrage().frage(),
                        annahme.frageZeit(), antwort, uhr.instant(), annahme.wiederholungId());
            } else if (annahme.wiederholungId() != null) {
                // auch die Prüfsumme einer Steuerfrage bleibt nicht gespeichert
                wiederholungen.inhaltVerwerfen(annahme.wiederholungId());
            }
        } catch (RuntimeException e) {
            LOG.errorf("Antwort für Gespräch %s nicht gespeichert, ursache=%s", id, Ursachen.kette(e));
            annahme.platz().freigeben();
            strom.accept(new ChatAusgabe.Fehler(NICHT_VERFUEGBAR, id));
            return;
        }
        // die Frage läuft nicht mehr, sobald die Antwort gespeichert ist: eine Folgefrage nach «fertig» ist erlaubt
        annahme.platz().freigeben();
        // gespeichert ist gespeichert: Ausnahmen beim Senden ändern den Status nicht und lösen kein «fehler» mehr aus
        try {
            switch (antwort.status()) {
                case OK -> {
                    strom.accept(new ChatAusgabe.Quellen(antwort.quellen()));
                    if (nachrichtId == null) {
                        strom.accept(new ChatAusgabe.FertigOhneNachricht(id, annahme.laufId(),
                                antwort.tokens().orElseThrow()));
                    } else {
                        strom.accept(new ChatAusgabe.Fertig(id, nachrichtId, antwort.tokens().orElseThrow()));
                    }
                }
                case FEHLER -> strom.accept(new ChatAusgabe.Fehler(NICHT_VERFUEGBAR, id));
                case ABGEBROCHEN -> LOG.infof("Chat-Gespräch %s: Frage vom Client abgebrochen", id);
            }
        } catch (RuntimeException e) {
            LOG.warnf("Chat-Gespräch %s: Ausgabe nach dem Speichern gescheitert, ursache=%s", id, Ursachen.kette(e));
        }
    }

    private static void weitergeben(ChatEreignis ereignis, Consumer<ChatAusgabe> strom) {
        switch (ereignis) {
            case ChatEreignis.WerkzeugStart start -> strom.accept(new ChatAusgabe.Werkzeug(start.name()));
            case ChatEreignis.Text teil -> strom.accept(new ChatAusgabe.Text(teil.delta()));
            default -> {
                // nur Werkzeugstart und Text gehen sofort an den Client
            }
        }
    }

    /** Lässt nach der letzten Ausgabe nichts mehr durch; Aufrufe nacheinander. */
    private static Consumer<ChatAusgabe> einmalig(Consumer<ChatAusgabe> ziel) {
        return new Consumer<>() {
            private boolean beendet;

            @Override
            public synchronized void accept(ChatAusgabe ausgabe) {
                if (!beendet) {
                    beendet = ausgabe.letzte();
                    ziel.accept(ausgabe);
                }
            }
        };
    }

    @PreDestroy
    void beenden() {
        ausfuehrung.shutdownNow();
    }
}
