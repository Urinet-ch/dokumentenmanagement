package ch.urinet.archiv.verarbeitung.adapter.in.kommando;

import jakarta.enterprise.context.ApplicationScoped;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/** Prüft vor jeder Abholung, ob der lokale Modellport dem angemeldeten Benutzer gehört. */
@ApplicationScoped
public class ModellPortPruefung {

    private static final int MAX_AUSGABE = 4096;
    private static final Duration FRIST = Duration.ofSeconds(5);

    @FunctionalInterface
    interface ProzessStarter {
        Process starten(List<String> argumente) throws IOException;
    }

    private final ProzessStarter prozessStarter;

    public ModellPortPruefung() {
        this(argumente -> new ProcessBuilder(argumente).redirectError(ProcessBuilder.Redirect.DISCARD).start());
    }

    ModellPortPruefung(ProzessStarter prozessStarter) {
        this.prozessStarter = prozessStarter;
    }

    public boolean gehoertDemBenutzer(String modellAdresse) {
        URI uri;
        try {
            uri = URI.create(modellAdresse.strip());
        } catch (IllegalArgumentException | NullPointerException e) {
            return false;
        }
        if (!"http".equalsIgnoreCase(uri.getScheme()) || !"127.0.0.1".equals(uri.getHost())
                || uri.getUserInfo() != null || uri.getPort() < 1) {
            return false;
        }
        int port = uri.getPort();
        if (port > 65535) {
            return false;
        }

        Process prozess;
        try {
            prozess = prozessStarter.starten(
                    List.of("lsof", "-nP", "-iTCP:" + port, "-sTCP:LISTEN", "-F", "nL"));
        } catch (IOException e) {
            return false;
        }
        try {
            try (var eingabe = prozess.getOutputStream();
                 var ausgabe = prozess.getInputStream();
                 var fehler = prozess.getErrorStream()) {
                eingabe.close();
                if (!prozess.waitFor(FRIST.toMillis(), TimeUnit.MILLISECONDS) || prozess.exitValue() != 0) {
                    return false;
                }
                byte[] daten = ausgabe.readNBytes(MAX_AUSGABE + 1);
                if (daten.length > MAX_AUSGABE) {
                    return false;
                }
                String benutzer = System.getProperty("user.name");
                if (benutzer == null || benutzer.isBlank()) {
                    return false;
                }
                boolean gefunden = false;
                String eigentuemer = null;
                String erwarteterEndpunkt = "127.0.0.1:" + port;
                for (String zeile : new String(daten, StandardCharsets.UTF_8).split("\\R")) {
                    if (zeile.startsWith("L")) {
                        eigentuemer = zeile.substring(1);
                    } else if (zeile.startsWith("n")) {
                        if (!benutzer.equals(eigentuemer) || !erwarteterEndpunkt.equals(zeile.substring(1))) {
                            return false;
                        }
                        gefunden = true;
                    }
                }
                return gefunden;
            }
        } catch (IOException e) {
            return false;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        } finally {
            if (prozess.isAlive()) {
                beenden(prozess);
            }
        }
    }

    private static void beenden(Process prozess) {
        prozess.destroyForcibly();
        long ende = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        boolean unterbrochen = false;
        try {
            while (prozess.isAlive()) {
                long rest = ende - System.nanoTime();
                if (rest <= 0) {
                    break;
                }
                try {
                    prozess.waitFor(rest, TimeUnit.NANOSECONDS);
                } catch (InterruptedException e) {
                    unterbrochen = true;
                }
            }
        } finally {
            if (unterbrochen) {
                Thread.currentThread().interrupt();
            }
        }
    }
}
