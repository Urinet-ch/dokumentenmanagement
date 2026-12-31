package ch.urinet.archiv.importe.application.quelle;

import ch.urinet.archiv.importe.domain.quelle.Quelle;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class QuellenKonfigurationGrenzenTest {

    private static final Path OPENAPI = Path.of("../frontend/openapi/openapi.json");
    private static final ObjectMapper JSON = new ObjectMapper();

    @Test
    void serialisierteKonfigurationEntsprichtDerDokumentiertenGrenze() throws IOException {
        JsonNode openApi = JSON.readTree(OPENAPI.toFile());
        for (String schemaName : new String[]{"QuelleAnlegen", "QuelleAendern", "Registerquelle"}) {
            assertThat(openApi.at("/components/schemas/" + schemaName + "/properties/konfiguration/description")
                    .asText()).isEqualTo(Quelle.KONFIGURATION_BESCHREIBUNG);
        }

        String bisZurGrenze = "{\"x\":\"" + "x".repeat(Quelle.KONFIGURATION_MAX - 8) + "\"}";
        String ueberDerGrenze = "{\"x\":\"" + "x".repeat(Quelle.KONFIGURATION_MAX - 7) + "\"}";
        assertThat(bisZurGrenze).hasSize(Quelle.KONFIGURATION_MAX);
        assertThat(QuellenVerwaltung.konfigurationGueltig(bisZurGrenze)).isTrue();
        assertThat(QuellenVerwaltung.konfigurationGueltig(ueberDerGrenze)).isFalse();
    }
}
