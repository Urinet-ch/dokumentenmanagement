package ch.urinet.archiv.verarbeitung.adapter.out.ocr;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

/** Prüft beim Worker-Start die interne Verbindung zum dauerhaften Werkzeug-Dienst. */
public final class WerkzeugDienstPruefung {

    private WerkzeugDienstPruefung() {
    }

    public static void pruefen(OcrEinstellungen einstellungen) {
        URI basis = einstellungen.werkzeugDienst()
                .orElseThrow(() -> new IllegalStateException("Werkzeug-Dienst ist nicht konfiguriert"));
        HttpRequest request = HttpRequest.newBuilder(basis.resolve("/health"))
                .timeout(Duration.ofSeconds(3))
                .GET()
                .build();
        try {
            HttpResponse<String> antwort = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build()
                    .send(request, HttpResponse.BodyHandlers.ofString());
            if (antwort.statusCode() != 200 || !"ok".equals(antwort.body())) {
                throw new IllegalStateException("Werkzeug-Dienst ist nicht bereit");
            }
        } catch (IOException e) {
            throw new IllegalStateException("Werkzeug-Dienst ist nicht erreichbar", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Prüfung des Werkzeug-Dienstes wurde unterbrochen", e);
        }
    }
}
