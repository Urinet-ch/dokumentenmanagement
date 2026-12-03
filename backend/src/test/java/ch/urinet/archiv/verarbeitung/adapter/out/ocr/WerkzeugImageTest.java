package ch.urinet.archiv.verarbeitung.adapter.out.ocr;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class WerkzeugImageTest {

    @TempDir
    Path verzeichnis;

    @Test
    void verwendetVorhandenesImageMitDockerfileHashOhneEsZuBauen() throws Exception {
        Path dockerfile = verzeichnis.resolve("Dockerfile.jvm");
        Files.writeString(dockerfile, "FROM alpine:latest\n");
        Path protokoll = verzeichnis.resolve("docker-aufrufe.txt");
        Path bereit = verzeichnis.resolve("image-vorhanden");
        Files.createFile(bereit);
        String docker = dockerSkript(protokoll, bereit);
        String erwartet = imageName(dockerfile);

        assertThat(WerkzeugImage.sicherstellen(dockerfile, docker)).isEqualTo(erwartet);
        assertThat(Files.readAllLines(protokoll))
                .containsExactly(
                        "image inspect --format={{.Id}} " + erwartet,
                        "tag " + erwartet + " urinet-archiv-werkzeuge:test");
    }

    @Test
    void bautDasImageNurWennDerHashTagFehlt() throws Exception {
        Path dockerfile = verzeichnis.resolve("Dockerfile.jvm");
        Files.writeString(dockerfile, "FROM alpine:latest\n");
        Path protokoll = verzeichnis.resolve("docker-aufrufe.txt");
        Path bereit = verzeichnis.resolve("image-vorhanden");
        String docker = dockerSkript(protokoll, bereit);
        String erwartet = imageName(dockerfile);

        assertThat(WerkzeugImage.sicherstellen(dockerfile, docker)).isEqualTo(erwartet);
        assertThat(Files.exists(bereit)).isTrue();
        assertThat(Files.readAllLines(protokoll)).containsExactly(
                "image inspect --format={{.Id}} " + erwartet,
                "build -q --target werkzeuge -t " + erwartet + " -t urinet-archiv-werkzeuge:test -");
    }

    private String dockerSkript(Path protokoll, Path bereit) throws Exception {
        Path skript = verzeichnis.resolve("docker");
        String inhalt = """
                #!/bin/sh
                printf '%%s\\n' "$*" >> %s
                if [ "$1" = image ] && [ "$2" = inspect ]; then
                    test -f %s
                    exit $?
                fi
                if [ "$1" = build ]; then
                    : > %s
                    exit 0
                fi
                if [ "$1" = tag ]; then
                    exit 0
                fi
                exit 2
                """.formatted(shellQuote(protokoll), shellQuote(bereit), shellQuote(bereit));
        Files.writeString(skript, inhalt);
        Files.setPosixFilePermissions(skript, Set.of(
                PosixFilePermission.OWNER_READ,
                PosixFilePermission.OWNER_WRITE,
                PosixFilePermission.OWNER_EXECUTE));
        return skript.toString();
    }

    private static String shellQuote(Path path) {
        return "'" + path.toAbsolutePath().toString().replace("'", "'\\''") + "'";
    }

    private static String imageName(Path dockerfile) throws Exception {
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(dockerfile));
        return "urinet-archiv-werkzeuge:" + HexFormat.of().formatHex(digest);
    }
}
