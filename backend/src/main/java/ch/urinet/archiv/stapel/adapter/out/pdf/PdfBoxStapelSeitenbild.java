package ch.urinet.archiv.stapel.adapter.out.pdf;

import ch.urinet.archiv.stapel.application.StapelSeitenbildPort;
import jakarta.enterprise.context.ApplicationScoped;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.io.MemoryUsageSetting;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Path;

/** Rendert einzelne Originalseiten mit 72 dpi in ein grössenbegrenztes PNG. */
@ApplicationScoped
public class PdfBoxStapelSeitenbild implements StapelSeitenbildPort {

    private static final long MAX_PIXEL = 16_000_000L;
    private static final long MAX_SCRATCH = 512L * 1024 * 1024;

    @Override
    public byte[] png(Path original, int nummer) throws IOException {
        if (nummer < 1) {
            throw new IllegalArgumentException("Seitennummer muss positiv sein");
        }
        var cache = MemoryUsageSetting.setupTempFileOnly(MAX_SCRATCH)
                .setTempDir(original.toAbsolutePath().getParent().toFile());
        try (PDDocument dokument = Loader.loadPDF(original.toFile(), cache.streamCache)) {
            if (nummer > dokument.getNumberOfPages()) {
                throw new IOException("Vorschauseite ausserhalb des Originals");
            }
            var seite = dokument.getPage(nummer - 1);
            double benutzereinheit = seite.getUserUnit();
            if (!Double.isFinite(benutzereinheit) || benutzereinheit <= 0) {
                throw new IOException("Vorschauseite hat eine ungültige Seitengrösse");
            }
            long breite = (long) Math.ceil(seite.getCropBox().getWidth() * benutzereinheit);
            long hoehe = (long) Math.ceil(seite.getCropBox().getHeight() * benutzereinheit);
            if (Math.floorMod(seite.getRotation(), 180) == 90) {
                long tausch = breite;
                breite = hoehe;
                hoehe = tausch;
            }
            if (breite < 1 || hoehe < 1 || breite > MAX_PIXEL / hoehe) {
                throw new IOException("Vorschauseite überschreitet die Bildgrenze");
            }
            BufferedImage bild = new PDFRenderer(dokument).renderImageWithDPI(nummer - 1, 72, ImageType.RGB);
            try (ByteArrayOutputStream ausgabe = new ByteArrayOutputStream()) {
                if (!ImageIO.write(bild, "PNG", ausgabe)) {
                    throw new IOException("PNG-Vorschau konnte nicht erstellt werden");
                }
                return ausgabe.toByteArray();
            } finally {
                bild.flush();
            }
        }
    }
}
