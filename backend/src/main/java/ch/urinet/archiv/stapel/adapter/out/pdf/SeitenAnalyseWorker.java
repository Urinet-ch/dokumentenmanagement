package ch.urinet.archiv.stapel.adapter.out.pdf;

import ch.urinet.archiv.stapel.domain.AnalysierteSeite;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.contentstream.operator.Operator;
import org.apache.pdfbox.cos.COSBase;
import org.apache.pdfbox.io.MemoryUsageSetting;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.graphics.image.PDImage;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PageDrawer;
import org.apache.pdfbox.rendering.PageDrawerParameters;
import org.apache.pdfbox.rendering.PDFRenderer;

import java.awt.image.BufferedImage;
import java.io.DataOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.file.Path;
import java.util.List;

/** Untersucht genau eine Seite in einem eigenen, begrenzten Prozess. */
public final class SeitenAnalyseWorker {
    static final int EXIT_HEAP = 20;
    static final int EXIT_RENDER = 21;
    static final int EXIT_PDF = 22;
    private static final long MAX_PIXEL = 16_000_000;
    private static final long MAX_ZWISCHENABLAGE = 512L * 1024 * 1024;
    private static final int DPI = 150;

    private SeitenAnalyseWorker() {
    }

    public static void main(String[] args) {
        try {
            analysieren(args);
        } catch (OutOfMemoryError e) {
            System.exit(EXIT_HEAP);
        } catch (RenderFehler e) {
            System.exit(EXIT_RENDER);
        } catch (Exception e) {
            System.exit(EXIT_PDF);
        }
    }

    private static void analysieren(String[] args) throws Exception {
        if (args.length != 5) {
            throw new IllegalArgumentException("Ungültiger Seitenanalyse-Aufruf");
        }
        Path datei = Path.of(args[0]);
        int nummer = Integer.parseInt(args[1]);
        BigDecimal schwelle = new BigDecimal(args[2]);
        int maxSeiten = Integer.parseInt(args[4]);
        var cache = MemoryUsageSetting.setupTempFileOnly(MAX_ZWISCHENABLAGE)
                .setTempDir(Path.of(args[3]).toFile());
        try (PDDocument dokument = Loader.loadPDF(datei.toFile(), cache.streamCache)) {
            int anzahl = dokument.getNumberOfPages();
            if (anzahl < 1 || anzahl > maxSeiten || nummer < 1 || nummer > anzahl) {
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
            var renderer = new FehlerwerfenderRenderer(dokument);
            renderer.setSubsamplingAllowed(true);
            BufferedImage bild;
            try {
                bild = renderer.renderImageWithDPI(nummer - 1, DPI, ImageType.GRAY);
            } catch (IOException | RuntimeException e) {
                throw new RenderFehler(e);
            }
            AnalysierteSeite ergebnis = SeitenBildAnalyse.analysieren(nummer, bild, schwelle);
            bild.flush();
            var ausgabe = new DataOutputStream(System.out);
            ausgabe.writeInt(anzahl);
            ausgabe.writeUTF(ergebnis.typ().name());
            ausgabe.writeUTF(ergebnis.code() == null ? "" : ergebnis.code().inhalt());
            ausgabe.writeUTF(ergebnis.tintenanteil().toPlainString());
            BigDecimal aufloesung = renderer.aufloesung(seite.getCropBox().getWidth(), seite.getUserUnit());
            ausgabe.writeUTF(aufloesung == null ? "" : aufloesung.toPlainString());
            ausgabe.flush();
        }
    }
    private static final class FehlerwerfenderRenderer extends PDFRenderer {
        private int bildbreite;

        private FehlerwerfenderRenderer(PDDocument dokument) {
            super(dokument);
        }

        private BigDecimal aufloesung(float seitenbreite, float userUnit) {
            if (bildbreite == 0) {
                return null;
            }
            if (!Float.isFinite(userUnit) || userUnit <= 0) {
                throw new IllegalArgumentException("Ungültige Seiteneinheit");
            }
            return BigDecimal.valueOf(bildbreite).multiply(BigDecimal.valueOf(72))
                    .divide(BigDecimal.valueOf(seitenbreite).multiply(BigDecimal.valueOf(userUnit)),
                            6, RoundingMode.HALF_UP);
        }

        @Override
        protected PageDrawer createPageDrawer(PageDrawerParameters parameter) throws IOException {
            return new PageDrawer(parameter) {
                @Override
                public void drawImage(PDImage bild) throws IOException {
                    bildbreite = Math.max(bildbreite, bild.getWidth());
                    super.drawImage(bild);
                }

                @Override
                protected void operatorException(Operator operator, List<COSBase> operanden, IOException fehler)
                        throws IOException {
                    throw new IOException("PDF-Renderfehler", fehler);
                }
            };
        }
    }

    private static final class RenderFehler extends Exception {
        private static final long serialVersionUID = 1L;

        private RenderFehler(Exception ursache) {
            super(ursache);
        }
    }
}
