package ch.urinet.archiv.sicherheit;

import ch.urinet.archiv.gemeinsam.Testanmeldung;
import ch.urinet.archiv.mandant.application.MandantFehler;
import ch.urinet.archiv.mandant.application.MandantProvisionierung;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import io.restassured.response.Response;
import jakarta.inject.Inject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

@QuarkusTest
@TestProfile(BetreiberMandantHttpTest.AndereKonfiguration.class)
@Tag("start-3")
class BetreiberMandantHttpTest {

    public static class AndereKonfiguration implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of("archiv.zugang.betreiber-mandant", "vhf-gsk");
        }
    }

    @Inject
    MandantProvisionierung provisionierung;

    @BeforeEach
    void mandantenAnlegen() {
        for (String code : new String[]{"urinet", "vhf-gsk"}) {
            try {
                provisionierung.anlegen(code, null, null);
            } catch (MandantFehler e) {
                assertThat(e.grund()).isEqualTo(MandantFehler.Grund.MANDANT_EXISTIERT);
            }
        }
    }

    @Test
    void funktionenUndZugangVerwendenDieselbeKonfiguration() {
        pruefen("inhaber-vhf-gsk", true, 200);
        pruefen("inhaber-urinet", false, 403);
    }

    private void pruefen(String benutzer, boolean betreiber, int zugangStatus) {
        String token = Testanmeldung.token(benutzer);
        Response funktionen = given().auth().oauth2(token).get("/api/v1/mandant/funktionen");
        assertThat(funktionen.statusCode()).isEqualTo(200);
        assertThat(funktionen.<Boolean>path("betreiberMandant")).isEqualTo(betreiber);
        assertThat(given().auth().oauth2(token).get("/api/v1/verwaltung/zugang").statusCode())
                .isEqualTo(zugangStatus);
    }
}
