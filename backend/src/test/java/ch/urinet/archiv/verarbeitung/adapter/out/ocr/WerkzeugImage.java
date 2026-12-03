package ch.urinet.archiv.verarbeitung.adapter.out.ocr;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.concurrent.TimeUnit;

/**
 * Verwendet das Image der Stufe {@code werkzeuge} aus {@code Dockerfile.jvm} (ohne Build-Kontext, die Stufe kopiert
 * nichts). Der Tag enthält den SHA-256 des Dockerfiles, damit Tests ein vorgebautes, passendes Image wiederverwenden;
 * der statische Tag bleibt für die Quarkus-Testkonfiguration erhalten. Die Tests rufen die Werkzeuge darin per
 * {@code docker run} auf (Container-Modus), damit sie auf jedem Rechner mit Docker dieselben Versionen nutzen wie das
 * Image der VPS.
 */
public final class WerkzeugImage {

    private static final String NAME_PREFIX = "urinet-archiv-werkzeuge:";
    private static final String TEST_NAME = "urinet-archiv-werkzeuge:test";
    private static final Path DOCKERFILE = Path.of("src/main/docker/Dockerfile.jvm");

    private WerkzeugImage() {
    }

    public static synchronized String sicherstellen() throws IOException, InterruptedException {
        return sicherstellen(DOCKERFILE, "docker");
    }

    static String sicherstellen(Path dockerfile, String docker) throws IOException, InterruptedException {
        String name = imageName(dockerfile);
        Process pruefung = new ProcessBuilder(docker, "image", "inspect", "--format={{.Id}}", name)
                .redirectErrorStream(true)
                .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                .start();
        if (!pruefung.waitFor(2, TimeUnit.MINUTES)) {
            pruefung.destroyForcibly();
            throw new IllegalStateException("Werkzeug-Image nicht geprüft (Docker nötig, siehe backend/README.md)");
        }
        if (pruefung.exitValue() == 0) {
            testAliasSetzen(docker, name);
            return name;
        }

        Process bau = new ProcessBuilder(docker, "build", "-q", "--target", "werkzeuge", "-t", name,
                "-t", TEST_NAME, "-")
                .redirectInput(dockerfile.toFile())
                .redirectErrorStream(true)
                .redirectOutput(ProcessBuilder.Redirect.INHERIT)
                .start();
        if (!bau.waitFor(30, TimeUnit.MINUTES)) {
            bau.destroyForcibly();
            throw new IllegalStateException("Werkzeug-Image nicht gebaut (Docker nötig, siehe backend/README.md)");
        }
        if (bau.exitValue() != 0) {
            throw new IllegalStateException("Werkzeug-Image nicht gebaut (Docker nötig, siehe backend/README.md)");
        }
        return name;
    }

    private static void testAliasSetzen(String docker, String name) throws IOException, InterruptedException {
        Process tag = new ProcessBuilder(docker, "tag", name, TEST_NAME)
                .redirectErrorStream(true)
                .redirectOutput(ProcessBuilder.Redirect.INHERIT)
                .start();
        if (!tag.waitFor(2, TimeUnit.MINUTES)) {
            tag.destroyForcibly();
            throw new IllegalStateException("Werkzeug-Image nicht bereitgestellt (Docker nötig, siehe backend/README.md)");
        }
        if (tag.exitValue() != 0) {
            throw new IllegalStateException("Werkzeug-Image nicht bereitgestellt (Docker nötig, siehe backend/README.md)");
        }
    }

    static String imageName(Path dockerfile) throws IOException {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(dockerfile));
            return NAME_PREFIX + HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 ist nicht verfügbar", e);
        }
    }

    static String dockerAusgabe(String... argumente) throws IOException, InterruptedException {
        var befehl = new java.util.ArrayList<String>();
        befehl.add("docker");
        befehl.addAll(java.util.List.of(argumente));
        Process p = new ProcessBuilder(befehl).redirectErrorStream(true).start();
        String ausgabe = new String(p.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        p.waitFor(2, TimeUnit.MINUTES);
        return ausgabe.trim();
    }
}
