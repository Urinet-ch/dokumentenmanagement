package ch.urinet.archiv.verarbeitung.adapter.out.ocr;

import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/** Werkzeug-Dienst-Container für Integrationstests; kein Docker-Zugriff im Anwendungscode. */
final class WerkzeugTestDienst implements AutoCloseable {

    private final String name = "archiv-werkzeuge-test-" + UUID.randomUUID();
    private final URI adresse;

    private WerkzeugTestDienst(Path arbeitsverzeichnis, int hostPort) throws Exception {
        Files.createDirectories(arbeitsverzeichnis);
        String image = WerkzeugImage.sicherstellen();
        List<String> start = new ArrayList<>(List.of("run", "-d", "--name", name,
                "--network", "bridge", "-p", "127.0.0.1:" + hostPort + ":8090", "--memory=1g", "--cpus=0.5",
                "--pids-limit=64", "--read-only", "--cap-drop=ALL", "--security-opt=no-new-privileges",
                "--tmpfs=/tmp:size=16m,mode=1777", "--user", hostId("-u") + ":" + hostId("-g"),
                // Die Tests greifen vom Host-JVM direkt auf den Pfad zu; Docker-Volumes sind dort kein Path.
                "--mount", "type=bind,source=" + arbeitsverzeichnis.toAbsolutePath().normalize() + ",target=/work",
                image));
        try {
            ausfuehren(start.toArray(String[]::new));
            String portAusgabe = ausfuehren("port", name, "8090/tcp").trim();
            String port = portAusgabe.substring(portAusgabe.lastIndexOf(':') + 1);
            adresse = URI.create("http://127.0.0.1:" + port);
            bereit();
        } catch (Exception e) {
            String zustand = "nicht verfügbar";
            try {
                zustand = ausfuehren("inspect", "--format={{json .State}} {{json .NetworkSettings.Ports}}", name);
            } catch (Exception inspectFehler) {
                zustand = inspectFehler.getMessage();
            }
            String protokoll = "";
            try {
                protokoll = ausfuehren("logs", "--tail", "100", name);
            } catch (Exception logFehler) {
                protokoll = logFehler.getMessage();
            }
            try {
                ausfuehren("rm", "-f", name);
            } catch (Exception aufraeumFehler) {
                e.addSuppressed(aufraeumFehler);
            }
            throw new IllegalStateException(e.getMessage() + " (Container: " + zustand
                    + "; Dienst-Log: " + protokoll + ")", e);
        }
    }

    static WerkzeugTestDienst starten(Path arbeitsverzeichnis) throws Exception {
        return mitPortWiederholung(port -> new WerkzeugTestDienst(arbeitsverzeichnis, port));
    }

    @FunctionalInterface
    interface PortStart<T> {
        T starten(int port) throws Exception;
    }

    static <T> T mitPortWiederholung(PortStart<T> start) throws Exception {
        Set<Integer> verwendetePorts = new HashSet<>();
        List<IllegalStateException> fehlversuche = new ArrayList<>();
        for (int versuch = 1; ; versuch++) {
            try {
                return start.starten(freierPort(verwendetePorts));
            } catch (IllegalStateException e) {
                String meldung = e.getMessage();
                if (versuch == 5 || meldung == null
                        || !(meldung.contains("failed to bind host port")
                                && meldung.contains("address already in use")
                                || meldung.contains("port is already allocated"))
                        || (e.getCause() != null && e.getCause().getSuppressed().length > 0)) {
                    fehlversuche.forEach(e::addSuppressed);
                    throw e;
                }
                fehlversuche.add(e);
                Thread.sleep(100L * versuch);
            }
        }
    }

    private static int freierPort(Set<Integer> verwendetePorts) throws IOException {
        for (int versuch = 0; versuch < 50; versuch++) {
            try (ServerSocket socket = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
                int port = socket.getLocalPort();
                if (verwendetePorts.add(port)) {
                    return port;
                }
            }
        }
        throw new IOException("Kein neuer lokaler Port für den Werkzeug-Dienst gefunden");
    }

