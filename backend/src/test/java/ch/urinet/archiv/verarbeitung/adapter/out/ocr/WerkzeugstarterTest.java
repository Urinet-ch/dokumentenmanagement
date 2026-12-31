package ch.urinet.archiv.verarbeitung.adapter.out.ocr;

import ch.urinet.archiv.verarbeitung.domain.OcrFehlgeschlagen;
import ch.urinet.archiv.verarbeitung.domain.WerkzeugNichtErreichbar;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.Assumptions;

import java.io.File;
import java.net.ServerSocket;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Zeitgrenze und Abbruch der Werkzeug-Prozesse (Req 5.6; Pflichten der Handler, design.md «Verarbeitung») und feste
 * Argumentlisten ohne Shell. Die Shell-Aufrufe ({@code sh -c}) gibt es nur hier, um Nachfahren zu erzeugen.
 */
@Tag("spec-01")
@Tag("req-5.6")
class WerkzeugstarterTest {

    private static final Path BASIS = Path.of("target/ocr-arbeit/starter").toAbsolutePath();
    private static final String ELTERN_UND_KIND = "echo $$ > eltern.pid; sleep 60 & echo $! > kind.pid; wait";

    private Path lauf;

    @BeforeEach
    void anlegen() throws Exception {
        lauf = Files.createTempDirectory(Files.createDirectories(BASIS), "lauf-");
    }

    @AfterEach
    void aufraeumen() throws Exception {
        try (var dateien = Files.walk(lauf)) {
            dateien.sorted(Comparator.reverseOrder()).map(Path::toFile).forEach(File::delete);
        }
    }

    @Test
    void zeitueberschreitungBeendetProzessUndNachfahren() throws Exception {
        Werkzeugstarter starter = direkt();
        Befehl befehl = Befehl.von("sh", "-c", ELTERN_UND_KIND);

        Instant start = Instant.now();
        assertThatThrownBy(() -> starter.ausfuehren(befehl, lauf, Instant.now().plusMillis(1500)))
                .isInstanceOf(OcrFehlgeschlagen.class)
                .satisfies(e -> assertThat(((OcrFehlgeschlagen) e).art())
                        .isEqualTo(OcrFehlgeschlagen.Art.ZEITUEBERSCHREITUNG));

        assertThat(Duration.between(start, Instant.now())).isLessThan(Duration.ofSeconds(15));
        assertBeendet(pid("eltern.pid"));
        assertBeendet(pid("kind.pid"));
        assertKeinAusgabeLog();
    }

    @Test
    void unterbrechungBeendetProzessUndWirftInterruptedException() throws Exception {
        Werkzeugstarter starter = direkt();
        Befehl befehl = Befehl.von("sh", "-c", ELTERN_UND_KIND);
        var ergebnis = new CompletableFuture<Throwable>();
        Thread faden = Thread.ofPlatform().start(() -> {
            try {
                starter.ausfuehren(befehl, lauf, Instant.now().plusSeconds(60));
                ergebnis.complete(null);
            } catch (Throwable t) {
                ergebnis.complete(t);
            }
        });
        warteAufDatei("kind.pid");

        faden.interrupt();

        assertThat(ergebnis.get(15, TimeUnit.SECONDS)).isInstanceOf(InterruptedException.class);
        assertBeendet(pid("eltern.pid"));
        assertBeendet(pid("kind.pid"));
        assertKeinAusgabeLog();
    }

    @Test
    void abgelaufeneFristStartetKeinWerkzeug() {
        assertThatThrownBy(() -> direkt().ausfuehren(Befehl.von("sh", "-c", "touch gestartet"), lauf,
                Instant.now().minusSeconds(1)))
                .isInstanceOf(OcrFehlgeschlagen.class);
        assertThat(lauf.resolve("gestartet")).doesNotExist();
    }

    /** Was in einer Shell Befehle auslösen würde, kommt als ein einziges, unverändertes Argument an. */
    @Test
    @Tag("req-5.2")
    @Tag("mf-18")
    void argumenteGehenUnveraendertOhneShellAnDasProgramm() throws Exception {
        String boese = "x; touch injiziert $(touch injiziert2) `touch injiziert3` | touch injiziert4 && touch '\"";

        Werkzeugstarter.Lauf ergebnis = direkt().ausfuehren(Befehl.von("printf", "%s", boese), lauf,
                Instant.now().plusSeconds(10));

        assertThat(ergebnis.erfolgreich()).isTrue();
        assertThat(ergebnis.ausgabe()).isEqualTo(boese);
        try (var dateien = Files.list(lauf)) {
            assertThat(dateien.map(p -> p.getFileName().toString())).noneMatch(n -> n.startsWith("injiziert"));
        }
    }

