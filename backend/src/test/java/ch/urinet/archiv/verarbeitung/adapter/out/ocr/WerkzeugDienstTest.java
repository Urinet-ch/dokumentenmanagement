package ch.urinet.archiv.verarbeitung.adapter.out.ocr;

import ch.urinet.archiv.verarbeitung.domain.OcrEingabe;
import ch.urinet.archiv.verarbeitung.domain.OcrFehlgeschlagen;
import ch.urinet.archiv.verarbeitung.domain.OcrQuelle;
import ch.urinet.archiv.verarbeitung.domain.Quelltyp;
import ch.urinet.archiv.verarbeitung.domain.WerkzeugNichtErreichbar;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class WerkzeugDienstTest {

    @TempDir
    Path arbeit;

    private Process dienst;
    private HttpServer stub;
    private Path job;
    private OcrEinstellungen einstellungen;

    @BeforeEach
    void starten() throws Exception {
        int port;
        try (ServerSocket socket = new ServerSocket(0)) {
            port = socket.getLocalPort();
        }
        Path root = arbeit.resolve("ocr");
        Files.createDirectory(root);
        job = Files.createDirectory(root.resolve("lauf-" + UUID.randomUUID()));
        einstellungen = new OcrEinstellungen(Duration.ofMinutes(1), 1, root,
                Optional.of(URI.create("http://127.0.0.1:" + port)), "/usr/bin:/bin");
        Path script = Path.of("src/main/docker/werkzeug-dienst.py").toAbsolutePath();
        ProcessBuilder builder = new ProcessBuilder("python3", script.toString()).redirectErrorStream(true);
        builder.environment().put("WERKZEUG_ROOT", root.toString());
        builder.environment().put("WERKZEUG_PORT", Integer.toString(port));
        dienst = builder.start();
        warteAufDienst(port);
    }

    @AfterEach
    void stoppen() throws Exception {
        if (dienst != null) {
            dienst.destroy();
            if (!dienst.waitFor(2, java.util.concurrent.TimeUnit.SECONDS)) {
                dienst.destroyForcibly();
                dienst.waitFor();
            }
            assertThat(dienst.isAlive()).isFalse();
        }
        if (stub != null) {
            stub.stop(0);
        }
    }

    @Test
    void zeitdiagnoseEnthaeltKeineWerkzeugausgabe() throws Exception {
        String script = """
                import importlib.util, subprocess, sys
                spec = importlib.util.spec_from_file_location('dienst', sys.argv[1])
                dienst = importlib.util.module_from_spec(spec)
                spec.loader.exec_module(dienst)
                prozess = subprocess.Popen([sys.executable, '-c', 'import time; time.sleep(20)'])
                try:
                    dienst.timeout_diagnose(prozess, 'heif-info')
                finally:
                    prozess.terminate()
                    prozess.wait()
                """;
        Process prozess = new ProcessBuilder("python3", "-c", script,
                Path.of("src/main/docker/werkzeug-dienst.py").toAbsolutePath().toString())
                .redirectErrorStream(true).start();
        assertThat(prozess.waitFor(10, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
        String ausgabe = new String(prozess.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        assertThat(prozess.exitValue()).isZero();
        assertThat(ausgabe.trim()).matches("werkzeug-timeout programm=heif-info zustand=[RSDTZI?] threads=[0-9]+");
    }

    @Test
    void abbruchdiagnoseProtokolliertNurNeutraleMerkmale() throws Exception {
        String script = """
                import importlib.util, sys
                spec = importlib.util.spec_from_file_location('dienst', sys.argv[1])
                dienst = importlib.util.module_from_spec(spec)
                spec.loader.exec_module(dienst)
                dienst.abbruch_diagnose('ocrmypdf', 0, 'vertraulicher-inhalt', False)
                dienst.abbruch_diagnose('ocrmypdf', 124, 'vertraulicher-inhalt', False)
                dienst.abbruch_diagnose('ocrmypdf', 1, 'MemoryError vertraulicher-inhalt', True)
                dienst.abbruch_diagnose('ocrmypdf', 1, 'pixCreate: pixd not made', False)
                dienst.abbruch_diagnose('img2pdf', 1, 'MemoryError vertraulicher-inhalt', False)
                dienst.abbruch_diagnose('ocrmypdf', 7, 'SubprocessOutputError MemoryError vertraulicher-inhalt', False)
                dienst.abbruch_diagnose('ocrmypdf', -9, 'vertraulicher-inhalt', False)
                dienst.abbruch_diagnose('ocrmypdf', 137, 'vertraulicher-inhalt', False)
                """;
        Process prozess = new ProcessBuilder("python3", "-c", script,
                Path.of("src/main/docker/werkzeug-dienst.py").toAbsolutePath().toString())
                .redirectErrorStream(true).start();
        assertThat(prozess.waitFor(10, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
        String ausgabe = new String(prozess.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        assertThat(prozess.exitValue()).isZero();
        assertThat(ausgabe.lines()).containsExactly(
                "werkzeug-abbruch programm=ocrmypdf exit=124 grund=zeit ausgabe-gekuerzt=false",
                "werkzeug-abbruch programm=ocrmypdf exit=1 grund=speicher-hinweis ausgabe-gekuerzt=true",
                "werkzeug-abbruch programm=ocrmypdf exit=1 grund=speicher-hinweis ausgabe-gekuerzt=false",
                "werkzeug-abbruch programm=img2pdf exit=1 grund=ressourcengrenze ausgabe-gekuerzt=false",
                "werkzeug-abbruch programm=ocrmypdf exit=7 grund=ressourcengrenze ausgabe-gekuerzt=false",
                "werkzeug-abbruch programm=ocrmypdf exit=-9 grund=ressourcengrenze ausgabe-gekuerzt=false",
                "werkzeug-abbruch programm=ocrmypdf exit=137 grund=ressourcengrenze ausgabe-gekuerzt=false");
    }

    @Test
    void dienstErlaubt36MegapixelUndBegrenztAuf25Minuten() throws Exception {
        Files.writeString(job.resolve("quelle-1.pdf"), "synthetisch");
        String script = """
                import importlib.util, pathlib, sys
                spec = importlib.util.spec_from_file_location('dienst', sys.argv[1])
                dienst = importlib.util.module_from_spec(spec)
                spec.loader.exec_module(dienst)
                verzeichnis = pathlib.Path(sys.argv[2]).resolve()
                dienst.ROOT = verzeichnis.parent
                assert dienst.MAX_SECONDS == 1500
                assert dienst.PIXEL_LIMIT == 36
                assert dienst.valid_request({
                    'job': pathlib.Path(sys.argv[2]).name,
                    'programm': 'pdfinfo',
                    'argumente': ['quelle-1.pdf'],
                    'timeout': 1800
                })[3] == 1500
                prefix = ['--output-type', 'pdfa-2', '--rotate-pages', '--deskew',
                          '--max-image-mpixels', '36', '-l', 'deu+eng', '--jobs', '1',
                          '--oversample', '10']
                assert dienst.checked_args('ocrmypdf', prefix + ['quelle-1.pdf', 'pdfa.pdf'],
                                           verzeichnis)[0] == '/usr/bin/ocrmypdf'
                try:
                    dienst.checked_args('ocrmypdf', prefix[:5] + ['36.1'] + prefix[6:]
                                        + ['quelle-1.pdf', 'pdfa.pdf'], verzeichnis)
                except ValueError:
                    pass
                else:
                    raise AssertionError('Pixelgrenze wurde nicht angewendet')
                for optionen in (prefix[:-2], prefix[:-1] + ['11'],
                                 prefix + ['--oversample', '10'],
                                 prefix[:-2] + ['--skip-text'] + prefix[-2:]):
                    try:
                        dienst.checked_args('ocrmypdf', optionen + ['quelle-1.pdf', 'pdfa.pdf'], verzeichnis)
                    except ValueError:
                        pass
                    else:
                        raise AssertionError('Ungültiges oversample akzeptiert')
                """;
        Process prozess = new ProcessBuilder("python3", "-c", script,
                Path.of("src/main/docker/werkzeug-dienst.py").toAbsolutePath().toString(), job.toString())
                .redirectErrorStream(true).start();
        assertThat(prozess.waitFor(10, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
        String ausgabe = new String(prozess.getInputStream().readAllBytes(),
                java.nio.charset.StandardCharsets.UTF_8);
        assertThat(prozess.exitValue()).as(ausgabe).isZero();
    }

    @Test
    void speichergrenzeStehtFuerJedesProgrammImAufruf() throws Exception {
        String script = """
                import importlib.util, pathlib, sys
                from unittest.mock import patch, MagicMock
                spec = importlib.util.spec_from_file_location('dienst', sys.argv[1])
                dienst = importlib.util.module_from_spec(spec)
                spec.loader.exec_module(dienst)
                dienst.ROOT = pathlib.Path(sys.argv[2]).resolve()
                (dienst.ROOT / 'lauf-test').mkdir()
                prozess = MagicMock(pid=123, **{'wait.return_value': 0, 'poll.return_value': 0})
                with patch.object(dienst, 'checked_args', return_value=['werkzeug']), \\
                     patch.object(dienst, 'subreaper'), patch.object(dienst, 'beende_nachfahren'), \\
                     patch.object(dienst.os, 'killpg'), \\
                     patch.object(dienst.subprocess, 'Popen', return_value=prozess) as starten:
                    for programm in dienst.PROGRAMS:
                        assert dienst.run({'job': 'lauf-test', 'programm': programm,
                                           'argumente': [], 'timeout': 10}) == (0, '', False)
                        befehl = starten.call_args.args[0]
                        grenze = {
                            'pruefe-bild': '805306368',
                            'img2pdf': sys.argv[3],
                            'ocrmypdf': sys.argv[4],
                        }.get(programm, '1073741824')
                        assert befehl == ['/usr/bin/prlimit', '--as=' + grenze, '--cpu=750',
                                          '--fsize=1073741824', '--nofile=64', '--', 'werkzeug']
                """;
        Process prozess = new ProcessBuilder("python3", "-c", script,
                Path.of("src/main/docker/werkzeug-dienst.py").toAbsolutePath().toString(), arbeit.toString(),
                Long.toString(Werkzeugstarter.speichergrenze("img2pdf", 1073741824L)),
                Long.toString(Werkzeugstarter.speichergrenze("ocrmypdf", 1073741824L)))
                .redirectErrorStream(true).start();
        assertThat(prozess.waitFor(10, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
        String ausgabe = new String(prozess.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        assertThat(prozess.exitValue()).as(ausgabe).isZero();
    }

    @Test
    void ocrKindprozessAbbruchWirdNurBeiErhoehtemOomZaehlerAlsSpeicherfehlerGemeldet() throws Exception {
        String script = """
                import importlib.util, pathlib, sys
                from unittest.mock import patch, MagicMock
                spec = importlib.util.spec_from_file_location('dienst', sys.argv[1])
                dienst = importlib.util.module_from_spec(spec)
                spec.loader.exec_module(dienst)
                dienst.ROOT = pathlib.Path(sys.argv[2]).resolve()
                (dienst.ROOT / 'lauf-test').mkdir()
                prozess = MagicMock(pid=123, **{'wait.return_value': 7, 'poll.return_value': 7})
                def starten(*args, **kwargs):
                    kwargs['stdout'].write(b'SubprocessOutputError: synthetisch')
                    return prozess
                with patch.object(dienst, 'checked_args', return_value=['werkzeug']), \\
                     patch.object(dienst, 'subreaper'), patch.object(dienst, 'beende_nachfahren'), \\
                     patch.object(dienst.os, 'killpg'), \\
                     patch.object(dienst.subprocess, 'Popen', side_effect=starten):
                    for zaehler, erwartet in [([1, 2], True), ([1, 1], False),
                                               ([None, 2], False), ([1, None], False)]:
                        with patch.object(dienst, 'oom_kills', side_effect=zaehler):
                            code, ausgabe, _ = dienst.run({'job': 'lauf-test', 'programm': 'ocrmypdf',
                                                           'argumente': [], 'timeout': 10})
                        assert code == 7
                        assert ('MemoryError' in ausgabe) == erwartet
                """;
        Process prozess = new ProcessBuilder("python3", "-c", script,
                Path.of("src/main/docker/werkzeug-dienst.py").toAbsolutePath().toString(), arbeit.toString())
                .redirectErrorStream(true).start();
        assertThat(prozess.waitFor(10, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
        String ausgabe = new String(prozess.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        assertThat(prozess.exitValue()).as(ausgabe).isZero();
    }

    @Test
    void bildpruefungUeberSpeichergrenzeScheitertAlsWerkzeuglauf() throws Exception {
        org.junit.jupiter.api.Assumptions.assumeTrue(System.getProperty("os.name").toLowerCase().contains("linux"));
        String script = """
                import importlib.util, pathlib, sys
                from unittest.mock import patch
                spec = importlib.util.spec_from_file_location('dienst', sys.argv[1])
                dienst = importlib.util.module_from_spec(spec)
                spec.loader.exec_module(dienst)
                dienst.ROOT = pathlib.Path(sys.argv[2]).resolve()
                (dienst.ROOT / 'lauf-test').mkdir()
                with patch.object(dienst, 'checked_args', return_value=[
                        sys.executable, '-c', 'bytearray(805306369)']):
                    code, ausgabe, gekuerzt = dienst.run({
                        'job': 'lauf-test', 'programm': 'pruefe-bild', 'argumente': [], 'timeout': 10})
                assert code == 1
                assert 'MemoryError' in ausgabe
                assert not gekuerzt
                assert not (dienst.ROOT / 'lauf-test' / '.werkzeug-lauf').exists()
                """;
        Process prozess = new ProcessBuilder("python3", "-c", script,
                Path.of("src/main/docker/werkzeug-dienst.py").toAbsolutePath().toString(), arbeit.toString())
                .redirectErrorStream(true).start();
        assertThat(prozess.waitFor(15, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
        String ausgabe = new String(prozess.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        assertThat(prozess.exitValue()).as(ausgabe).isZero();
    }

    @Test
    void speicherfehlerDerBildpruefungScheitertMitFesterMeldung() throws Exception {
        stub = HttpServer.create(new java.net.InetSocketAddress("127.0.0.1", 0), 0);
        AtomicReference<String> requestBody = new AtomicReference<>();
        stub.createContext("/v1/run", austausch -> {
            requestBody.set(new String(austausch.getRequestBody().readAllBytes(),
                    java.nio.charset.StandardCharsets.UTF_8));
            byte[] response = "{\"exitCode\":1,\"ausgabe\":\"MemoryError: synthetisch\"}".getBytes(
                    java.nio.charset.StandardCharsets.UTF_8);
            austausch.sendResponseHeaders(200, response.length);
            austausch.getResponseBody().write(response);
            austausch.close();
        });
        stub.start();
        OcrEinstellungen stubEinstellungen = new OcrEinstellungen(Duration.ofMinutes(1), 1, job.getParent(),
                Optional.of(URI.create("http://127.0.0.1:" + stub.getAddress().getPort())), "/usr/bin:/bin");
        OcrMyPdfAdapter adapter = new OcrMyPdfAdapter(stubEinstellungen, Clock.systemUTC());
        OcrQuelle quelle = new OcrQuelle(Quelltyp.PNG,
                () -> new java.io.ByteArrayInputStream(new byte[]{1, 2, 3}));

        assertThatThrownBy(() -> adapter.verarbeiten(OcrEingabe.von(quelle), ergebnis -> ergebnis))
                .isInstanceOf(OcrFehlgeschlagen.class)
                .hasMessage("Bildkopf wurde wegen einer Ressourcengrenze beendet")
                .satisfies(e -> assertThat(((OcrFehlgeschlagen) e).art())
                        .isEqualTo(OcrFehlgeschlagen.Art.RESSOURCEN_GRENZE));
        assertThat(requestBody.get()).contains("\"programm\":\"pruefe-bild\"");
        try (var dateien = Files.list(job.getParent())) {
            assertThat(dateien).containsExactly(job);
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {400, 503})
    void abweisenderDienstIstNichtErreichbar(int status) throws Exception {
        Werkzeugstarter starter = stubStarter(status, "Werkzeugdienst ausgelastet");

        assertThatThrownBy(() -> starter.ausfuehren(Befehl.von("pdfinfo"), job, Instant.now().plusSeconds(10)))
                .isInstanceOf(WerkzeugNichtErreichbar.class)
                .hasMessage("Werkzeugdienst hat die Anfrage abgewiesen (HTTP " + status
                        + ": Werkzeugdienst ausgelastet)")
                .satisfies(e -> assertThat(((OcrFehlgeschlagen) e).art())
                        .isEqualTo(OcrFehlgeschlagen.Art.WERKZEUG));
    }

    @ParameterizedTest
    @ValueSource(ints = {126, 127})
    void nichtStartbaresWerkzeugImDienstIstNichtErreichbar(int exitCode) throws Exception {
        Werkzeugstarter starter = stubStarter(200, "{\"exitCode\":" + exitCode
                + ",\"ausgabe\":\"kurz\",\"ausgabeAbgeschnitten\":true}");

        assertThatThrownBy(() -> starter.ausfuehren(Befehl.von("pdfinfo"), job, Instant.now().plusSeconds(10)))
                .isInstanceOf(WerkzeugNichtErreichbar.class)
                .hasMessage("Werkzeugdienst nicht erreichbar oder Werkzeug nicht startbar")
                .satisfies(e -> assertThat(((OcrFehlgeschlagen) e).art())
                        .isEqualTo(OcrFehlgeschlagen.Art.WERKZEUG));
    }

    @Test
    void andererExitCodeBleibtWerkzeugergebnis() throws Exception {
        Werkzeugstarter starter = stubStarter(200, "{\"exitCode\":1,\"ausgabe\":\"fehler\"}");

        Werkzeugstarter.Lauf ergebnis = starter.ausfuehren(Befehl.von("pdfinfo"), job, Instant.now().plusSeconds(10));

        assertThat(ergebnis.exitCode()).isEqualTo(1);
        assertThat(ergebnis.ausgabe()).isEqualTo("fehler");
    }

    private Werkzeugstarter stubStarter(int status, String inhalt) throws Exception {
        stub = HttpServer.create(new java.net.InetSocketAddress("127.0.0.1", 0), 0);
        stub.createContext("/v1/run", austausch -> {
            byte[] response = inhalt.getBytes(java.nio.charset.StandardCharsets.UTF_8);
            austausch.sendResponseHeaders(status, response.length);
            austausch.getResponseBody().write(response);
            austausch.close();
        });
        stub.start();
        OcrEinstellungen stubEinstellungen = new OcrEinstellungen(Duration.ofMinutes(1), 1, job.getParent(),
                Optional.of(URI.create("http://127.0.0.1:" + stub.getAddress().getPort())), "/usr/bin:/bin");
        return new Werkzeugstarter(stubEinstellungen, Clock.systemUTC());
    }

    @Test
    void dateifehlerdiagnoseEnthaeltWederPfadeNochInhalte() throws Exception {
        String script = """
                import importlib.util, pathlib, sys
                spec = importlib.util.spec_from_file_location('dienst', sys.argv[1])
                dienst = importlib.util.module_from_spec(spec)
                spec.loader.exec_module(dienst)
                dienst.ROOT = pathlib.Path(sys.argv[2]).resolve()
                try:
                    dienst.workspace('lauf-vertraulicher-dateiname')
                    raise AssertionError('Arbeitsverzeichnis fehlt')
                except OSError as fehler:
                    dienst.dateifehler_diagnose(fehler)
                """;
        Process prozess = new ProcessBuilder("python3", "-c", script,
                Path.of("src/main/docker/werkzeug-dienst.py").toAbsolutePath().toString(), arbeit.toString())
                .redirectErrorStream(true).start();
        assertThat(prozess.waitFor(10, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
        String ausgabe = new String(prozess.getInputStream().readAllBytes(),
                java.nio.charset.StandardCharsets.UTF_8);
        assertThat(prozess.exitValue()).as(ausgabe).isZero();
        assertThat(ausgabe.trim()).matches("werkzeug-dateifehler stelle=workspace zeile=[0-9]+ errno=ENOENT "
                + "stdlib=(?:-|(?:gekuerzt,)?(?:pathlib|pfad):[0-9]+(?:,(?:pathlib|pfad):[0-9]+)*) "
                + "python=[0-9]+\\.[0-9]+\\.[0-9]+");
    }

    @Test
    void dienstLehntUnbekannteBefehleUndDateigroessenUeberDerGrenzeAb() throws Exception {
        Werkzeugstarter starter = new Werkzeugstarter(einstellungen, Clock.systemUTC());
        assertThatThrownBy(() -> starter.ausfuehren(Befehl.von("sh", "-c", "echo unerlaubt"), job,
                Instant.now().plusSeconds(10))).isInstanceOf(OcrFehlgeschlagen.class);

        assertThatThrownBy(() -> starter.ausfuehren(Befehl.von("pdfinfo",
                job.resolve("quelle-1.pdf").toString()), job, Instant.now().plusSeconds(10)))
                .isInstanceOf(OcrFehlgeschlagen.class).hasMessageContaining("HTTP 400");

        Path fremdeDatei = Files.writeString(job.resolve("fremd.pdf"), "synthetisch");
        assertThatThrownBy(() -> starter.ausfuehren(Befehl.von("pdfinfo", fremdeDatei.toString()), job,
                Instant.now().plusSeconds(10))).isInstanceOf(OcrFehlgeschlagen.class);

        Path grosseDatei = job.resolve("quelle-1.pdf");
        try (var datei = Files.newByteChannel(grosseDatei, java.util.Set.of(
                java.nio.file.StandardOpenOption.CREATE_NEW, java.nio.file.StandardOpenOption.WRITE))) {
            datei.position(1024L * 1024 * 1024);
            datei.write(java.nio.ByteBuffer.wrap(new byte[]{0}));
        }
        assertThatThrownBy(() -> starter.ausfuehren(Befehl.von("pdfinfo", grosseDatei.toString()), job,
                Instant.now().plusSeconds(10))).hasMessageContaining("Arbeitsverzeichnis überschreitet die Dateigrösse");
    }

    @Test
    void verschwindendeZwischendateiBrichtDiePruefungNichtAb() throws Exception {
        String script = """
                import importlib.util, pathlib, sys
                spec = importlib.util.spec_from_file_location('dienst', sys.argv[1])
                dienst = importlib.util.module_from_spec(spec)
                spec.loader.exec_module(dienst)
                wurzel = pathlib.Path(sys.argv[2]).resolve()
                dienst.ROOT = wurzel
                (wurzel / 'auftrag').mkdir()
                (wurzel / 'auftrag' / 'zwischen.tmp').write_text('synthetisch')
                echt = pathlib.Path.is_file
                def loeschen_nach_pruefung(pfad, *args, **kwargs):
                    ergebnis = echt(pfad, *args, **kwargs)
                    if pfad.name == 'zwischen.tmp':
                        pfad.unlink()
                    return ergebnis
                pathlib.Path.is_file = loeschen_nach_pruefung
                dienst.workspace('auftrag')
                """;
        Path wurzel = Files.createDirectory(arbeit.resolve("fluechtig"));
        Process prozess = new ProcessBuilder("python3", "-c", script,
                Path.of("src/main/docker/werkzeug-dienst.py").toAbsolutePath().toString(), wurzel.toString())
                .redirectErrorStream(true).start();
        assertThat(prozess.waitFor(10, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
        String ausgabe = new String(prozess.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        assertThat(prozess.exitValue()).as(ausgabe).isZero();
    }

    @Test
    void dienstBegrenztArbeitsbereich() throws Exception {
        Path ausserhalb = Files.writeString(arbeit.resolve("synthetische-datei.txt"), "synthetisch");
        Files.createSymbolicLink(job.resolve("synthetischer-link"), ausserhalb);
        assertThatThrownBy(() -> new Werkzeugstarter(einstellungen, Clock.systemUTC()).ausfuehren(
                Befehl.von("pdfinfo", job.resolve("fremd.pdf").toString()), job, Instant.now().plusSeconds(10)))
                .hasMessageContaining("Link ausserhalb des Auftrags");
        Files.delete(job.resolve("synthetischer-link"));

        for (int i = 0; i < 5; i++) {
            Path datei = job.resolve("gross-" + i + ".dat");
            try (var kanal = Files.newByteChannel(datei, java.util.Set.of(
                    java.nio.file.StandardOpenOption.CREATE_NEW, java.nio.file.StandardOpenOption.WRITE))) {
                kanal.position(1024L * 1024 * 1024 - 1);
                kanal.write(java.nio.ByteBuffer.wrap(new byte[]{0}));
            }
        }

        assertThatThrownBy(() -> new Werkzeugstarter(einstellungen, Clock.systemUTC()).ausfuehren(
                Befehl.von("pdfinfo", job.resolve("fremd.pdf").toString()), job, Instant.now().plusSeconds(10)))
                .hasMessageContaining("Arbeitsverzeichnis überschreitet die Gesamtgrösse");
    }

    @Test
    void arbeitsbereichVertraegtVerschwindendeZwischendateien() throws Exception {
        String script = """
                import importlib.util, pathlib, sys
                from unittest.mock import patch
                spec = importlib.util.spec_from_file_location('dienst', sys.argv[1])
                dienst = importlib.util.module_from_spec(spec)
                spec.loader.exec_module(dienst)
                dienst.ROOT = pathlib.Path(sys.argv[2]).resolve()
                job = dienst.ROOT / 'lauf-test'
                job.mkdir()
                nach_stat = job / 'nach-stat'
                vor_stat = job / 'vor-stat'
                nach_stat.touch()
                vor_stat.touch()
                original = pathlib.Path.stat
                besucht = set()
                def stat(path, *args, **kwargs):
                    if kwargs.get('follow_symlinks', True) and path == nach_stat and path not in besucht:
                        besucht.add(path)
                        ergebnis = original(path, *args, **kwargs)
                        path.unlink()
                        return ergebnis
                    if kwargs.get('follow_symlinks', True) and path == vor_stat and path not in besucht:
                        besucht.add(path)
                        path.unlink()
                    return original(path, *args, **kwargs)
                with patch.object(pathlib.Path, 'stat', stat):
                    dienst.workspace('lauf-test')
                assert besucht == {nach_stat, vor_stat}
                """;
        Process prozess = new ProcessBuilder("python3", "-c", script,
                Path.of("src/main/docker/werkzeug-dienst.py").toAbsolutePath().toString(), arbeit.toString())
                .redirectErrorStream(true).start();
        assertThat(prozess.waitFor(10, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
        String ausgabe = new String(prozess.getInputStream().readAllBytes(),
                java.nio.charset.StandardCharsets.UTF_8);
        assertThat(prozess.exitValue()).as(ausgabe).isZero();
    }

    @Test
    void arbeitsbereichUeberspringtVerschwindendenLink() throws Exception {
        String script = """
                import importlib.util, pathlib, sys
                from unittest.mock import patch
                spec = importlib.util.spec_from_file_location('dienst', sys.argv[1])
                dienst = importlib.util.module_from_spec(spec)
                spec.loader.exec_module(dienst)
                dienst.ROOT = pathlib.Path(sys.argv[2]).resolve()
                job = dienst.ROOT / 'lauf-test'
                job.mkdir()
                link = job / 'vergaenglicher-link'
                link.symlink_to(job / 'ziel')
                original = pathlib.Path.resolve
                def resolve(path, *args, **kwargs):
                    if path == link:
                        path.unlink()
                        raise FileNotFoundError(2, 'No such file or directory', str(path))
                    return original(path, *args, **kwargs)
                with patch.object(pathlib.Path, 'resolve', resolve):
                    assert dienst.workspace('lauf-test') == job
                assert not link.exists()
                """;
        Process prozess = new ProcessBuilder("python3", "-c", script,
                Path.of("src/main/docker/werkzeug-dienst.py").toAbsolutePath().toString(), arbeit.toString())
                .redirectErrorStream(true).start();
        assertThat(prozess.waitFor(10, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
        String ausgabe = new String(prozess.getInputStream().readAllBytes(),
                java.nio.charset.StandardCharsets.UTF_8);
        assertThat(prozess.exitValue()).as(ausgabe).isZero();
    }

    @Test
    void arbeitsbereichBehandeltAenderungenAnAllenLinkpruefungen() throws Exception {
        String script = """
                import importlib.util, pathlib, sys
                from contextlib import ExitStack
                from unittest.mock import patch
                spec = importlib.util.spec_from_file_location('dienst', sys.argv[1])
                dienst = importlib.util.module_from_spec(spec)
                spec.loader.exec_module(dienst)
                root = pathlib.Path(sys.argv[2]).resolve()
                dienst.ROOT = root
                original = {
                    'is_symlink': pathlib.Path.is_symlink,
                    'resolve': pathlib.Path.resolve,
                    'exists': pathlib.Path.exists,
                    'is_file': pathlib.Path.is_file,
                }
                for punkt in original:
                    for aktion in ('loeschen', 'neu_intern', 'neu_aussen'):
                        job = root / (punkt + '-' + aktion)
                        job.mkdir()
                        intern = job / 'intern.txt'
                        intern_neu = job / 'intern-neu.txt'
                        extern = root / (punkt + '-' + aktion + '-extern.txt')
                        intern.write_text('intern')
                        intern_neu.write_text('neu')
                        extern.write_text('extern')
                        link = job / 'link'
                        link.symlink_to(intern)
                        aufruf = {'anzahl': 0}
                        methodenaufrufe = []
                        linkpruefungen = {'anzahl': 0}
                        zustand = {'link': False}
                        is_symlink = original['is_symlink']
                        def zaehle_linkpruefung(pfad, *args, **kwargs):
                            zustand['link'] = str(pfad) == str(link)
                            if zustand['link']:
                                linkpruefungen['anzahl'] += 1
                            return is_symlink(pfad, *args, **kwargs)
                        def umschalten(pfad, *args, **kwargs):
                            methodenaufrufe.append(str(pfad))
                            ergebnis = original[punkt](pfad, *args, **kwargs)
                            if punkt == 'is_symlink' and str(pfad) == str(link):
                                linkpruefungen['anzahl'] += 1
                                zustand['link'] = True
                            beobachtet = (punkt in ('is_symlink', 'resolve') and str(pfad) == str(link)
                                          or punkt in ('exists', 'is_file') and zustand['link']
                                          and str(pfad) == str(intern))
                            if beobachtet and aufruf['anzahl'] == 0:
                                aufruf['anzahl'] += 1
                                link.unlink()
                                if aktion == 'loeschen':
                                    raise OSError(22, 'synthetisch')
                                else:
                                    link.symlink_to(intern_neu if aktion == 'neu_intern' else extern)
                            return ergebnis
                        with ExitStack() as patches:
                            if punkt != 'is_symlink':
                                patches.enter_context(patch.object(
                                    pathlib.Path, 'is_symlink', zaehle_linkpruefung))
                            patches.enter_context(patch.object(pathlib.Path, punkt, umschalten))
                            try:
                                dienst.workspace(str(job.relative_to(root)))
                            except ValueError as fehler:
                                if aktion != 'neu_aussen' or 'Link ausserhalb des Auftrags' not in str(fehler):
                                    raise
                            else:
                                if aktion == 'neu_aussen':
                                    raise AssertionError(f'{punkt}: ersetzter Link wurde angenommen')
                        assert aufruf['anzahl'] == 1, (punkt, aktion, aufruf, methodenaufrufe)
                        if aktion != 'neu_aussen':
                            assert linkpruefungen['anzahl'] == (1 if aktion == 'loeschen' else 2), (
                                punkt, aktion, linkpruefungen, aufruf, methodenaufrufe)
                        assert (not link.exists()) if aktion == 'loeschen' else link.is_symlink()
                        if aktion == 'neu_intern':
                            assert link.resolve() == intern_neu
                        if aktion == 'neu_aussen':
                            assert link.resolve() == extern
                for name in ('ordner', 'schleife'):
                    job = root / ('ungueltig-' + name)
                    job.mkdir()
                    if name == 'schleife':
                        link = job / 'link'
                        link.symlink_to(link)
                    else:
                        ziel = job / 'zielordner'
                        ziel.mkdir()
                        link = job / 'link'
                        link.symlink_to(ziel)
                    try:
                        dienst.workspace(str(job.relative_to(root)))
                    except ValueError:
                        pass
                    else:
                        raise AssertionError(f'Dauerhaft ungültiger Link {name} wurde angenommen')
                for aktion in ('loeschen', 'datei', 'intern'):
                    job = root / ('aussen-' + aktion)
                    job.mkdir()
                    link = job / 'link'
                    extern = root / ('aussen-ziel-' + aktion)
                    extern.touch()
                    intern = job / 'intern'
                    intern.touch()
                    link.symlink_to(extern)
                    def resolve_aussen(pfad, *args, **kwargs):
                        ergebnis = original['resolve'](pfad, *args, **kwargs)
                        if pfad == link:
                            link.unlink()
                            if aktion == 'datei':
                                link.touch()
                            elif aktion == 'intern':
                                link.symlink_to(intern)
                        return ergebnis
                    with patch.object(pathlib.Path, 'resolve', resolve_aussen):
                        try:
                            dienst.workspace_entry(link, job)
                        except ValueError as fehler:
                            assert 'Link ausserhalb des Auftrags' in str(fehler)
                        else:
                            raise AssertionError(f'{aktion}: Link wurde angenommen')

                def mehrfach_ersetzen(name, anlegen, austausche):
                    job = root / name
                    job.mkdir()
                    intern = job / 'intern'
                    intern.touch()
                    eintrag = job / 'eintrag'
                    anlegen(eintrag, intern)
                    stand = {'anzahl': 0}
                    def is_symlink_ersetzen(pfad, *args, **kwargs):
                        ergebnis = original['is_symlink'](pfad, *args, **kwargs)
                        if pfad == eintrag and stand['anzahl'] < austausche:
                            stand['anzahl'] += 1
                            neu = job / 'neu'
                            anlegen(neu, intern)
                            neu.replace(eintrag)
                        return ergebnis
                    with patch.object(pathlib.Path, 'is_symlink', is_symlink_ersetzen):
                        dienst.workspace_entry(eintrag, job)
                    return stand['anzahl']
                anlagen = {
                    'datei': lambda pfad, intern: pfad.touch(),
                    'link': lambda pfad, intern: pfad.symlink_to(intern),
                }
                for name, anlegen in anlagen.items():
                    assert mehrfach_ersetzen('mehrfach-' + name, anlegen, 2) == 2
                    try:
                        mehrfach_ersetzen('dauernd-' + name, anlegen, dienst.WORKSPACE_VERSUCHE)
                    except ValueError as fehler:
                        assert 'ungültigen Link' in str(fehler)
                    else:
                        raise AssertionError(f'{name}: dauernder Austausch wurde angenommen')

                job = root / 'ziel-verschwindet'
                job.mkdir()
                ziel = job / 'ziel'
                ziel.touch()
                link = job / 'link'
                link.symlink_to(ziel)
                aufrufe = []
                def ziel_is_file(pfad, *args, **kwargs):
                    if pfad == ziel:
                        aufrufe.append(pfad)
                        ziel.unlink()
                    return original['is_file'](pfad, *args, **kwargs)
                with patch.object(pathlib.Path, 'is_file', ziel_is_file):
                    assert dienst.workspace_entry(link, job) is None
                assert aufrufe == [ziel]

                job = root / 'schleife-ohne-runtimeerror'
                job.mkdir()
                link = job / 'link'
                link.symlink_to(link)
                def resolve_schleife(pfad, *args, **kwargs):
                    return link if pfad == link else original['resolve'](pfad, *args, **kwargs)
                with patch.object(pathlib.Path, 'resolve', resolve_schleife):
                    try:
                        dienst.workspace_entry(link, job)
                    except ValueError:
                        pass
                    else:
                        raise AssertionError('Schleife wurde angenommen')

                job = root / 'kein-verzeichnis'
                job.touch()
                assert dienst.workspace_entry(job / 'datei', root) is None
                """;
        Path wurzel = Files.createDirectory(arbeit.resolve("link-races"));
        Process prozess = new ProcessBuilder("python3", "-c", script,
                Path.of("src/main/docker/werkzeug-dienst.py").toAbsolutePath().toString(), wurzel.toString())
                .redirectErrorStream(true).start();
        assertThat(prozess.waitFor(10, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
        String ausgabe = new String(prozess.getInputStream().readAllBytes(),
                java.nio.charset.StandardCharsets.UTF_8);
        assertThat(prozess.exitValue()).as(ausgabe).isZero();
    }

    @Test
    void prozessendeWirdVollstaendigDurchgesetzt() throws Exception {
        org.junit.jupiter.api.Assumptions.assumeTrue(System.getProperty("os.name").toLowerCase().contains("linux"));
        String script = """
                import importlib.util, os, pathlib, sys
                spec = importlib.util.spec_from_file_location('dienst', sys.argv[1])
                dienst = importlib.util.module_from_spec(spec)
                spec.loader.exec_module(dienst)
                root = pathlib.Path(sys.argv[2])
                dienst.ROOT = root
                (root / 'lauf-test').mkdir()
                code = "import os,time; os.setsid(); time.sleep(60)"
                dienst.checked_args = lambda program, args, directory: [sys.executable, '-c',
                    "import subprocess,sys; p=subprocess.Popen([sys.executable,'-c',sys.argv[1]]); print(p.pid,flush=True)",
                    code]
                _, ausgabe, _ = dienst.run({'job':'lauf-test','programm':'pdfinfo','argumente':[],'timeout':10})
                pid = int(ausgabe.strip())
                try:
                    os.kill(pid, 0)
                    raise SystemExit(3)
                except ProcessLookupError:
                    pass
                """;
        Process prozess = new ProcessBuilder("python3", "-c", script,
                Path.of("src/main/docker/werkzeug-dienst.py").toAbsolutePath().toString(), arbeit.toString())
                .redirectErrorStream(true).start();
        assertThat(prozess.waitFor(15, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
        String ausgabe = new String(prozess.getInputStream().readAllBytes(),
                java.nio.charset.StandardCharsets.UTF_8);
        assertThat(prozess.exitValue()).as(ausgabe).isZero();
    }

    @Test
    void adapterSendetNurDenAuftragsnamenUndErkenntDieAntwortDesDienstes() throws Exception {
        Files.writeString(job.resolve("eingabe.pdf"), "synthetisch");
        AtomicReference<String> requestBody = new AtomicReference<>();
        try (ServerSocket socket = new ServerSocket(0)) {
            socket.setReuseAddress(true);
            int port = socket.getLocalPort();
            socket.close();
            stub = HttpServer.create(new java.net.InetSocketAddress("127.0.0.1", port), 0);
            stub.createContext("/v1/run", austausch -> {
                String request = new String(austausch.getRequestBody().readAllBytes(),
                        java.nio.charset.StandardCharsets.UTF_8);
                requestBody.set(request);
                byte[] response = "{\"exitCode\":0,\"ausgabe\":\"ok\"}".getBytes(
                        java.nio.charset.StandardCharsets.UTF_8);
                austausch.sendResponseHeaders(200, response.length);
                austausch.getResponseBody().write(response);
                austausch.close();
            });
            stub.start();
            OcrEinstellungen stubEinstellungen = new OcrEinstellungen(Duration.ofMinutes(1), 1, job.getParent(),
                    Optional.of(URI.create("http://127.0.0.1:" + port)), "/usr/bin:/bin");
            Werkzeugstarter starter = new Werkzeugstarter(stubEinstellungen, Clock.systemUTC());

            Werkzeugstarter.Lauf antwort = starter.ausfuehren(Befehl.von("pdfinfo",
                    job.resolve("eingabe.pdf").toString()), job, Instant.now().plus(Duration.ofHours(1)));

            assertThat(antwort.exitCode()).isZero();
            assertThat(antwort.ausgabe()).isEqualTo("ok");
            assertThat(requestBody.get()).contains(job.getFileName().toString(), "pdfinfo", "eingabe.pdf",
                    "\"timeout\":1500")
                    .doesNotContain(job.toString());
            stub.stop(0);
            stub = null;
        }
    }

    private static void warteAufDienst(int port) throws Exception {
        HttpClient client = HttpClient.newHttpClient();
        Instant ende = Instant.now().plusSeconds(10);
        while (Instant.now().isBefore(ende)) {
            try {
                if (client.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/health"))
                                .timeout(Duration.ofSeconds(1)).GET().build(), HttpResponse.BodyHandlers.ofString())
                        .statusCode() == 200) {
                    return;
                }
            } catch (java.io.IOException ignored) {
                Thread.sleep(50);
            }
        }
        throw new IllegalStateException("Werkzeug-Dienst im Test nicht gestartet");
    }
}
