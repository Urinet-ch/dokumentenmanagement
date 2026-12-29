package ch.urinet.archiv.ki.adapter.out.qr;

import ch.urinet.archiv.ki.application.QrLeserPort;
import ch.urinet.archiv.ki.domain.QrDaten;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.DecodeHintType;
import com.google.zxing.LuminanceSource;
import com.google.zxing.MultiFormatReader;
import com.google.zxing.NotFoundException;
import com.google.zxing.Result;
import com.google.zxing.PlanarYUVLuminanceSource;
import com.google.zxing.common.GlobalHistogramBinarizer;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.multi.GenericMultipleBarcodeReader;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferByte;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Liest die Swiss QR Codes (Req 7.11, Spec 14, Req 4, design.md «KI», {@code SwissQrLeser}) aus den mit {@code pdftoppm -r 300}
 * gerenderten Seiten, wie im Golden-Lauf: je Seite das Original und, nur wenn dort keiner gefunden wird, eine Fassung
 * mit halber Grösse, je mit zwei Binarisierern; nur Payloads mit Kopf {@code SPC} zählen. Speicher (Stufe A,
 * design.md «Umsetzung 3.2»): Seite für Seite, graue Seiten ({@code pdftoppm -gray}) ohne Kopie als Helligkeit, die
 * halbe Fassung als Byte-Feld; eine Seite von 8.7 Mio. Pixeln belegt so rund 11 MB statt über 40 MB. Breite und Höhe
 * kommen zuerst aus dem Kopf der Datei; hat eine Seite mehr als {@code archiv.ki.render-pixel-max} Pixel, wird sie
 * ausgelassen, bevor ein Raster angelegt wird (Review PR #120: ein PDF mit grosser MediaBox, ein graues TIFF mit LZW
 * ist klein auf der Platte, sein Raster aber nicht).
 */
@ApplicationScoped
public class ZxingQrLeser implements QrLeserPort {

    private static final Logger LOG = Logger.getLogger(ZxingQrLeser.class);

    private static final Map<DecodeHintType, Object> HINWEISE = Map.of(
            DecodeHintType.TRY_HARDER, Boolean.TRUE,
            DecodeHintType.POSSIBLE_FORMATS, List.of(BarcodeFormat.QR_CODE),
            DecodeHintType.CHARACTER_SET, "UTF-8");

    private final long pixelMax;
    private final Clock uhr;

    @Inject
    public ZxingQrLeser(@ConfigProperty(name = "archiv.ki.render-pixel-max") long pixelMax) {
        this(pixelMax, Clock.systemUTC());
    }

    public ZxingQrLeser(long pixelMax, Clock uhr) {
        this.pixelMax = pixelMax;
        this.uhr = uhr;
    }

    @Override
    public Optional<QrDaten> lesen(UUID dokument, List<Path> seiten, Instant ende) {
        return lesenMitFrist(dokument, seiten, ende).daten();
    }

    @Override
    public LeseErgebnis lesenMitFrist(UUID dokument, List<Path> seiten, Instant ende) {
        Map<String, QrDaten> codes = new LinkedHashMap<>();
        int gelesen = 0;
        boolean fristAbgelaufen = false;
        for (int i = 0; i < seiten.size(); i++) {
            if (!uhr.instant().isBefore(ende)) {
                LOG.infof("Swiss QR Code: Dokument %s, %d Seiten gelesen; Anzahl ist eine Untergrenze",
                        dokument, gelesen);
                fristAbgelaufen = true;
                break;
            }
            try {
                Optional<BufferedImage> bild = bild(seiten.get(i));
                if (bild.isEmpty()) {
                    LOG.warnf("Swiss QR Code: %s von Dokument %s über %d Pixeln, ausgelassen", seitenangabe(seiten, i),
                            dokument, pixelMax);
                    continue;
                }
                lesen(bild.get()).forEach(codes::putIfAbsent);
                gelesen++;
            } catch (IOException | RuntimeException e) {
                // eine unlesbare Seite verhindert den Vorschlag nicht; nur der Klassenname (Req 16.7)
                LOG.debugf("Swiss QR Code: Seite nicht lesbar (%s)", e.getClass().getName());
            }
        }
        Optional<QrDaten> massgebend = massgebend(codes.values());
        if (codes.size() > 1) {
            LOG.infof("Swiss QR Code: Dokument %s trägt %d verschiedene Codes", dokument, codes.size());
        }
        return new LeseErgebnis(massgebend.map(q -> q.mitAnzahl(codes.size())), fristAbgelaufen);
    }

