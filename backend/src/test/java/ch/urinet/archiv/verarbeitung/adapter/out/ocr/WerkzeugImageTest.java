package ch.urinet.archiv.verarbeitung.adapter.out.ocr;

import org.junit.jupiter.api.BeforeEach;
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
    Path dockerfile;
    Path dienst;
    Path protokoll;
    Path dockerfileEingabe;

    @BeforeEach
    void vorbereiten() throws Exception {
        dockerfile = verzeichnis.resolve("Dockerfile.jvm");
        dienst = verzeichnis.resolve("werkzeug-dienst.py");
        protokoll = verzeichnis.resolve("docker-aufrufe.txt");
        dockerfileEingabe = verzeichnis.resolve("dockerfile-eingabe.txt");
        Files.writeString(dockerfile, "FROM alpine:latest\n");
        Files.writeString(dienst, "aktuell\n");
    }

    @Test
    void nameBeruecksichtigtDockerfileUndDienst() throws Exception {
        String basis = name(Files.readAllBytes(dockerfile));
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        digest.update(Files.readAllBytes(dockerfile));
        String erwartet = "urinet-archiv-werkzeuge:" + HexFormat.of().formatHex(digest.digest(Files.readAllBytes(dienst)));
        assertThat(WerkzeugImage.imageName(dockerfile, null)).isEqualTo(basis);
        assertThat(WerkzeugImage.imageName(dockerfile, dienst)).isEqualTo(erwartet).isNotEqualTo(basis);
        Files.writeString(dienst, "geaendert\n");
        assertThat(WerkzeugImage.imageName(dockerfile, dienst)).isNotEqualTo(erwartet);
    }

    @Test
    void verwendetVorhandenesPassendesImage() throws Exception {
        String erwartet = WerkzeugImage.imageName(dockerfile, dienst);
        assertThat(WerkzeugImage.sicherstellen(dockerfile, dienst, dockerSkript(erwartet))).isEqualTo(erwartet);
        assertThat(Files.readAllLines(protokoll)).containsExactly("image inspect --format={{.Id}} " + erwartet);
    }

    @Test
    void leitetVomVorhandenenCiImageMitAktuellemDienstAb() throws Exception {
        String basis = WerkzeugImage.imageName(dockerfile, null);
        String erwartet = WerkzeugImage.imageName(dockerfile, dienst);
        assertThat(WerkzeugImage.sicherstellen(dockerfile, dienst, dockerSkript(basis))).isEqualTo(erwartet);
        assertThat(Files.readAllLines(protokoll)).containsExactly(
                "image inspect --format={{.Id}} " + erwartet,
                "image inspect --format={{.Id}} " + basis,
                "build -q --network=none -f - -t " + erwartet + " " + verzeichnis);
        assertThat(Files.readString(dockerfileEingabe)).isEqualTo("FROM " + basis
                + "\nCOPY --chmod=0555 werkzeug-dienst.py /usr/local/bin/werkzeug-dienst.py\n");
    }

    @Test
    void bautVollstaendigWennBeideImagesFehlen() throws Exception {
        String basis = WerkzeugImage.imageName(dockerfile, null);
        String erwartet = WerkzeugImage.imageName(dockerfile, dienst);
        assertThat(WerkzeugImage.sicherstellen(dockerfile, dienst, dockerSkript("kein-image"))).isEqualTo(erwartet);
        assertThat(Files.readAllLines(protokoll)).containsExactly(
                "image inspect --format={{.Id}} " + erwartet,
                "image inspect --format={{.Id}} " + basis,
                "build -q --target werkzeuge -t " + erwartet + " -f " + dockerfile + " " + verzeichnis);
    }

    private String dockerSkript(String vorhandenesImage) throws Exception {
        Path skript = verzeichnis.resolve("docker");
        String inhalt = """
                #!/bin/sh
                printf '%%s\\n' "$*" >> %s
                if [ "$1" = image ] && [ "$2" = inspect ]; then
                    [ "$4" = %s ]
                    exit $?
                fi
                if [ "$1" = build ]; then
                    cat > %s
                    exit 0
                fi
                exit 2
                """.formatted(shellQuote(protokoll.toString()), shellQuote(vorhandenesImage),
                shellQuote(dockerfileEingabe.toString()));
        Files.writeString(skript, inhalt);
        Files.setPosixFilePermissions(skript, Set.of(PosixFilePermission.OWNER_READ,
                PosixFilePermission.OWNER_WRITE, PosixFilePermission.OWNER_EXECUTE));
        return skript.toString();
    }

    private static String shellQuote(String wert) {
        return "'" + wert.replace("'", "'\\''") + "'";
    }

    private static String name(byte[] bytes) throws Exception {
        return "urinet-archiv-werkzeuge:"
                + HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    }
}
