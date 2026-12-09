package ch.urinet.archiv.verarbeitung.adapter.out.ocr;

import java.nio.file.Path;
import java.time.Duration;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Einstellungen des OCR-Adapters ({@code archiv.ocr.*}).
 *
 * @param zeitgrenze         Zeitbudget eines ganzen Laufs, unter {@code archiv.auftrag.zeitgrenze.VERARBEITEN}
 * @param jobs               {@code ocrmypdf --jobs}; Stufe A 1 (seitenweise nacheinander, design.md «Stufen»)
 * @param maxSpeicherBytes   maximaler Adressraum je Werkzeugprozess
 * @param maxPixel           maximale Pixelzahl je Bild und Seite
 * @param maxSeiten          maximale Seitenzahl eines Verarbeitungslaufs
 * @param arbeitsverzeichnis Basis der Laufverzeichnisse; nur {@code [A-Za-z0-9._/-]}, absolut
 * @param containerImage     Image, in dem Werkzeuge ohne Netzwerk und App-Geheimnisse laufen
 * @param docker             Programm des Docker-Clients (nur mit {@code containerImage})
 * @param pfad               {@code PATH} der Werkzeuge im direkten Aufruf (OCRmyPDF startet Tesseract und Ghostscript)
 */
public record OcrEinstellungen(Duration zeitgrenze, int jobs, long maxSpeicherBytes, long maxPixel, int maxSeiten,
                               Path arbeitsverzeichnis, Optional<String> containerImage, String docker, String pfad,
                               Optional<String> containerVolume, Optional<String> containerVolumeSubpfad,
                               Optional<String> dockerHost) {

    private static final long STANDARD_MAX_SPEICHER_BYTES = 512L * 1024 * 1024;
    private static final long STANDARD_MAX_PIXEL = 25_000_000;
    private static final int STANDARD_MAX_SEITEN = 500;

    /** Keine Zeichen, die {@code docker -v} trennt ({@code :} {@code ,}), keine Leerzeichen oder Steuerzeichen. */
    private static final Pattern SICHERER_PFAD = Pattern.compile("/[A-Za-z0-9._/-]*");
    private static final Pattern IMAGE = Pattern.compile("[a-z0-9][a-z0-9._/:@-]*");
    private static final Pattern VOLUME = Pattern.compile("[A-Za-z0-9][A-Za-z0-9_.-]*");
    private static final Pattern VOLUMEN_SUBPFAD = Pattern.compile("[A-Za-z0-9][A-Za-z0-9._/-]*");
    private static final Pattern DOCKER_HOST = Pattern.compile("(unix|tcp)://[A-Za-z0-9._:/-]+");

    public OcrEinstellungen(Duration zeitgrenze, int jobs, Path arbeitsverzeichnis,
                            Optional<String> containerImage, String docker, String pfad) {
        this(zeitgrenze, jobs, STANDARD_MAX_SPEICHER_BYTES, STANDARD_MAX_PIXEL, STANDARD_MAX_SEITEN,
                arbeitsverzeichnis, containerImage, docker, pfad, Optional.empty(), Optional.empty(), Optional.empty());
    }

    public OcrEinstellungen(Duration zeitgrenze, int jobs, Path arbeitsverzeichnis,
                            Optional<String> containerImage, String docker, String pfad,
                            Optional<String> containerVolume, Optional<String> containerVolumeSubpfad,
                            Optional<String> dockerHost) {
        this(zeitgrenze, jobs, STANDARD_MAX_SPEICHER_BYTES, STANDARD_MAX_PIXEL, STANDARD_MAX_SEITEN,
                arbeitsverzeichnis, containerImage, docker, pfad, containerVolume, containerVolumeSubpfad, dockerHost);
    }

    public OcrEinstellungen(Duration zeitgrenze, int jobs, long maxSpeicherBytes, long maxPixel, int maxSeiten,
                            Path arbeitsverzeichnis, Optional<String> containerImage, String docker, String pfad) {
        this(zeitgrenze, jobs, maxSpeicherBytes, maxPixel, maxSeiten, arbeitsverzeichnis, containerImage, docker, pfad,
                Optional.empty(), Optional.empty(), Optional.empty());
    }

    public OcrEinstellungen {
        Objects.requireNonNull(zeitgrenze, "zeitgrenze");
        Objects.requireNonNull(arbeitsverzeichnis, "arbeitsverzeichnis");
        Objects.requireNonNull(containerImage, "containerImage");
        Objects.requireNonNull(docker, "docker");
        Objects.requireNonNull(pfad, "pfad");
        Objects.requireNonNull(containerVolume, "containerVolume");
        Objects.requireNonNull(containerVolumeSubpfad, "containerVolumeSubpfad");
        Objects.requireNonNull(dockerHost, "dockerHost");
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
        containerImage = containerImage.filter(image -> !image.isBlank());
        if (containerImage.isPresent() && !IMAGE.matcher(containerImage.get()).matches()) {
            throw new IllegalArgumentException("archiv.ocr.container-image ungültig");
        }
        containerVolume = containerVolume.filter(value -> !value.isBlank());
        containerVolumeSubpfad = containerVolumeSubpfad.filter(value -> !value.isBlank());
        dockerHost = dockerHost.filter(value -> !value.isBlank());
        if (containerVolume.isPresent() && !VOLUME.matcher(containerVolume.get()).matches()) {
            throw new IllegalArgumentException("archiv.ocr.container-volume ungültig");
        }
        if (containerVolume.isPresent() != containerVolumeSubpfad.isPresent()) {
            throw new IllegalArgumentException("container-volume und container-volume-subpfad müssen gemeinsam gesetzt sein");
        }
        if (containerVolumeSubpfad.isPresent() && (!VOLUMEN_SUBPFAD.matcher(containerVolumeSubpfad.get()).matches()
                || containerVolumeSubpfad.get().startsWith("/")
                || containerVolumeSubpfad.get().endsWith("/")
                || java.util.Arrays.stream(containerVolumeSubpfad.get().split("/"))
                        .anyMatch(segment -> segment.equals(".") || segment.equals("..")))) {
            throw new IllegalArgumentException("archiv.ocr.container-volume-subpfad ungültig");
        }
        if (dockerHost.isPresent() && !DOCKER_HOST.matcher(dockerHost.get()).matches()) {
            throw new IllegalArgumentException("archiv.ocr.docker-host ungültig");
        }
    }

    /** Zeitbudget des Laufs muss unter der Zeitgrenze des Auftragstyps liegen (Pflichten der Handler, PR #41). */
    public static void pruefeZeitgrenze(Duration ocr, Duration verarbeiten) {
        if (ocr.compareTo(verarbeiten) >= 0) {
            throw new IllegalStateException("archiv.ocr.zeitgrenze (" + ocr + ") muss unter "
                    + "archiv.auftrag.zeitgrenze.VERARBEITEN (" + verarbeiten + ") liegen");
        }
    }
}
