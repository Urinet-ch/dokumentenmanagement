package ch.urinet.archiv.stapel.adapter.out.pdf;

import ch.urinet.archiv.stapel.application.ScanPdfPort;
import jakarta.enterprise.context.ApplicationScoped;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.io.MemoryUsageSetting;
import org.apache.pdfbox.pdmodel.PDDocument;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.DigestInputStream;
import java.security.MessageDigest;

/** Prüfsumme vor der Dateiprüfung; PDFBox verwendet dateibasierten Zwischenspeicher. */
@ApplicationScoped
public class ScanPdfPruefung implements ScanPdfPort {
    private static final long MAX_SCRATCH = 512L * 1024 * 1024;
    private static final int MAX_SEITEN = 300;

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
        try (InputStream eingabe = Files.newInputStream(datei)) {
            if (!java.util.Arrays.equals(eingabe.readNBytes(4), new byte[]{'%', 'P', 'D', 'F'})) {
                throw new UngueltigesPdf("PDF");
            }
        }
        var cache = MemoryUsageSetting.setupTempFileOnly(MAX_SCRATCH).setTempDir(arbeit.toFile());
        try (PDDocument pdf = Loader.loadPDF(datei.toFile(), cache.streamCache)) {
            int seiten = pdf.getNumberOfPages();
            if (seiten < 1 || seiten > MAX_SEITEN) {
                throw new UngueltigesPdf("SEITENZAHL");
            }
            return seiten;
        } catch (UngueltigesPdf e) {
            throw e;
        } catch (IOException e) {
            throw new UngueltigesPdf("PDF", e);
        }
    }

}
