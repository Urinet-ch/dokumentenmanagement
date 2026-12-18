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

import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

/** Gruppe 2 führt den Cucumber-Runner vorher im selben Surefire-Lauf aus. */
@QuarkusTest
@TestProfile(LastHistogrammeHttpTest.Messprofil.class)
@Tag("start-3")
class LastHistogrammeHttpTest {
    private static final Pattern ERWARTETES_HISTOGRAMM = Pattern.compile(
            "(?m)^http_server_requests_seconds_bucket\\{"
                    + "(?=[^}]*uri=\"/dokumente\")(?=[^}]*method=\"GET\")"
                    + "(?=[^}]*status=\"200\")(?=[^}]*le=\"1\\.0\")[^}]*} ");
    private static final Pattern ERWARTETER_ZAEHLER = Pattern.compile(
            "(?m)^http_server_requests_seconds_count\\{"
                    + "(?=[^}]*uri=\"/dokumente\")(?=[^}]*method=\"GET\")"
                    + "(?=[^}]*status=\"200\")[^}]*} (\\S+)$");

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
        double vorher = zaehlerstand(metriken());
        given().auth().oauth2(Testanmeldung.token("inhaber-urinet"))
                .queryParam("modus", "volltext").when().get("/api/v1/dokumente")
                .then().statusCode(200);
        long ende = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        String metrik;
        do {
            metrik = metriken();
            if (zaehlerstand(metrik) > vorher) {
                break;
            }
            Thread.sleep(50);
        } while (System.nanoTime() < ende);
        assertThat(zaehlerstand(metrik)).isGreaterThan(vorher);
        assertThat(metrik).containsPattern(ERWARTETES_HISTOGRAMM.pattern());
    }

    private static String metriken() {
        return given().when().get("/q/metrics").then().statusCode(200).extract().asString();
    }

    private static double zaehlerstand(String metriken) {
        var treffer = ERWARTETER_ZAEHLER.matcher(metriken);
        return treffer.find() ? Double.parseDouble(treffer.group(1)) : 0;
    }
}
