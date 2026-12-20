package ch.urinet.archiv.dokument.adapter.in.rest;

import ch.urinet.archiv.gemeinsam.Testanmeldung;
import ch.urinet.archiv.dokument.Testdateien;
import ch.urinet.archiv.mandant.application.MandantFehler;
import ch.urinet.archiv.mandant.application.MandantProvisionierung;
import ch.urinet.archiv.sicherheit.application.ApiTokenVerwaltung;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.inject.Inject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

@QuarkusTest
@Tag("start-1")
@Tag("spec-01")
@Tag("req-3.6")
@TestProfile(UploadKontingentRouteTest.Grenzen.class)
class UploadKontingentRouteTest {

    public static class Grenzen implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of("archiv.upload.grenzen.anfragen-je-fenster", "10",
                    "archiv.upload.grenzen.import-anfragen-je-fenster", "12",
                    "archiv.upload.grenzen.bytes-je-fenster", "1024M",
                    "archiv.upload.grenzen.zeitfenster", "1h");
        }
    }

    @Inject
    MandantProvisionierung provisionierung;

    @Inject
    ApiTokenVerwaltung tokens;

    @Inject
    MeterRegistry registry;

    @BeforeEach
    void mandantSicherstellen() {
        for (String mandant : new String[]{"urinet", "vhf-gsk"}) {
            try {
                provisionierung.anlegen(mandant, null, null);
            } catch (MandantFehler e) {
                assertThat(e.grund()).isEqualTo(MandantFehler.Grund.MANDANT_EXISTIERT);
            }
        }
    }

    @Test
    void importTokenHatEigeneGrenzeBenutzerUndGeneratorBleibenBegrenzt() {
        String importToken = tokens.erstellen("urinet", "Probe Import", "import").token().text();
        String andererMandant = tokens.erstellen("vhf-gsk", "Probe Import", "import").token().text();
        String generator = tokens.erstellen("urinet", "Probe Generator", "generator").token().text();
        String benutzer = Testanmeldung.token("inhaber-urinet");

        akzeptiereUploads(importToken, 12, 202);
        begrenzt(importToken);
        akzeptiereUploads(andererMandant, 12, 202);
        begrenzt(andererMandant);
        akzeptiereUploads(generator, 10, 403);
        begrenzt(generator);
        akzeptiereUploads(benutzer, 10, 202);
        begrenzt(benutzer);
    }

    private static void akzeptiereUploads(String token, int anzahl, int status) {
        for (int i = 0; i < anzahl; i++) {
            var antwort = upload(token);
            assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(status);
        }
    }

    private void begrenzt(String token) {
        var zaehler = registry.get("archiv.anfragelimit.abgelehnt").tag("grund", "UPLOADS").counter();
        double vorher = zaehler.count();
        var antwort = upload(token);
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(429);
        assertThat(antwort.header("Retry-After")).isNotBlank();
        assertThat(antwort.jsonPath().getString("grund")).isEqualTo("UPLOADS");
        assertThat(zaehler.count()).isEqualTo(vorher + 1);
    }

    private static io.restassured.response.Response upload(String token) {
        return given().auth().oauth2(token)
                .header("X-Scope", "import")
                .multiPart("dateien", "probe.pdf", Testdateien.pdf(), "application/pdf")
                .when().post("/api/v1/dokumente");
    }
}
