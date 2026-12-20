package ch.urinet.archiv.verarbeitung.adapter.out.ocr;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

class WerkzeugImageDockerTest {

    @TempDir
    Path verzeichnis;

    @Test
    void ciImageMitAltemDienstWirdAktualisiertUndVollbauBleibtMoeglich() throws Exception {
        String original = WerkzeugImage.sicherstellen();
        Path dockerfile = verzeichnis.resolve("Dockerfile.jvm");
        Path dienst = verzeichnis.resolve("werkzeug-dienst.py");
        Files.writeString(dockerfile, "# " + verzeichnis.getFileName() + "\nFROM " + original
                + " AS werkzeuge\nCOPY --chmod=0555 werkzeug-dienst.py /usr/local/bin/werkzeug-dienst.py\n");
        Files.writeString(dienst, "alter Dienst\n");
        String basis = WerkzeugImage.imageName(dockerfile, null);
        String abgeleitet = null;
        String vollbau = null;
        boolean basisErstellt = false;
        try {
            docker("build", "-q", "--target", "werkzeuge", "-t", basis, "-f",
                    dockerfile.toString(), verzeichnis.toString());
            basisErstellt = true;
            Files.copy(Path.of("src/main/docker/werkzeug-dienst.py"), dienst, StandardCopyOption.REPLACE_EXISTING);
            long start = System.nanoTime();
            abgeleitet = WerkzeugImage.sicherstellen(dockerfile, dienst, "docker");
            long ableitungMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
            String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(dienst)));
            assertThat(docker("run", "--rm", "--entrypoint", "sha256sum", abgeleitet,
                    "/usr/local/bin/werkzeug-dienst.py")).isEqualTo(hash + "  /usr/local/bin/werkzeug-dienst.py");
            assertThat(docker("run", "--rm", "--entrypoint", "stat", abgeleitet, "-c", "%u:%g:%a",
                    "/usr/local/bin/werkzeug-dienst.py")).isEqualTo("0:0:555");
            assertThat(docker("image", "inspect", "--format={{json .Config.User}} {{json .Config.Entrypoint}} "
                    + "{{json .Config.Cmd}}", abgeleitet))
                    .isEqualTo(docker("image", "inspect", "--format={{json .Config.User}} "
                            + "{{json .Config.Entrypoint}} {{json .Config.Cmd}}", basis));

            docker("image", "rm", "-f", basis);
            basisErstellt = false;
            Files.writeString(dienst, "Dienst aus Vollbau\n");
            start = System.nanoTime();
            vollbau = WerkzeugImage.sicherstellen(dockerfile, dienst, "docker");
            long vollbauMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
            assertThat(docker("run", "--rm", "--entrypoint", "cat", vollbau,
                    "/usr/local/bin/werkzeug-dienst.py")).isEqualTo("Dienst aus Vollbau");
            System.out.printf("Image-Test: Ableitung %d ms, Fixture-Vollbau %d ms%n", ableitungMs, vollbauMs);
        } finally {
            List<String> entfernen = new ArrayList<>(List.of("image", "rm", "-f"));
            if (basisErstellt) {
                entfernen.add(basis);
            }
            if (abgeleitet != null) {
                entfernen.add(abgeleitet);
            }
            if (vollbau != null) {
                entfernen.add(vollbau);
            }
            if (entfernen.size() > 3) {
                docker(entfernen.toArray(String[]::new));
            }
        }
    }

    private String docker(String... argumente) throws Exception {
        List<String> befehl = new ArrayList<>(List.of("docker"));
        befehl.addAll(List.of(argumente));
        Path protokoll = Files.createTempFile(verzeichnis, "docker-", ".log");
        Process prozess = new ProcessBuilder(befehl).redirectErrorStream(true).redirectOutput(protokoll.toFile()).start();
        if (!prozess.waitFor(2, TimeUnit.MINUTES)) {
            prozess.destroyForcibly();
            throw new IllegalStateException("Docker-Zeitgrenze überschritten");
        }
        String ausgabe = Files.readString(protokoll);
        assertThat(prozess.exitValue()).as("Docker: %s", ausgabe).isZero();
        return ausgabe.trim();
    }
}
