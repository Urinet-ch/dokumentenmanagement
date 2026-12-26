package ch.urinet.archiv.gemeinsam;

import ch.urinet.archiv.gemeinsam.adapter.in.health.OidcBereitschaftWaechter;
import ch.urinet.archiv.gemeinsam.adapter.in.health.OidcJwksBereitschaft;
import com.sun.net.httpserver.HttpServer;
import org.eclipse.microprofile.health.HealthCheckResponse;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class OidcJwksBereitschaftUnitTest {

    @Test
    void tenantAusMeldetBereitOhneJwksPruefung() {
        var bereitschaft = new OidcJwksBereitschaft(true, false,
                Optional.empty(), Optional.empty());

        assertThat(bereitschaft.call().getStatus()).isEqualTo(HealthCheckResponse.Status.UP);
    }

    @Test
    void leereJwksSchluesselMeldenOidcFehlercode() throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/certs", austausch -> {
            byte[] antwort = "{\"keys\":[]}".getBytes(StandardCharsets.UTF_8);
            austausch.sendResponseHeaders(200, antwort.length);
            try (var ausgabe = austausch.getResponseBody()) {
                ausgabe.write(antwort);
            }
        });
        server.start();
        try {
            var bereitschaft = new OidcJwksBereitschaft(true, true,
                    Optional.of("http://127.0.0.1:" + server.getAddress().getPort()),
                    Optional.of("certs"));

            var antwort = bereitschaft.call();
            assertThat(antwort.getStatus()).isEqualTo(HealthCheckResponse.Status.DOWN);
            assertThat(antwort.getData()).hasValueSatisfying(daten ->
                    assertThat(daten).containsEntry("fehlercode", OidcBereitschaftWaechter.FEHLERCODE));
        } finally {
            server.stop(0);
        }
    }
}
