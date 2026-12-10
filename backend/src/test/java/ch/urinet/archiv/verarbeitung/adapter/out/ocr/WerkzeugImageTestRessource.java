package ch.urinet.archiv.verarbeitung.adapter.out.ocr;

import io.quarkus.test.common.QuarkusTestResourceLifecycleManager;

import java.io.IOException;
import java.util.Map;

/** Stellt vor dem Start von Quarkus das zum aktuellen Dockerfile passende, unveränderliche Image-Tag ein. */
public final class WerkzeugImageTestRessource implements QuarkusTestResourceLifecycleManager {

    @Override
    public Map<String, String> start() {
        try {
            return Map.of("archiv.ocr.container-image", WerkzeugImage.sicherstellen());
        } catch (IOException e) {
            throw new IllegalStateException("Werkzeug-Image nicht bereitgestellt (Docker nötig)", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Werkzeug-Image nicht bereitgestellt (Docker nötig)", e);
        }
    }

    @Override
    public void stop() {
    }
}
