package ch.urinet.archiv.ki.adapter.out.langchain4j;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import ch.urinet.archiv.ki.application.chat.ChatAbbruch;
import ch.urinet.archiv.ki.application.chat.ChatAnfrage;
import ch.urinet.archiv.ki.domain.chat.ChatEreignis;
import ch.urinet.archiv.ki.domain.chat.ChatRolle;
import ch.urinet.archiv.ki.domain.chat.VerlaufEintrag;
import ch.urinet.archiv.mandant.domain.MandantCode;
import dev.langchain4j.agent.tool.ToolExecutionRequest;
import dev.langchain4j.agent.tool.ToolSpecification;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.TextContent;
import dev.langchain4j.data.message.ToolExecutionResultMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.internal.JsonSchemaElementUtils;
import dev.langchain4j.memory.ChatMemory;
import dev.langchain4j.memory.chat.MessageWindowChatMemory;
import dev.langchain4j.model.chat.response.StreamingHandle;
import dev.langchain4j.model.chat.request.ChatRequest;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * Stand eines Durchgangs des Chat-Agenten (eine Frage): Anfrage, Ausgabe, Abbruch, Runden und Tokens. Callbacks des
 * Streamings und Werkzeugaufrufe laufen auf fremden Threads; alles, was an {@code ausgabe} geht, läuft darum unter einer
 * Sperre und nur bis zum ersten Ende ({@link #ende()}, {@link #ausfall}, Abbruch): Ereignisse danach zählen nicht
 * (Port-Vertrag). Der Gesprächsspeicher des Durchgangs enthält den Verlauf der letzten Fragen und Antworten und danach
 * die Nachrichten dieses Durchgangs, auch Werkzeugaufrufe und -ergebnisse; spätere Fragen erhalten sie nicht
 * (design.md «Chat-Agent», Gesprächsspeicher).
 */
final class AgentLauf {

    /** Reserve für Werkzeugnachrichten des Durchgangs im Speicher (je Runde Aufruf und Ergebnisse). */
    private static final int REICHWEITE_DURCHGANG = 80;
    /** Feste Reserve für Tokenizer-Rahmen und Steuerzeichen bei der Abbruch-Schätzung. */
    private static final long RESERVE_EINGABE_TOKENS = 4096;
    /** Zwei Token je Byte Textlänge bilden eine konservative Schätzung. */
    private static final long TOKENS_PRO_BYTE = 2;
    private static final ObjectMapper JSON = new ObjectMapper();
    /** Grund im {@link ChatEreignis.Ausfall}, wenn Wissen während des Durchgangs wegfällt (Req 22.9). */
    static final String WISSEN_AUSGESCHALTET = "WissenAusgeschaltet";

    private final UUID id;
    private final ChatAnfrage anfrage;
    private final MandantCode mandant;
    private final Consumer<ChatEreignis> ausgabe;
    private final ChatAbbruch abbruch;
    private final CompletableFuture<Void> fertig = new CompletableFuture<>();
    private final ChatMemory speicher;
    private int runde;
    private int werkzeugAnfragen;
    private long tokensEin;
    private long tokensAus;
    private long gemeldeteTokensEin;
    private long gemeldeteTokensAus;
    private boolean beendet;
    private boolean regulaer;
    private long ausstehendeEingabe;
    private boolean modellAusstehend;
    private boolean oeffentlicheAbrechnung;
    private volatile StreamingHandle handle;
    /** Nur wenn Wissen zu Beginn freigeschaltet war: gilt die Freischaltung noch (Spec 04, Req 22.9)? */
    private volatile BooleanSupplier wissenNochFrei;

    AgentLauf(UUID id, ChatAnfrage anfrage, Consumer<ChatEreignis> ausgabe, ChatAbbruch abbruch, int fenster) {
        this(id, anfrage, anfrage.mandant(), anfrage.verlauf(), ausgabe, abbruch, fenster);
    }

    /** Durchgang des öffentlichen Chatbots (Spec 03, 11.3): kein Benutzer, nur Mandant und Verlauf. */
    AgentLauf(UUID id, MandantCode mandant, List<VerlaufEintrag> verlauf, Consumer<ChatEreignis> ausgabe,
              ChatAbbruch abbruch, int fenster) {
        this(id, null, mandant, verlauf, ausgabe, abbruch, fenster);
    }

    private AgentLauf(UUID id, ChatAnfrage anfrage, MandantCode mandant, List<VerlaufEintrag> verlauf,
                      Consumer<ChatEreignis> ausgabe, ChatAbbruch abbruch, int fenster) {
        this.id = id;
        this.anfrage = anfrage;
        this.mandant = mandant;
        this.ausgabe = ausgabe;
        this.abbruch = abbruch;
        this.speicher = MessageWindowChatMemory.withMaxMessages(fenster + REICHWEITE_DURCHGANG);
        verlauf = VerlaufEintrag.normalisieren(verlauf.subList(Math.max(0, verlauf.size() - fenster), verlauf.size()));
        for (VerlaufEintrag e : verlauf) {
            speicher.add(e.rolle() == ChatRolle.BENUTZER ? UserMessage.from(e.inhalt()) : AiMessage.from(e.inhalt()));
        }
    }

    UUID id() {
        return id;
    }

    /**
     * Der Durchgang begann mit freigeschaltetem Wissen: Vor jedem weiteren Werkzeug und damit vor jeder weiteren
     * Modellrunde fragt {@link AgentWerkzeug} hier nach (Spec 04, Req 22.9).
     */
    void wissenBeobachten(BooleanSupplier nochFrei) {
        wissenNochFrei = nochFrei;
    }

    /** Wurde Wissen seit Beginn des Durchgangs abgeschaltet? */
    boolean wissenWeggefallen() {
        BooleanSupplier nochFrei = wissenNochFrei;
        return nochFrei != null && !nochFrei.getAsBoolean();
    }

    /** Wissen fiel während des Durchgangs weg: Ausfall mit festem Wortlaut, laufender Modellaufruf endet. */
    void wissenAusgeschaltet() {
        ausfall(WISSEN_AUSGESCHALTET, true);
    }

    ChatAnfrage anfrage() {
        return anfrage;
    }

    MandantCode mandant() {
        return mandant;
    }

    ChatMemory speicher() {
        return speicher;
    }

    boolean abgebrochen() {
        return abbruch.gesetzt();
    }

    /** Meldet ein Ereignis, solange der Durchgang läuft und kein Abbruch gesetzt ist. */
    synchronized boolean melden(ChatEreignis ereignis) {
        if (!beendet && !abbruch.gesetzt()) {
            ausgabe.accept(ereignis);
            return true;
        }
        return false;
    }

    /** Eine Modellantwort mit Werkzeugaufrufen liegt vor: zählt als Runde. */
    synchronized int rundeBeginnt() {
        return ++runde;
    }

    synchronized int runde() {
        return runde;
    }

    /** Zählt auch unbekannte Werkzeuge und mehrere Aufrufe derselben Modellantwort. */
    synchronized boolean werkzeugAnfragenZulassen(int anzahl, int grenze) {
        if (anzahl > grenze - werkzeugAnfragen) {
            return false;
        }
        werkzeugAnfragen += anzahl;
        return true;
    }

    /** Tokens eines Modellaufrufs (jede Runde und die Schlussantwort). */
    synchronized void tokens(long ein, long aus) {
        tokensEin += ein;
        tokensAus += aus;
    }

    /** Tokens aller bisherigen Modellaufrufe dieses Durchgangs: {ein, aus}. */
    synchronized long[] tokens() {
        return new long[]{tokensEin, tokensAus};
    }

    synchronized void gemeldeteTokens(long ein, long aus) {
        gemeldeteTokensEin += ein;
        gemeldeteTokensAus += aus;
    }

    synchronized long[] gemeldeteTokens() {
        return new long[]{gemeldeteTokensEin, gemeldeteTokensAus};
    }

    synchronized void oeffentlicheAbrechnungAktivieren() {
        oeffentlicheAbrechnung = true;
    }

    synchronized boolean modellGestartet(ChatRequest anfrage) {
        if (beendet || abbruch.gesetzt()) {
            return false;
        }
        if (oeffentlicheAbrechnung) {
            ausstehendeEingabe = schaetzen(anfrage);
            modellAusstehend = true;
        }
        return true;
    }

    private static long schaetzen(ChatRequest anfrage) {
        long bytes = 0;
        for (ChatMessage nachricht : anfrage.messages()) {
            bytes += nachrichtBytes(nachricht);
        }
        for (ToolSpecification werkzeug : anfrage.toolSpecifications()) {
            bytes += utf8Bytes(werkzeug.name()) + utf8Bytes(werkzeug.description());
            if (werkzeug.parameters() != null) {
                try {
                    bytes += JSON.writeValueAsBytes(JsonSchemaElementUtils.toMap(werkzeug.parameters(), true)).length;
                } catch (JsonProcessingException e) {
                    throw new IllegalStateException("Werkzeugparameter-Schema nicht serialisierbar", e);
                }
            }
        }
        return RESERVE_EINGABE_TOKENS + TOKENS_PRO_BYTE * bytes;
    }

    private static long nachrichtBytes(ChatMessage nachricht) {
        if (nachricht instanceof SystemMessage system) {
            return utf8Bytes(system.text());
        }
        if (nachricht instanceof UserMessage benutzer) {
            return benutzer.contents().stream()
                    .filter(TextContent.class::isInstance)
                    .map(TextContent.class::cast)
                    .mapToLong(inhalt -> utf8Bytes(inhalt.text()))
                    .sum();
        }
        if (nachricht instanceof AiMessage ki) {
            long bytes = utf8Bytes(ki.text());
            for (ToolExecutionRequest werkzeug : ki.toolExecutionRequests()) {
                bytes += utf8Bytes(werkzeug.id()) + utf8Bytes(werkzeug.name()) + utf8Bytes(werkzeug.arguments());
            }
            return bytes;
        }
        if (nachricht instanceof ToolExecutionResultMessage ergebnis) {
            return utf8Bytes(ergebnis.text());
        }
        return 0;
    }

    private static long utf8Bytes(String text) {
        return text == null ? 0 : text.getBytes(StandardCharsets.UTF_8).length;
    }

    synchronized long ausstehendeEingabe() {
        return modellAusstehend ? ausstehendeEingabe : 0;
    }

    synchronized void modellAbgerechnet() {
        modellAusstehend = false;
        ausstehendeEingabe = 0;
    }

    void handle(StreamingHandle neu) {
        if (neu != null) {
            handle = neu;
        }
    }

    /** Die Antwort ist vollständig: {@link ChatEreignis.Ende} mit der Summe der Tokens aller Modellaufrufe. */
    synchronized void ende() {
        if (beendet) {
            return;
        }
        if (!abbruch.gesetzt()) {
            ausgabe.accept(new ChatEreignis.Ende(clamp(tokensEin), clamp(tokensAus)));
        }
        beendet = true;
        regulaer = true;
        fertig.complete(null);
    }

    /** Der Agent kann nicht (weiter) antworten; {@code grund} ist ein Klassenname. */
    synchronized void ausfall(String grund) {
        ausfall(grund, false);
    }

    /** Wie {@link #ausfall(String)}; mit {@code abbrechen} wird der laufende Modellaufruf zuerst beendet (Gesamtfrist). */
    private synchronized void ausfall(String grund, boolean abbrechen) {
        if (beendet) {
            return;
        }
        if (!abbruch.gesetzt()) {
            ausgabe.accept(new ChatEreignis.Ausfall(grund));
        }
        if (abbrechen) {
            // vor regulaer = true: sonst beendet beenden() den Stream nicht und die Callbacks laufen weiter
            streamAbbrechen();
        }
        beendet = true;
        regulaer = true;
        fertig.complete(null);
    }

    /**
     * Blockiert bis zum Ende, zum Abbruch oder zur Gesamtfrist. Bei Abbruch oder Frist wird der laufende Modellaufruf
     * beendet, soweit schon eine Antwort fliesst ({@link StreamingHandle#cancel()}); davor endet er an der Zeitgrenze des
     * Modells.
     */
    void warten(Duration gesamtfrist) throws InterruptedException {
        long ende = System.nanoTime() + gesamtfrist.toNanos();
        try {
            while (!fertig.isDone()) {
                if (abbruch.gesetzt()) {
                    return;
                }
                if (System.nanoTime() - ende > 0) {
                    ausfall("Zeitueberschreitung", true);
                    return;
                }
                try {
                    fertig.get(50, TimeUnit.MILLISECONDS);
                } catch (TimeoutException | ExecutionException e) {
                    // weiter prüfen
                }
            }
        } finally {
            beenden();
        }
    }

    /** Hält weitere Ereignisse an und beendet den laufenden Modellaufruf, falls er noch läuft. */
    synchronized void beenden() {
        boolean laeuft = !regulaer;
        beendet = true;
        if (laeuft) {
            streamAbbrechen();
        }
        fertig.complete(null);
    }

    /** Der Durchgang ist zu Ende (Antwort, Ausfall, Frist, Abbruch): keine weiteren Modellaufrufe und Werkzeuge. */
    synchronized boolean beendet() {
        return beendet;
    }

    private void streamAbbrechen() {
        StreamingHandle h = handle;
        if (h != null) {
            try {
                h.cancel();
            } catch (RuntimeException e) {
                // der Aufruf endet ohnehin
            }
        }
    }

    private static int clamp(long wert) {
        return (int) Math.min(Integer.MAX_VALUE, Math.max(0, wert));
    }
}
