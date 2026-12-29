package ch.urinet.archiv.ki.adapter.out.langchain4j;

import ch.urinet.archiv.ki.KiWireMock;
import ch.urinet.archiv.protokoll.TsaTestRessource;
import com.github.tomakehurst.wiremock.WireMockServer;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.StreamingChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.chat.response.StreamingChatResponseHandler;
import dev.langchain4j.model.openai.OpenAiChatModel;
import io.quarkiverse.langchain4j.openai.common.QuarkusOpenAiClient;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.matchingJsonPath;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;
import static org.assertj.core.api.Assertions.assertThat;

@QuarkusTest
@QuarkusTestResource(TsaTestRessource.class)
@QuarkusTestResource(KiWireMock.class)
class ChatModellClientPoolingTest {

    private static final Duration ZEITGRENZE = Duration.ofSeconds(20);
    private static final String API_KEY = "synthetic-test-key";

    @Test
    void gleicheZeitgrenzeVerwirftDenVerbindungsheaderNicht() throws Exception {
        WireMockServer dienst = dienst();
        try {
            String basisUrl = "http://127.0.0.1:" + dienst.port() + "/v1";
            QuarkusOpenAiClient.clearCache();

            // Gleiche Quarkus-Client-Schlüssel können getrennte HTTP-Clients bauen; jeder muss den Header selbst senden.
            OpenAiChatModel chat = OpenAiChatModel.builder()
                    .baseUrl(basisUrl)
                    .apiKey(API_KEY)
                    .modelName("synthetic-chat")
                    .temperature(0.0)
                    .timeout(ZEITGRENZE)
                    .maxRetries(0)
                    .logRequests(false)
                    .logResponses(false)
                    .build();
            chat.chat(ChatRequest.builder()
                    .parameters(chat.defaultRequestParameters())
                    .messages(UserMessage.from("synthetic transport probe"))
                    .build());

            sende(ChatModell.baue(basisUrl, API_KEY, "synthetic-chat", 0, 20, ZEITGRENZE));

            assertThat(dienst.findAll(postRequestedFor(urlPathEqualTo("/v1/chat/completions"))
                    .withRequestBody(matchingJsonPath("$.stream", equalTo("true")))))
                    .singleElement()
                    .satisfies(anfrage -> assertThat("close".equalsIgnoreCase(anfrage.getHeader("Connection")))
                            .isTrue());
        } finally {
            dienst.stop();
            QuarkusOpenAiClient.clearCache();
        }
    }

    @Test
    void eigenerStreamingClientSendetDenVerbindungsheader() throws Exception {
        WireMockServer dienst = dienst();
        try {
            String basisUrl = "http://127.0.0.1:" + dienst.port() + "/v1";
            QuarkusOpenAiClient.clearCache();

            sende(ChatModell.baue(basisUrl, API_KEY, "synthetic-chat", 0, 20, ZEITGRENZE));

            assertThat(dienst.findAll(postRequestedFor(urlPathEqualTo("/v1/chat/completions"))
                    .withRequestBody(matchingJsonPath("$.stream", equalTo("true")))))
                    .singleElement()
                    .satisfies(anfrage -> assertThat(anfrage.getHeader("Connection")).isEqualToIgnoringCase("close"));
        } finally {
            dienst.stop();
            QuarkusOpenAiClient.clearCache();
        }
    }

    private static WireMockServer dienst() {
        WireMockServer server = new WireMockServer(options().dynamicPort().bindAddress("127.0.0.1"));
        server.start();
        server.stubFor(post(urlPathEqualTo("/v1/chat/completions")).atPriority(1)
                .withRequestBody(matchingJsonPath("$.stream", equalTo("true"))).willReturn(aResponse()
                .withHeader("Content-Type", "text/event-stream")
                .withBody(KiWireMock.chatStrom(KiWireMock.ChatAntwort.text("synthetic response", 1, 1)))));
        server.stubFor(post(urlPathEqualTo("/v1/chat/completions")).atPriority(5).willReturn(okJson("""
                {"id":"synthetic","object":"chat.completion","created":0,"model":"synthetic-chat",
                 "choices":[{"index":0,"message":{"role":"assistant","content":"synthetic response"},
                 "finish_reason":"stop"}],"usage":{"prompt_tokens":1,"completion_tokens":1,"total_tokens":2}}
                """)));
        return server;
    }

    private static void sende(StreamingChatModel modell) throws Exception {
        CompletableFuture<ChatResponse> ergebnis = new CompletableFuture<>();
        modell.doChat(ChatRequest.builder()
                .parameters(modell.defaultRequestParameters())
                .messages(UserMessage.from("synthetic transport probe"))
                .build(),
                new StreamingChatResponseHandler() {
                    @Override
                    public void onPartialResponse(String token) {
                    }

                    @Override
                    public void onCompleteResponse(ChatResponse antwort) {
                        ergebnis.complete(antwort);
                    }

                    @Override
                    public void onError(Throwable fehler) {
                        ergebnis.completeExceptionally(fehler);
                    }
                });
        ergebnis.get(30, TimeUnit.SECONDS);
    }
}
