package ch.urinet.archiv.sicherheit;

import io.cucumber.java.de.Dann;
import io.restassured.response.Response;

import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

/** Prüft Cache-Header für alle generierten GET-Operationen der internen API. */
public class ApiCacheSchritte {

    private static final String UUID_TEST = "00000000-0000-0000-0000-000000000001";
    private static final Pattern PARAMETER = Pattern.compile("\\{([^}:]+)(?::[^}]*)?}");
    private static final Map<String, String> PARAMETERWERTE = Map.of(
            "art", "rechnung",
            "auftragId", UUID_TEST,
            "benutzerId", UUID_TEST,
            "code", "testquelle",
            "id", UUID_TEST,
            "jahr", "2026",
            "kontaktId", UUID_TEST,
            "markierungId", UUID_TEST,
            "nummer", "1");

    @Dann("tragen alle GET-Operationen der internen API ausser Branding «no-store»")
    public void alleGetOperationenSindNichtCachebar() {
        var endpunkte = EndpunktWaechterTest.inventarEndpunkte().stream()
                .filter(endpunkt -> endpunkt.methode().equals("GET"))
                .filter(endpunkt -> endpunkt.pfad().startsWith("/api/v1/"))
                .filter(endpunkt -> !endpunkt.pfad().equals("/api/v1/branding"))
                .toList();

        assertThat(endpunkte).isNotEmpty();
        for (var endpunkt : endpunkte) {
            String pfad = konkreterPfad(endpunkt.pfad());
            Response antwort = given().when().get(pfad);
            assertThat(antwort.getHeaders().getValues("Cache-Control"))
                    .as("GET %s", endpunkt.pfad())
                    .anySatisfy(wert -> assertThat(wert.split(","))
                            .anySatisfy(direktive -> assertThat(direktive.trim()).isEqualToIgnoringCase("no-store")));
        }
    }

    private String konkreterPfad(String pfad) {
        Matcher matcher = PARAMETER.matcher(pfad);
        StringBuffer konkret = new StringBuffer();
        while (matcher.find()) {
            String wert = PARAMETERWERTE.get(matcher.group(1));
            if (wert == null) {
                throw new IllegalStateException("Unbekannter Pfadparameter im Endpunkt-Inventar");
            }
            matcher.appendReplacement(konkret, Matcher.quoteReplacement(wert));
        }
        matcher.appendTail(konkret);
        return konkret.toString();
    }
}