    /** Review PR #1805, Muss 1: Ein nicht erreichbarer Werkzeugdienst ist eine Störung, kein defektes Dokument. */
    @Test
    void nichtErreichbarerWerkzeugdienstIstUnterscheidbar() throws Exception {
        int port;
        try (ServerSocket frei = new ServerSocket(0)) {
            port = frei.getLocalPort();
        }
        var einstellungen = new OcrEinstellungen(Duration.ofMinutes(1), 1, BASIS,
                Optional.of(URI.create("http://127.0.0.1:" + port)), "/usr/bin:/bin");

        assertThatThrownBy(() -> new Werkzeugstarter(einstellungen, Clock.systemUTC())
                .ausfuehren(Befehl.von("printf", "x"), lauf, Instant.now().plusSeconds(10)))
                .isInstanceOf(WerkzeugNichtErreichbar.class)
                .satisfies(e -> assertThat(((OcrFehlgeschlagen) e).art()).isEqualTo(OcrFehlgeschlagen.Art.WERKZEUG));
    }

    @Test
    void nichtStartbaresWerkzeugIstUnterscheidbar() throws Exception {
        assertThatThrownBy(() -> direkt().ausfuehren(Befehl.von("gibt-es-nicht-1805"), lauf,
                Instant.now().plusSeconds(10)))
                .isInstanceOf(WerkzeugNichtErreichbar.class);
        assertKeinAusgabeLog();
    }

    /** Unter Linux meldet der Vorschaltbefehl ein fehlendes Werkzeug nur über den Exit-Code. */
    @ParameterizedTest
    @ValueSource(ints = {126, 127})
    void exitCodeFuerNichtStartbaresWerkzeugIstUnterscheidbar(int exitCode) {
        assertThatThrownBy(() -> direkt().ausfuehren(Befehl.von("sh", "-c", "exit " + exitCode), lauf,
                Instant.now().plusSeconds(10)))
                .isInstanceOf(WerkzeugNichtErreichbar.class);
    }

