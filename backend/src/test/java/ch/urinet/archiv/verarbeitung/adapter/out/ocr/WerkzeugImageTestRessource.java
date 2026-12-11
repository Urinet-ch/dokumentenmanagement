package ch.urinet.archiv.verarbeitung.adapter.out.ocr;

import io.quarkus.test.common.QuarkusTestResourceLifecycleManager;

import java.nio.file.Path;
import java.util.Map;

/** Stellt vor dem Start von Quarkus einen isolierten Werkzeug-Dienst-Container bereit. */
public final class WerkzeugImageTestRessource implements QuarkusTestResourceLifecycleManager {

    private WerkzeugTestDienst dienst;

    @Override
    public Map<String, String> start() {
        try {
            Path arbeit = Path.of("target/arbeit/ocr").toAbsolutePath().normalize();
            dienst = WerkzeugTestDienst.starten(arbeit);
            return Map.of("archiv.ocr.arbeitsverzeichnis", arbeit.toString(),
                    "archiv.ocr.werkzeug-dienst", dienst.adresse().toString(),
                    "archiv.worker.parallel", "1");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Werkzeug-Dienst-Testcontainer nicht bereit", e);
        } catch (Exception e) {
            throw new IllegalStateException("Werkzeug-Dienst-Testcontainer nicht bereit", e);
        }
    }

    @Override
    public void stop() {
        if (dienst != null) {
            try {
                dienst.close();
            } catch (Exception e) {
                throw new IllegalStateException("Werkzeug-Dienst-Testcontainer nicht beendet", e);
            }
        }
    }
}
