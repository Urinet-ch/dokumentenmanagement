package ch.urinet.archiv.spike.golden;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.DecodeHintType;
import com.google.zxing.LuminanceSource;
import com.google.zxing.MultiFormatReader;
import com.google.zxing.NotFoundException;
import com.google.zxing.PlanarYUVLuminanceSource;
import com.google.zxing.Result;
import com.google.zxing.common.GlobalHistogramBinarizer;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.multi.GenericMultipleBarcodeReader;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferByte;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Req 7.11, design.md «SwissQrLeser»: QR deterministisch lesen, nur Payloads mit Kopf SPC. */
public final class SwissQrLeser {

    public record QrDaten(String iban, BigDecimal betrag, String waehrung, String referenztyp, String referenz,
                          String zahlungsempfaenger, boolean betragUngueltig,
                          ch.urinet.archiv.ki.domain.QrErgebnis pruefergebnis, int anzahl) {
        public QrDaten(String iban, BigDecimal betrag, String waehrung, String referenztyp, String referenz,
                       String zahlungsempfaenger) {
            this(iban, betrag, waehrung, referenztyp, referenz, zahlungsempfaenger, false, null, 1);
        }

        public QrDaten(String iban, BigDecimal betrag, String waehrung, String referenztyp, String referenz,
                       String zahlungsempfaenger, boolean betragUngueltig) {
            this(iban, betrag, waehrung, referenztyp, referenz, zahlungsempfaenger, betragUngueltig, null, 1);
        }

        boolean gueltig() {
            return pruefergebnis == null || pruefergebnis.gueltig();
        }

        ch.urinet.archiv.ki.domain.QrDaten backend() {
            return new ch.urinet.archiv.ki.domain.QrDaten(iban, betrag, waehrung, referenztyp, referenz,
                    zahlungsempfaenger, betragUngueltig, pruefergebnis, anzahl);
        }
    }

    private static final Map<DecodeHintType, Object> HINWEISE = Map.of(
            DecodeHintType.TRY_HARDER, Boolean.TRUE,
            DecodeHintType.POSSIBLE_FORMATS, List.of(BarcodeFormat.QR_CODE),
            DecodeHintType.CHARACTER_SET, "UTF-8");

    private SwissQrLeser() {
    }

    /** Erster gültiger Swiss QR Code, sonst der erste; Anzahl verschiedener Codes über alle Seiten. */
    public static Optional<QrDaten> lies(List<Path> seiten) throws IOException {
        Map<String, QrDaten> codes = new LinkedHashMap<>();
        for (Path seite : seiten) {
            BufferedImage bild = ImageIO.read(seite.toFile());
            if (bild == null) {
                continue;
            }
            lesen(bild).forEach(codes::putIfAbsent);
        }
        return massgebend(codes);
    }

    static Optional<QrDaten> lies(BufferedImage bild) {
        return massgebend(lesen(bild));
    }

    private static Optional<QrDaten> massgebend(Map<String, QrDaten> codes) {
        return codes.values().stream().filter(QrDaten::gueltig).findFirst()
                .or(() -> codes.values().stream().findFirst())
                .map(q -> new QrDaten(q.iban(), q.betrag(), q.waehrung(), q.referenztyp(), q.referenz(),
                        q.zahlungsempfaenger(), q.betragUngueltig(), q.pruefergebnis(), codes.size()));
    }

    private static Map<String, QrDaten> lesen(BufferedImage bild) {
        int b = bild.getWidth(), h = bild.getHeight();
        byte[] grau = luminanz(bild);
        Map<String, QrDaten> codes = lesen(new PlanarYUVLuminanceSource(grau, b, h, 0, 0, b, h, false));
        if (!codes.isEmpty() || b < 2 || h < 2) {
            return codes;
        }
        return lesen(new PlanarYUVLuminanceSource(halbiert(grau, b, h), b / 2, h / 2, 0, 0, b / 2, h / 2, false));
    }

    private static Map<String, QrDaten> lesen(LuminanceSource quelle) {
        Map<String, QrDaten> codes = new LinkedHashMap<>();
        for (BinaryBitmap bitmap : List.of(new BinaryBitmap(new HybridBinarizer(quelle)),
                new BinaryBitmap(new GlobalHistogramBinarizer(quelle)))) {
            try {
                for (Result r : new GenericMultipleBarcodeReader(new MultiFormatReader()).decodeMultiple(bitmap, HINWEISE)) {
                    parse(r.getText()).ifPresent(q -> codes.putIfAbsent(r.getText(), q));
                }
            } catch (NotFoundException e) {
                // nächste Variante
            }
        }
        return codes;
    }

    private static byte[] luminanz(BufferedImage bild) {
        int b = bild.getWidth(), h = bild.getHeight();
        if (bild.getType() == BufferedImage.TYPE_BYTE_GRAY
                && bild.getRaster().getDataBuffer() instanceof DataBufferByte puffer
                && puffer.getNumBanks() == 1 && puffer.getData().length == b * h) {
            return puffer.getData();
        }
        byte[] grau = new byte[b * h];
        int[] zeile = new int[b];
        for (int y = 0; y < h; y++) {
            bild.getRGB(0, y, b, 1, zeile, 0, b);
            for (int x = 0; x < b; x++) {
                int p = zeile[x];
                int wert = (p >>> 24) == 0 ? 0xFF
                        : (306 * ((p >> 16) & 0xFF) + 601 * ((p >> 8) & 0xFF) + 117 * (p & 0xFF) + 0x200) >> 10;
                grau[y * b + x] = (byte) wert;
            }
        }
        return grau;
    }

    private static byte[] halbiert(byte[] grau, int b, int h) {
        int hb = b / 2, hh = h / 2;
        byte[] klein = new byte[hb * hh];
        for (int y = 0; y < hh; y++) {
            int o = 2 * y * b, u = o + b;
            for (int x = 0; x < hb; x++) {
                int summe = (grau[o + 2 * x] & 0xFF) + (grau[o + 2 * x + 1] & 0xFF)
                        + (grau[u + 2 * x] & 0xFF) + (grau[u + 2 * x + 1] & 0xFF);
                klein[y * hb + x] = (byte) ((summe + 2) / 4);
            }
        }
        return klein;
    }

    public static Optional<QrDaten> parse(String payload) {
        return ch.urinet.archiv.ki.domain.QrDaten.parse(payload).map(q ->
                new QrDaten(q.iban(), q.betrag(), q.waehrung(), q.referenztyp(), q.referenz(),
                        q.zahlungsempfaenger(), q.betragUngueltig(), q.pruefergebnis(), q.anzahl()));
    }
}