    @Test
    void programmDarfKeineOptionSein() {
        assertThatThrownBy(() -> Befehl.von("--help")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void ausgabeUndExitCodeEinesFehlschlags() throws Exception {
        Werkzeugstarter.Lauf ergebnis = direkt().ausfuehren(Befehl.von("sh", "-c", "echo kaputt; exit 3"), lauf,
                Instant.now().plusSeconds(10));

        assertThat(ergebnis.exitCode()).isEqualTo(3);
        assertThat(ergebnis.ausgabe()).contains("kaputt");
        assertKeinAusgabeLog();
    }

    @Test
    void fehlerdiagnoseGibtNurFreigegebeneKategorienAus() {
        assertThat(Werkzeugstarter.fehlerkategorie("Permission denied: quelle-1.pdf")).isEqualTo("RECHTE");
        assertThat(Werkzeugstarter.fehlerkategorie("No space left on device")).isEqualTo("PLATZ");
        assertThat(Werkzeugstarter.fehlerkategorie("Cannot allocate memory")).isEqualTo("SPEICHER");
        assertThat(Werkzeugstarter.fehlerkategorie("pixCreate: pixd not made")).isEqualTo("SPEICHER");
        assertThat(Werkzeugstarter.fehlerkategorie("No such file or directory")).isEqualTo("PFAD");
        assertThat(Werkzeugstarter.fehlerkategorie("BlockingIOError: Resource temporarily unavailable"))
                .isEqualTo("PROZESSGRENZE");
        assertThat(Werkzeugstarter.fehlerkategorie("RuntimeError: vertraulicher Inhalt")).isEqualTo("RUNTIMEERROR");
        assertThat(Werkzeugstarter.fehlerkategorie("Traceback (most recent call last): vertraulich"))
                .isEqualTo("TRACEBACK");
        assertThat(Werkzeugstarter.fehlerkategorie("Sensitive OCR output")).isEqualTo("UNBEKANNT");
    }

    @Test
    void bildPdfWerkzeugeHabenEigeneSpeichergrenzen() {
        long standard = 1024L * 1024 * 1024;

        assertThat(Werkzeugstarter.speichergrenze("img2pdf", standard)).isEqualTo(768L * 1024 * 1024);
        assertThat(Werkzeugstarter.speichergrenze("img2pdf", 512L * 1024 * 1024))
                .isEqualTo(512L * 1024 * 1024);
        assertThat(Werkzeugstarter.speichergrenze("ocrmypdf", standard)).isEqualTo(standard);
        assertThat(Werkzeugstarter.speichergrenze("pdftotext", standard)).isEqualTo(standard);
    }

    @Test
    void bildpruefungenBegrenzenPixelUndPngFrames() throws Exception {
        Process pillow = new ProcessBuilder("python3", "-c", "import PIL").start();
        assertThat(pillow.waitFor(10, TimeUnit.SECONDS)).isTrue();
        Assumptions.assumeTrue(pillow.exitValue() == 0, "Pillow lokal nicht verfügbar");
        Files.write(lauf.resolve("quelle-1.png"), OcrTestdateien.png(
                new java.awt.image.BufferedImage(101, 100, java.awt.image.BufferedImage.TYPE_BYTE_GRAY)));
        Files.write(lauf.resolve("quelle-2.png"), OcrMyPdfAdapterTest.animiertesPng(500));
        Files.write(lauf.resolve("quelle-3.png"), OcrMyPdfAdapterTest.animiertesPng(501));
        String dienst = """
                import importlib.util, pathlib, sys
                spec = importlib.util.spec_from_file_location('dienst', sys.argv[1])
                d = importlib.util.module_from_spec(spec)
                spec.loader.exec_module(d)
                verzeichnis = pathlib.Path(sys.argv[2])
                code = d.checked_args('pruefe-bild', [sys.argv[3], '10000', '500'], verzeichnis)[2]
                sys.argv = ['pruefe-bild', str(verzeichnis / sys.argv[3]), '10000', '500']
                exec(compile(code, '<pruefe-bild>', 'exec'), {})
                """;
        for (int i = 1; i <= 3; i++) {
            String name = "quelle-" + i + ".png";
            Process lokal = new ProcessBuilder("python3", "-c", Werkzeugstarter.PRUEFE_BILD,
                    lauf.resolve(name).toString(), "10000", "500").redirectErrorStream(true).start();
            Process containerSkript = new ProcessBuilder("python3", "-c", dienst,
                    Path.of("src/main/docker/werkzeug-dienst.py").toAbsolutePath().toString(),
                    lauf.toString(), name).redirectErrorStream(true).start();
            int erwartet = i == 1 ? 42 : i == 2 ? 0 : 43;
            assertThat(lokal.waitFor(20, TimeUnit.SECONDS)).isTrue();
            assertThat(containerSkript.waitFor(20, TimeUnit.SECONDS)).isTrue();
            assertThat(lokal.exitValue()).as(new String(lokal.getInputStream().readAllBytes())).isEqualTo(erwartet);
            assertThat(containerSkript.exitValue())
                    .as(new String(containerSkript.getInputStream().readAllBytes())).isEqualTo(erwartet);
        }
    }

    @Test
    void dienstFehlerdiagnoseGibtNurFreigegebeneKategorienAus() {
        assertThat(Werkzeugstarter.dienstFehlerkategorie("Werkzeugeingabe fehlt")).isEqualTo("EINGABE_FEHLT");
        assertThat(Werkzeugstarter.dienstFehlerkategorie("Nicht freigegebener Werkzeugaufruf")).isEqualTo("AUFRUF");
        assertThat(Werkzeugstarter.dienstFehlerkategorie("quelle-1.pdf: vertraulicher Inhalt"))
                .isEqualTo("UNBEKANNT");
    }

    private Werkzeugstarter direkt() {
        var einstellungen = new OcrEinstellungen(Duration.ofMinutes(1), 1, BASIS, Optional.empty(), "/usr/bin:/bin");
        return new Werkzeugstarter(einstellungen, Clock.systemUTC());
    }

    private long pid(String datei) throws Exception {
        warteAufDatei(datei);
        return Long.parseLong(Files.readString(lauf.resolve(datei)).trim());
    }

    private void warteAufDatei(String datei) throws InterruptedException {
        Instant ende = Instant.now().plusSeconds(10);
        while (!Files.exists(lauf.resolve(datei)) && Instant.now().isBefore(ende)) {
            Thread.sleep(50);
        }
        assertThat(lauf.resolve(datei)).exists();
    }

    private void assertKeinAusgabeLog() throws Exception {
        try (var dateien = Files.list(lauf)) {
            assertThat(dateien.map(p -> p.getFileName().toString())).noneMatch(n -> n.startsWith("ausgabe-"));
        }
    }

    /**
     * Beendet und abgeholt: kein Prozess mehr, auch kein Zombie (ProcessHandle sieht Zombies als lebend). Verwaiste
     * Nachfahren holt hier der Init des Hosts ab, im Image tini (WerkzeugImageInitTest).
     */
    private static void assertBeendet(long pid) throws InterruptedException {
        Instant ende = Instant.now().plusSeconds(10);
        while (ProcessHandle.of(pid).map(ProcessHandle::isAlive).orElse(false) && Instant.now().isBefore(ende)) {
            Thread.sleep(50);
        }
        assertThat(ProcessHandle.of(pid).map(ProcessHandle::isAlive)).as("Prozess %d", pid)
                .isNotEqualTo(Optional.of(true));
    }
}