    static AutoCloseable nebenThreadsStarten() throws Exception {
        String name = "archiv-werkzeuge-nebenlast-" + UUID.randomUUID();
        String code = """
                import threading, time
                for _ in range(35):
                    threading.Thread(target=time.sleep, args=(240,), daemon=True).start()
                print("bereit", flush=True)
                time.sleep(240)
                """;
        ausfuehren("run", "-d", "--name", name, "--network", "none", "--pids-limit=64",
                "--user", hostId("-u") + ":" + hostId("-g"), "--entrypoint", "/usr/bin/python3",
                WerkzeugImage.sicherstellen(), "-c", code);
        try {
            Instant ende = Instant.now().plusSeconds(20);
            while (Instant.now().isBefore(ende)) {
                if (ausfuehren("logs", name).contains("bereit")) {
                    return () -> ausfuehren("rm", "-f", name);
                }
                Thread.sleep(100);
            }
            throw new IllegalStateException("Nebenlast-Testcontainer ist nicht bereit");
        } catch (Exception e) {
            try {
                ausfuehren("rm", "-f", name);
            } catch (Exception cleanup) {
                e.addSuppressed(cleanup);
            }
            throw e;
        }
    }

    URI adresse() {
        return adresse;
    }

    @Override
    public void close() throws Exception {
        try {
            if (System.getenv("CI") != null) {
                ausfuehren("logs", name).lines()
                        .filter(zeile -> zeile.matches(
                                "werkzeug-timeout programm=[a-z0-9-]+ zustand=[RSDTZI?] threads=[0-9]+"
                                        + "|werkzeug-dateifehler stelle=(unbekannt|do_POST|run|workspace|checked_args|source)"
                                        + " zeile=[0-9]+ errno=[A-Z0-9_]+"))
                        .forEach(System.out::println);
            }
        } finally {
            ausfuehren("rm", "-f", name);
        }
    }

    private void bereit() throws Exception {
        HttpClient client = HttpClient.newHttpClient();
        Instant ende = Instant.now().plusSeconds(20);
        while (Instant.now().isBefore(ende)) {
            try {
                HttpResponse<String> antwort = client.send(HttpRequest.newBuilder(adresse.resolve("/health"))
                                .timeout(Duration.ofSeconds(2)).GET().build(), HttpResponse.BodyHandlers.ofString());
                if (antwort.statusCode() == 200 && antwort.body().equals("ok")) {
                    return;
                }
            } catch (IOException ignored) {
                // Der Dienst kann während des Starts noch nicht erreichbar sein.
            }
            Thread.sleep(100);
        }
        throw new IllegalStateException("Werkzeug-Dienst-Testcontainer ist nicht bereit");
    }

    private static String hostId(String flag) throws Exception {
        Process prozess = new ProcessBuilder("id", flag).redirectErrorStream(true).start();
        String ausgabe = new String(prozess.getInputStream().readAllBytes(),
                java.nio.charset.StandardCharsets.UTF_8).trim();
        if (!prozess.waitFor(10, TimeUnit.SECONDS) || prozess.exitValue() != 0) {
            throw new IllegalStateException("Host-uid/gid nicht ermittelbar");
        }
        return ausgabe;
    }

    private static String ausfuehren(String... argumente) throws Exception {
        List<String> befehl = new ArrayList<>(List.of("docker"));
        befehl.addAll(List.of(argumente));
        Path ausgabedatei = Files.createTempFile("werkzeug-docker-", ".log");
        try {
            Process prozess = new ProcessBuilder(befehl).redirectErrorStream(true)
                    .redirectOutput(ausgabedatei.toFile()).start();
            if (!prozess.waitFor(2, TimeUnit.MINUTES)) {
                prozess.destroyForcibly();
                prozess.waitFor();
                throw new IllegalStateException("Docker-Testbefehl überschritt die Zeitgrenze: "
                        + Files.readString(ausgabedatei));
            }
            String ausgabe = Files.readString(ausgabedatei);
            if (prozess.exitValue() != 0) {
                throw new IllegalStateException("Docker-Testbefehl gescheitert (Exit-Code "
                        + prozess.exitValue() + "): " + ausgabe);
            }
            return ausgabe.trim();
        } finally {
            Files.deleteIfExists(ausgabedatei);
        }
    }
}
