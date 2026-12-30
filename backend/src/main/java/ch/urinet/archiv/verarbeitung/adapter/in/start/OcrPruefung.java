package ch.urinet.archiv.verarbeitung.adapter.in.start;

import ch.urinet.archiv.verarbeitung.adapter.out.ocr.OcrEinstellungen;
import ch.urinet.archiv.verarbeitung.adapter.out.ocr.WerkzeugDienstPruefung;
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
 * {@code archiv.ocr.zeitgrenze} nicht unter der Zeitgrenze von {@code VERARBEITEN} liegt oder wenn in {@code prod} der
 * Werkzeug-Dienst fehlt. Die Worker-Rolle prüft die interne Dienstverbindung vor der Verarbeitung.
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
                WerkzeugDienstPruefung.pruefen(ocr);
            } else if (ocr.werkzeugDienst().isEmpty()) {
                fehlendeWerkzeugeMelden(ocr.pfad());
            }
        }
    }

    static void fehlendeWerkzeugeMelden(String pfad) {
        List<String> fehlend = fehlendeWerkzeuge(pfad);
        if (!fehlend.isEmpty()) {
            long verzeichnisse = Arrays.stream(pfad.split(":")).filter(s -> !s.isBlank()).count();
            LOG.warnf("OCR-Werkzeuge fehlen im PATH (%d Verzeichnisse): %s; Verarbeitung scheitert bis zum Worker-Image",
                    verzeichnisse, String.join(", ", fehlend));
        }
    }

    static void pruefe(OcrEinstellungen ocr, Duration verarbeiten, boolean prod, boolean worker) {
        OcrEinstellungen.pruefeZeitgrenze(ocr.zeitgrenze(), verarbeiten);
        if (!prod || !worker) {
            return;
        }
        if (ocr.werkzeugDienst().isEmpty()) {
        throw new IllegalStateException("archiv.ocr.werkzeug-dienst muss in prod gesetzt sein");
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
