package ch.urinet.archiv.stapel.adapter.out.pdf;

import ch.urinet.archiv.stapel.domain.AnalysierteSeite;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.io.MemoryUsageSetting;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;

import java.io.DataOutputStream;
import java.math.BigDecimal;
import java.nio.file.Path;

/** Untersucht genau eine Seite in einem eigenen, begrenzten Prozess. */
public final class SeitenAnalyseWorker {
    private static final long MAX_PIXEL = 16_000_000;
    private static final long MAX_ZWISCHENABLAGE = 512L * 1024 * 1024;
    private static final int DPI = 150;

    private SeitenAnalyseWorker() {
    }

    public static void main(String[] args) throws Exception {
        if (args.length != 4) {
            throw new IllegalArgumentException("Ungültiger Seitenanalyse-Aufruf");
        }
        Path datei = Path.of(args[0]);
        int nummer = Integer.parseInt(args[1]);
        BigDecimal schwelle = new BigDecimal(args[2]);
        var cache = MemoryUsageSetting.setupTempFileOnly(MAX_ZWISCHENABLAGE)
                .setTempDir(Path.of(args[3]).toFile());
        try (PDDocument dokument = Loader.loadPDF(datei.toFile(), cache.streamCache)) {
            int anzahl = dokument.getNumberOfPages();
            if (anzahl < 1 || anzahl > 300 || nummer < 1 || nummer > anzahl) {
                throw new IllegalArgumentException("Ungültige Seitenzahl");
            }
            var seite = dokument.getPage(nummer - 1);
            var box = seite.getCropBox();
            double breite = box.getWidth() * (double) DPI / 72;
            double hoehe = box.getHeight() * (double) DPI / 72;
            if (!Double.isFinite(breite) || !Double.isFinite(hoehe) || breite < 1 || hoehe < 1
                    || Math.ceil(breite) * Math.ceil(hoehe) > MAX_PIXEL) {
                throw new IllegalArgumentException("Seitenbild überschreitet die Rastergrenze");
            }
            var bild = new PDFRenderer(dokument).renderImageWithDPI(nummer - 1, DPI, ImageType.GRAY);
            AnalysierteSeite ergebnis = SeitenBildAnalyse.analysieren(nummer, bild, schwelle);
            bild.flush();
            var ausgabe = new DataOutputStream(System.out);
            ausgabe.writeInt(anzahl);
            ausgabe.writeUTF(ergebnis.typ().name());
            ausgabe.writeUTF(ergebnis.code() == null ? "" : ergebnis.code().inhalt());
            ausgabe.writeUTF(ergebnis.tintenanteil().toPlainString());
            ausgabe.flush();
        }
    }
}
