package ch.urinet.archiv.sftp;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Übergibt gedrosselte Sitzungskontingent-Alarme über das gemeinsam genutzte Eingangs-Volume. */
final class SitzungskontingentMarkierung {
    static final String VERZEICHNIS = ".sftp-alarme";

    private SitzungskontingentMarkierung() {
    }

    static void vorbereiten(Path wurzel, List<String> benutzer) throws IOException {
        Path alarme = wurzel.resolve(VERZEICHNIS);
        verzeichnisSicherstellen(alarme);
        for (String name : benutzer) {
            Path verzeichnis = alarme.resolve(name);
            verzeichnisSicherstellen(verzeichnis);
            try (var temporäreDateien = Files.newDirectoryStream(verzeichnis, ".markierung-*.tmp")) {
                for (Path datei : temporäreDateien) {
                    if (Files.isRegularFile(datei, LinkOption.NOFOLLOW_LINKS) || Files.isSymbolicLink(datei)) {
                        Files.deleteIfExists(datei);
                    }
                }
            }
        }
    }

    static Path speichern(Path wurzel, String benutzer, Instant zeitpunkt, int kontingent) throws IOException {
        if (!SchluesselDatei.BENUTZER.matcher(benutzer).matches() || kontingent < 1) {
            throw new IllegalArgumentException("Ungültige SFTP-Kontingentmarkierung");
        }
        Path verzeichnis = wurzel.resolve(VERZEICHNIS).resolve(benutzer);
        if (!Files.isDirectory(verzeichnis, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("SFTP-Kontingentmarkierungsverzeichnis fehlt");
        }

        UUID id = UUID.nameUUIDFromBytes(("sftp-sitzungskontingent:" + benutzer + ":"
                + zeitpunkt.truncatedTo(ChronoUnit.HOURS)).getBytes(StandardCharsets.UTF_8));
        Path ziel = verzeichnis.resolve(id + ".json");
        Path temporaer = Files.createTempFile(verzeichnis, ".markierung-", ".tmp");
        try {
            Map<String, Object> inhalt = new LinkedHashMap<>();
            inhalt.put("benutzer", benutzer);
            inhalt.put("zeitpunkt", zeitpunkt.toString());
            inhalt.put("kontingent", kontingent);
            Files.writeString(temporaer, JsonLog.json(inhalt) + "\n", StandardCharsets.UTF_8);
            try {
                Files.createLink(ziel, temporaer);
            } catch (FileAlreadyExistsException bereitsVorhanden) {
                return ziel;
            }
            return ziel;
        } finally {
            Files.deleteIfExists(temporaer);
        }
    }

    private static void verzeichnisSicherstellen(Path verzeichnis) throws IOException {
        if (!Files.exists(verzeichnis, LinkOption.NOFOLLOW_LINKS)) {
            Files.createDirectory(verzeichnis);
        }
        if (!Files.isDirectory(verzeichnis, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("SFTP-Kontingentmarkierungsverzeichnis fehlt oder ist ein Link");
        }
    }
}
