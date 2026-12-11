package ch.urinet.archiv.stapel.adapter.out.pdf;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.io.MemoryUsageSetting;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;

/** Rendert eine Seite mit begrenztem Heap und einer durch den aufrufenden Prozess erzwungenen Frist. */
public final class StapelVorschauWorker {
    static final int EXIT_HEAP = 20;
    static final int EXIT_RENDER = 21;
    private static final long MAX_PIXEL = 16_000_000L;
    private static final long MAX_SCRATCH = 512L * 1024 * 1024;
    static final long MAX_PNG_BYTES = 64L * 1024 * 1024;

    private StapelVorschauWorker() {
    }

    public static void main(String[] args) {
        try {
            rendern(args);
        } catch (OutOfMemoryError e) {
            System.exit(EXIT_HEAP);
        } catch (IOException | RuntimeException e) {
            System.exit(EXIT_RENDER);
        }
    }

    private static void rendern(String[] args) throws IOException {
        if (args.length != 5) {
            throw new IllegalArgumentException("Ungültiger Vorschau-Aufruf");
        }
        Path datei = Path.of(args[0]);
        int nummer = Integer.parseInt(args[1]);
        int maxSeiten = Integer.parseInt(args[2]);
        Path temp = Path.of(args[3]);
        Path ausgabe = Path.of(args[4]);
        var cache = MemoryUsageSetting.setupTempFileOnly(MAX_SCRATCH).setTempDir(temp.toFile());
        try (PDDocument dokument = Loader.loadPDF(datei.toFile(), cache.streamCache)) {
            int anzahl = dokument.getNumberOfPages();
            if (anzahl < 1 || anzahl > maxSeiten || nummer < 1 || nummer > anzahl) {
                throw new IllegalArgumentException("Ungültige Seitenzahl");
            }
            var seite = dokument.getPage(nummer - 1);
            double breite = seite.getCropBox().getWidth() * (double) seite.getUserUnit();
            double hoehe = seite.getCropBox().getHeight() * (double) seite.getUserUnit();
            if (Math.floorMod(seite.getRotation(), 180) == 90) {
                double tausch = breite;
                breite = hoehe;
                hoehe = tausch;
            }
            if (!Double.isFinite(breite) || !Double.isFinite(hoehe) || breite < 1 || hoehe < 1
                    || breite > MAX_PIXEL / hoehe) {
                throw new IllegalArgumentException("Vorschauseite überschreitet die Bildgrenze");
            }
            BufferedImage bild = new PDFRenderer(dokument).renderImageWithDPI(nummer - 1, 72, ImageType.RGB);
            try (OutputStream ausgabeStrom = Files.newOutputStream(ausgabe);
                 OutputStream begrenzt = new BegrenzterStrom(ausgabeStrom, MAX_PNG_BYTES)) {
                if (!ImageIO.write(bild, "PNG", begrenzt)) {
                    throw new IOException("PNG-Vorschau konnte nicht erstellt werden");
                }
            } finally {
                bild.flush();
            }
        }
    }

    private static final class BegrenzterStrom extends FilterOutputStream {
        private final long maximum;
        private long geschrieben;

        private BegrenzterStrom(OutputStream ausgabe, long maximum) {
            super(ausgabe);
            this.maximum = maximum;
        }

        @Override
        public void write(int wert) throws IOException {
            pruefen(1);
            out.write(wert);
            geschrieben++;
        }

        @Override
        public void write(byte[] daten, int offset, int laenge) throws IOException {
            pruefen(laenge);
            out.write(daten, offset, laenge);
            geschrieben += laenge;
        }

        private void pruefen(int laenge) throws IOException {
            if (laenge < 0 || geschrieben > maximum - laenge) {
                throw new IOException("PNG-Vorschau überschreitet die Bildgrenze");
            }
        }
    }
}
