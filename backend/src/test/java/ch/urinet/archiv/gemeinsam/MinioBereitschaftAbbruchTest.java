package ch.urinet.archiv.gemeinsam;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.net.URI;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;

class MinioBereitschaftAbbruchTest {

    @Test
    void abgelaufeneFristGiltNurFuerDenselbenEndpunkt() throws Exception {
        AtomicInteger fehlerhafteAnfragen = new AtomicInteger();
        AtomicInteger erfolgreicheAnfragen = new AtomicInteger();
        HttpServer ausgefallen = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        HttpServer bereit = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        ausgefallen.createContext("/minio/health/ready", austausch -> {
            fehlerhafteAnfragen.incrementAndGet();
            austausch.sendResponseHeaders(503, -1);
            austausch.close();
        });
        bereit.createContext("/minio/health/ready", austausch -> {
            erfolgreicheAnfragen.incrementAndGet();
            austausch.sendResponseHeaders(200, -1);
            austausch.close();
        });
        ausgefallen.start();
        bereit.start();
        try {
            URI endpoint = URI.create("http://127.0.0.1:" + ausgefallen.getAddress().getPort());
            Throwable erster = catchThrowable(() -> MinioBereitschaft.warten(endpoint, Duration.ofMillis(400)));
            assertThat(erster).isInstanceOf(IllegalStateException.class)
                    .hasMessageStartingWith("Objektspeicher MinIO innerhalb der Frist nicht bereit")
                    .hasMessageContaining("Endpunkt: " + endpoint)
                    .hasMessageContaining("HTTP 503")
                    .hasMessageContaining("Container: ");
            int anfragenNachFrist = fehlerhafteAnfragen.get();
            assertThat(anfragenNachFrist).isPositive();

            long start = System.nanoTime();
            assertThatThrownBy(() -> MinioBereitschaft.warten(endpoint, Duration.ofSeconds(5)))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessage(erster.getMessage());
            assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(1));
            assertThat(fehlerhafteAnfragen).hasValue(anfragenNachFrist);

            MinioBereitschaft.warten(URI.create("http://127.0.0.1:" + bereit.getAddress().getPort()),
                    Duration.ofSeconds(5));
            assertThat(erfolgreicheAnfragen).hasValue(1);
        } finally {
            ausgefallen.stop(0);
            bereit.stop(0);
        }
    }
}
