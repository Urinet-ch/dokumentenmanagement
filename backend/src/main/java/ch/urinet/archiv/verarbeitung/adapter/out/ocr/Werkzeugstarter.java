package ch.urinet.archiv.verarbeitung.adapter.out.ocr;

import ch.urinet.archiv.verarbeitung.domain.OcrFehlgeschlagen;
import ch.urinet.archiv.verarbeitung.domain.WerkzeugNichtErreichbar;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.jboss.logging.Logger;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/** Führt Werkzeugaufrufe lokal aus oder übergibt sie dem isolierten Werkzeug-Dienst. */
class Werkzeugstarter {

    private static final int NICHT_AUSFUEHRBAR = 126;
    private static final int NICHT_GEFUNDEN = 127;

    private static final Logger LOG = Logger.getLogger(Werkzeugstarter.class);
    private static final Duration BEENDEN_FRIST = Duration.ofSeconds(10);
    private static final long MAX_DIENST_SEKUNDEN = Duration.ofMinutes(25).toSeconds();
    private static final int MAX_AUSGABE = 1024 * 1024;
    private static final long IMG2PDF_MAX_SPEICHER = 768L * 1024 * 1024;
    static final String PRUEFE_BILD = """
            import sys
            from PIL import Image
            Image.MAX_IMAGE_PIXELS = None
            with Image.open(sys.argv[1]) as image:
                limit, frames = int(sys.argv[2]), int(sys.argv[3])
                def check():
                    if image.width < 1 or image.height < 1 or image.width * image.height > limit:
                        sys.exit(42)
                if image.format == "PNG":
                    # APNG-Frames teilen die Bildfläche; seek würde den vorherigen Frame dekodieren.
                    if image.n_frames > frames:
                        sys.exit(43)
                    check()
                else:
                    for index in range(frames + 1):
                        try:
                            image.seek(index)
                        except EOFError:
                            break
                        if index >= frames:
                            sys.exit(43)
                        check()
            """;
    private static final class JsonMapper {
        private static final ObjectMapper INSTANCE = new ObjectMapper();
    }

    record Lauf(int exitCode, String ausgabe, boolean ausgabeAbgeschnitten) {
        Lauf(int exitCode, String ausgabe) {
            this(exitCode, ausgabe, false);
        }

        boolean erfolgreich() {
            return exitCode == 0;
        }
    }

    static String fehlerkategorie(String ausgabe) {
        String text = ausgabe.toLowerCase(Locale.ROOT);
        if (text.contains("permission denied") || text.contains("read-only file system")) {
            return "RECHTE";
        }
        if (text.contains("no space left on device") || text.contains("disk quota exceeded")) {
            return "PLATZ";
        }
        if (text.contains("cannot allocate memory") || text.contains("out of memory")
                || text.contains("memoryerror") || text.contains("pixd not made")) {
            return "SPEICHER";
        }
        if (text.contains("no such file or directory") || text.contains("command not found")) {
            return "PFAD";
        }
        if (text.contains("resource temporarily unavailable") || text.contains("can't start new thread")
                || text.contains("failed to create thread") || text.contains("error creating thread")) {
            return "PROZESSGRENZE";
        }
        if (text.contains("modulenotfounderror") || text.contains("importerror")) {
            return "IMPORT";
        }
        for (String typ : List.of("valueerror", "runtimeerror", "attributeerror", "typeerror",
                "brokenprocesspool", "calledprocesserror", "oserror")) {
            if (text.contains(typ)) {
                return typ.toUpperCase(Locale.ROOT);
            }
        }
        if (text.contains("traceback (most recent call last)")) {
            return "TRACEBACK";
        }
        return "UNBEKANNT";
    }

