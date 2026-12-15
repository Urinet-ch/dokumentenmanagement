package ch.urinet.archiv.stapel.adapter.out.pdf;

import ch.urinet.archiv.stapel.application.ScanPdfPort;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.io.MemoryUsageSetting;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.DigestInputStream;
import java.security.MessageDigest;

/** Prüfsumme vor der Dateiprüfung; PDFBox verwendet dateibasierten Zwischenspeicher. */
@ApplicationScoped
public class ScanPdfPruefung implements ScanPdfPort {
    private static final long MAX_SCRATCH = 512L * 1024 * 1024;
    private final int maxSeiten;

    public ScanPdfPruefung() {
        this(300);
    }

    @Inject
    public ScanPdfPruefung(@ConfigProperty(name = "archiv.stapel.seitenanalyse.max-seiten",
            defaultValue = "300") int maxSeiten) {
        if (maxSeiten < 1 || maxSeiten > 300) {
            throw new IllegalArgumentException("Ungültige Seitenzahlgrenze");
        }
        this.maxSeiten = maxSeiten;
    }

    @Override
    public ScanPdfPort.Pruefsumme pruefsumme(Path datei) throws IOException {
        MessageDigest digest = ch.urinet.archiv.ablage.domain.Pruefsumme.sha256();
        long groesse;
        try (InputStream eingabe = new DigestInputStream(Files.newInputStream(datei,
                java.nio.file.LinkOption.NOFOLLOW_LINKS), digest)) {
            groesse = eingabe.transferTo(OutputStream.nullOutputStream());
        }
        return new ScanPdfPort.Pruefsumme(ch.urinet.archiv.ablage.domain.Pruefsumme.hex(digest), groesse);
    }

    @Override
    public int seiten(Path datei, long groesse, long maxGroesse, Path arbeit) throws IOException {
        if (maxGroesse < 1 || groesse < 1 || groesse > maxGroesse) {
            throw new UngueltigesPdf("GROESSE");
        }
        pruefeArbeitsverzeichnis(arbeit);
        ScanPdfPort.Pruefsumme vorPruefung = pruefsumme(datei);
        if (vorPruefung.groesse() != groesse) {
            throw new IOException("PDF-Datei änderte sich vor der Prüfung");
        }
        try (InputStream eingabe = Files.newInputStream(datei)) {
            if (!java.util.Arrays.equals(eingabe.readNBytes(4), new byte[]{'%', 'P', 'D', 'F'})) {
                throw new UngueltigesPdf("PDF");
            }
        }
        var cache = MemoryUsageSetting.setupTempFileOnly(MAX_SCRATCH).setTempDir(arbeit.toFile());
        try (PDDocument pdf = Loader.loadPDF(datei.toFile(), cache.streamCache)) {
            int seiten = pdf.getNumberOfPages();
            if (seiten < 1 || seiten > maxSeiten) {
                throw new UngueltigesPdf("SEITENZAHL");
            }
            return seiten;
        } catch (UngueltigesPdf e) {
            throw e;
        } catch (IOException e) {
            if (dateisystemFehler(e)) {
                throw e;
            }
            ScanPdfPort.Pruefsumme nachFehler = pruefsumme(datei);
            if (!vorPruefung.equals(nachFehler)) {
                e.addSuppressed(new IOException("PDF-Datei änderte sich während der Prüfung"));
                throw e;
            }
            throw new UngueltigesPdf("PDF", e);
        }
    }

    private static void pruefeArbeitsverzeichnis(Path arbeit) throws IOException {
        Path pruefdatei = Files.createTempFile(arbeit, "scan-", ".tmp");
        Files.delete(pruefdatei);
    }

    private static boolean dateisystemFehler(IOException fehler) {
        for (Throwable ursache = fehler; ursache != null; ursache = ursache.getCause()) {
            if (ursache instanceof FileNotFoundException || ursache instanceof FileSystemException
                    || ursache instanceof InterruptedIOException) {
                return true;
            }
        }
        return false;
    }

}
