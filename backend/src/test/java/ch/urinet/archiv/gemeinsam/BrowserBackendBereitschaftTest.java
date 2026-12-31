package ch.urinet.archiv.gemeinsam;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BrowserBackendBereitschaftTest {
    @Test
    void meldetContainerstatusUndAusfallDerDockerAbfrage() throws Exception {
        assertThat(MinioBereitschaft.containerZustand(List.of("printf", "%s\\n",
                "minio-test | exited | Exited (137) | 9000/tcp")))
                .isEqualTo("minio-test | exited | Exited (137) | 9000/tcp");
        assertThat(MinioBereitschaft.containerZustand(List.of("/nicht-vorhandener-docker-befehl")))
                .isEqualTo("Docker-Abfrage nicht verfügbar");
    }

    @Test
    void wartetBeiVerbindungssperreBisMinioErreichbarIst() throws Exception {
        int port;
        try (ServerSocket socket = new ServerSocket(0)) {
            port = socket.getLocalPort();
        }
        var server = new AtomicReference<HttpServer>();
        Object schloss = new Object();
        CountDownLatch bereit = new CountDownLatch(1);
        ScheduledExecutorService terminplaner = Executors.newSingleThreadScheduledExecutor();
        Runnable starten = () -> {
            synchronized (schloss) {
                if (server.get() == null) {
                    HttpServer bereitgestellterServer;
                    try {
                        bereitgestellterServer = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 0);
                    } catch (IOException e) {
                        throw new IllegalStateException(e);
                    }
                    bereitgestellterServer.createContext("/minio/health/ready", austausch -> {
                        austausch.sendResponseHeaders(200, -1);
                        austausch.close();
                    });
                    bereitgestellterServer.start();
                    server.set(bereitgestellterServer);
                    bereit.countDown();
                }
            }
        };
        var startauftrag = terminplaner.schedule(starten, 600, TimeUnit.MILLISECONDS);
        long beginn = System.nanoTime();
        try {
            MinioBereitschaft.warten(URI.create("http://127.0.0.1:" + port), Duration.ofSeconds(5));
            assertThat(bereit.await(0, TimeUnit.MILLISECONDS)).isTrue();
            assertThat(Duration.ofNanos(System.nanoTime() - beginn)).isGreaterThanOrEqualTo(Duration.ofMillis(500));
        } finally {
            startauftrag.cancel(false);
            terminplaner.shutdownNow();
            terminplaner.awaitTermination(1, TimeUnit.SECONDS);
            HttpServer bereitgestellterServer = server.get();
            if (bereitgestellterServer != null) {
                bereitgestellterServer.stop(0);
            }
        }
    }

    @Test
    void wartetBisMinioBereitIst() throws Exception {
        AtomicInteger anfragen = new AtomicInteger();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/minio/health/ready", austausch -> {
            austausch.sendResponseHeaders(anfragen.incrementAndGet() < 3 ? 503 : 200, -1);
            austausch.close();
        });
        server.start();
        try {
            MinioBereitschaft.warten(endpoint(server), Duration.ofSeconds(5));
            assertThat(anfragen).hasValue(3);
        } finally {
            server.stop(0);
        }
    }

    @Test
    void meldetNichtBereitenObjektspeicherOhneZugangsdaten() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/minio/health/ready", austausch -> {
            austausch.sendResponseHeaders(503, -1);
            austausch.close();
        });
        server.start();
        try {
            URI adresse = URI.create("http://benutzer:geheim@127.0.0.1:" + server.getAddress().getPort()
                    + "/pfad?token=geheim");
            assertThatThrownBy(() -> MinioBereitschaft.warten(adresse, Duration.ofMillis(400)))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageStartingWith("Objektspeicher MinIO innerhalb der Frist nicht bereit")
                    .hasMessageContaining("http://127.0.0.1:" + server.getAddress().getPort())
                    .hasMessageContaining("HTTP 503")
                    .hasMessageContaining("Container:")
                    .hasMessageNotContaining("benutzer")
                    .hasMessageNotContaining("geheim")
                    .hasMessageNotContaining("token")
                    .hasNoCause();
        } finally {
            server.stop(0);
        }
    }

    @Test
    void meldetNichtErreichbarenObjektspeicher() throws Exception {
        int port;
        try (ServerSocket socket = new ServerSocket(0)) {
            port = socket.getLocalPort();
        }
        assertThatThrownBy(() -> MinioBereitschaft.warten(URI.create("http://127.0.0.1:" + port),
                Duration.ofMillis(400)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageStartingWith("Objektspeicher MinIO innerhalb der Frist nicht bereit")
                .hasMessageContaining("http://127.0.0.1:" + port)
                .hasMessageContaining("ConnectException")
                .hasMessageContaining("Container:")
                .hasNoCause();
    }

    @Test
    void begrenztAuchWartenAufEineAntwort() throws Exception {
        try (ServerSocket socket = new ServerSocket(0)) {
            long start = System.nanoTime();
            assertThatThrownBy(() -> MinioBereitschaft.warten(
                    URI.create("http://127.0.0.1:" + socket.getLocalPort()), Duration.ofMillis(400)))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageStartingWith("Objektspeicher MinIO innerhalb der Frist nicht bereit");
            assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(5));
        }
    }

    @Test
    void begrenztAuchUnvollstaendigeAntworten() throws Exception {
        try (ServerSocket socket = new ServerSocket(0); var dienst = Executors.newSingleThreadExecutor()) {
            CountDownLatch freigabe = new CountDownLatch(1);
            dienst.submit(() -> {
                try (var verbindung = socket.accept()) {
                    verbindung.getOutputStream().write(
                            "HTTP/1.1 200 OK\r\nContent-Length: 100\r\n\r\n".getBytes(StandardCharsets.US_ASCII));
                    verbindung.getOutputStream().flush();
                    freigabe.await(10, TimeUnit.SECONDS);
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            });
            try {
                long start = System.nanoTime();
                assertThatThrownBy(() -> MinioBereitschaft.warten(
                        URI.create("http://127.0.0.1:" + socket.getLocalPort()), Duration.ofMillis(400)))
                        .isInstanceOf(IllegalStateException.class);
                assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(5));
            } finally {
                freigabe.countDown();
            }
        }
    }

    private static URI endpoint(HttpServer server) {
        return URI.create("http://127.0.0.1:" + server.getAddress().getPort());
    }
}