    static String dienstFehlerkategorie(String antwort) {
        return switch (antwort.strip()) {
            case "Ungültige Werkzeuganfrage", "Ungültiger Auftrag" -> "ANFRAGE";
            case "Ungültige Zeitgrenze" -> "ZEITGRENZE";
            case "Ungültiges Argument" -> "ARGUMENT";
            case "Ungültiges Arbeitsverzeichnis" -> "ARBEITSVERZEICHNIS";
            case "Ungültige Anfragegrösse" -> "ANFRAGEGROESSE";
            case "Werkzeugdienst ausgelastet" -> "DIENST_AUSGELASTET";
            case "Werkzeugeingabe fehlt" -> "EINGABE_FEHLT";
            case "Nicht freigegebener Dateiname" -> "DATEINAME";
            case "Nicht freigegebener Werkzeugaufruf" -> "AUFRUF";
            case "Unbekannter Befehl" -> "BEFEHL";
            case "Arbeitsverzeichnis enthält einen ungültigen Link",
                 "Arbeitsverzeichnis enthält einen Link ausserhalb des Auftrags" -> "ARBEITSBEREICH_LINK";
            case "Arbeitsverzeichnis überschreitet die Dateianzahl",
                 "Arbeitsverzeichnis überschreitet die Dateigrösse",
                 "Arbeitsverzeichnis überschreitet die Gesamtgrösse" -> "ARBEITSBEREICH_GRENZE";
            case "Werkzeugdatei oder Anfrage nicht verfuegbar" -> "DATEI_ODER_ANFRAGE";
            default -> "UNBEKANNT";
        };
    }

    private record Anfrage(String job, String programm, List<String> argumente, int timeout) {
    }

    private record Antwort(int exitCode, String ausgabe, boolean ausgabeAbgeschnitten) {
    }

    private final OcrEinstellungen einstellungen;
    private final Clock uhr;

    Werkzeugstarter(OcrEinstellungen einstellungen, Clock uhr) {
        this.einstellungen = einstellungen;
        this.uhr = uhr;
    }

    Lauf ausfuehren(Befehl befehl, Path laufverzeichnis, Instant frist) throws InterruptedException {
        Duration rest = Duration.between(uhr.instant(), frist);
        if (rest.isNegative() || rest.isZero()) {
            throw zeitueberschreitung(befehl);
        }
        try {
            Lauf ergebnis = einstellungen.werkzeugDienst().isPresent()
                    ? dienst(befehl, laufverzeichnis, rest) : lokal(befehl, laufverzeichnis, rest);
            if (ergebnis.exitCode() == NICHT_GEFUNDEN || ergebnis.exitCode() == NICHT_AUSFUEHRBAR) {
                LOG.warnf("Werkzeug %s nicht startbar (Exit-Code %d)", befehl.programm(), ergebnis.exitCode());
                throw new IOException("Werkzeug nicht startbar, Exit-Code " + ergebnis.exitCode());
            }
            return ergebnis;
        } catch (IOException e) {
            throw new WerkzeugNichtErreichbar("Werkzeugdienst nicht erreichbar oder Werkzeug nicht startbar", e);
        }
    }

