package ch.urinet.archiv.ki.adapter.out.langchain4j;

import ch.urinet.archiv.ki.KiWireMock;
import ch.urinet.archiv.ki.application.KiPort;
import ch.urinet.archiv.ki.domain.ArtEintrag;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.quarkus.test.common.TestResourceScope;
import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.matchingJsonPath;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static org.assertj.core.api.Assertions.assertThat;

@QuarkusTest
@Tag("start-4")
@TestProfile(LangChain4jKiAdapterAusgabegrenzeTest.KonfigurierteAusgabegrenze.class)
@WithTestResource(value = KiWireMock.class, scope = TestResourceScope.GLOBAL)
class LangChain4jKiAdapterAusgabegrenzeTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    @Inject
    KiPort ki;

    @ConfigProperty(name = "archiv.ki.erfassung.max-tokens")
    int maxTokens;

    @Test
    void normaleAntwortBleibtUnveraendertUndAusgabetokenWerdenGesendet() throws Exception {
        KiWireMock.zuruecksetzen().register(post(urlPathEqualTo(KiWireMock.CHAT_PFAD))
                .withRequestBody(matchingJsonPath("$.max_tokens", equalTo("512"))).atPriority(1)
                .willReturn(okJson(chatAntwort(antwortInhalt("Synthetischer Titel")))));

        KiPort.Antwort antwort = ki.metadaten(anfrage());

        assertThat(maxTokens).isEqualTo(512);
        assertThat(antwort).isInstanceOfSatisfying(KiPort.Gueltig.class, gueltig -> {
            assertThat(gueltig.vorschlag().titel()).isEqualTo("Synthetischer Titel");
            assertThat(gueltig.vorschlag().partnerName()).isEqualTo("Synthetischer Partner");
        });
    }

    @Test
    void antwortUeberDerSchemaschrankeWirdAbgewiesen() throws Exception {
        KiWireMock.zuruecksetzen().register(post(urlPathEqualTo(KiWireMock.CHAT_PFAD)).atPriority(1)
                .willReturn(okJson(chatAntwort(antwortInhalt("x".repeat(501))))));

        KiPort.Antwort antwort = ki.metadaten(anfrage());

        assertThat(antwort).isInstanceOf(KiPort.Schemafehler.class);
    }

    private static KiPort.Anfrage anfrage() {
        ArtEintrag art = new ArtEintrag("QUITTUNG", "Quittung", null, "INTERN", List.of("finanz"),
                false, true, List.of(), null, null, List.of(), null, 0,
                "{\"type\":\"object\",\"properties\":{},\"additionalProperties\":false}", Map.of(), List.of());
        return new KiPort.Anfrage("Synthetischer Systemprompt", "", "Synthetischer Belegtext",
                Optional.empty(), Optional.empty(), "", List.of(art), List.of(), List.of());
    }

    private static String antwortInhalt(String titel) throws JsonProcessingException {
        return """
                {"art":"QUITTUNG","titel":%s,"datum":"2026-03-10","partnerName":"Synthetischer Partner",
                "partnerUid":null,"partnerIban":null,"partnerEmail":null,"belegnummer":null,
                "richtung":"AUSGABE","betrag":4.5,"waehrung":"CHF","faelligkeit":null,"qrReferenz":null,
                "vertraulichkeit":"INTERN","tags":[],"sicherheit":{"art":0.9,"titel":0.9,"datum":0.9,
                "partnerName":0.9,"belegnummer":0,"richtung":0.9,"betrag":0.9,"waehrung":0.9,
                "faelligkeit":0,"vertraulichkeit":0.9}}
                """.formatted(JSON.writeValueAsString(titel));
    }

    private static String chatAntwort(String inhalt) throws JsonProcessingException {
        return """
                {"id":"erfassung-test","object":"chat.completion","created":1773565200,
                "model":"google/gemma-4-31B-it","choices":[{"index":0,"message":{"role":"assistant","content":%s},
                "finish_reason":"stop"}],"usage":{"prompt_tokens":10,"completion_tokens":20,"total_tokens":30}}
                """.formatted(JSON.writeValueAsString(inhalt));
    }

    public static class KonfigurierteAusgabegrenze implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of("archiv.ki.erfassung.max-tokens", "512");
        }
    }
}
