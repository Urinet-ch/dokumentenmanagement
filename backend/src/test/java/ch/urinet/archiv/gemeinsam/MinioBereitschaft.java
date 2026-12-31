package ch.urinet.archiv.gemeinsam;

import java.io.BufferedReader;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

public final class MinioBereitschaft {

    private static final Duration VERBINDUNGSFRIST = Duration.ofSeconds(1);
    private static final Duration PRUEFPAUSE = Duration.ofMillis(200);

    /** Endpunkte nach abgelaufener Frist mit der vollständigen Meldung; sie scheitern im selben Prozess sofort. */
    private static final Map<URI, String> AUSGEFALLEN = new ConcurrentHashMap<>();

    private MinioBereitschaft() {
    }

    public static void warten(URI endpoint, Duration frist) throws InterruptedException {
        ausgefallenPruefen(endpoint);
        HttpClient client = HttpClient.newBuilder().connectTimeout(VERBINDUNGSFRIST).build();
        long ende = System.nanoTime() + frist.toNanos();
        String letzterBefund = "keine Antwort";
        while (true) {
            long verbleibend = ende - System.nanoTime();
            if (verbleibend <= 0) {
                String meldung = "Objektspeicher MinIO innerhalb der Frist nicht bereit"
                        + "; Endpunkt: " + endpunktOhneZugangsdaten(endpoint) + "; letzter Befund: " + letzterBefund
                        + "; Container: " + containerZustand();
                AUSGEFALLEN.putIfAbsent(endpoint, meldung);
                throw new IllegalStateException(meldung);
            }
            ausgefallenPruefen(endpoint);
            HttpRequest anfrage = HttpRequest.newBuilder(endpoint.resolve("/minio/health/ready"))
                    .timeout(Duration.ofNanos(Math.min(verbleibend, VERBINDUNGSFRIST.toNanos())))
                    .GET().build();
            var antwort = client.sendAsync(anfrage, HttpResponse.BodyHandlers.discarding());
            try {
                int status = antwort.get(Math.min(verbleibend, VERBINDUNGSFRIST.toNanos()),
                        TimeUnit.NANOSECONDS).statusCode();
                if (status == 200) {
                    return;
                }
                letzterBefund = "HTTP " + status;
            } catch (TimeoutException e) {
                letzterBefund = "Zeitüberschreitung";
            } catch (ExecutionException e) {
                if (!(e.getCause() instanceof IOException)) {
                    throw new IllegalStateException("Objektspeicher MinIO: Bereitschaftsprüfung fehlgeschlagen",
                            e.getCause());
                }
                letzterBefund = e.getCause().getClass().getSimpleName();
            } finally {
                antwort.cancel(true);
            }
            verbleibend = ende - System.nanoTime();
            if (verbleibend > 0) {
                TimeUnit.NANOSECONDS.sleep(Math.min(verbleibend, PRUEFPAUSE.toNanos()));
            }
        }
    }

    private static void ausgefallenPruefen(URI endpoint) {
        String meldung = AUSGEFALLEN.get(endpoint);
        if (meldung != null) {
            throw new IllegalStateException(meldung);
        }
    }

    private static String endpunktOhneZugangsdaten(URI endpoint) {
        return endpoint.getScheme() + "://" + endpoint.getHost()
                + (endpoint.getPort() < 0 ? "" : ":" + endpoint.getPort());
    }

    private static String containerZustand() throws InterruptedException {
        return containerZustand(List.of("docker", "ps", "-a", "--filter",
                "label=com.docker.compose.service=minio", "--filter", "name=urinet-archiv-dev-",
                "--format", "{{.Names}} | {{.State}} | {{.Status}} | {{.Ports}}"));
    }

    static String containerZustand(List<String> befehl) throws InterruptedException {
        Process prozess;
        try {
            prozess = new ProcessBuilder(befehl)
                    .redirectError(ProcessBuilder.Redirect.DISCARD).start();
        } catch (IOException e) {
            return "Docker-Abfrage nicht verfügbar";
        }
        FutureTask<String> ausgabe = new FutureTask<>(() -> {
            StringBuilder text = new StringBuilder();
            try (BufferedReader leser = prozess.inputReader()) {
                String zeile;
                while ((zeile = leser.readLine()) != null) {
                    if (text.length() < 8192) {
                        text.append(zeile, 0, Math.min(zeile.length(), 8192 - text.length())).append('\n');
                    }
                }
            }
            return text.toString().strip();
        });
        Thread.ofVirtual().start(ausgabe);
        try {
            if (!prozess.waitFor(2, TimeUnit.SECONDS)) {
                return "Docker-Abfrage: Zeitüberschreitung";
            }
            if (prozess.exitValue() != 0) {
                return "Docker-Abfrage fehlgeschlagen (Exit " + prozess.exitValue() + ")";
            }
            String text = ausgabe.get(1, TimeUnit.SECONDS);
            return text.isEmpty() ? "kein passender MinIO-Container gefunden" : text;
        } catch (ExecutionException | TimeoutException e) {
            return "Docker-Ausgabe nicht verfügbar";
        } finally {
            prozess.destroyForcibly();
            ausgabe.cancel(true);
        }
    }
}
