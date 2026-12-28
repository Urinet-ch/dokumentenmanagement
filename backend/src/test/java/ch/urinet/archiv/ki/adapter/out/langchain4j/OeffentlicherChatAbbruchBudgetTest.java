package ch.urinet.archiv.ki.adapter.out.langchain4j;

import ch.urinet.archiv.integration.domain.webseite.Lesezugriff;
import ch.urinet.archiv.integration.domain.webseite.Zugriffsstufe;
import ch.urinet.archiv.ki.application.KiPort;
import ch.urinet.archiv.ki.application.KiVerbrauchPort;
import ch.urinet.archiv.ki.application.chat.ChatAbbruch;
import ch.urinet.archiv.ki.application.oeffentlich.MandantBudget;
import ch.urinet.archiv.ki.application.oeffentlich.OeffentlicheAnfrage;
import ch.urinet.archiv.ki.application.oeffentlich.OeffentlicherKontextRegister;
import ch.urinet.archiv.ki.domain.chat.ChatEreignis;
import ch.urinet.archiv.mandant.application.MandantKontext;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.wissen.FesteWissensfreischaltung;
import dev.langchain4j.agent.tool.ToolExecutionRequest;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.StreamingChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.chat.response.PartialResponse;
import dev.langchain4j.model.chat.response.PartialResponseContext;
import dev.langchain4j.model.chat.response.StreamingHandle;
import dev.langchain4j.model.chat.response.StreamingChatResponseHandler;
import dev.langchain4j.model.output.TokenUsage;
import dev.langchain4j.rag.content.Content;
import dev.langchain4j.service.TokenStream;
import dev.langchain4j.service.tool.ToolExecution;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

class OeffentlicherChatAbbruchBudgetTest {
    private static final MandantCode MANDANT = new MandantCode("urinet");
    private static final LocalDate MONAT = LocalDate.of(2026, 12, 1);
    private static final MandantBudget.Reservierung RESERVIERUNG = new MandantBudget.Reservierung(
            MandantBudget.ReservierungsStatus.RESERVIERT, UUID.randomUUID(), MONAT);
    private final List<KiPort.Verbrauch> verbrauch = new ArrayList<>();
    private final Budget budget = new Budget();
    private final AtomicInteger aufrufe = new AtomicInteger();
    private final ChatAbbruch abbruch = new ChatAbbruch();
    private final AtomicReference<StreamingChatResponseHandler> spaeter = new AtomicReference<>();
    private final CountDownLatch abschlussBearbeitet = new CountDownLatch(1);
    private final OeffentlicheAnfrage anfrage = new OeffentlicheAnfrage(MANDANT,
            new Lesezugriff("probe", Zugriffsstufe.OEFFENTLICH, Zugriffsstufe.OEFFENTLICH, Optional.empty()),
            RESERVIERUNG, "Probe", "Eine synthetische Frage", List.of());

    @Test
    void clientAbbruchNachTeilantwortZaehltAuchOhneAbschlussUndNichtDoppelt() throws Exception {
        var agent = agent(new StreamingChatModel() {
            public void doChat(ChatRequest request, StreamingChatResponseHandler handler) {
                spaeter.set(handler);
                handler.onPartialResponse("Teilantwort");
            }
        });

        agent.beantworten(anfrage, ereignis -> {
            if (ereignis instanceof ChatEreignis.Text) abbruch.setzen();
        }, abbruch);

        long gebucht = budget.tokens;
        assertThat(gebucht).isGreaterThan(100);
        assertThat(verbrauch).singleElement().satisfies(v -> {
            assertThat(v.tokensEin()).isGreaterThan(0);
            assertThat(v.tokensAus()).isEqualTo(100);
            assertThat(v.tokensEin() + v.tokensAus()).isEqualTo(gebucht);
        });
        spaeter.get().onCompleteResponse(antwort(10, 5));
        assertThat(abschlussBearbeitet.await(5, TimeUnit.SECONDS)).isTrue();
        assertThat(budget.tokens).isEqualTo(gebucht);
        assertThat(verbrauch).hasSize(1);
    }