    private Lauf dienst(Befehl befehl, Path laufverzeichnis, Duration rest) throws IOException, InterruptedException {
        URI basis = einstellungen.werkzeugDienst().orElseThrow();
        List<String> argumente = new ArrayList<>();
        for (String argument : befehl.argumente()) {
            Path pfad = Path.of(argument);
            if (pfad.isAbsolute()) {
                Path normalisiert = pfad.toAbsolutePath().normalize();
                if (!normalisiert.getParent().equals(laufverzeichnis.toAbsolutePath().normalize())) {
                    throw new OcrFehlgeschlagen(OcrFehlgeschlagen.Art.WERKZEUG,
                            "Werkzeugpfad liegt ausserhalb des Auftragsverzeichnisses");
                }
                argumente.add(normalisiert.getFileName().toString());
            } else {
                argumente.add(argument);
            }
        }
        long sekunden = Math.max(1, Math.min(MAX_DIENST_SEKUNDEN, rest.toSeconds()));
        Anfrage anfrage = new Anfrage(laufverzeichnis.getFileName().toString(), befehl.programm(), argumente,
                Math.toIntExact(sekunden));
        String inhalt = JsonMapper.INSTANCE.writeValueAsString(anfrage);
        HttpRequest request = HttpRequest.newBuilder(basis.resolve("/v1/run"))
                .timeout(rest.plusSeconds(2))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(inhalt, StandardCharsets.UTF_8))
                .build();
        HttpResponse<String> antwort = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build()
                .send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (antwort.statusCode() != 200) {
            LOG.warnf("Werkzeug-Dienst weist %s ab (HTTP %d, Grund %s)", befehl.programm(), antwort.statusCode(),
                    dienstFehlerkategorie(antwort.body()));
            throw new WerkzeugNichtErreichbar(
                    "Werkzeugdienst hat die Anfrage abgewiesen (HTTP " + antwort.statusCode() + ": "
                            + antwort.body().replaceAll("[\\r\\n]", " ").substring(0,
                                    Math.min(120, antwort.body().length())) + ")", null);
        }
        Antwort ergebnis = JsonMapper.INSTANCE.readValue(antwort.body(), Antwort.class);
        if (ergebnis.exitCode() == 124) {
            throw zeitueberschreitung(befehl);
        }
        String ausgabe = ergebnis.ausgabe() == null ? "" : ergebnis.ausgabe();
        boolean abgeschnitten = ergebnis.ausgabeAbgeschnitten() || ausgabe.length() > MAX_AUSGABE;
        if (ausgabe.length() > MAX_AUSGABE) {
            ausgabe = ausgabe.substring(ausgabe.length() - MAX_AUSGABE);
        }
        return new Lauf(ergebnis.exitCode(), ausgabe, abgeschnitten);
    }

    private Lauf lokal(Befehl befehl, Path laufverzeichnis, Duration rest)
            throws IOException, InterruptedException {
        Path ausgabe = Files.createTempFile(laufverzeichnis, "ausgabe-", ".log");
        ProcessBuilder builder = new ProcessBuilder(befehlszeile(befehl))
                .directory(laufverzeichnis.toFile())
                .redirectErrorStream(true)
                .redirectOutput(ausgabe.toFile());
        Map<String, String> umgebung = builder.environment();
        umgebung.clear();
        umgebung.putAll(Map.of("PATH", einstellungen.pfad(), "LANG", "C.UTF-8", "OMP_THREAD_LIMIT", "1",
                "HOME", laufverzeichnis.toString(), "TMPDIR", laufverzeichnis.toString()));
        try {
            Process prozess = builder.start();
            try {
                prozess.getOutputStream().close();
                if (!prozess.waitFor(rest.toMillis(), TimeUnit.MILLISECONDS)) {
                    throw zeitueberschreitung(befehl);
                }
                long laenge = Files.size(ausgabe);
                try (var ausgabeStrom = Files.newInputStream(ausgabe)) {
                    ausgabeStrom.skipNBytes(Math.max(0, laenge - MAX_AUSGABE));
                    return new Lauf(prozess.exitValue(),
                            new String(ausgabeStrom.readAllBytes(), StandardCharsets.UTF_8), laenge > MAX_AUSGABE);
                }
            } finally {
                if (prozess.isAlive()) {
                    beenden(prozess);
                }
            }
        } finally {
            Files.deleteIfExists(ausgabe);
        }
    }

    private List<String> befehlszeile(Befehl befehl) {
        List<String> zeile = new ArrayList<>();
        if (System.getProperty("os.name").startsWith("Linux")) {
            long maxSpeicher = speichergrenze(befehl.programm(), einstellungen.maxSpeicherBytes());
            String grenze = Long.toString(maxSpeicher);
            zeile.addAll(List.of("/usr/bin/prlimit", "--as=" + grenze, "--data=" + grenze, "--"));
        }
        if (befehl.programm().equals("pruefe-bild")) {
            zeile.addAll(List.of("python3", "-c", PRUEFE_BILD));
            zeile.addAll(befehl.argumente());
            return zeile;
        }
        zeile.add(befehl.programm());
        if (befehl.programm().equals("img2pdf")) {
            zeile.add("-v");
        }
        zeile.addAll(befehl.argumente());
        return zeile;
    }

    static long speichergrenze(String programm, long standard) {
        return switch (programm) {
            case "img2pdf" -> Math.min(IMG2PDF_MAX_SPEICHER, standard);
            default -> standard;
        };
    }

    private void beenden(Process prozess) {
        List<ProcessHandle> nachfahren = prozess.descendants().toList();
        prozess.destroyForcibly();
        nachfahren.forEach(ProcessHandle::destroyForcibly);
        try {
            if (!prozess.waitFor(BEENDEN_FRIST.toMillis(), TimeUnit.MILLISECONDS)) {
                LOG.warnf("Werkzeug-Prozess %d nach destroyForcibly nicht beendet", prozess.pid());
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static OcrFehlgeschlagen zeitueberschreitung(Befehl befehl) {
        LOG.warnf("Zeitgrenze des Werkzeugs %s erreicht", befehl.programm());
        return new OcrFehlgeschlagen(OcrFehlgeschlagen.Art.ZEITUEBERSCHREITUNG,
                "Zeitgrenze der Verarbeitung überschritten (" + befehl.programm() + ")");
    }
}
