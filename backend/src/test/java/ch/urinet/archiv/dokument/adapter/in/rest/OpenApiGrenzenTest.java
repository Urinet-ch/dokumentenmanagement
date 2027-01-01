package ch.urinet.archiv.dokument.adapter.in.rest;

import ch.urinet.archiv.dokument.application.Bestaetigung;
import ch.urinet.archiv.dokument.application.DokumentAendern;
import ch.urinet.archiv.importe.domain.quelle.Quelle;
import ch.urinet.archiv.ki.application.chat.VollstaendigkeitAbfrage;
import ch.urinet.archiv.vollstaendigkeit.adapter.in.rest.VollstaendigkeitResource;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class OpenApiGrenzenTest {

    private static final Path OPENAPI = Path.of("../frontend/openapi/openapi.json");
    private static final ObjectMapper JSON = new ObjectMapper();

    @Test
    void geschaeftsjahrGrenzenEntsprechenDenPruefungen() throws IOException {
        JsonNode openApi = JSON.readTree(OPENAPI.toFile());
        for (String schemaName : new String[]{"Bestaetigung", "DokumentAenderung"}) {
            JsonNode jahr = openApi.at("/components/schemas/" + schemaName + "/properties/geschaeftsjahr");
            assertThat(jahr.path("minimum").asInt()).isEqualTo(DokumentAendern.GESCHAEFTSJAHR_MIN);
            assertThat(jahr.path("maximum").asInt()).isEqualTo(DokumentAendern.GESCHAEFTSJAHR_MAX);
        }
    }

    @Test
    void betragGrenzenEntsprechenNumeric12_2() throws IOException {
        JsonNode openApi = JSON.readTree(OPENAPI.toFile());
        for (String schemaName : new String[]{"Bestaetigung", "DokumentAenderung"}) {
            JsonNode betrag = openApi.at("/components/schemas/" + schemaName + "/properties/betrag");
            assertThat(new BigDecimal(betrag.path("minimum").asText()))
                    .isEqualByComparingTo(Bestaetigung.BETRAG_MIN);
            assertThat(new BigDecimal(betrag.path("maximum").asText()))
                    .isEqualByComparingTo(Bestaetigung.BETRAG_MAX);
            assertThat(betrag.path("multipleOf").asDouble()).isEqualTo(0.01);
        }
        // Generatoren senden den Betrag als Zeichenkette, damit er nie als Gleitkommazahl übertragen wird
        JsonNode generator = openApi.at("/components/schemas/GeneratorFinanz/properties/betrag");
        assertThat(generator.path("type").asText()).isEqualTo("string");
        String muster = generator.path("pattern").asText();
        assertThat(Bestaetigung.BETRAG_MIN).matches(muster);
        assertThat(Bestaetigung.BETRAG_MAX).matches(muster);
        assertThat("10000000000.00").doesNotMatch(muster);
    }

    @Test
    void vollstaendigkeitsJahrUndLueckenschluesselSindBeschrieben() throws IOException {
        JsonNode openApi = JSON.readTree(OPENAPI.toFile());
        JsonNode vollstaendigkeit = openApi.at("/paths/~1api~1v1~1vollstaendigkeit/get");
        JsonNode lueckenbericht = openApi.at("/paths/~1api~1v1~1berichte~1luecken/get");
        pruefeJahr(parameter(vollstaendigkeit, "geschaeftsjahr"));
        pruefeJahr(parameter(lueckenbericht, "geschaeftsjahr"));

        JsonNode luecken = openApi.at("/paths/~1api~1v1~1vollstaendigkeit~1{regel}~1{jahr}~1luecken~1{schluessel}");
        for (String methode : new String[]{"put", "delete"}) {
            JsonNode operation = luecken.path(methode);
            pruefeJahr(parameter(operation, "jahr"));
            assertThat(parameter(operation, "regel").path("schema").path("pattern").asText())
                    .isEqualTo(VollstaendigkeitResource.REGEL_MUSTER);
            assertThat(parameter(operation, "schluessel").path("schema").path("pattern").asText())
                    .isEqualTo(VollstaendigkeitResource.SCHLUESSEL_MUSTER);
        }
    }

    @Test
    void quellenregisterGrenzenEntsprechenDenPruefungen() throws IOException {
        JsonNode openApi = JSON.readTree(OPENAPI.toFile());
        JsonNode anlegen = openApi.at("/components/schemas/QuelleAnlegen/properties");
        JsonNode aendern = openApi.at("/components/schemas/QuelleAendern/properties");
        JsonNode quelle = openApi.at("/components/schemas/Registerquelle/properties");

        assertThat(anlegen.path("code").path("pattern").asText()).isEqualTo(Quelle.CODE_MUSTER);
        assertThat(anlegen.path("name").path("minLength").asInt()).isEqualTo(1);
        assertThat(anlegen.path("name").path("maxLength").asInt()).isEqualTo(Quelle.NAME_MAX);
        assertThat(quelle.path("code").path("pattern").asText()).isEqualTo(Quelle.CODE_MUSTER);
        assertThat(quelle.path("name").path("maxLength").asInt()).isEqualTo(Quelle.NAME_MAX);
        assertThat(quelle.path("bemerkung").path("maxLength").asInt()).isEqualTo(Quelle.BEMERKUNG_MAX);

        for (JsonNode konfiguration : new JsonNode[]{
                anlegen.path("konfiguration"), aendern.path("konfiguration"), quelle.path("konfiguration")}) {
            assertThat(konfiguration.path("description").asText()).isEqualTo(Quelle.KONFIGURATION_BESCHREIBUNG);
        }
    }

    @Test
    void klassifikationenUndTagsDokumentierenAlleGeprueftenLaengen() throws IOException {
        JsonNode openApi = JSON.readTree(OPENAPI.toFile());
        JsonNode bestaetigung = openApi.at("/components/schemas/Bestaetigung/properties");
        JsonNode aenderung = openApi.at("/components/schemas/DokumentAenderung/properties");

        assertThat(bestaetigung.path("tags").path("maxItems").asInt()).isEqualTo(Bestaetigung.TAGS_MAX);
        assertThat(bestaetigung.path("tags").path("description").asText())
                .contains(Integer.toString(Bestaetigung.TAGS_MAX), Integer.toString(Bestaetigung.TAG_MAX));
        for (JsonNode klassifikationen : new JsonNode[]{
                bestaetigung.path("klassifikationen"), aenderung.path("klassifikationen")}) {
            assertThat(klassifikationen.path("maxProperties").asInt())
                    .isEqualTo(DokumentResource.KLASSIFIKATIONEN_MAX);
            assertThat(klassifikationen.path("description").asText())
                    .contains(Integer.toString(DokumentResource.KLASSIFIKATION_CODE_MAX),
                            Integer.toString(DokumentResource.KLASSIFIKATION_WERTE_MAX),
                            Integer.toString(DokumentResource.KLASSIFIKATION_WERT_MAX));
        }
    }

    private static void pruefeJahr(JsonNode parameter) {
        assertThat(parameter.path("schema").path("minimum").asInt()).isEqualTo(VollstaendigkeitAbfrage.JAHR_MIN);
        assertThat(parameter.path("description").asText()).isEqualTo(VollstaendigkeitResource.JAHR_BESCHREIBUNG);
    }

    private static JsonNode parameter(JsonNode operation, String name) {
        for (JsonNode parameter : operation.path("parameters")) {
            if (name.equals(parameter.path("name").asText())) {
                return parameter;
            }
        }
        throw new AssertionError("OpenAPI-Parameter fehlt: " + name);
    }
}
