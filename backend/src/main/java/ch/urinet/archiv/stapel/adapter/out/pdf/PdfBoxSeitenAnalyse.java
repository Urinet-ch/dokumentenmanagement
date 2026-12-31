package ch.urinet.archiv.stapel.adapter.out.pdf;

import ch.urinet.archiv.stapel.application.SeitenAnalysePort;
import ch.urinet.archiv.stapel.domain.AnalysierteSeite;
import ch.urinet.archiv.stapel.domain.SeitenAnalyse;
import ch.urinet.archiv.stapel.domain.TrennblattCode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

/** Rastert jede Seite in einem separat begrenzten Prozess. */
@ApplicationScoped
public class PdfBoxSeitenAnalyse implements SeitenAnalysePort {
    private static final int MAX_ANTWORT = 4096;
    private static final long DEFAULT_MAX_PDF_BYTES = 200L * 1024 * 1024;
    private static final int MAX_SEITEN = 300;
    private static final Duration SEITENFRIST_STANDARD = Duration.ofSeconds(30);
    private static final Duration GESAMTFRIST_STANDARD = Duration.ofMinutes(10);
    private final long maxPdfBytes;
    private final int maxSeiten;
    private final Duration seitenfrist;
    private final Duration gesamtfrist;

    public PdfBoxSeitenAnalyse() {
        this(DEFAULT_MAX_PDF_BYTES, MAX_SEITEN, SEITENFRIST_STANDARD, GESAMTFRIST_STANDARD);
    }

    PdfBoxSeitenAnalyse(Duration seitenfrist, Duration gesamtfrist) {
        this(DEFAULT_MAX_PDF_BYTES, MAX_SEITEN, seitenfrist, gesamtfrist);
    }

