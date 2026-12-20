package ch.urinet.archiv.dokument.adapter.in.rest;

import ch.urinet.archiv.dokument.Testdateien;
import ch.urinet.archiv.mandant.application.MandantFehler;
import ch.urinet.archiv.mandant.application.MandantProvisionierung;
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
@Tag("spec-03")
@TestProfile(WebseitenUploadKontingentTest.Grenze.class)
class WebseitenUploadKontingentTest {
    public static class Grenze implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of("archiv.upload.grenzen.bytes-je-fenster", "4096");
        }
    }

    @Inject MandantProvisionierung provisionierung;
    @Inject WebseitenSchluesselVerwaltung schluessel;

    @Test
    void begrenztBytesJeWebseitenschluessel() {
        try {
            provisionierung.anlegen("urinet", null, null);
        } catch (MandantFehler e) {
            assertThat(e.grund()).isEqualTo(MandantFehler.Grund.MANDANT_EXISTIERT);
        }
        String token = schluessel.erstellen("urinet", "probe-" + UUID.randomUUID().toString().substring(0, 8),
                "erfassung", null, false).token().text();
        given().auth().oauth2(token).contentType("application/json").body(Map.of("name", "Probe"))
                .put("/public/v1/erfassung/bearbeiter/wp:1").then().statusCode(204);
        var angenommen = upload(token, Testdateien.pdf());
        assertThat(angenommen.statusCode()).as(angenommen.asString()).isEqualTo(202);
        var begrenzt = upload(token, Testdateien.pdf(3300));
        assertThat(begrenzt.statusCode()).as(begrenzt.asString()).isEqualTo(429);
        assertThat(begrenzt.header("Retry-After")).isNotBlank();
    }

    private static io.restassured.response.Response upload(String token, byte[] pdf) {
        return given().auth().oauth2(token).header("X-Archiv-Bearbeiter", "wp:1")
                .multiPart("datei", "probe.pdf", pdf, "application/pdf")
                .multiPart("referenz", UUID.randomUUID().toString())
                .post("/public/v1/erfassung/dokumente");
    }
}
