package ch.urinet.archiv.stapel.adapter.out.pdf;

import ch.urinet.archiv.stapel.application.StapelSeitenbildPort;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

/** Rendert einzelne Originalseiten ausserhalb des API-Prozesses mit denselben Grenzen wie die Stapelanalyse. */
@ApplicationScoped
public class PdfBoxStapelSeitenbild implements StapelSeitenbildPort {

    private static final long DEFAULT_MAX_PDF = 200L * 1024 * 1024;
    private static final int DEFAULT_MAX_SEITEN = 300;

    private final long maxPdfBytes;
    private final int maxSeiten;
    private final Duration seitenfrist;
    private final Duration gesamtfrist;

    public PdfBoxStapelSeitenbild() {
        this(DEFAULT_MAX_PDF, DEFAULT_MAX_SEITEN, Duration.ofSeconds(30), Duration.ofMinutes(10));
    }

    @Inject
    public PdfBoxStapelSeitenbild(@ConfigProperty(name = "archiv.scan.max-groesse",
            defaultValue = "209715200") long maxPdfBytes,
            @ConfigProperty(name = "archiv.stapel.seitenanalyse.max-seiten", defaultValue = "300") int maxSeiten,
            @ConfigProperty(name = "archiv.stapel.seitenanalyse.seitenzeitgrenze",
                    defaultValue = "30s") Duration seitenfrist,
            @ConfigProperty(name = "archiv.stapel.seitenanalyse.gesamtzeitgrenze",
                    defaultValue = "10m") Duration gesamtfrist) {
        if (maxPdfBytes < 1 || maxSeiten < 1 || maxSeiten > DEFAULT_MAX_SEITEN) {
            throw new IllegalArgumentException("Ungültige Grössen- oder Seitenzahlgrenze");
        }
        if (seitenfrist.isZero() || seitenfrist.isNegative() || seitenfrist.toMillis() == 0) {
            throw new IllegalArgumentException("Ungültige Zeitgrenze");
        }
        if (gesamtfrist.isZero() || gesamtfrist.isNegative() || gesamtfrist.toMillis() == 0) {
            throw new IllegalArgumentException("Ungültige Gesamtzeitgrenze");
        }
        this.maxPdfBytes = maxPdfBytes;
        this.maxSeiten = maxSeiten;
        this.seitenfrist = seitenfrist;
        this.gesamtfrist = gesamtfrist;
    }

    @Override
    public byte[] png(Original original, int nummer) throws IOException, InterruptedException {
        if (nummer < 1) {
            throw new IllegalArgumentException("Seitennummer muss positiv sein");
        }
        long start = System.nanoTime();
        long zeitgrenze = Math.min(seitenfrist.toNanos(), gesamtfrist.toNanos());
        if (!PdfBoxProzessPlatz.PLATZ.tryAcquire(zeitgrenze, TimeUnit.NANOSECONDS)) {
            throw new IOException("Zeitgrenze der Seitenvorschau überschritten");
        }
        Path temporaer = null;
        Process prozess = null;
        try {
            Path datei = original.laden().toRealPath();
            if (!Files.isRegularFile(datei) || Files.size(datei) > maxPdfBytes) {
                throw new IOException("Stapeldatei fehlt oder überschreitet die Grössengrenze");
            }
            temporaer = Files.createTempDirectory(datei.getParent(), "stapel-vorschau-");
            Path ausgabe = temporaer.resolve("vorschau.png");
            prozess = new ProcessBuilder(befehl(datei, nummer, maxSeiten, temporaer, ausgabe))
                    .directory(temporaer.toFile())
                    .redirectError(ProcessBuilder.Redirect.DISCARD)
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                    .start();
            try (var eingabe = prozess.getOutputStream();
                 var ausgabeStrom = prozess.getInputStream();
                 var fehler = prozess.getErrorStream()) {
                eingabe.close();
                long rest = zeitgrenze - (System.nanoTime() - start);
                if (rest <= 0 || !prozess.waitFor(rest, TimeUnit.NANOSECONDS)) {
                    beenden(prozess);
                    throw new IOException("Zeitgrenze der Seitenvorschau überschritten");
                }
                if (prozess.exitValue() != 0) {
                    throw switch (prozess.exitValue()) {
                        case StapelVorschauWorker.EXIT_HEAP -> new IOException("Arbeitsspeichergrenze überschritten");
                        case StapelVorschauWorker.EXIT_RENDER -> new IOException("PDF-Seite konnte nicht gerendert werden");
                        default -> new IOException("Stapel-Vorschau konnte nicht erstellt werden");
                    };
                }
                long groesse = Files.size(ausgabe);
                if (groesse < 8 || groesse > StapelVorschauWorker.MAX_PNG_BYTES) {
                    throw new IOException("PNG-Vorschau überschreitet die Bildgrenze");
                }
                try (var bild = Files.newInputStream(ausgabe)) {
                    byte[] png = bild.readNBytes((int) StapelVorschauWorker.MAX_PNG_BYTES + 1);
                    if (png.length < 8 || png.length > StapelVorschauWorker.MAX_PNG_BYTES) {
                        throw new IOException("PNG-Vorschau überschreitet die Bildgrenze");
                    }
                    return png;
                }
            }
        } finally {
            try {
                if (prozess != null && prozess.isAlive()) {
                    beenden(prozess);
                }
            } finally {
                try {
                    if (temporaer != null) {
                        dateienLoeschen(temporaer);
                    }
                } finally {
                    PdfBoxProzessPlatz.PLATZ.release();
                }
            }
        }
    }

    private static void beenden(Process prozess) throws IOException {
        prozess.destroyForcibly();
        long ende = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        boolean unterbrochen = false;
        try {
            while (prozess.isAlive()) {
                long rest = ende - System.nanoTime();
                if (rest <= 0) {
                    throw new IOException("Seitenvorschau-Prozess konnte nicht beendet werden");
                }
                try {
                    prozess.waitFor(rest, TimeUnit.NANOSECONDS);
                } catch (InterruptedException e) {
                    unterbrochen = true;
                }
            }
        } finally {
            if (unterbrochen) {
                Thread.currentThread().interrupt();
            }
        }
    }

    private static void dateienLoeschen(Path verzeichnis) throws IOException {
        try (Stream<Path> pfade = Files.walk(verzeichnis)) {
            for (Path pfad : pfade.sorted(java.util.Comparator.reverseOrder()).toList()) {
                Files.delete(pfad);
            }
        }
    }

    private static List<String> befehl(Path datei, int nummer, int maxSeiten, Path temp, Path ausgabe) {
        List<String> befehl = new ArrayList<>();
        if (System.getProperty("os.name").startsWith("Linux")) {
            befehl.addAll(List.of("/usr/bin/prlimit", "--as=2147483648", "--data=603979776", "--"));
        }
        befehl.addAll(List.of(Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-Xmx192m", "-XX:MaxMetaspaceSize=96m", "-XX:CompressedClassSpaceSize=32m",
                "-XX:ReservedCodeCacheSize=32m", "-XX:MaxDirectMemorySize=16m", "-XX:ActiveProcessorCount=2",
                "-Xss512k", "-Djava.awt.headless=true", "-Djava.io.tmpdir=" + temp,
                "-cp", PdfBoxSeitenAnalyse.klassenpfad(), StapelVorschauWorker.class.getName(),
                datei.toString(), Integer.toString(nummer), Integer.toString(maxSeiten), temp.toString(),
                ausgabe.toString()));
        return befehl;
    }
}
