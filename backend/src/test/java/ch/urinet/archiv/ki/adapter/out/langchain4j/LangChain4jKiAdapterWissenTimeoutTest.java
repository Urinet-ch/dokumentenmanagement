package ch.urinet.archiv.ki.adapter.out.langchain4j;

import ch.urinet.archiv.gemeinsam.LogMitschnitt;
import ch.urinet.archiv.ki.KiWireMock;
import ch.urinet.archiv.ki.application.KiPort;
import ch.urinet.archiv.ki.domain.ErfassungPrompt;
import ch.urinet.archiv.wissen.FesteWissensfreischaltung;
import ch.urinet.archiv.wissen.application.Wissensfreischaltung;
import com.github.tomakehurst.wiremock.WireMockServer;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.chat.response.StreamingChatResponseHandler;
import io.quarkus.test.common.TestResourceScope;
import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusMock;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.anyRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathMatching;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@QuarkusTest
@Tag("start-4")
@TestProfile(LangChain4jKiAdapterWissenTimeoutTest.KurzeZeitgrenze.class)
@WithTestResource(value = KiWireMock.class, scope = TestResourceScope.GLOBAL)
class LangChain4jKiAdapterWissenTimeoutTest {

    @Inject
    KiPort ki;

    @Inject
    EmbeddingModell embedding;

    @Inject
    ChatModell chat;

    @ConfigProperty(name = "archiv.ki.timeout")
    Duration timeout;

    /**
     * Der Adapter prüft vor dem Aufruf die Freischaltung (Spec 04, Req 22.9); dieser Test gilt der Zeitüberschreitung,
     * darum ist Wissen hier fest eingeschaltet (das Probe-Register kennt keinen Mandanten).
     */
    @BeforeEach
    void wissenEin() {
        QuarkusMock.installMockForType(FesteWissensfreischaltung.ein(), Wissensfreischaltung.class);
    }

    @Test
    void modellzeitueberschreitungIstEinAusfallUndKeinSchemafehler() {
        assertThat(timeout).isEqualTo(Duration.ofSeconds(1));
        KiWireMock.zuruecksetzen();
        KiWireMock.wissenFolge(List.of("{}"), 2_000, 100, 50);

        KiPort.WissensAntwort antwort = ki.wissensIngest(new KiPort.WissensAnfrage(
                KiPort.WissensSchritt.KERNAUSSAGEN, "google/gemma-4-31B-it", "System", "Inhalt", 100));

        assertThat(antwort).isInstanceOf(KiPort.WissensAusfall.class);
        assertThat(KiWireMock.wissenAnfragen()).hasSize(1);
    }

    @Test
    void modellWeiterleitungBleibtOhneWeiterenAufruf() {
        WireMockServer ziel = new WireMockServer(options().dynamicPort());
        ziel.start();
        try {
            KiWireMock.zuruecksetzen().register(post(urlPathEqualTo(KiWireMock.CHAT_PFAD)).atPriority(1)
                    .willReturn(aResponse().withStatus(307)
                            .withHeader("Location", ziel.baseUrl() + KiWireMock.CHAT_PFAD)));
            KiPort.Antwort antwort = ki.metadaten(new KiPort.Anfrage("System", "", "Text",
                    Optional.empty(), Optional.empty()));
            assertThat(antwort).isInstanceOf(KiPort.Ausfall.class);
            assertThat(KiWireMock.client().find(postRequestedFor(urlPathEqualTo(KiWireMock.CHAT_PFAD)))).hasSize(1);
            ziel.verify(0, anyRequestedFor(urlPathMatching(".*")));
        } finally {
            ziel.stop();
        }
    }

    @Test
    void embeddingWeiterleitungBleibtOhneWeiterenAufruf() {
        WireMockServer ziel = new WireMockServer(options().dynamicPort());
        ziel.start();
        try {
            String pfad = "/v1/embeddings";
            KiWireMock.zuruecksetzen().register(post(urlPathEqualTo(pfad)).atPriority(1)
                    .willReturn(aResponse().withStatus(307).withHeader("Location", ziel.baseUrl() + pfad)));
            assertThatThrownBy(() -> embedding.get().embed("Text")).isInstanceOf(RuntimeException.class);
            assertThat(KiWireMock.client().find(postRequestedFor(urlPathEqualTo(pfad)))).hasSize(1);
            ziel.verify(0, anyRequestedFor(urlPathMatching(".*")));
        } finally {
            ziel.stop();
        }
    }

