package ch.urinet.archiv.verarbeitung.adapter.out.ocr;

import java.net.URI;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;

/** Einstellungen des OCR-Adapters ({@code archiv.ocr.*}). */
public record OcrEinstellungen(Duration zeitgrenze, int jobs, long maxSpeicherBytes, long maxPixel, int maxSeiten,
                               Path arbeitsverzeichnis, Optional<URI> werkzeugDienst, String pfad) {

    private static final long STANDARD_MAX_SPEICHER_BYTES = 1024L * 1024 * 1024;
    private static final long STANDARD_MAX_PIXEL = 36_000_000;
    private static final int STANDARD_MAX_SEITEN = 500;
    private static final long SEKUNDEN_PRO_SEITE = 10;
    private static final long SOCKEL_SEKUNDEN = 120;
    private static final long MAX_ZEITGRENZE_SEKUNDEN = Duration.ofMinutes(25).toSeconds();
    private static final Pattern SICHERER_PFAD = Pattern.compile("/[A-Za-z0-9._/-]*");

    public OcrEinstellungen(Duration zeitgrenze, int jobs, Path arbeitsverzeichnis, Optional<URI> werkzeugDienst,
                            String pfad) {
        this(zeitgrenze, jobs, STANDARD_MAX_SPEICHER_BYTES, STANDARD_MAX_PIXEL, STANDARD_MAX_SEITEN,
                arbeitsverzeichnis, werkzeugDienst, pfad);
    }

    public OcrEinstellungen {
        Objects.requireNonNull(zeitgrenze, "zeitgrenze");
        Objects.requireNonNull(arbeitsverzeichnis, "arbeitsverzeichnis");
        Objects.requireNonNull(werkzeugDienst, "werkzeugDienst");
        Objects.requireNonNull(pfad, "pfad");
        if (zeitgrenze.isNegative() || zeitgrenze.isZero()) {
            throw new IllegalArgumentException("archiv.ocr.zeitgrenze muss positiv sein");
        }
        if (jobs < 1) {
            throw new IllegalArgumentException("archiv.ocr.jobs muss mindestens 1 sein");
        }
        if (maxSpeicherBytes < 1) {
            throw new IllegalArgumentException("archiv.ocr.max-speicher-bytes muss positiv sein");
        }
        if (maxPixel < 1) {
            throw new IllegalArgumentException("archiv.ocr.max-pixel muss positiv sein");
        }
        if (maxSeiten < 1) {
            throw new IllegalArgumentException("archiv.ocr.max-seiten muss mindestens 1 sein");
        }
        arbeitsverzeichnis = arbeitsverzeichnis.toAbsolutePath().normalize();
        if (!SICHERER_PFAD.matcher(arbeitsverzeichnis.toString()).matches()) {
            throw new IllegalArgumentException("archiv.ocr.arbeitsverzeichnis darf nur A-Z, a-z, 0-9, . _ / - enthalten");
        }
        werkzeugDienst.ifPresent(uri -> {
            if (!"http".equals(uri.getScheme()) || uri.getHost() == null || uri.getPort() < 1
                    || uri.getRawUserInfo() != null || uri.getRawQuery() != null || uri.getRawFragment() != null) {
                throw new IllegalArgumentException("archiv.ocr.werkzeug-dienst ungültig");
            }
        });
    }

    public static void pruefeZeitgrenze(Duration ocr, Duration verarbeiten) {
        if (ocr.compareTo(verarbeiten) >= 0) {
            throw new IllegalStateException("archiv.ocr.zeitgrenze (" + ocr + ") muss unter "
                    + "archiv.auftrag.zeitgrenze.VERARBEITEN (" + verarbeiten + ") liegen");
        }
    }

    Duration zeitgrenzeFuerSeiten(int seiten) {
        if (seiten < 1) {
            throw new IllegalArgumentException("seiten muss mindestens 1 sein");
        }
        long sekunden = SOCKEL_SEKUNDEN + SEKUNDEN_PRO_SEITE * seiten;
        Duration seitenfrist = Duration.ofSeconds(Math.min(sekunden, MAX_ZEITGRENZE_SEKUNDEN));
        return zeitgrenze.compareTo(seitenfrist) < 0 ? zeitgrenze : seitenfrist;
    }

}