    @Test
    void fehlerVorErsterAntwortBelastetDasMonatsbudget() {
        AtomicReference<ChatRequest> gestellteAnfrage = new AtomicReference<>();
        var agent = agent(new StreamingChatModel() {
            public void doChat(ChatRequest request, StreamingChatResponseHandler handler) {
                gestellteAnfrage.set(request);
                handler.onError(new IllegalStateException("synthetischer Fehler"));
            }
        });
        List<ChatEreignis> ereignisse = new ArrayList<>();

        agent.beantworten(anfrage, ereignisse::add, abbruch);

        assertThat(ereignisse).singleElement().isInstanceOf(ChatEreignis.Ausfall.class);
        assertThat(budget.tokens).isGreaterThan(100);
        assertThat(verbrauch).singleElement().satisfies(v ->
                assertThat(v.tokensEin()).isGreaterThanOrEqualTo(1024L
                        + 2L * gestellteAnfrage.get().toString().getBytes(StandardCharsets.UTF_8).length));
        assertThat(verbrauch).singleElement().satisfies(v ->
                assertThat(v.tokensEin() + v.tokensAus()).isEqualTo(budget.tokens));
        assertThat(budget.reservieren(MANDANT).status()).isEqualTo(MandantBudget.ReservierungsStatus.BUDGET_ERSCHOEPFT);
    }

    @Test
    void vollstaendigeAntwortZaehltDieGemeldetenTokensOhneSchaetzung() {
        var agent = agent(new StreamingChatModel() {
            public void doChat(ChatRequest request, StreamingChatResponseHandler handler) {
                handler.onCompleteResponse(antwort(10, 5));
            }
        });
        agent.beantworten(anfrage, e -> { }, abbruch);
        assertThat(budget.tokens).isEqualTo(15);
        assertThat(verbrauch).singleElement().satisfies(v -> {
            assertThat(v.tokensEin()).isEqualTo(10);
            assertThat(v.tokensAus()).isEqualTo(5);
        });
    }

    @Test
    void vollstaendigeAntwortOhneVerbrauchsangabenWirdGeschaetzt() {
        var agent = agent(new StreamingChatModel() {
            public void doChat(ChatRequest request, StreamingChatResponseHandler handler) {
                handler.onCompleteResponse(ChatResponse.builder().aiMessage(AiMessage.from("Antwort")).build());
            }
        });
        agent.beantworten(anfrage, e -> { }, abbruch);
        assertThat(budget.tokens).isGreaterThan(100);
        assertThat(verbrauch).singleElement().satisfies(v -> assertThat(v.tokensAus()).isEqualTo(100));
    }

    @Test
    void geschaetzteZwischenrundeWirdNichtVonGemeldeterSchlussrundeAbgezogen() {
        var agent = agent(new StreamingChatModel() {
            public void doChat(ChatRequest request, StreamingChatResponseHandler handler) {
                throw new AssertionError("Modell darf nicht aufgerufen werden");
            }
        });
        var lauf = new AgentLauf(UUID.randomUUID(), MANDANT, List.of(), e -> { }, abbruch, 6);
        var request = ChatRequest.builder().messages(UserMessage.from("Test")).build();
        lauf.oeffentlicheAbrechnungAktivieren();
        lauf.modellGestartet(request);
        agent.modellaufruf(lauf, anfrage, ChatResponse.builder().aiMessage(AiMessage.from("Runde")).build(), false);
        long geschaetzt = budget.tokens;
        lauf.modellGestartet(request);
        agent.modellaufruf(lauf, anfrage, antwort(3000, 150), true);

        assertThat(budget.tokens).isEqualTo(geschaetzt + 3150);
        assertThat(verbrauch).hasSize(2);
    }

    @Test
    void abbruchVorDemModellaufrufBelastetDasBudgetNicht() {
        var agent = agent(new StreamingChatModel() {
            public void doChat(ChatRequest request, StreamingChatResponseHandler handler) {
                throw new AssertionError("Modell darf nicht aufgerufen werden");
            }
        });
        abbruch.setzen();
        agent.beantworten(anfrage, e -> { }, abbruch);
        assertThat(budget.tokens).isZero();
        assertThat(verbrauch).isEmpty();
    }

