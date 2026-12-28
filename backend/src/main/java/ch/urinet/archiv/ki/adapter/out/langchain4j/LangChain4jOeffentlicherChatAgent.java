package ch.urinet.archiv.ki.adapter.out.langchain4j;

import ch.urinet.archiv.ki.application.KiPort;
import ch.urinet.archiv.ki.application.KiVerbrauchPort;
import ch.urinet.archiv.ki.application.chat.ChatAbbruch;
import ch.urinet.archiv.ki.application.oeffentlich.MandantBudget;
import ch.urinet.archiv.ki.application.oeffentlich.OeffentlicheAnfrage;
import ch.urinet.archiv.ki.application.oeffentlich.OeffentlicherChatAgentPort;
import ch.urinet.archiv.ki.application.oeffentlich.OeffentlicherKontext;
import ch.urinet.archiv.ki.application.oeffentlich.OeffentlicherKontextRegister;
import ch.urinet.archiv.ki.domain.chat.ChatEreignis;
import ch.urinet.archiv.ki.domain.oeffentlich.OeffentlicherSystemPrompt;
import ch.urinet.archiv.ki.domain.oeffentlich.OeffentlicherWissenSystemPrompt;
import ch.urinet.archiv.mandant.application.MandantKontext;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.output.TokenUsage;
import dev.langchain4j.service.TokenStream;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.enterprise.context.ApplicationScoped;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import ch.urinet.archiv.wissen.application.Wissensfreischaltung;
import ch.urinet.archiv.mandant.domain.MandantCode;
import org.jboss.logging.Logger;

