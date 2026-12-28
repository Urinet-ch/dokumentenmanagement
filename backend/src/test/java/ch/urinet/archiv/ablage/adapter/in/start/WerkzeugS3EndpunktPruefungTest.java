package ch.urinet.archiv.ablage.adapter.in.start;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class WerkzeugS3EndpunktPruefungTest {

    @Test
    void werkzeugKommandoVerlangtAusdruecklichLokalenS3Endpunkt() {
        assertThatCode(() -> WerkzeugS3EndpunktPruefung.pruefe(
                List.of("werkzeug"), "kommando", "http://127.0.0.1:9000"))
                .doesNotThrowAnyException();
        assertThatThrownBy(() -> WerkzeugS3EndpunktPruefung.pruefe(
                List.of("werkzeug"), "kommando", null))
                .hasMessageContaining("lokalen S3-Endpunkt");
        assertThatThrownBy(() -> WerkzeugS3EndpunktPruefung.pruefe(
                List.of("werkzeug"), "kommando", "https://s3.example.invalid"))
                .hasMessageContaining("lokalen S3-Endpunkt");
        assertThatThrownBy(() -> WerkzeugS3EndpunktPruefung.pruefe(
                List.of("werkzeug"), "kommando", "http://localhost:9000"))
                .hasMessageContaining("lokalen S3-Endpunkt");
    }

    @Test
    void s3EndpunktPruefungSchraenktAndereBetriebsartenNichtEin() {
        assertThatCode(() -> WerkzeugS3EndpunktPruefung.pruefe(
                List.of("prod"), "api", "https://s3.example.invalid"))
                .doesNotThrowAnyException();
        assertThatThrownBy(() -> WerkzeugS3EndpunktPruefung.pruefe(
                List.of("werkzeug", "prod"), "kommando", "https://s3.example.invalid"))
                .hasMessageContaining("lokalen S3-Endpunkt");
    }
}
