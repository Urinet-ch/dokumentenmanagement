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
        if (!"http".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null
                || !KlassifizierungKommando.LOKALE_HOSTS.contains(uri.getHost().toLowerCase(java.util.Locale.ROOT))) {
            return false;
        }
        int port = uri.getPort() < 0 ? 80 : uri.getPort();
        if (port < 1 || port > 65535) {
            return false;
        }

        Process prozess;
        try {
            prozess = prozessStarter.starten(List.of("lsof", "-nP", "-iTCP:" + port, "-sTCP:LISTEN", "-F", "L"));
        } catch (IOException e) {
            return false;
        }
        try {
            if (!prozess.waitFor(FRIST.toMillis(), TimeUnit.MILLISECONDS)) {
                prozess.destroyForcibly();
                return false;
            }
            if (prozess.exitValue() != 0) {
                return false;
            }
            byte[] daten;
            try (var ausgabe = prozess.getInputStream()) {
                daten = ausgabe.readNBytes(MAX_AUSGABE + 1);
            }
            if (daten.length > MAX_AUSGABE) {
                return false;
            }
            String benutzer = System.getProperty("user.name");
            if (benutzer == null || benutzer.isBlank()) {
                return false;
            }
            List<String> eigentuemer = new ArrayList<>();
            for (String zeile : new String(daten, StandardCharsets.UTF_8).split("\\R")) {
                if (zeile.startsWith("L") && zeile.length() > 1) {
                    eigentuemer.add(zeile.substring(1));
                }
            }
            return !eigentuemer.isEmpty() && eigentuemer.stream().allMatch(benutzer::equals);
        } catch (IOException e) {
            prozess.destroyForcibly();
            return false;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            prozess.destroyForcibly();
            return false;
        }
    }
}
