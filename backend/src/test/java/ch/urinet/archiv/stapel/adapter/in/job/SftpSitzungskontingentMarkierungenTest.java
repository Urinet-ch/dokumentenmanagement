package ch.urinet.archiv.stapel.adapter.in.job;

import ch.urinet.archiv.mandant.application.MandantKontext;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.stapel.application.StapelEmpfang;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class SftpSitzungskontingentMarkierungenTest {
    private static final String BENUTZER = "scan-urinet";
    private static final MandantCode MANDANT = new MandantCode("urinet");

    @TempDir
    Path wurzel;

    @Test
    void verarbeitetJeBenutzerHoechstensEineGueltigeMarkierungProTakt() throws Exception {
        Instant jetzt = Instant.parse("2026-12-26T13:00:00Z");
        Instant ersteZeit = jetzt.plus(Duration.ofMinutes(4));
        Instant zweiteZeit = jetzt.minus(Duration.ofHours(2));
        Path erste = markieren(ersteZeit, 60);
        Path zweite = markieren(zweiteZeit, 60);
        List<UUID> vorgemerkteAlarme = new ArrayList<>();
        var markierungen = markierungen(vorgemerkteAlarme);

        assertThat(markierungen.verarbeiten(jetzt)).isEqualTo(1);
        assertThat(vorgemerkteAlarme).hasSize(1);
        assertThat(Files.exists(erste) ^ Files.exists(zweite)).isTrue();

        assertThat(markierungen.verarbeiten(jetzt)).isEqualTo(1);
        assertThat(vorgemerkteAlarme).hasSize(2);
        assertThat(erste).doesNotExist();
        assertThat(zweite).doesNotExist();
    }

    @Test
    void verwirftZeitpunkteAusserhalbDesZulaessigenFensters() throws Exception {
        Instant jetzt = Instant.parse("2026-12-26T13:00:00Z");
        Path zukunft = markieren(jetzt.plus(Duration.ofMinutes(6)), 60);
        Path veraltet = markieren(jetzt.minus(Duration.ofHours(25)), 60);
        List<UUID> vorgemerkteAlarme = new ArrayList<>();

        assertThat(markierungen(vorgemerkteAlarme).verarbeiten(jetzt)).isZero();

        assertThat(zukunft).doesNotExist();
        assertThat(veraltet).doesNotExist();
        assertThat(vorgemerkteAlarme).isEmpty();
    }

    @Test
    void warntEinmalUndEntferntZuGrosseOderMehrdeutigeMarkierungen() throws Exception {
        Path verzeichnis = Files.createDirectories(wurzel.resolve(".sftp-alarme").resolve(BENUTZER));
        Path doppelt = Files.writeString(verzeichnis.resolve(UUID.randomUUID() + ".json"), """
                {"benutzer":"scan-urinet","benutzer":"scan-urinet","zeitpunkt":"2026-12-26T13:00:00Z","kontingent":60}
                """);
        Path nachlauf = Files.writeString(verzeichnis.resolve(UUID.randomUUID() + ".json"), """
                {"benutzer":"scan-urinet","zeitpunkt":"2026-12-26T13:00:00Z","kontingent":60} {}
                """);
        Path zuGross = Files.writeString(verzeichnis.resolve(UUID.randomUUID() + ".json"), "x".repeat(1025));
        List<UUID> vorgemerkteAlarme = new ArrayList<>();
        var markierungen = markierungen(vorgemerkteAlarme);

        assertThat(markierungen.verarbeiten(Instant.parse("2026-12-26T13:00:00Z"))).isZero();
        assertThat(doppelt).doesNotExist();
        assertThat(nachlauf).doesNotExist();
        assertThat(zuGross).doesNotExist();
        assertThat(markierungen.verarbeiten(Instant.parse("2026-12-26T13:00:00Z"))).isZero();
        assertThat(vorgemerkteAlarme).isEmpty();
    }

    private Path markieren(Instant zeitpunkt, int kontingent) throws Exception {
        Path verzeichnis = Files.createDirectories(wurzel.resolve(".sftp-alarme").resolve(BENUTZER));
        UUID id = id(BENUTZER, zeitpunkt);
        return Files.writeString(verzeichnis.resolve(id + ".json"), """
                {"benutzer":"%s","zeitpunkt":"%s","kontingent":%d}
                """.formatted(BENUTZER, zeitpunkt, kontingent));
    }

    private SftpSitzungskontingentMarkierungen markierungen(List<UUID> vorgemerkteAlarme) {
        StapelEmpfang empfang = new StapelEmpfang(null, null, null, null, wurzel.toString(), 100) {
            @Override
            public void sftpSitzungskontingentAlarm(UUID id) {
                vorgemerkteAlarme.add(id);
            }
        };
        MandantKontext kontext = new MandantKontext(null, null, null) {
            @Override
            public void mit(MandantCode mandant, Runnable arbeit) {
                assertThat(mandant).isEqualTo(MANDANT);
                arbeit.run();
            }
        };
        return new SftpSitzungskontingentMarkierungen(wurzel, Map.of(BENUTZER, MANDANT), empfang, kontext);
    }

    private static UUID id(String benutzer, Instant zeitpunkt) {
        String stundenschluessel = zeitpunkt.truncatedTo(ChronoUnit.HOURS).toString();
        return UUID.nameUUIDFromBytes(("sftp-sitzungskontingent:" + benutzer + ":" + stundenschluessel)
                .getBytes(StandardCharsets.UTF_8));
    }
}
