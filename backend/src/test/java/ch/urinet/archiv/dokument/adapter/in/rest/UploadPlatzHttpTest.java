package ch.urinet.archiv.dokument.adapter.in.rest;

import ch.urinet.archiv.dokument.Testdateien;
import ch.urinet.archiv.mandant.application.MandantFehler;
import ch.urinet.archiv.mandant.application.MandantProvisionierung;
import ch.urinet.archiv.sicherheit.application.ApiTokenVerwaltung;
import ch.urinet.archiv.sicherheit.application.WebseitenSchluesselVerwaltung;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.UUID;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

@QuarkusTest
@Tag("start-1")
@Tag("spec-01")
@TestProfile(UploadPlatzHttpTest.GrosseReserve.class)
class UploadPlatzHttpTest {
    public static class GrosseReserve implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of("archiv.upload.platzreserve", "8000000000000000000");
        }
    }

    @Inject MandantProvisionierung provisionierung;
    @Inject ApiTokenVerwaltung tokens;
    @Inject WebseitenSchluesselVerwaltung webseitenSchluessel;

    @Test
    void antwortetFuerAppUndWebseiteMitPlatzmangel() {
        mandantSicherstellen("urinet");
        String appToken = tokens.erstellen("urinet", "Probe", "import").token().text();
        pruefen(given().auth().oauth2(appToken).header("X-Scope", "import")
                .multiPart("dateien", "probe.pdf", Testdateien.pdf(), "application/pdf")
                .post("/api/v1/dokumente"));

        String webToken = webseitenSchluessel.erstellen("urinet", "probe-" + UUID.randomUUID().toString().substring(0, 8),
                "erfassung", null, false).token().text();
        given().auth().oauth2(webToken).contentType("application/json").body(Map.of("name", "Probe"))
                .put("/public/v1/erfassung/bearbeiter/wp:1").then().statusCode(204);
        pruefen(given().auth().oauth2(webToken).header("X-Archiv-Bearbeiter", "wp:1")
                .multiPart("datei", "probe.pdf", Testdateien.pdf(), "application/pdf")
                .multiPart("referenz", UUID.randomUUID().toString())
                .post("/public/v1/erfassung/dokumente"));
    }

    private void mandantSicherstellen(String code) {
        try {
            provisionierung.anlegen(code, null, null);
        } catch (MandantFehler e) {
            assertThat(e.grund()).isEqualTo(MandantFehler.Grund.MANDANT_EXISTIERT);
        }
    }

    private static void pruefen(io.restassured.response.Response antwort) {
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(503);
        assertThat(antwort.header("Retry-After")).isEqualTo("30");
        assertThat(antwort.jsonPath().getString("fehlercode")).isEqualTo("SPEICHERPLATZ_FEHLT");
    }
}