    @Test
    void gesamtfristBeendetDenOeffentlichenDurchgangVorDerModellzeitgrenze() {
        var agent = agent(new StreamingChatModel() {
            public void doChat(ChatRequest request, StreamingChatResponseHandler handler) {
            }
        }, Duration.ofMillis(20));
        List<ChatEreignis> ereignisse = new ArrayList<>();

        long beginn = System.nanoTime();
        agent.beantworten(anfrage, ereignisse::add, abbruch);

        assertThat(ereignisse).containsExactly(new ChatEreignis.Ausfall("Zeitueberschreitung"));
        assertThat(Duration.ofNanos(System.nanoTime() - beginn)).as("nur die Gesamtfrist, keine Reserve je Runde")
                .isLessThan(Duration.ofSeconds(10));
    }

    /** SR-B7-Z7: Der Durchgang endet vor dem HTTP-Timeout des Plugins, damit die Webseite noch eine Antwort erhält. */
    @Test
    void gesamtfristLiegtUnterDerWartezeitDesPlugins() throws IOException {
        var einstellungen = new Properties();
        try (var quelle = Files.newBufferedReader(Path.of("src/main/resources/application.properties"))) {
            einstellungen.load(quelle);
        }
        String client = Files.readString(Path.of("../wordpress/urinet-archiv-plugin/includes/class-client.php"));
        var timeout = Pattern.compile("function chat\\(.*?'timeout'\\s*=>\\s*(\\d+)", Pattern.DOTALL).matcher(client);

        assertThat(timeout.find()).isTrue();
        assertThat(Duration.parse(einstellungen.getProperty("archiv.webseite.chat.durchgang-zeitgrenze")))
                .isPositive().isLessThan(Duration.ofSeconds(Long.parseLong(timeout.group(1))));
    }

    @Test
    void ohneDeckungEndetDerDurchgangVorDemNaechstenModellaufruf() {
        budget.weiter = false;
        List<ChatEreignis> ereignisse = new ArrayList<>();

        agent(zweiRunden()).beantworten(anfrage, ereignisse::add, abbruch);

        assertThat(ereignisse).containsExactly(
                new ChatEreignis.Ausfall(LangChain4jOeffentlicherChatAgent.BUDGET_BELEGT));
        assertThat(aufrufe).as("nur der bereits gedeckte Modellaufruf").hasValue(1);
        assertThat(budget.tokens).isEqualTo(15);
    }

    @Test
    void mitDeckungFolgtDieNaechsteRunde() {
        List<ChatEreignis> ereignisse = new ArrayList<>();

        agent(zweiRunden()).beantworten(anfrage, ereignisse::add, abbruch);

        assertThat(aufrufe).hasValue(2);
        assertThat(ereignisse).last().isInstanceOf(ChatEreignis.Ende.class);
    }

    private StreamingChatModel zweiRunden() {
        return new StreamingChatModel() {
            public void doChat(ChatRequest request, StreamingChatResponseHandler handler) {
                handler.onCompleteResponse(aufrufe.incrementAndGet() > 1 ? antwort(30, 10)
                        : ChatResponse.builder().aiMessage(AiMessage.from(ToolExecutionRequest.builder().id("1")
                        .name("dokumente_suchen").arguments("{}").build())).tokenUsage(new TokenUsage(10, 5)).build());
            }
        };
    }

    private LangChain4jOeffentlicherChatAgent agent(StreamingChatModel modell) {
        return agent(modell, Duration.ofSeconds(2));
    }

