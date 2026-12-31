package ch.urinet.archiv.gemeinsam;

import ch.urinet.archiv.gemeinsam.adapter.in.health.OidcBereitschaftWaechter;
import ch.urinet.archiv.gemeinsam.adapter.in.health.OidcJwksBereitschaft;
import com.sun.net.httpserver.HttpServer;
import org.eclipse.microprofile.health.HealthCheckResponse;
import org.junit.jupiter.api.Test;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

class OidcJwksBereitschaftUnitTest {

    @Test
    void tenantAusMeldetBereitOhneJwksPruefung() {
        var bereitschaft = new OidcJwksBereitschaft(true, false,
                Optional.empty(), Optional.empty(), Duration.ofSeconds(5));

        assertThat(bereitschaft.call().getStatus()).isEqualTo(HealthCheckResponse.Status.UP);
    }

    @Test
    void leereJwksSchluesselMeldenOidcFehlercode() throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/certs", austausch -> {
            byte[] antwort = "{\"keys\":[]}".getBytes(StandardCharsets.UTF_8);
            austausch.sendResponseHeaders(200, antwort.length);
            try (var ausgabe = austausch.getResponseBody()) {
                ausgabe.write(antwort);
            }
        });
        server.start();
        try {
            var bereitschaft = new OidcJwksBereitschaft(true, true,
                    Optional.of("http://127.0.0.1:" + server.getAddress().getPort()),
                    Optional.of("certs"), Duration.ofSeconds(5));

            var antwort = bereitschaft.call();
            assertThat(antwort.getStatus()).isEqualTo(HealthCheckResponse.Status.DOWN);
            assertThat(antwort.getData()).hasValueSatisfying(daten ->
                    assertThat(daten).containsEntry("fehlercode", OidcBereitschaftWaechter.FEHLERCODE));
        } finally {
            server.stop(0);
        }
    }

    @Test
    void antwortkoerperOhneAntwortWirdDurchGesamtfristAbgebrochen() throws Exception {
        try (ServerSocket server = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
            CountDownLatch antwortkopfGesendet = new CountDownLatch(1);
            AtomicReference<Socket> gegenstelle = new AtomicReference<>();
            Thread peer = Thread.ofPlatform().daemon().start(() -> {
                try (Socket socket = server.accept()) {
                    gegenstelle.set(socket);
                    BufferedInputStream eingang = new BufferedInputStream(socket.getInputStream());
                    int zustand = 0;
                    while (zustand < 4) {
                        int zeichen = eingang.read();
                        if (zeichen < 0) {
                            return;
                        }
                        zustand = switch (zustand) {
                            case 0 -> zeichen == '\r' ? 1 : 0;
                            case 1 -> zeichen == '\n' ? 2 : 0;
                            case 2 -> zeichen == '\r' ? 3 : 0;
                            case 3 -> zeichen == '\n' ? 4 : 0;
                            default -> zustand;
                        };
                    }
                    socket.getOutputStream().write(("HTTP/1.1 200 OK\r\n"
                            + "Content-Length: 128\r\nConnection: keep-alive\r\n\r\n")
                            .getBytes(StandardCharsets.US_ASCII));
                    socket.getOutputStream().flush();
                    antwortkopfGesendet.countDown();
                    socket.getInputStream().read();
                } catch (IOException ignored) {
                    // Der Client schliesst die Verbindung nach Ablauf seiner Frist.
                }
            });
            try {
                var bereitschaft = new OidcJwksBereitschaft(true, true,
                        Optional.of("http://127.0.0.1:" + server.getLocalPort()), Optional.of("certs"),
                        Duration.ofMillis(250));
                long start = System.nanoTime();

                assertTimeoutPreemptively(Duration.ofSeconds(2), () ->
                        assertThat(bereitschaft.call().getStatus()).isEqualTo(HealthCheckResponse.Status.DOWN));

                assertThat(antwortkopfGesendet.await(1, TimeUnit.SECONDS)).isTrue();
                assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(2));
            } finally {
                Socket socket = gegenstelle.get();
                if (socket != null) {
                    socket.close();
                }
                server.close();
                peer.join(1000);
            }
        }
    }
}
