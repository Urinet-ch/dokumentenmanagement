package ch.urinet.archiv.verarbeitung.adapter.out.ocr;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/** Werkzeug-Dienst-Container für Integrationstests; kein Docker-Zugriff im Anwendungscode. */
final class WerkzeugTestDienst implements AutoCloseable {

    private final String name = "archiv-werkzeuge-test-" + UUID.randomUUID();
    private final URI adresse;

    private WerkzeugTestDienst(Path arbeitsverzeichnis) throws Exception {
        Files.createDirectories(arbeitsverzeichnis);
        String image = WerkzeugImage.sicherstellen();
        List<String> start = new ArrayList<>(List.of("run", "-d", "--name", name,
                "--network", "bridge", "-p", "127.0.0.1::8090", "--memory=384m", "--cpus=0.5",
                "--pids-limit=64", "--read-only", "--cap-drop=ALL", "--security-opt=no-new-privileges",
                "--tmpfs=/tmp:size=16m,mode=1777", "--user", hostId("-u") + ":" + hostId("-g"),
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
                protokoll = ausfuehren("logs", name);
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
        for (int versuch = 1; ; versuch++) {
            try {
                return new WerkzeugTestDienst(arbeitsverzeichnis);
            } catch (IllegalStateException e) {
                String meldung = e.getMessage();
                if (versuch == 5 || meldung == null
                        || !meldung.contains("failed to bind host port")
                        || !meldung.contains("address already in use")) {
                    throw e;
                }
                Thread.sleep(100L * versuch);
            }
        }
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
                Thread.sleep(100);
            }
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
        Process prozess = new ProcessBuilder(befehl).redirectErrorStream(true).start();
        String ausgabe = new String(prozess.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        if (!prozess.waitFor(2, TimeUnit.MINUTES)) {
            prozess.destroyForcibly();
            throw new IllegalStateException("Docker-Testbefehl überschritt die Zeitgrenze");
        }
        if (prozess.exitValue() != 0) {
            throw new IllegalStateException("Docker-Testbefehl gescheitert: " + ausgabe);
        }
        return ausgabe.trim();
    }
}
