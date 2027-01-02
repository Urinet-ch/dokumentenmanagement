package ch.urinet.archiv.verarbeitung.adapter.out.ocr;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class WerkzeugDienstPruefungTest {

    private final AtomicReference<HttpAntwort> httpAntwort =
            new AtomicReference<>(new HttpAntwort(200, "ok"));
    private HttpServer server;
    private OcrEinstellungen einstellungen;

    @BeforeEach
    void starten() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/health", this::antworten);
        server.start();
        einstellungen = einstellungen(Optional.of(URI.create("http://127.0.0.1:"
                + server.getAddress().getPort())));
    }

    @AfterEach
    void stoppen() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void fehlendeKonfigurationWirdAlsNichtKonfiguriertGemeldet() {
        assertThatThrownBy(() -> WerkzeugDienstPruefung.pruefen(einstellungen(Optional.empty())))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Werkzeug-Dienst ist nicht konfiguriert");
    }

    @Test
    void bereiterDienstMit200UndOkWirdAkzeptiert() {
        assertThatCode(() -> WerkzeugDienstPruefung.pruefen(einstellungen))
                .doesNotThrowAnyException();
    }

    @Test
    void andererHttpStatusWirdAlsNichtBereitGemeldet() {
        httpAntwort.set(new HttpAntwort(503, "ok"));

        assertThatThrownBy(() -> WerkzeugDienstPruefung.pruefen(einstellungen))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Werkzeug-Dienst ist nicht bereit");
    }

    @Test
    void falscherInhaltBeiHttp200WirdAlsNichtBereitGemeldet() {
        httpAntwort.set(new HttpAntwort(200, "healthy"));

        assertThatThrownBy(() -> WerkzeugDienstPruefung.pruefen(einstellungen))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Werkzeug-Dienst ist nicht bereit");
    }

    private static OcrEinstellungen einstellungen(Optional<URI> werkzeugDienst) {
        return new OcrEinstellungen(Duration.ofMinutes(1), 1, Path.of("/tmp/archiv-ocr"),
                werkzeugDienst, "/usr/bin");
    }

    private void antworten(HttpExchange exchange) throws IOException {
        HttpAntwort antwort = httpAntwort.get();
        byte[] inhalt = antwort.inhalt().getBytes(StandardCharsets.UTF_8);
        try {
            exchange.sendResponseHeaders(antwort.status(), inhalt.length);
            exchange.getResponseBody().write(inhalt);
        } finally {
            exchange.close();
        }
    }

    private record HttpAntwort(int status, String inhalt) {
    }
}