    private LangChain4jOeffentlicherChatAgent agent(StreamingChatModel modell, Duration durchgangszeitgrenze) {
        var entkoppelt = new EntkoppeltesModell(modell);
        OeffentlicherAgent chat = (id, prompt, frage) -> new TestStrom(entkoppelt,
                ChatRequest.builder().messages(SystemMessage.from(prompt), UserMessage.from(frage)).build(),
                abschlussBearbeitet);
        var einstellungen = new ChatModell() {
            public boolean bereit() { return true; }
            public String modell() { return "test-modell"; }
            int maxTokens() { return 100; }
        };
        var kontext = new MandantKontext(null, null, null) {
            public <T> T mit(MandantCode code, Supplier<T> arbeit) { return arbeit.get(); }
        };
        KiVerbrauchPort port = (zweck, werte) -> verbrauch.add(werte);
        return new LangChain4jOeffentlicherChatAgent(chat, einstellungen, new AgentLaeufe(),
                new OeffentlicherKontextRegister(), port, budget, kontext, new SimpleMeterRegistry(),
                3, 6, durchgangszeitgrenze, FesteWissensfreischaltung.ein());
    }

    private static ChatResponse antwort(int ein, int aus) {
        return ChatResponse.builder().aiMessage(AiMessage.from("Antwort")).tokenUsage(new TokenUsage(ein, aus)).build();
    }

    private static class TestStrom implements TokenStream {
        private final StreamingChatModel modell;
        private final ChatRequest anfrage;
        private final CountDownLatch abschlussBearbeitet;
        private BiConsumer<PartialResponse, PartialResponseContext> teil;
        private Consumer<ChatResponse> fertig;
        private Consumer<ChatResponse> zwischen;
        private Consumer<Throwable> fehler;

        TestStrom(StreamingChatModel modell, ChatRequest anfrage, CountDownLatch abschlussBearbeitet) {
            this.modell = modell;
            this.anfrage = anfrage;
            this.abschlussBearbeitet = abschlussBearbeitet;
        }

        public TokenStream onPartialResponse(Consumer<String> callback) { throw new UnsupportedOperationException(); }
        public TokenStream onPartialResponseWithContext(BiConsumer<PartialResponse, PartialResponseContext> callback) {
            teil = callback;
            return this;
        }
        public TokenStream onIntermediateResponse(Consumer<ChatResponse> callback) { zwischen = callback; return this; }
        public TokenStream onRetrieved(Consumer<List<Content>> callback) { return this; }
        public TokenStream onToolExecuted(Consumer<ToolExecution> callback) { return this; }
        public TokenStream onCompleteResponse(Consumer<ChatResponse> callback) { fertig = callback; return this; }
        public TokenStream onError(Consumer<Throwable> callback) { fehler = callback; return this; }
        public TokenStream ignoreErrors() { throw new UnsupportedOperationException(); }
        public void start() {
            modell.doChat(anfrage, new StreamingChatResponseHandler() {
                public void onPartialResponse(String text) {
                    StreamingHandle handle = new StreamingHandle() {
                        public void cancel() { }
                        public boolean isCancelled() { return false; }
                    };
                    teil.accept(new PartialResponse(text), new PartialResponseContext(handle));
                }
                public void onCompleteResponse(ChatResponse antwort) {
                    if (antwort.aiMessage().hasToolExecutionRequests()) {
                        // wie die Bibliothek: Zwischenantwort melden, danach die nächste Runde
                        zwischen.accept(antwort);
                        start();
                        return;
                    }
                    try {
                        fertig.accept(antwort);
                    } finally {
                        abschlussBearbeitet.countDown();
                    }
                }
                public void onError(Throwable ursache) { fehler.accept(ursache); }
            });
        }
    }

    private static class Budget implements MandantBudget {
        long tokens;
        boolean weiter = true;
        public Stand stand(MandantCode mandant) { return new Stand(MONAT, 100, tokens); }
        public Reservierung reservieren(MandantCode mandant) {
            return tokens >= 100 ? Reservierung.abgelehnt(ReservierungsStatus.BUDGET_ERSCHOEPFT, MONAT) : RESERVIERUNG;
        }
        public void freigeben(MandantCode mandant, Reservierung reservierung) { }
        public boolean verbrauchen(MandantCode mandant, Reservierung reservierung, long tokens) {
            assertThat(mandant).isEqualTo(MANDANT);
            assertThat(reservierung).isEqualTo(RESERVIERUNG);
            this.tokens += tokens;
            return weiter;
        }
    }
}
