package ch.urinet.archiv.startseite;

import ch.urinet.archiv.gemeinsam.Testanmeldung;
import io.cucumber.java.After;
import io.cucumber.java.de.Dann;
import io.cucumber.java.de.Wenn;
import io.restassured.response.Response;
import org.junit.jupiter.api.function.Executable;

import java.util.List;
import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.assertj.core.api.Assertions.assertThat;

/** REST-Schritte für die persönlichen Startseiten-Szenarien. */
public class StartseiteSchritte {

    private static final String PFAD = "/api/v1/ich/startseite";
    private static final List<String> TESTBENUTZER =
            List.of("inhaber-urinet", "mitarbeiter-urinet", "treuhaender-urinet",
                    "inhaber-vhf-gsk", "geschaeftsstelle-vhf-gsk");

    private Response antwort;

    @Wenn("«{word}» die Startseite abfragt")
    public void startseiteLesen(String benutzer) {
        antwort = given().auth().oauth2(Testanmeldung.token(benutzer)).get(PFAD);
    }

    @Wenn("«{word}» das Element «{word}» als Favorit an Position {int} mit ETag «{word}» speichert")
    public void favoritSpeichern(String benutzer, String element, int position, String etag) {
        speichern(benutzer, element, "FAVORIT", position, etag);
    }

    @Wenn("«{word}» das Element «{word}» als Favorit an Position {int} ohne If-Match speichert")
    public void favoritSpeichernOhneEtag(String benutzer, String element, int position) {
        speichern(benutzer, element, "FAVORIT", position, null);
    }

    @Wenn("«{word}» die Startseite mit ETag «{word}» zurücksetzt")
    public void startseiteZuruecksetzen(String benutzer, String etag) {
        antwort = given().auth().oauth2(Testanmeldung.token(benutzer)).header("If-Match", "\"" + etag + "\"")
                .delete(PFAD);
    }

    @Wenn("«{word}» die Startseite ohne If-Match zurücksetzt")
    public void startseiteZuruecksetzenOhneEtag(String benutzer) {
        antwort = given().auth().oauth2(Testanmeldung.token(benutzer)).delete(PFAD);
    }

    @Dann("ist die Startseitenantwort HTTP {int} mit ETag «{word}»")
    public void antwortMitEtag(int status, String etag) {
        assertThat(antwort.statusCode()).isEqualTo(status);
        assertThat(antwort.getHeader("ETag")).isEqualTo("\"" + etag + "\"");
        assertThat(antwort.getHeader("Cache-Control")).isEqualTo("no-store");
    }

    @Dann("ist die Startseitenantwort HTTP {int} mit Fehlercode «{word}»")
    public void antwortMitFehler(int status, String code) {
        assertThat(antwort.statusCode()).isEqualTo(status);
        assertThat(antwort.<String>path("fehlercode")).isEqualTo(code);
    }

    @Dann("ist die Startseitenantwort HTTP {int}")
    public void antwortMitStatus(int status) {
        assertThat(antwort.statusCode()).isEqualTo(status);
        assertThat(antwort.getHeader("Cache-Control")).isEqualTo("no-store");
    }

    @Dann("enthält die Startseitenantwort das Element «{word}» als «{word}» an Position {int}")
    public void antwortEnthaeltElement(String id, String zustand, int position) {
        assertThat(antwort.statusCode()).isEqualTo(200);
        assertThat(antwort.<List<Map<String, Object>>>path("elemente"))
                .anySatisfy(element -> {
                    assertThat(element.get("id")).isEqualTo(id);
                    assertThat(element.get("zustand")).isEqualTo(zustand);
                    assertThat(element.get("position")).isEqualTo(position);
                });
    }

    @Dann("enthält der Startseitenkatalog die Elemente «{word}» und «{word}» nicht")
    public void katalogEnthaeltElementeNicht(String erstes, String zweites) {
        assertThat(antwort.statusCode()).isEqualTo(200);
        assertThat(antwort.<List<String>>path("katalog.id")).doesNotContain(erstes, zweites);
    }

    @After("@infra-startseite-testaufraeumen")
    public void anpassungenEntfernen() {
        assertAll("Startseiten-Anpassungen zurücksetzen", TESTBENUTZER.stream().<Executable>map(benutzer -> () -> {
            String token = Testanmeldung.token(benutzer);
            Response stand = given().auth().oauth2(token).get(PFAD);
            assertThat(stand.statusCode()).as("Startseite von «%s» lesen", benutzer).isEqualTo(200);
            String etag = stand.getHeader("ETag");
            assertThat(etag).as("ETag der Startseite von «%s»", benutzer).isNotBlank();
            if (!"\"0\"".equals(etag)) {
                Response geloescht = given().auth().oauth2(token).header("If-Match", etag).delete(PFAD);
                assertThat(geloescht.statusCode()).as("Startseite von «%s» zurücksetzen", benutzer)
                        .isEqualTo(204);
            }
        }));
    }

    private void speichern(String benutzer, String id, String zustand, int position, String etag) {
        var anfrage = given().auth().oauth2(Testanmeldung.token(benutzer)).contentType("application/json")
                .body(Map.of("elemente", List.of(Map.of("id", id, "zustand", zustand, "position", position))));
        if (etag != null) {
            anfrage.header("If-Match", "\"" + etag + "\"");
        }
        antwort = anfrage.put(PFAD);
    }
}
