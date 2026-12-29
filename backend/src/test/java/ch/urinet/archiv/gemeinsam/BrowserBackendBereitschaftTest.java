package ch.urinet.archiv.gemeinsam;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BrowserBackendBereitschaftTest {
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
            BrowserBackendTest.aufMinioWarten(endpoint(server), Duration.ofSeconds(5));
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
            assertThatThrownBy(() -> BrowserBackendTest.aufMinioWarten(endpoint(server), Duration.ofMillis(400)))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessage("Objektspeicher MinIO innerhalb der Frist nicht bereit")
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
        assertThatThrownBy(() -> BrowserBackendTest.aufMinioWarten(URI.create("http://127.0.0.1:" + port),
                Duration.ofMillis(400)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Objektspeicher MinIO innerhalb der Frist nicht bereit")
                .hasNoCause();
    }

    @Test
    void begrenztAuchWartenAufEineAntwort() throws Exception {
        try (ServerSocket socket = new ServerSocket(0)) {
            long start = System.nanoTime();
            assertThatThrownBy(() -> BrowserBackendTest.aufMinioWarten(
                    URI.create("http://127.0.0.1:" + socket.getLocalPort()), Duration.ofMillis(400)))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessage("Objektspeicher MinIO innerhalb der Frist nicht bereit");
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
                assertThatThrownBy(() -> BrowserBackendTest.aufMinioWarten(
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
