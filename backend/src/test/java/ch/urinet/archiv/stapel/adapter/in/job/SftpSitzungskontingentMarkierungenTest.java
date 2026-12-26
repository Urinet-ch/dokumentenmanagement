package ch.urinet.archiv.stapel.adapter.in.job;

import ch.urinet.archiv.gemeinsam.LogMitschnitt;
import ch.urinet.archiv.mandant.application.MandantKontext;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.stapel.application.StapelEmpfang;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystems;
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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SftpSitzungskontingentMarkierungenTest {
    private static final String BENUTZER = "scan-urinet";
    private static final MandantCode MANDANT = new MandantCode("urinet");

    @TempDir
    Path wurzel;

    @Test
    void verarbeitetJeBenutzerHoechstensEineGueltigeMarkierungProTakt() throws Exception {
        Instant jetzt = Instant.parse("2026-12-26T13:00:00Z");
        Instant ersteZeit = jetzt.plus(Duration.ofMinutes(4));
        Instant zweiteZeit = jetzt.minus(Duration.ofMinutes(30));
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
    void verarbeitetNurMarkierungenAusDemAktuellenAltersfensterAuchBeiVerschiedenenStunden() throws Exception {
        Instant jetzt = Instant.parse("2026-12-26T13:30:00Z");
        Path veraltet = markieren(Instant.parse("2026-12-26T11:00:00Z"), 60);
        Path vorherigeStunde = markieren(Instant.parse("2026-12-26T12:45:00Z"), 60);
        Path aktuelleStunde = markieren(Instant.parse("2026-12-26T13:15:00Z"), 60);
        List<UUID> vorgemerkteAlarme = new ArrayList<>();
        var markierungen = markierungen(vorgemerkteAlarme);
        int gesamt = 0;

        for (int takt = 0; takt < 3; takt++) {
            int vorgemerkt = markierungen.verarbeiten(jetzt);
            assertThat(vorgemerkt).isBetween(0, 1);
            gesamt += vorgemerkt;
        }

        assertThat(gesamt).isEqualTo(2);
        assertThat(vorgemerkteAlarme).hasSize(2).doesNotHaveDuplicates();
        assertThat(veraltet).doesNotExist();
        assertThat(vorherigeStunde).doesNotExist();
        assertThat(aktuelleStunde).doesNotExist();
    }

    @Test
    void begrenztGepruefteDateienUndZaehltVerworfeneInEinerWertefreienWarnung() throws Exception {
        Path verzeichnis = Files.createDirectories(wurzel.resolve(".sftp-alarme").resolve(BENUTZER));
        List<Path> markierungen = new ArrayList<>();
        for (int nummer = 0; nummer < 21; nummer++) {
            markierungen.add(Files.writeString(verzeichnis.resolve("ungueltig-" + nummer + ".json"), "{}"));
        }
        List<UUID> vorgemerkteAlarme = new ArrayList<>();

        try (LogMitschnitt logs = LogMitschnitt.starten()) {
            assertThat(markierungen(vorgemerkteAlarme).verarbeiten(Instant.parse("2026-12-26T13:00:00Z")))
                    .isZero();
            assertThat(markierungen.stream().filter(Files::exists)).hasSize(1);
            assertThat(logs.volltext()).contains("geprüft=20", "verworfen=20", "DATEINAME=20",
                    "pruefgrenze=true").doesNotContain(BENUTZER);
        }

        assertThat(markierungen(vorgemerkteAlarme).verarbeiten(Instant.parse("2026-12-26T13:00:00Z"))).isZero();
        assertThat(markierungen).allSatisfy(datei -> assertThat(datei).doesNotExist());
        assertThat(vorgemerkteAlarme).isEmpty();
    }

    @Test
    void entferntDateienOhneJsonEndung() throws Exception {
        Path verzeichnis = Files.createDirectories(wurzel.resolve(".sftp-alarme").resolve(BENUTZER));
        Path fremdeDatei = Files.writeString(verzeichnis.resolve("rest.txt"), "nicht verwenden");

        assertThat(markierungen(new ArrayList<>()).verarbeiten(Instant.parse("2026-12-26T13:00:00Z"))).isZero();

        assertThat(fremdeDatei).doesNotExist();
    }

    @Test
    void folgtKeinemLinkAufDasAlarmverzeichnis(@TempDir Path ausserhalb) throws Exception {
        Path fremdeDatei = Files.writeString(
                Files.createDirectories(ausserhalb.resolve(BENUTZER)).resolve("rest.txt"), "unberührt");
        Files.createSymbolicLink(wurzel.resolve(".sftp-alarme"), ausserhalb);

        assertThatThrownBy(() -> markierungen(new ArrayList<>()).verarbeiten(Instant.now()))
                .isInstanceOf(IOException.class);
        assertThat(fremdeDatei).hasContent("unberührt");
    }

    @Test
    void folgtKeinemLinkAufDasBenutzerverzeichnis(@TempDir Path ausserhalb) throws Exception {
        Path fremdeDatei = Files.writeString(ausserhalb.resolve("rest.txt"), "unberührt");
        Path verzeichnis = Files.createDirectory(wurzel.resolve(".sftp-alarme"));
        Files.createSymbolicLink(verzeichnis.resolve(BENUTZER), ausserhalb);

        try (LogMitschnitt logs = LogMitschnitt.starten()) {
            assertThat(markierungen(new ArrayList<>()).verarbeiten(Instant.now())).isZero();
            assertThat(logs.volltext()).contains("SFTP-Kontingentalarm nicht übernommen")
                    .doesNotContain(BENUTZER, ausserhalb.toString());
        }
        assertThat(fremdeDatei).hasContent("unberührt");
    }

    @Test
    void verarbeitetOhneSicherenVerzeichnisstromKeineMarkierungen() throws Exception {
        URI archiv = URI.create("jar:" + wurzel.resolve("test.zip").toUri());
        try (var dateisystem = FileSystems.newFileSystem(archiv, Map.of("create", "true"))) {
            Path zipWurzel = dateisystem.getPath("/");
            Path datei = Files.writeString(
                    Files.createDirectories(zipWurzel.resolve(".sftp-alarme").resolve(BENUTZER)).resolve("rest.txt"),
                    "unberührt");
            var markierungen = new SftpSitzungskontingentMarkierungen(zipWurzel, Map.of(BENUTZER, MANDANT),
                    null, null);

            assertThatThrownBy(() -> markierungen.verarbeiten(Instant.now())).isInstanceOf(IOException.class)
                    .hasMessage("Sicherer Verzeichniszugriff wird nicht unterstützt");
            assertThat(Files.readString(datei)).isEqualTo("unberührt");
        }
    }

    @Test
    void ignoriertUnterordnerMitUndOhneJsonEndungBeiDerPruefgrenze() throws Exception {
        Path verzeichnis = Files.createDirectories(wurzel.resolve(".sftp-alarme").resolve(BENUTZER));
        for (int nummer = 0; nummer < 25; nummer++) {
            Files.createDirectory(verzeichnis.resolve("ordner-" + nummer + (nummer % 2 == 0 ? ".json" : "")));
        }
        Path ungueltig = Files.writeString(verzeichnis.resolve("ungueltig.json"), "{}");

        try (LogMitschnitt logs = LogMitschnitt.starten()) {
            assertThat(markierungen(new ArrayList<>()).verarbeiten(Instant.now())).isZero();
            assertThat(ungueltig).doesNotExist();
            assertThat(logs.volltext()).contains("geprüft=1", "verworfen=1", "DATEINAME=1", "pruefgrenze=false")
                    .doesNotContain(BENUTZER, "ordner-");
        }
    }

    @Test
    void begrenztGeleseneEintraegeAuchBeiVielenUnterordnern() throws Exception {
        Path verzeichnis = Files.createDirectories(wurzel.resolve(".sftp-alarme").resolve(BENUTZER));
        for (int nummer = 0; nummer < 99; nummer++) {
            Files.createDirectory(verzeichnis.resolve("ordner-" + nummer));
        }
        var markierungen = markierungen(new ArrayList<>());

        try (LogMitschnitt logs = LogMitschnitt.starten()) {
            assertThat(markierungen.verarbeiten(Instant.now())).isZero();
            assertThat(logs.volltext()).doesNotContain("SFTP-Kontingentmarkierungen");
        }

        Files.createDirectory(verzeichnis.resolve("ordner-99.json"));
        try (LogMitschnitt logs = LogMitschnitt.starten()) {
            assertThat(markierungen.verarbeiten(Instant.now())).isZero();
            assertThat(logs.volltext()).contains("gelesen=100", "geprüft=0", "verworfen=0",
                    "pruefgrenze=false", "eintragsgrenze=true").doesNotContain(BENUTZER, "ordner-");
        }

        Files.createDirectory(verzeichnis.resolve("ordner-100"));
        try (LogMitschnitt logs = LogMitschnitt.starten()) {
            assertThat(markierungen.verarbeiten(Instant.now())).isZero();
            assertThat(logs.volltext()).contains("gelesen=100", "geprüft=0", "verworfen=0",
                    "eintragsgrenze=true").doesNotContain(BENUTZER, "ordner-");
        }
        try (var eintraege = Files.list(verzeichnis)) {
            assertThat(eintraege).hasSize(101);
        }
    }

    @Test
    void eintragsgrenzeGiltJeBenutzer() throws Exception {
        Path verzeichnis = Files.createDirectories(wurzel.resolve(".sftp-alarme").resolve(BENUTZER));
        for (int nummer = 0; nummer < 101; nummer++) {
            Files.createDirectory(verzeichnis.resolve("ordner-" + nummer));
        }
        String zweiterBenutzer = "scan-zwei";
        Instant jetzt = Instant.parse("2026-12-26T13:00:00Z");
        UUID id = id(zweiterBenutzer, jetzt);
        Path datei = Files.writeString(
                Files.createDirectories(wurzel.resolve(".sftp-alarme").resolve(zweiterBenutzer)).resolve(id + ".json"),
                """
                {"benutzer":"%s","zeitpunkt":"%s","kontingent":60}
                """.formatted(zweiterBenutzer, jetzt));
        List<UUID> vorgemerkteAlarme = new ArrayList<>();

        try (LogMitschnitt logs = LogMitschnitt.starten()) {
            assertThat(markierungen(vorgemerkteAlarme, Map.of(BENUTZER, MANDANT, zweiterBenutzer, MANDANT))
                    .verarbeiten(jetzt)).isEqualTo(1);
            assertThat(logs.volltext()).contains("eintragsgrenze=true")
                    .doesNotContain(BENUTZER, zweiterBenutzer, "ordner-");
        }
        assertThat(datei).doesNotExist();
        assertThat(vorgemerkteAlarme).containsExactly(id);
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
        return markierungen(vorgemerkteAlarme, Map.of(BENUTZER, MANDANT));
    }

    private SftpSitzungskontingentMarkierungen markierungen(List<UUID> vorgemerkteAlarme,
                                                             Map<String, MandantCode> zuordnung) {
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
        return new SftpSitzungskontingentMarkierungen(wurzel, zuordnung, empfang, kontext);
    }

    private static UUID id(String benutzer, Instant zeitpunkt) {
        String stundenschluessel = zeitpunkt.truncatedTo(ChronoUnit.HOURS).toString();
        return UUID.nameUUIDFromBytes(("sftp-sitzungskontingent:" + benutzer + ":" + stundenschluessel)
                .getBytes(StandardCharsets.UTF_8));
    }
}
