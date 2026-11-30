package ch.urinet.archiv.driveimport;

import com.github.tomakehurst.wiremock.WireMockServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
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
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static org.assertj.core.api.Assertions.assertThat;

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

    private ArchivClient.Ergebnis senden(int status, String inhalt, String contentType)
            throws IOException, InterruptedException {
        archiv.stubFor(post(urlPathEqualTo(ArchivClient.PFAD))
                .willReturn(aResponse().withStatus(status).withHeader("Content-Type", contentType).withBody(inhalt)));
        Path datei = temporaer.resolve("test.pdf");
        Files.writeString(datei, "%PDF-1.4\nsynthetisch\n%%EOF\n");
        ArchivClient client = new ArchivClient(URI.create(archiv.baseUrl()), "test-token", wartungen::add);

        return client.senden(datei, "test.pdf", "synthetischer Test");
    }
}
