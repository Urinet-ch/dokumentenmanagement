package ch.urinet.archiv.dokument.adapter.in.rest;

import ch.urinet.archiv.gemeinsam.Testanmeldung;
import ch.urinet.archiv.mandant.application.MandantFehler;
import ch.urinet.archiv.mandant.application.MandantProvisionierung;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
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
@TestProfile(UploadKontingentRouteTest.EinUploadJeFenster.class)
class UploadKontingentRouteTest {

    public static class EinUploadJeFenster implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of("archiv.upload.grenzen.anfragen-je-fenster", "1",
                    "archiv.upload.grenzen.bytes-je-fenster", "1024M",
                    "archiv.upload.grenzen.zeitfenster", "1h",
                    "quarkus.http.test-port", "0");
        }
    }

    @Inject
    MandantProvisionierung provisionierung;

    @BeforeEach
    void mandantSicherstellen() {
        try {
            provisionierung.anlegen("urinet", null, null);
        } catch (MandantFehler e) {
            assertThat(e.grund()).isEqualTo(MandantFehler.Grund.MANDANT_EXISTIERT);
        }
    }

    @Test
    void zweiterAngemeldeterMultipartUploadWirdVorDemStagingMitUploadsBegrenzt() {
        String token = Testanmeldung.token("inhaber-urinet");

        var erster = upload(token);
        var zweiter = upload(token);

        assertThat(erster.statusCode()).as(erster.asString()).isNotEqualTo(429);
        assertThat(zweiter.statusCode()).as(zweiter.asString()).isEqualTo(429);
        assertThat(zweiter.header("Retry-After")).isNotBlank();
        assertThat(zweiter.jsonPath().getString("grund")).isEqualTo("UPLOADS");
    }

    private static io.restassured.response.Response upload(String token) {
        return given().auth().oauth2(token)
                .multiPart("dateien", "probe.bin", new byte[]{1, 2, 3}, "application/octet-stream")
                .when().post("/api/v1/dokumente");
    }
}