    @Test
    void chatWeiterleitungBleibtOhneWeiterenAufruf() throws Exception {
        WireMockServer ziel = new WireMockServer(options().dynamicPort());
        ziel.start();
        try {
            KiWireMock.zuruecksetzen().register(post(urlPathEqualTo(KiWireMock.CHAT_PFAD)).atPriority(1)
                    .willReturn(aResponse().withStatus(307)
                            .withHeader("Location", ziel.baseUrl() + KiWireMock.CHAT_PFAD)));
            CompletableFuture<Throwable> ergebnis = new CompletableFuture<>();
            chat.get().doChat(ChatRequest.builder().messages(UserMessage.from("Text"))
                            .parameters(chat.get().defaultRequestParameters()).build(),
                    new StreamingChatResponseHandler() {
                        @Override public void onPartialResponse(String text) { }
                        @Override public void onCompleteResponse(ChatResponse antwort) {
                            ergebnis.completeExceptionally(new AssertionError("Unerwartete Antwort"));
                        }
                        @Override public void onError(Throwable fehler) { ergebnis.complete(fehler); }
                    });
            assertThat(ergebnis.get(5, TimeUnit.SECONDS)).isNotNull();
            assertThat(KiWireMock.client().find(postRequestedFor(urlPathEqualTo(KiWireMock.CHAT_PFAD)))).hasSize(1);
            ziel.verify(0, anyRequestedFor(urlPathMatching(".*")));
        } finally {
            ziel.stop();
        }
    }

    @Test
    void antwortzeitueberschreitungEnthaeltNurDiagnoseMetadaten() {
        KiWireMock.zuruecksetzen().register(post(urlPathEqualTo(KiWireMock.CHAT_PFAD)).atPriority(1)
                .willReturn(aResponse().withStatus(200).withFixedDelay(2_000).withBody("{}")));
        String inhalt = "synthetischer-geheimtext";
        KiPort.Anfrage anfrage = new KiPort.Anfrage(inhalt, "", inhalt, Optional.empty(), Optional.empty());

        try (LogMitschnitt log = LogMitschnitt.starten()) {
            KiPort.Antwort antwort = ki.metadaten(anfrage);

            assertThat(antwort).isInstanceOfSatisfying(KiPort.Ausfall.class,
                    ausfall -> assertThat(ausfall.grund()).isEqualTo("Zeitüberschreitung Antwort"));
            assertThat(log.volltext()).contains("grund=Zeitüberschreitung Antwort", "dauer-ms=", "modell=",
                    "eingabe-zeichen=", "bild-bytes=0", "bild-seiten=0").doesNotContain(inhalt);
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {429, 500})
    void httpFehlerEnthaltenNurStatusUndEingabegroesse(int status) {
        KiWireMock.zuruecksetzen().register(post(urlPathEqualTo(KiWireMock.CHAT_PFAD)).atPriority(1)
                .willReturn(aResponse().withStatus(status).withBody("synthetische Antwort")));
        KiPort.Anfrage anfrage = new KiPort.Anfrage("synthetischer Prompt", "synthetischer QR", "synthetischer Text",
                Optional.of(new byte[]{1, 2, 3}), 2, Optional.of("synthetischer Fehler"),
                "synthetisches Beispiel", List.of(), List.of());
        String benutzer = ErfassungPrompt.BEISPIELE.replace("{beispiele}", anfrage.beispiele())
                + ErfassungPrompt.BENUTZER_K1.replace("{qr}", ErfassungPrompt.jsonZeichenkette(anfrage.qr()))
                + ErfassungPrompt.NACHFRAGE.replace("{fehler}", anfrage.fehler().orElseThrow());
        long zeichen = (long) anfrage.systemPrompt().length() + benutzer.length() + ki.antwortschema(anfrage).length();

        try (LogMitschnitt log = LogMitschnitt.starten()) {
            KiPort.Antwort antwort = ki.metadaten(anfrage);

            assertThat(antwort).isInstanceOfSatisfying(KiPort.Ausfall.class,
                    ausfall -> assertThat(ausfall.grund()).isEqualTo("HTTP-Status " + status));
            assertThat(log.volltext()).contains("grund=HTTP-Status " + status, "bild-bytes=3", "bild-seiten=2",
                            "eingabe-zeichen=" + zeichen + " ")
                    .doesNotContain("synthetischer Prompt", "synthetischer QR", "synthetischer Text",
                            "synthetischer Fehler", "synthetisches Beispiel", "synthetische Antwort");
        }
    }

    public static class KurzeZeitgrenze implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of("archiv.ki.timeout", "PT1S");
        }
    }
}