    /** Massgebend ist der erste gültige Code in Seitenreihenfolge, sonst der erste (Spec 14, design.md «Ablauf»). */
    static Optional<QrDaten> massgebend(Collection<QrDaten> codes) {
        return codes.stream().filter(QrDaten::gueltig).findFirst().or(() -> codes.stream().findFirst());
    }

    /**
     * Angabe einer Seite für das Log: Dateiname und Stelle in der Liste, z. B. «seite-12.ppm (gerenderte Seite 2 von
     * 2)». Bewusst keine Seitennummer des PDF: Die Liste kann Seiten auslassen oder bei mehr als
     * {@code archiv.ki.render-seiten-max} Seiten die letzte anhängen (Review PR #124), und das Dateimuster kennt nur
     * der Render-Adapter. Ohne Pfad und ohne Inhalt (Req 16.7).
     */
    static String seitenangabe(List<Path> seiten, int i) {
        return seiten.get(i).getFileName() + " (gerenderte Seite " + (i + 1) + " von " + seiten.size() + ")";
    }

    /**
     * Seite wie {@link ImageIO#read(java.io.File)}, aber mit Prüfung der Abmessungen aus dem Kopf vor dem Lesen; leer,
     * wenn die Seite mehr als {@link #pixelMax} Pixel hat.
     */
    private Optional<BufferedImage> bild(Path seite) throws IOException {
        try (ImageInputStream ein = ImageIO.createImageInputStream(seite.toFile())) {
            Iterator<ImageReader> leser = ein == null ? null : ImageIO.getImageReaders(ein);
            if (leser == null || !leser.hasNext()) {
                throw new IOException("Seite nicht lesbar");
            }
            ImageReader reader = leser.next();
            try {
                reader.setInput(ein, true, true);
                if ((long) reader.getWidth(0) * reader.getHeight(0) > pixelMax) {
                    return Optional.empty();
                }
                return Optional.of(reader.read(0, reader.getDefaultReadParam()));
            } finally {
                reader.dispose();
            }
        }
    }

    /** Alle verschiedenen Codes einer Seite (Text der Nutzlast als Schlüssel) in der Reihenfolge des Fundes. */
    static Map<String, QrDaten> lesen(BufferedImage bild) {
        int b = bild.getWidth();
        int h = bild.getHeight();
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
                for (Result r : new GenericMultipleBarcodeReader(new MultiFormatReader())
                        .decodeMultiple(bitmap, HINWEISE)) {
                    QrDaten.parse(r.getText()).ifPresent(q -> codes.putIfAbsent(r.getText(), q));
                }
            } catch (NotFoundException e) {
                // nächste Variante
            }
        }
        return codes;
    }

    /**
     * Helligkeit je Pixel (ein Byte): eine graue Seite ({@code pdftoppm -gray}) ohne Kopie direkt aus dem Raster, sonst
     * mit der Formel von ZXing ({@code BufferedImageLuminanceSource}), Zeile für Zeile.
     */
    static byte[] luminanz(BufferedImage bild) {
        int b = bild.getWidth();
        int h = bild.getHeight();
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

    /** Halbe Grösse als Mittel je 2×2 Pixel (Flächenmittel wie {@code SCALE_SMOOTH} im Golden-Lauf). */
    static byte[] halbiert(byte[] grau, int b, int h) {
        int hb = b / 2;
        int hh = h / 2;
        byte[] klein = new byte[hb * hh];
        for (int y = 0; y < hh; y++) {
            int o = 2 * y * b;
            int u = o + b;
            for (int x = 0; x < hb; x++) {
                int summe = (grau[o + 2 * x] & 0xFF) + (grau[o + 2 * x + 1] & 0xFF) + (grau[u + 2 * x] & 0xFF)
                        + (grau[u + 2 * x + 1] & 0xFF);
                klein[y * hb + x] = (byte) ((summe + 2) / 4);
            }
        }
        return klein;
    }
}