    @Inject
    public PdfBoxSeitenAnalyse(@ConfigProperty(name = "archiv.scan.max-groesse",
            defaultValue = "209715200") long maxPdfBytes,
            @ConfigProperty(name = "archiv.stapel.seitenanalyse.max-seiten", defaultValue = "300") int maxSeiten,
            @ConfigProperty(name = "archiv.stapel.seitenanalyse.seitenzeitgrenze",
                    defaultValue = "30s") Duration seitenfrist,
            @ConfigProperty(name = "archiv.stapel.seitenanalyse.gesamtzeitgrenze",
                    defaultValue = "10m") Duration gesamtfrist) {
        if (maxPdfBytes < 1 || maxSeiten < 1 || maxSeiten > MAX_SEITEN) {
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
    public List<AnalysierteSeite> analysieren(Path pdf, BigDecimal schwelle)
            throws IOException, InterruptedException {
        if (schwelle == null || schwelle.compareTo(SeitenAnalyse.MIN_SCHWELLE) < 0
                || schwelle.compareTo(SeitenAnalyse.MAX_SCHWELLE) > 0) {
            throw new IllegalArgumentException("Leerseitenschwelle ausserhalb der erlaubten Grenzen");
        }
        Path datei = pdf.toRealPath();
        if (!Files.isRegularFile(datei) || Files.size(datei) > maxPdfBytes) {
            throw new IOException("Stapeldatei fehlt oder überschreitet die Grössengrenze");
        }
        long start = System.nanoTime();
        if (!PdfBoxProzessPlatz.PLATZ.tryAcquire(restzeit(start), TimeUnit.NANOSECONDS)) {
            throw gesamtzeitUeberschritten();
        }
        try {
            List<AnalysierteSeite> ergebnisse = new ArrayList<>();
            int anzahl = 1;
            for (int nummer = 1; nummer <= anzahl; nummer++) {
                Ergebnis ergebnis = seite(datei, nummer, schwelle, start);
                pruefeGesamtzeit(start);
                if (nummer == 1) {
                    anzahl = ergebnis.anzahl();
                } else if (anzahl != ergebnis.anzahl()) {
                    throw new IOException("Seitenzahl des Stapels hat sich geändert");
                }
                ergebnisse.add(ergebnis.seite());
            }
            pruefeGesamtzeit(start);
            return List.copyOf(ergebnisse);
        } finally {
            PdfBoxProzessPlatz.PLATZ.release();
        }
    }

    private Ergebnis seite(Path datei, int nummer, BigDecimal schwelle, long start)
            throws IOException, InterruptedException {
        try (var arbeit = new Arbeitsverzeichnis(Files.createTempDirectory(datei.getParent(), "seitenanalyse-"))) {
            return seite(datei, nummer, schwelle, arbeit.pfad(), start);
        }
    }

    private Ergebnis seite(Path datei, int nummer, BigDecimal schwelle, Path arbeit, long start)
            throws IOException, InterruptedException {
        List<String> befehl = new ArrayList<>();
        if (System.getProperty("os.name").startsWith("Linux")) {
            befehl.addAll(List.of("/usr/bin/prlimit", "--as=2147483648", "--data=603979776", "--"));
        }
        befehl.addAll(List.of(Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-Xmx192m", "-XX:MaxMetaspaceSize=96m", "-XX:CompressedClassSpaceSize=32m",
                "-XX:ReservedCodeCacheSize=32m", "-XX:MaxDirectMemorySize=16m", "-XX:ActiveProcessorCount=2",
                "-Xss512k", "-Djava.awt.headless=true", "-Djava.io.tmpdir=" + arbeit,
                "-cp", klassenpfad(), SeitenAnalyseWorker.class.getName(), datei.toString(),
                Integer.toString(nummer), schwelle.stripTrailingZeros().toPlainString(), arbeit.toString(),
                Integer.toString(maxSeiten)));
        ProcessBuilder starter = new ProcessBuilder(befehl).directory(arbeit.toFile())
                .redirectError(ProcessBuilder.Redirect.DISCARD);
        starter.environment().clear();
        starter.environment().put("LANG", "C.UTF-8");
        Process prozess = starter.start();
        try (var eingabe = prozess.getOutputStream();
             var ausgabe = prozess.getInputStream();
             var fehler = prozess.getErrorStream()) {
            try {
                eingabe.close();
                long timeout = Math.min(seitenfrist.toNanos(), restzeit(start));
                if (!prozess.waitFor(timeout, TimeUnit.NANOSECONDS)) {
                    pruefeGesamtzeit(start);
                    throw new IOException("Zeitgrenze der Seitenanalyse überschritten");
                }
                pruefeGesamtzeit(start);
                if (prozess.exitValue() != 0) {
                    String ursache = switch (prozess.exitValue()) {
                        case SeitenAnalyseWorker.EXIT_HEAP -> "Arbeitsspeichergrenze überschritten";
                        case SeitenAnalyseWorker.EXIT_RENDER -> "PDF-Seite konnte nicht gerendert werden";
                        case SeitenAnalyseWorker.EXIT_PDF -> "PDF konnte nicht gelesen oder ausgewertet werden";
                        default -> "unbekannter Workerfehler";
                    };
                    throw new IOException("Seitenanalyse fehlgeschlagen: " + ursache
                            + " (Exit " + prozess.exitValue() + ")");
                }
                byte[] daten = ausgabe.readNBytes(MAX_ANTWORT + 1);
                if (daten.length > MAX_ANTWORT) {
                    throw new IOException("Antwort der Seitenanalyse überschreitet die Grenze");
                }
                return lesen(daten, nummer, maxSeiten);
            } finally {
                if (prozess.isAlive()) {
                    beenden(prozess);
                }
            }
        }
    }

    private long restzeit(long start) throws IOException {
        long rest = gesamtfrist.toNanos() - (System.nanoTime() - start);
        if (rest <= 0) {
            throw gesamtzeitUeberschritten();
        }
        return rest;
    }

    private void pruefeGesamtzeit(long start) throws IOException {
        restzeit(start);
    }

    private static IOException gesamtzeitUeberschritten() {
        return new SeitenAnalysePort.Gesamtzeitgrenze();
    }

    private static void beenden(Process prozess) throws IOException {
        prozess.destroyForcibly();
        long ende = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        boolean unterbrochen = false;
        try {
            while (prozess.isAlive()) {
                long rest = ende - System.nanoTime();
                if (rest <= 0) {
                    throw new IOException("Seitenanalyse-Prozess konnte nicht beendet werden");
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

    private static Ergebnis lesen(byte[] daten, int nummer, int maxSeiten) throws IOException {
        try (var eingabe = new DataInputStream(new ByteArrayInputStream(daten))) {
            int anzahl = eingabe.readInt();
            var typ = AnalysierteSeite.Typ.valueOf(eingabe.readUTF());
            String inhalt = eingabe.readUTF();
            TrennblattCode code = inhalt.isEmpty() ? null : TrennblattCode.lesen(inhalt)
                    .orElseThrow(() -> new IOException("Ungültiger Code in der Seitenanalyse"));
            BigDecimal anteil = new BigDecimal(eingabe.readUTF());
            String dpi = eingabe.readUTF();
            if (anzahl < nummer || anzahl > maxSeiten || eingabe.available() != 0) {
                throw new IOException("Ungültige Antwort der Seitenanalyse");
            }
            return new Ergebnis(anzahl, new AnalysierteSeite(nummer, typ, code, anteil,
                    dpi.isEmpty() ? null : new BigDecimal(dpi)));
        } catch (IllegalArgumentException e) {
            throw new IOException("Ungültige Antwort der Seitenanalyse", e);
        }
    }

    static String klassenpfad() {
        var quelle = SeitenAnalyseWorker.class.getProtectionDomain().getCodeSource();
        if (quelle != null && "file".equals(quelle.getLocation().getProtocol())) {
            try {
                Path app = Path.of(quelle.getLocation().toURI()).getParent();
                if (app != null && app.getFileName().toString().equals("app")) {
                    Path basis = app.getParent();
                    return String.join(System.getProperty("path.separator"), app.resolve("*").toString(),
                            basis.resolve("lib/main/*").toString(), basis.resolve("lib/boot/*").toString());
                }
            } catch (java.net.URISyntaxException e) {
                throw new IllegalStateException("Klassenpfad der Seitenanalyse ungültig", e);
            }
        }
        return System.getProperty("surefire.test.class.path", System.getProperty("java.class.path"));
    }

    private record Ergebnis(int anzahl, AnalysierteSeite seite) {
    }

    private record Arbeitsverzeichnis(Path pfad) implements AutoCloseable {
        @Override
        public void close() throws IOException {
            try (var dateien = Files.newDirectoryStream(pfad)) {
                for (Path datei : dateien) {
                    Files.delete(datei);
                }
            }
            Files.delete(pfad);
        }
    }
}
