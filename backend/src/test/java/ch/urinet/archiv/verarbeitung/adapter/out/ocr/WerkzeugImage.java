package ch.urinet.archiv.verarbeitung.adapter.out.ocr;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.concurrent.TimeUnit;

/**
 * Baut die Stufe {@code werkzeuge} aus {@code Dockerfile.jvm}. Der Tag enthält die Hashes des Dockerfiles und des
 * Dienstes, damit Tests nur ein passendes Image wiederverwenden. Ein vorgebautes CI-Image erhält den aktuellen Dienst;
 * andernfalls wird die Stufe vollständig gebaut.
 */
public final class WerkzeugImage {

    private static final String NAME_PREFIX = "urinet-archiv-werkzeuge:";
    private static final Path DOCKERFILE = Path.of("src/main/docker/Dockerfile.jvm");
    private static final Path DIENST = DOCKERFILE.resolveSibling("werkzeug-dienst.py");

    private WerkzeugImage() {
    }

    public static synchronized String sicherstellen() throws IOException, InterruptedException {
        return sicherstellen(DOCKERFILE, DIENST, "docker");
    }

    static String sicherstellen(Path dockerfile, Path dienst, String docker) throws IOException, InterruptedException {
        String name = imageName(dockerfile, dienst);
        if (vorhanden(docker, name)) {
            return name;
        }

        String basis = imageName(dockerfile, null);
        boolean ableiten = vorhanden(docker, basis);
        var bauBefehl = new java.util.ArrayList<String>(
                java.util.List.of(docker, "build", "-q"));
        if (ableiten) {
            bauBefehl.addAll(java.util.List.of("--network=none", "-f", "-", "-t", name, dienst.getParent().toString()));
        } else {
            bauBefehl.addAll(java.util.List.of("--target", "werkzeuge", "-t", name, "-f",
                    dockerfile.toString(), dockerfile.getParent().toString()));
        }
        Process bau = new ProcessBuilder(bauBefehl)
                .redirectErrorStream(true)
                .redirectOutput(ProcessBuilder.Redirect.INHERIT)
                .start();
        try (var eingabe = bau.getOutputStream()) {
            if (ableiten) {
                eingabe.write(("FROM " + basis + "\nCOPY --chmod=0555 " + dienst.getFileName()
                        + " /usr/local/bin/werkzeug-dienst.py\n").getBytes(StandardCharsets.UTF_8));
            }
        }
        if (!bau.waitFor(30, TimeUnit.MINUTES)) {
            bau.destroyForcibly();
            throw new IllegalStateException("Werkzeug-Image nicht gebaut (Docker nötig, siehe backend/README.md)");
        }
        if (bau.exitValue() != 0) {
            throw new IllegalStateException("Werkzeug-Image nicht gebaut (Docker nötig, siehe backend/README.md)");
        }
        return name;
    }

    private static boolean vorhanden(String docker, String name) throws IOException, InterruptedException {
        Process pruefung = new ProcessBuilder(docker, "image", "inspect", "--format={{.Id}}", name)
                .redirectErrorStream(true)
                .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                .start();
        if (!pruefung.waitFor(2, TimeUnit.MINUTES)) {
            pruefung.destroyForcibly();
            throw new IllegalStateException("Werkzeug-Image nicht geprüft (Docker nötig, siehe backend/README.md)");
        }
        return pruefung.exitValue() == 0;
    }

    static String imageName(Path dockerfile, Path dienst) throws IOException {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            digest.update(Files.readAllBytes(dockerfile));
            if (dienst != null) {
                digest.update(Files.readAllBytes(dienst));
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
