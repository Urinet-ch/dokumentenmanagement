package ch.urinet.archiv.verarbeitung.adapter.out.ocr;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("spec-01")
class WerkzeugSandboxTest {

    @TempDir
    Path temp;

    @Test
    @Tag("req-5.1")
    void isolierterContainerSiehtWederAppUmgebungNochDateienUndHatKeinenNetzweg() throws Exception {
        String image = WerkzeugImage.sicherstellen();
        Path arbeitsverzeichnis = Files.createDirectory(temp.resolve("arbeit"));
        Path markerDatei = Files.writeString(temp.resolve("synthetische-markierung.txt"), "synthetisch");
        var einstellungen = new OcrEinstellungen(Duration.ofMinutes(1), 1, arbeitsverzeichnis,
                Optional.of(image), "docker", "/usr/bin:/bin");
        var starter = new Werkzeugstarter(einstellungen, Clock.systemUTC(), () -> "archiv-ocr-test",
                Map.of("APP_TEST_MARKER", "synthetisch"));
        String script = """
                import os
                from pathlib import Path
                assert "APP_TEST_MARKER" not in os.environ
                assert not Path("/run/app-marker").exists()
                assert len(Path("/proc/net/route").read_text().splitlines()) == 1
                try:
                    Path("/etc/app-marker").write_text("synthetisch")
                except OSError:
                    pass
                else:
                    raise AssertionError("Laufzeitdateisystem muss schreibgeschützt sein")
                Path("probe.txt").write_text("ok")
                print("isoliert")
                """;
        assertThat(starter.befehlszeile(Befehl.von("python3", "-c", script), arbeitsverzeichnis, "probe"))
                .doesNotContain(markerDatei.toString(), "APP_TEST_MARKER");

        Werkzeugstarter.Lauf lauf = starter.ausfuehren(Befehl.von("python3", "-c", script), arbeitsverzeichnis,
                Instant.now().plusSeconds(30));

        assertThat(lauf.erfolgreich()).as(lauf.ausgabe()).isTrue();
        assertThat(lauf.ausgabe()).contains("isoliert").doesNotContain("synthetisch");
        assertThat(arbeitsverzeichnis.resolve("probe.txt")).hasContent("ok");
        assertThat(markerDatei).hasContent("synthetisch");
    }

    @Test
    @Tag("req-5.1")
    void isolierterContainerSiehtNurSeinVolumeUnterverzeichnis() throws Exception {
        String image = WerkzeugImage.sicherstellen();
        String volume = "archiv-ocr-test-" + UUID.randomUUID();
        String laufname = "lauf-" + UUID.randomUUID();
        docker("volume", "create", volume);
        try {
            String vorbereiten = """
                    from pathlib import Path
                    lauf = Path("/volume/ocr/%s")
                    lauf.mkdir(parents=True)
                    lauf.chmod(0o777)
                    sibling = Path("/volume/ocr/sibling")
                    sibling.mkdir()
                    (sibling / "synthetische-markierung.txt").write_text("synthetisch")
                    """.formatted(laufname);
            docker("run", "--rm", "--network", "none", "--cap-drop", "ALL", "--user", "0:0",
                    "--mount", "type=volume,source=" + volume + ",target=/volume", image,
                    "python3", "-c", vorbereiten);

            String script = """
                    import os
                    from pathlib import Path
                    assert "APP_TEST_MARKER" not in os.environ
                    assert not Path("/volume/ocr/sibling/synthetische-markierung.txt").exists()
                    Path("/data/probe.txt").write_text("ok")
                    print("volume-isoliert")
                    """;
            String isolationsAusgabe = docker("run", "--rm", "--pull", "never", "--network", "none",
                    "--cap-drop", "ALL", "--security-opt", "no-new-privileges", "--read-only",
                    "--tmpfs", "/tmp", "--user", "0:0", "-e", "HOME=/tmp", "-e", "TMPDIR=/data",
                    "-e", "LANG=C.UTF-8", "-e", "OMP_THREAD_LIMIT=1", "--mount",
                    "type=volume,source=" + volume + ",target=/data,volume-subpath=ocr/" + laufname,
                    "-w", "/data", image, "/usr/bin/prlimit", "--as=536870912", "--data=536870912", "--",
                    "python3", "-c", script);

            assertThat(isolationsAusgabe).contains("volume-isoliert").doesNotContain("synthetisch");
            String gelesen = docker("run", "--rm", "--network", "none", "--cap-drop", "ALL", "--user", "0:0",
                    "--mount", "type=volume,source=" + volume + ",target=/volume,readonly", image,
                    "cat", "/volume/ocr/" + laufname + "/probe.txt");
            assertThat(gelesen).isEqualTo("ok");
        } finally {
            docker("volume", "rm", volume);
        }
    }

    private static String docker(String... argumente) throws Exception {
        var befehl = new java.util.ArrayList<String>();
        befehl.add("docker");
        befehl.addAll(java.util.List.of(argumente));
        Process prozess = new ProcessBuilder(befehl).redirectErrorStream(true).start();
        String ausgabe = new String(prozess.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        if (!prozess.waitFor(2, TimeUnit.MINUTES)) {
            prozess.destroyForcibly();
            throw new IllegalStateException("Docker-Testbefehl überschritt die Zeitgrenze");
        }
        assertThat(prozess.exitValue()).as(ausgabe).isZero();
        return ausgabe.trim();
    }
}
