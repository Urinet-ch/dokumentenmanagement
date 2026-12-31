package ch.urinet.archiv.gemeinsam;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

public final class MinioBereitschaft {

    private static final Duration VERBINDUNGSFRIST = Duration.ofSeconds(1);
    private static final Duration PRUEFPAUSE = Duration.ofMillis(200);
    private static final String FRIST_ABGELAUFEN = "Objektspeicher MinIO innerhalb der Frist nicht bereit";
    private static final Set<URI> AUSGEFALLENE_ENDPUNKTE = ConcurrentHashMap.newKeySet();

    private MinioBereitschaft() {
    }

    public static void warten(URI endpoint, Duration frist) throws InterruptedException {
        if (AUSGEFALLENE_ENDPUNKTE.contains(endpoint)) {
            throw new IllegalStateException(FRIST_ABGELAUFEN);
        }
        HttpClient client = HttpClient.newBuilder().connectTimeout(VERBINDUNGSFRIST).build();
        long ende = System.nanoTime() + frist.toNanos();
        while (true) {
            long verbleibend = ende - System.nanoTime();
            if (verbleibend <= 0) {
                AUSGEFALLENE_ENDPUNKTE.add(endpoint);
                throw new IllegalStateException(FRIST_ABGELAUFEN);
            }
            if (AUSGEFALLENE_ENDPUNKTE.contains(endpoint)) {
                throw new IllegalStateException(FRIST_ABGELAUFEN);
            }
            HttpRequest anfrage = HttpRequest.newBuilder(endpoint.resolve("/minio/health/ready"))
                    .timeout(Duration.ofNanos(Math.min(verbleibend, VERBINDUNGSFRIST.toNanos())))
                    .GET().build();
            var antwort = client.sendAsync(anfrage, HttpResponse.BodyHandlers.discarding());
            try {
                if (antwort.get(Math.min(verbleibend, VERBINDUNGSFRIST.toNanos()),
                        TimeUnit.NANOSECONDS).statusCode() == 200) {
                    return;
                }
            } catch (TimeoutException e) {
                // MinIO kann während des Starts noch nicht antworten.
            } catch (ExecutionException e) {
                if (!(e.getCause() instanceof IOException)) {
                    throw new IllegalStateException("Objektspeicher MinIO: Bereitschaftsprüfung fehlgeschlagen",
                            e.getCause());
                }
            } finally {
                antwort.cancel(true);
            }
            verbleibend = ende - System.nanoTime();
            if (verbleibend > 0) {
                TimeUnit.NANOSECONDS.sleep(Math.min(verbleibend, PRUEFPAUSE.toNanos()));
            }
        }
    }
}
