package ch.urinet.archiv.verarbeitung.adapter.out.ocr;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.concurrent.TimeUnit;

/**
 * Baut die Stufe {@code werkzeuge} aus {@code Dockerfile.jvm}. Der Tag enthält die Hashes des Dockerfiles und des
 * Dienstes, damit Tests nur ein passendes Image wiederverwenden. Der Build ist derselbe wie für den Produktionsdienst.
 */
public final class WerkzeugImage {

    private static final String NAME_PREFIX = "urinet-archiv-werkzeuge:";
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
            return name;
        }

        var bauBefehl = new java.util.ArrayList<String>(
                java.util.List.of(docker, "build", "-q", "--target", "werkzeuge", "-t", name));
        if (dockerfile.equals(DOCKERFILE)) {
            bauBefehl.addAll(java.util.List.of("-f", dockerfile.toString(), dockerfile.getParent().toString()));
        } else {
            bauBefehl.add("-");
        }
        Process bau = new ProcessBuilder(bauBefehl)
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

    static String imageName(Path dockerfile) throws IOException {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            digest.update(Files.readAllBytes(dockerfile));
            if (dockerfile.equals(DOCKERFILE)) {
                digest.update(Files.readAllBytes(Path.of("src/main/docker/werkzeug-dienst.py")));
            }
            byte[] hash = digest.digest();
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