import java.time.Clock;
import java.time.Duration;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Adapter des {@link OeffentlicherChatAgentPort} mit dem {@link OeffentlicherAgent} (Spec 03, Aufgabe 11.3): hält den
 * Kontext der Anfrage (Mandant, {@code Lesezugriff}) im {@link OeffentlicherKontextRegister} fest, führt den Agenten aus
 * und bildet das Streaming auf {@link ChatEreignis} ab, wie {@link LangChain4jChatAgent} für den internen Chat. Je
 * Modellaufruf eine Zeile {@code ki_verbrauch} (Zweck {@code CHAT}) und der Verbrauch im Monatsbudget
 * ({@link MandantBudget}); auch ein Durchgang, der später scheitert, kostet, was er gekostet hat. Am Ende wird der Kontext
 * entfernt, auch bei Fehler oder Abbruch. Ohne Token geht kein Request hinaus ({@link ChatModell#bereit()}): sofort
 * {@code Ausfall}. Nie Frage, Antwort oder Parameter loggen.
 */
@ApplicationScoped
public class LangChain4jOeffentlicherChatAgent implements OeffentlicherChatAgentPort {

    private static final Logger LOG = Logger.getLogger(LangChain4jOeffentlicherChatAgent.class);
    private static final int MAX_WERKZEUGAUFRUFE = 5;
    /** Ausfallgrund: Der eigene Betrag ist verbraucht und das übrige Budget für andere laufende Fragen belegt. */
    static final String BUDGET_BELEGT = "BudgetBelegt";

    private final OeffentlicherAgent agent;
    private final ChatModell modell;
    private final AgentLaeufe laeufe;
    private final OeffentlicherKontextRegister register;
    private final KiVerbrauchPort verbrauch;
    private final MandantBudget budget;
    private final MandantKontext mandanten;
    private final Counter nutzungSchreibfehler;
    private final Clock uhr;
    private final int runden;
    private final int fenster;
    private final Duration durchgangszeitgrenze;
    private final Wissensfreischaltung freischaltung;

    public LangChain4jOeffentlicherChatAgent(OeffentlicherAgent agent, ChatModell modell, AgentLaeufe laeufe,
                                             OeffentlicherKontextRegister register, KiVerbrauchPort verbrauch,
                                             MandantBudget budget, MandantKontext mandanten,
                                             MeterRegistry registry,
                                             @ConfigProperty(name = "archiv.webseite.chat.runden") int runden,
                                             @ConfigProperty(name = "archiv.webseite.chat.fenster") int fenster,
                                             @ConfigProperty(name = "archiv.webseite.chat.durchgang-zeitgrenze")
                                             Duration durchgangszeitgrenze,
                         Wissensfreischaltung freischaltung) {
        if (runden < 1 || runden >= ArchivAgent.MAX_RUNDEN) {
            throw new IllegalArgumentException("archiv.webseite.chat.runden muss zwischen 1 und "
                    + (ArchivAgent.MAX_RUNDEN - 1) + " liegen");
        }
        this.agent = agent;
        this.modell = modell;
        this.laeufe = laeufe;
        this.register = register;
        this.verbrauch = verbrauch;
        this.budget = budget;
        this.mandanten = mandanten;
        nutzungSchreibfehler = Counter.builder("archiv.oeffentlicher_chat.nutzung_schreibfehler").register(registry);
        this.uhr = Clock.systemUTC();
        this.runden = runden;
        this.fenster = fenster;
        this.durchgangszeitgrenze = durchgangszeitgrenze;
        this.freischaltung = freischaltung;
    }

    @Override
    public void beantworten(OeffentlicheAnfrage anfrage, Consumer<ChatEreignis> ausgabe, ChatAbbruch abbruch) {
        if (abbruch.gesetzt()) {
            return;
        }
        if (!modell.bereit()) {
            ausgabe.accept(new ChatEreignis.Ausfall("OhneZugang"));
            return;
        }
        UUID id = UUID.randomUUID();
        AgentLauf lauf = new AgentLauf(id, anfrage.mandant(), anfrage.verlauf(), ausgabe, abbruch, fenster);
        lauf.oeffentlicheAbrechnungAktivieren();
        MandantCode wissensMandant = anfrage.mandant();
        if (freischaltung.freigeschaltet(wissensMandant)) {
            // Spec 04, Req 22.9: fällt Wissen während des Durchgangs weg, endet er vor dem nächsten Werkzeug
            lauf.wissenBeobachten(() -> freischaltung.freigeschaltet(wissensMandant));
        }
        laeufe.festhalten(lauf);
        register.festhalten(id, new OeffentlicherKontext(anfrage.mandant(), anfrage.zugriff(), anfrage.wissen()));
        boolean unterbrochen = false;
        try {
            starten(lauf, anfrage);
            lauf.warten(durchgangszeitgrenze);
        } catch (InterruptedException e) {
            unterbrochen = true;
            lauf.ausfall(e.getClass().getSimpleName());
        } catch (RuntimeException e) {
            lauf.ausfall(KiFehler.grund(e));
        } finally {
            lauf.beenden();
            synchronized (lauf) {
                if (lauf.ausstehendeEingabe() > 0) {
                    abrechnen(lauf, anfrage, lauf.ausstehendeEingabe(), modell.maxTokens());
                    lauf.modellAbgerechnet();
                }
            }
            register.entfernen(id);
            laeufe.entfernen(id);
            if (unterbrochen) {
                Thread.currentThread().interrupt();
            }
        }
    }

    private void starten(AgentLauf lauf, OeffentlicheAnfrage anfrage) {
        LOG.infof("Öffentlicher Chat-Durchgang mit Prompt %s",
                anfrage.wissen() == null ? OeffentlicherSystemPrompt.kennung() : "wissen-oeffentlich-v1");
        String prompt = anfrage.wissen() == null ? OeffentlicherSystemPrompt.system(anfrage.mandantenname(), uhr.instant())
                : OeffentlicherWissenSystemPrompt.system();
        TokenStream strom = agent.antworten(lauf.id(), prompt, anfrage.frage());
        TokenStream bereit = strom.onPartialResponseWithContext((teil, kontext) -> {
                    lauf.handle(kontext.streamingHandle());
                    if (!teil.text().isEmpty()) {
                        lauf.melden(new ChatEreignis.Text(teil.text()));
                    }
                })
                .onIntermediateResponse(antwort -> {
                    lauf.rundeBeginnt();
                    if (!modellaufruf(lauf, anfrage, antwort, false)) {
                        lauf.ausfall(BUDGET_BELEGT);
                    }
                    if (!lauf.werkzeugAnfragenZulassen(antwort.aiMessage().toolExecutionRequests().size(),
                            MAX_WERKZEUGAUFRUFE)) {
                        lauf.ausfall(WERKZEUGGRENZE);
                    }
                })
                .onCompleteResponse(antwort -> {
                    modellaufruf(lauf, anfrage, antwort, true);
                    lauf.ende();
                })
                .onError(fehler -> lauf.ausfall(KiFehler.grund(fehler)));
        // jeder Modellaufruf des Durchgangs prüft vor dem Hinausgehen die Freischaltung (EntkoppeltesModell, Req 22.9)
        EntkoppeltesModell.imLauf(lauf, bereit::start);
    }

    /**
     * Tokens eines Modellaufrufs zählen, als Zeile {@code ki_verbrauch} und im Monatsbudget festhalten (nie Inhalte).
     * Die Schlussantwort trägt die Summe aller Runden; abgezogen werden nur die zuvor gemeldeten Tokens, nicht die
     * Schätzungen für Runden ohne Verbrauchsangaben.
     *
     * @return ob das Budget einen weiteren Modellaufruf dieser Frage zulässt ({@link MandantBudget#verbrauchen})
     */
    boolean modellaufruf(AgentLauf lauf, OeffentlicheAnfrage anfrage, ChatResponse antwort, boolean schluss) {
        synchronized (lauf) {
            if (lauf.beendet()) {
                return false;
            }
            TokenUsage nutzung = antwort == null ? null : antwort.tokenUsage();
            long ein = nutzung == null || nutzung.inputTokenCount() == null
                    ? lauf.ausstehendeEingabe() : nutzung.inputTokenCount();
            long aus = nutzung == null || nutzung.outputTokenCount() == null
                    ? modell.maxTokens() : nutzung.outputTokenCount();
            if (schluss && nutzung != null) {
                long[] davor = lauf.gemeldeteTokens();
                if (nutzung.inputTokenCount() != null) ein = ein >= davor[0] ? ein - davor[0] : ein;
                if (nutzung.outputTokenCount() != null) aus = aus >= davor[1] ? aus - davor[1] : aus;
            } else if (!schluss && nutzung != null) {
                lauf.gemeldeteTokens(nutzung.inputTokenCount() == null ? 0 : nutzung.inputTokenCount(),
                        nutzung.outputTokenCount() == null ? 0 : nutzung.outputTokenCount());
            }
            boolean weiter = abrechnen(lauf, anfrage, ein, aus);
            lauf.modellAbgerechnet();
            return weiter;
        }
    }

    private boolean abrechnen(AgentLauf lauf, OeffentlicheAnfrage anfrage, long ein, long aus) {
        lauf.tokens(ein, aus);
        long eigeneEin = ein;
        long eigeneAus = aus;
        try {
            mandanten.mit(lauf.mandant(), () -> verbrauch.erfassen(
                    anfrage.wissen() == null ? KiVerbrauchPort.CHAT : KiVerbrauchPort.WISSEN_CHAT,
                    new KiPort.Verbrauch(modell.modell(), eigeneEin, eigeneAus)));
        } catch (RuntimeException e) {
            nutzungSchreibfehler.increment();
            LOG.errorf("Verbrauch des öffentlichen Chats nicht geschrieben: %s", e.getClass().getSimpleName());
        }
        try {
            return budget.verbrauchen(lauf.mandant(), anfrage.reservierung(), eigeneEin + eigeneAus);
        } catch (RuntimeException e) {
            // bewusst fail-open (design.md «Chat-Budget-Reservierung»): die Antwort kann schon unterwegs sein
            nutzungSchreibfehler.increment();
            LOG.errorf("Budget des öffentlichen Chats nicht geschrieben: %s", e.getClass().getSimpleName());
            return true;
        }
    }
}
