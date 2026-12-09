package ch.urinet.archiv.verarbeitung.adapter.in.start;

import ch.urinet.archiv.verarbeitung.adapter.out.ocr.OcrEinstellungen;
import ch.urinet.archiv.verarbeitung.adapter.out.ocr.WerkzeugContainerPruefung;
import io.quarkus.runtime.LaunchMode;
import io.quarkus.runtime.StartupEvent;
import io.smallrye.config.SmallRyeConfig;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.enterprise.inject.Instance;
import org.eclipse.microprofile.config.ConfigProvider;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;

/**
 * Startprüfung des OCR-Adapters (design.md «Verarbeitung»; tasks.md 2.6): Ohne Stub bricht der Start ab, wenn
 * {@code archiv.ocr.zeitgrenze} nicht unter der Zeitgrenze von {@code VERARBEITEN} liegt oder wenn in {@code prod} das
 * isolierte Werkzeug-Image und sein Arbeitsvolume fehlen. Die Worker-Rolle prüft den Containerstart, bevor sie Aufträge
 * verarbeitet.
 */
@ApplicationScoped
public class OcrPruefung {

    private static final Logger LOG = Logger.getLogger(OcrPruefung.class);

    static final List<String> WERKZEUGE = List.of("ocrmypdf", "tesseract", "gs", "img2pdf", "heif-convert",
            "pdftotext", "pdftoppm");

    void beimStart(@Observes StartupEvent ereignis,
                   @ConfigProperty(name = "archiv.ocr.stub") boolean stub,
                   @ConfigProperty(name = "archiv.auftrag.zeitgrenze.VERARBEITEN") Duration verarbeiten,
                   @ConfigProperty(name = "archiv.rolle") String rolle,
                   Instance<OcrEinstellungen> einstellungen) {
        if (stub) {
            return;
        }
        SmallRyeConfig config = ConfigProvider.getConfig().unwrap(SmallRyeConfig.class);
        OcrEinstellungen ocr = einstellungen.get();
        boolean prod = config.getProfiles().contains("prod") || LaunchMode.current() == LaunchMode.NORMAL;
        boolean worker = worker(rolle);
        pruefe(ocr, verarbeiten, prod, worker);
        if (worker) {
            if (prod) {
                try {
                    Files.createDirectories(ocr.arbeitsverzeichnis());
                } catch (java.io.IOException e) {
                    throw new IllegalStateException("Arbeitsverzeichnis der Werkzeug-Isolation ist nicht verfügbar", e);
                }
                WerkzeugContainerPruefung.pruefen(ocr);
            } else if (ocr.containerImage().isEmpty()) {
                List<String> fehlend = fehlendeWerkzeuge(ocr.pfad());
                if (!fehlend.isEmpty()) {
                    LOG.warnf("OCR-Werkzeuge fehlen im PATH (%s): %s; Verarbeitung scheitert bis zum Worker-Image",
                            ocr.pfad(), String.join(", ", fehlend));
                }
            }
        }
    }

    static void pruefe(OcrEinstellungen ocr, Duration verarbeiten, boolean prod, boolean worker) {
        OcrEinstellungen.pruefeZeitgrenze(ocr.zeitgrenze(), verarbeiten);
        if (!prod || !worker) {
            return;
        }
        if (ocr.containerImage().isEmpty()) {
            throw new IllegalStateException("archiv.ocr.container-image muss in prod gesetzt sein; "
                    + "direkte Werkzeugaufrufe sind nicht zulässig");
        }
        if (ocr.containerVolume().isEmpty() || ocr.containerVolumeSubpfad().isEmpty()) {
            throw new IllegalStateException("archiv.ocr.container-volume und "
                    + "archiv.ocr.container-volume-subpfad müssen in prod gesetzt sein");
        }
    }

    static List<String> fehlendeWerkzeuge(String pfad) {
        List<Path> verzeichnisse = Arrays.stream(pfad.split(":")).filter(s -> !s.isBlank()).map(Path::of).toList();
        return WERKZEUGE.stream()
                .filter(w -> verzeichnisse.stream().noneMatch(v -> Files.isExecutable(v.resolve(w))))
                .toList();
    }

    private static boolean worker(String rolle) {
        return Arrays.stream(rolle.split(",")).map(String::trim).anyMatch("worker"::equals);
    }
}
