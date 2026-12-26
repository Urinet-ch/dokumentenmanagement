package ch.urinet.archiv.sftp;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class SitzungskontingentMarkierungTest {

    @TempDir
    Path wurzel;

    @Test
    void schreibtNurBenutzerZeitpunktUndKontingentUndUeberschreibtNicht() throws Exception {
        SitzungskontingentMarkierung.vorbereiten(wurzel, List.of("scan-urinet"));
        Instant zeitpunkt = Instant.parse("2026-12-26T07:00:00Z");

        Path markierung = SitzungskontingentMarkierung.speichern(wurzel, "scan-urinet", zeitpunkt, 60);
        String inhalt = Files.readString(markierung);
        SitzungskontingentMarkierung.vorbereiten(wurzel, List.of("scan-urinet"));
        Path dieselbeStunde = SitzungskontingentMarkierung.speichern(wurzel, "scan-urinet",
                zeitpunkt.plusSeconds(1800), 75);

        assertThat(dieselbeStunde).isEqualTo(markierung);
        assertThat(Files.readString(markierung)).isEqualTo(inhalt);
        assertThat(inhalt).contains("\"benutzer\":\"scan-urinet\"", "\"zeitpunkt\":\"2026-12-26T07:00:00Z\"",
                "\"kontingent\":60")
                .doesNotContain("adresse", "pfad", "ereignis");
        try (var eintraege = Files.list(markierung.getParent())) {
            assertThat(eintraege.count()).isEqualTo(1);
        }
    }

    @Test
    void entferntVerwaisteTemporäreMarkierungenBeimVorbereiten() throws Exception {
        Path verzeichnis = Files.createDirectories(wurzel.resolve(SitzungskontingentMarkierung.VERZEICHNIS)
                .resolve("scan-urinet"));
        Path temporaer = Files.writeString(verzeichnis.resolve(".markierung-abgebrochen.tmp"), "unvollständig");
        Path andereDatei = Files.writeString(verzeichnis.resolve("behalten.txt"), "behalten");

        SitzungskontingentMarkierung.vorbereiten(wurzel, List.of("scan-urinet"));

        assertThat(temporaer).doesNotExist();
        assertThat(andereDatei).exists();
    }
}
