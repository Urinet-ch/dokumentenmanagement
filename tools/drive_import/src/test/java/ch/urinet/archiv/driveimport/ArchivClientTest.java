package ch.urinet.archiv.driveimport;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.stubbing.Scenario;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.any;
import static com.github.tomakehurst.wiremock.client.WireMock.anyRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.anyUrl;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ArchivClientTest {

    @TempDir
    Path temporaer;

    private WireMockServer archiv;
    private final List<Duration> wartungen = new ArrayList<>();

    @BeforeEach
    void starten() {
        archiv = new WireMockServer(0);
        archiv.start();
    }

    @AfterEach
    void stoppen() {
        archiv.stop();
    }

    @Test
    void brichtBei401OhneJsonFehlercodeAb() throws IOException, InterruptedException {
        ArchivClient.Ergebnis ergebnis = senden(401, "Unauthorized", "text/plain");

        assertThat(ergebnis.status()).isEqualTo(ArchivClient.Status.ABBRUCH);
        assertThat(ergebnis.grund()).contains("401");
        assertThat(wartungen).isEmpty();
        archiv.verify(1, postRequestedFor(urlPathEqualTo(ArchivClient.PFAD)));
    }

    @Test
    void brichtBei403OhneJsonFehlercodeAb() throws IOException, InterruptedException {
        ArchivClient.Ergebnis ergebnis = senden(403, "{\"status\":403,\"title\":\"Forbidden\"}",
                "application/problem+json");

        assertThat(ergebnis.status()).isEqualTo(ArchivClient.Status.ABBRUCH);
        assertThat(ergebnis.grund()).contains("403");
        assertThat(wartungen).isEmpty();
        archiv.verify(1, postRequestedFor(urlPathEqualTo(ArchivClient.PFAD)));
    }

    @Test
    void retryAfterDatumInDerVergangenheitWartetMindestensEineSekunde() throws IOException, InterruptedException {
        archiv.stubFor(post(urlPathEqualTo(ArchivClient.PFAD))
                .inScenario("retry-after-vergangen")
                .whenScenarioStateIs(Scenario.STARTED)
                .willSetStateTo("retry")
                .willReturn(aResponse().withStatus(429)
                        .withHeader("Retry-After", "Wed, 21 Oct 2015 07:28:00 GMT")));
        archiv.stubFor(post(urlPathEqualTo(ArchivClient.PFAD))
                .inScenario("retry-after-vergangen")
                .whenScenarioStateIs("retry")
                .willReturn(aResponse().withStatus(202).withBody("[{\"status\":\"NEU\"}]")));
        ArchivClient client = new ArchivClient(URI.create(archiv.baseUrl()), "test-token", wartungen::add);

        assertThat(client.senden(datei(), "test.pdf", "synthetischer Test").status())
                .isEqualTo(ArchivClient.Status.UEBERTRAGEN);

        assertThat(wartungen).containsExactly(Duration.ofSeconds(1));
        archiv.verify(2, postRequestedFor(urlPathEqualTo(ArchivClient.PFAD)));
    }

    @Test
    void negativerRetryAfterHaeltOhneWiederholungAn() throws IOException, InterruptedException {
        archiv.stubFor(post(urlPathEqualTo(ArchivClient.PFAD))
                .willReturn(aResponse().withStatus(429).withHeader("Retry-After", "-1")));
        ArchivClient client = new ArchivClient(URI.create(archiv.baseUrl()), "test-token", wartungen::add);

        ArchivClient.Ergebnis ergebnis = client.senden(datei(), "test.pdf", "synthetischer Test");

        assertThat(ergebnis.status()).isEqualTo(ArchivClient.Status.ABBRUCH);
        assertThat(ergebnis.fehlercode()).isEqualTo("HTTP_429");
        assertThat(wartungen).isEmpty();
        archiv.verify(1, postRequestedFor(urlPathEqualTo(ArchivClient.PFAD)));
    }

    @Test
    void mehrAlsFuenfKontingentantwortenZaehlenNichtZuDenNetzversuchen() throws IOException, InterruptedException {
        String szenario = "wiederholtes-kontingent";
        for (int i = 0; i <= ArchivClient.MAX_VERSUCHE; i++) {
            String vorher = i == 0 ? Scenario.STARTED : "retry-" + i;
            String danach = "retry-" + (i + 1);
            archiv.stubFor(post(urlPathEqualTo(ArchivClient.PFAD))
                    .inScenario(szenario)
                    .whenScenarioStateIs(vorher)
                    .willSetStateTo(danach)
                    .willReturn(aResponse().withStatus(429).withHeader("Retry-After", "1")));
        }
        archiv.stubFor(post(urlPathEqualTo(ArchivClient.PFAD))
                .inScenario(szenario)
                .whenScenarioStateIs("retry-" + (ArchivClient.MAX_VERSUCHE + 1))
                .willReturn(aResponse().withStatus(202).withBody("[{\"status\":\"NEU\"}]")));
        ArchivClient client = new ArchivClient(URI.create(archiv.baseUrl()), "test-token", wartungen::add);

        assertThat(client.senden(datei(), "test.pdf", "synthetischer Test").status())
                .isEqualTo(ArchivClient.Status.UEBERTRAGEN);

        assertThat(wartungen).hasSize(ArchivClient.MAX_VERSUCHE + 1)
                .allMatch(dauer -> dauer.equals(Duration.ofSeconds(1)));
        archiv.verify(ArchivClient.MAX_VERSUCHE + 2, postRequestedFor(urlPathEqualTo(ArchivClient.PFAD)));
    }

    @Test
    @Tag("spec-13")
    @Tag("req-5.2")
    @Tag("mf-44")
    void sendetNichtsAnEinArchivMitNichtVertrauenswuerdigemZertifikat() throws IOException, InterruptedException {
        WireMockServer tls = new WireMockServer(options().dynamicPort().dynamicHttpsPort());
        tls.start();
        try {
            tls.stubFor(any(anyUrl()).willReturn(aResponse().withStatus(202)));
            ArchivClient client = new ArchivClient(URI.create("https://localhost:" + tls.httpsPort()), "test-token",
                    wartungen::add);

            ArchivClient.Ergebnis ergebnis = client.senden(datei(), "test.pdf", "synthetischer Test");

            assertThat(ergebnis.status()).isEqualTo(ArchivClient.Status.WIEDERHOLEN);
            assertThat(ergebnis.grund()).contains("SSLHandshakeException").doesNotContain("test-token");
            assertThatThrownBy(() -> client.quelllaufStarten("probe", true))
                    .isInstanceOf(ArchivClient.ArchivFehler.class).hasMessageNotContaining("test-token");
            tls.verify(0, anyRequestedFor(anyUrl()));
        } finally {
            tls.stop();
        }
    }

    @Test
    @Tag("spec-13")
    @Tag("req-5.2")
    @Tag("mf-44")
    void folgtKeinerWeiterleitung() throws IOException, InterruptedException {
        archiv.stubFor(any(anyUrl()).willReturn(aResponse().withStatus(307)
                .withHeader("Location", archiv.baseUrl() + "/umgeleitet")));
        ArchivClient client = new ArchivClient(URI.create(archiv.baseUrl()), "test-token", wartungen::add);

        assertThat(client.senden(datei(), "test.pdf", "synthetischer Test").status())
                .isNotIn(ArchivClient.Status.UEBERTRAGEN, ArchivClient.Status.SCHON_VORHANDEN);
        assertThatThrownBy(() -> client.quelllaufStarten("probe", true))
                .isInstanceOf(ArchivClient.ArchivFehler.class);

        archiv.verify(postRequestedFor(urlPathEqualTo(ArchivClient.PFAD)));
        archiv.verify(0, anyRequestedFor(urlPathEqualTo("/umgeleitet")));
    }

    private Path datei() throws IOException {
        Path datei = temporaer.resolve("test.pdf");
        Files.writeString(datei, "%PDF-1.4\nsynthetisch\n%%EOF\n");
        return datei;
    }

    private ArchivClient.Ergebnis senden(int status, String inhalt, String contentType)
            throws IOException, InterruptedException {
        archiv.stubFor(post(urlPathEqualTo(ArchivClient.PFAD))
                .willReturn(aResponse().withStatus(status).withHeader("Content-Type", contentType).withBody(inhalt)));
        Path datei = datei();
        ArchivClient client = new ArchivClient(URI.create(archiv.baseUrl()), "test-token", wartungen::add);

        return client.senden(datei, "test.pdf", "synthetischer Test");
    }
}
