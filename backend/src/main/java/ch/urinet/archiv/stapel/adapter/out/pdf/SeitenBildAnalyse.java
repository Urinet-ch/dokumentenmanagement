package ch.urinet.archiv.stapel.adapter.out.pdf;

import ch.urinet.archiv.stapel.domain.AnalysierteSeite;
import ch.urinet.archiv.stapel.domain.SeitenAnalyse;
import ch.urinet.archiv.stapel.domain.TrennblattCode;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.DecodeHintType;
import com.google.zxing.LuminanceSource;
import com.google.zxing.NotFoundException;
import com.google.zxing.Result;
import com.google.zxing.client.j2se.BufferedImageLuminanceSource;
import com.google.zxing.common.GlobalHistogramBinarizer;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.multi.qrcode.QRCodeMultiReader;

import java.awt.image.BufferedImage;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Wertet das bereits gerasterte Graubild einer einzelnen Seite aus. */
public final class SeitenBildAnalyse {
    private static final Map<DecodeHintType, Object> HINWEISE = Map.of(
            DecodeHintType.TRY_HARDER, Boolean.TRUE,
            DecodeHintType.POSSIBLE_FORMATS, List.of(BarcodeFormat.QR_CODE),
            DecodeHintType.CHARACTER_SET, "UTF-8");

    private SeitenBildAnalyse() {
    }

    public static AnalysierteSeite analysieren(int nummer, BufferedImage bild, BigDecimal schwelle) {
        if (bild.getType() != BufferedImage.TYPE_BYTE_GRAY || bild.getWidth() < 1 || bild.getHeight() < 1) {
            throw new IllegalArgumentException("Ein Graubild der Seite ist erforderlich");
        }
        int links = bild.getWidth() / 20;
        int oben = bild.getHeight() / 20;
        int rechts = bild.getWidth() - links;
        int unten = bild.getHeight() - oben;
        long dunkel = 0;
        var raster = bild.getRaster();
        for (int y = oben; y < unten; y++) {
            for (int x = links; x < rechts; x++) {
                if (raster.getSample(x, y, 0) < 160) {
                    dunkel++;
                }
            }
        }
        long pixel = (long) (rechts - links) * (unten - oben);
        BigDecimal anteil = BigDecimal.valueOf(dunkel).divide(BigDecimal.valueOf(pixel), 12, RoundingMode.HALF_UP);
        QrErgebnis qr = trennblatt(bild);
        return SeitenAnalyse.einstufen(nummer, qr.code().orElse(null), qr.erkannt(), anteil, schwelle);
    }

    private record QrErgebnis(boolean erkannt, Optional<TrennblattCode> code) {
    }

    private static QrErgebnis trennblatt(BufferedImage bild) {
        LuminanceSource quelle = new BufferedImageLuminanceSource(bild);
        boolean erkannt = false;
        for (LuminanceSource variante : List.of(quelle, quelle.invert())) {
            for (BinaryBitmap bitmap : List.of(new BinaryBitmap(new HybridBinarizer(variante)),
                    new BinaryBitmap(new GlobalHistogramBinarizer(variante)))) {
                try {
                    for (Result ergebnis : new QRCodeMultiReader().decodeMultiple(bitmap, HINWEISE)) {
                        erkannt = true;
                        Optional<TrennblattCode> code = TrennblattCode.lesen(ergebnis.getText());
                        if (code.isPresent()) {
                            return new QrErgebnis(true, code);
                        }
                    }
                } catch (NotFoundException e) {
                    // Nächste Variante probieren.
                }
            }
        }
        return new QrErgebnis(erkannt, Optional.empty());
    }
}
