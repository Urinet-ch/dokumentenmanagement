package ch.urinet.archiv.gemeinsam.adapter.in.kennzahlen;

import ch.urinet.archiv.gemeinsam.Testanmeldung;
import ch.urinet.archiv.mandant.application.MandantProvisionierung;
import io.agroal.api.AgroalDataSource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.Map;
import java.util.regex.Pattern;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

@QuarkusTest
@TestProfile(LastHistogrammeHttpTest.Messprofil.class)
@Tag("start-2")
class LastHistogrammeHttpTest {
    private static final Pattern ERWARTETES_HISTOGRAMM = Pattern.compile(
            "(?m)^http_server_requests_seconds_bucket\\{"
                    + "(?=[^}]*uri=\"/dokumente\")(?=[^}]*method=\"GET\")"
                    + "(?=[^}]*status=\"200\")(?=[^}]*le=\"1\\.0\")[^}]*} ");

    public static class Messprofil implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of("archiv.last.histogramme", "true");
        }
    }

    @Inject MandantProvisionierung provisionierung;
    @Inject AgroalDataSource datenbank;

    @Test
    void suchanfrage_erzeugt_histogramm_mit_relativem_uri_tag() throws Exception {
        try (var verbindung = datenbank.getConnection();
             var abfrage = verbindung.prepareStatement("select 1 from public.mandant where code = 'urinet'");
             var ergebnis = abfrage.executeQuery()) {
            if (!ergebnis.next()) {
                provisionierung.anlegen("urinet", null, null);
            }
        }
        given().auth().oauth2(Testanmeldung.token("inhaber-urinet"))
                .queryParam("modus", "volltext").when().get("/api/v1/dokumente")
                .then().statusCode(200);
        long frist = System.nanoTime() + Duration.ofSeconds(5).toNanos();
        String metrik;
        do {
            metrik = given().when().get("/q/metrics").then().statusCode(200).extract().asString();
            if (ERWARTETES_HISTOGRAMM.matcher(metrik).find()) {
                break;
            }
            Thread.sleep(100);
        } while (System.nanoTime() < frist);
        assertThat(metrik).containsPattern(ERWARTETES_HISTOGRAMM.pattern());
    }
}
