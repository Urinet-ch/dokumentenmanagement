package ch.urinet.archiv.startseite.adapter.in.rest;

import ch.urinet.archiv.gemeinsam.Testanmeldung;
import ch.urinet.archiv.mandant.application.MandantProvisionierung;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.wissen.application.Wissensfreischaltung;
import ch.urinet.archiv.wissen.application.WissensfreischaltungPort;
import io.agroal.api.AgroalDataSource;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.response.Response;
import jakarta.inject.Inject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

@QuarkusTest
class StartseiteResourceTest {

    private static final String PFAD = "/api/v1/ich/startseite";
    private static final String INHABER = "inhaber-urinet";
    private static final String INHABER_VHF = "inhaber-vhf-gsk";
    private static final String MITARBEITER = "mitarbeiter-urinet";

    @Inject
    AgroalDataSource datenbank;

    @Inject
    MandantProvisionierung provisionierung;

    @Inject
    Wissensfreischaltung wissen;

    @Inject
    WissensfreischaltungPort wissenPort;

    @BeforeEach
    void mandantenUndAusgangszustand() throws Exception {
        mandantSicherstellen("urinet");
        mandantSicherstellen("vhf-gsk");
        anpassungEntfernen(INHABER);
        anpassungEntfernen(INHABER_VHF);
        anpassungEntfernen(MITARBEITER);
    }

    @AfterEach
    void aufraeumen() {
        anpassungEntfernen(INHABER);
        anpassungEntfernen(INHABER_VHF);
        anpassungEntfernen(MITARBEITER);
    }

    @Test
    void etagMandantentrennungRollenUndProtokollierung() throws Exception {
        String inhToken = Testanmeldung.token(INHABER);
        String sub = Testanmeldung.sub(INHABER);
        long protokollVorher = protokolle("m_urinet", sub);

        Response initial = given().auth().oauth2(inhToken).get(PFAD);
        assertThat(initial.statusCode()).isEqualTo(200);
        assertThat(initial.getHeader("ETag")).isEqualTo("\"0\"");
        assertThat(initial.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(initial.<List<Map<String, Object>>>path("elemente")).isEmpty();

        Response gespeichert = speichern(inhToken, "\"0\"", "suche");
        assertThat(gespeichert.statusCode()).isEqualTo(200);
        assertThat(gespeichert.getHeader("ETag")).isEqualTo("\"1\"");
        assertThat(gespeichert.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(gespeichert.<Boolean>path("angepasst")).isTrue();
        assertThat(gespeichert.<List<Map<String, Object>>>path("elemente"))
                .singleElement().satisfies(element -> {
                    assertThat(element.get("id")).isEqualTo("suche");
                    assertThat(element.get("zustand")).isEqualTo("FAVORIT");
                });

        assertThat(anpassungen("m_urinet", sub)).isEqualTo(1);
        assertThat(anpassungen("m_vhf_gsk", sub)).isZero();

        Response fremderBenutzer = given().auth().oauth2(Testanmeldung.token(MITARBEITER)).get(PFAD);
        assertThat(fremderBenutzer.statusCode()).isEqualTo(200);
        assertThat(fremderBenutzer.getHeader("ETag")).isEqualTo("\"0\"");
        Response andererMandant = given().auth().oauth2(Testanmeldung.token("inhaber-vhf-gsk")).get(PFAD);
        assertThat(andererMandant.statusCode()).isEqualTo(200);
        assertThat(andererMandant.getHeader("ETag")).isEqualTo("\"0\"");
        Response mandantAusAnfrage = given().auth().oauth2(inhToken)
                .header("X-Mandant", "vhf-gsk").queryParam("mandant", "vhf-gsk").get(PFAD);
        assertThat(mandantAusAnfrage.statusCode()).isEqualTo(200);
        assertThat(mandantAusAnfrage.getHeader("ETag")).isEqualTo("\"1\"");
        assertThat(mandantAusAnfrage.<List<String>>path("elemente.id")).containsExactly("suche");

        assertThat(speichern(inhToken, "\"0\"", "chat").statusCode()).isEqualTo(412);
        assertThat(given().auth().oauth2(inhToken).contentType("application/json")
                .body(Map.of("elemente", List.of())).put(PFAD).statusCode()).isEqualTo(428);

        Response forbidden = speichern(Testanmeldung.token(MITARBEITER), "\"0\"", "verwaltung-benutzer");
        assertThat(forbidden.statusCode()).isEqualTo(403);

        Response reset = given().auth().oauth2(inhToken).header("If-Match", "\"1\"").delete(PFAD);
        assertThat(reset.statusCode()).isEqualTo(204);
        assertThat(reset.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(anpassungen("m_urinet", sub)).isZero();
        assertThat(protokolle("m_urinet", sub)).isEqualTo(protokollVorher);
    }

    @Test
    void gleichzeitigeSpeicherungenMitGleichemEtagErzeugenEinenKonflikt() throws Exception {
        String token = Testanmeldung.token(INHABER);
        CountDownLatch bereit = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            Future<Response> suche = executor.submit(() -> {
                bereit.countDown();
                if (!start.await(10, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("Start der parallelen Anfrage fehlgeschlagen");
                }
                return speichern(token, "\"0\"", "suche");
            });
            Future<Response> chat = executor.submit(() -> {
                bereit.countDown();
                if (!start.await(10, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("Start der parallelen Anfrage fehlgeschlagen");
                }
                return speichern(token, "\"0\"", "chat");
            });
            assertThat(bereit.await(10, TimeUnit.SECONDS)).isTrue();
            start.countDown();

            List<Response> antworten = List.of(suche.get(20, TimeUnit.SECONDS), chat.get(20, TimeUnit.SECONDS));
            assertThat(antworten).extracting(Response::statusCode).containsExactlyInAnyOrder(200, 412);

            Response gespeichert = given().auth().oauth2(token).get(PFAD);
            assertThat(gespeichert.getHeader("ETag")).isEqualTo("\"1\"");
            assertThat(gespeichert.<List<String>>path("elemente.id")).hasSize(1)
                    .containsAnyOf("suche", "chat");
        } finally {
            start.countDown();
            executor.shutdownNow();
        }
    }

    @Test
    void gespeicherteZustaendeWerdenUnveraendertGelesen() {
        String token = Testanmeldung.token(INHABER);
        Response gespeichert = given().auth().oauth2(token).header("If-Match", "\"0\"")
                .contentType("application/json").body(Map.of("elemente", List.of(
                        Map.of("id", "chat", "zustand", "FAVORIT", "position", 1),
                        Map.of("id", "suche", "zustand", "FAVORIT", "position", 2),
                        Map.of("id", "erfassen", "zustand", "AUSGEBLENDET")))).put(PFAD);
        assertThat(gespeichert.statusCode()).isEqualTo(200);

        Response gelesen = given().auth().oauth2(token).get(PFAD);
        assertThat(gelesen.statusCode()).isEqualTo(200);
        assertThat(gelesen.getHeader("ETag")).isEqualTo("\"1\"");
        assertThat(gelesen.<Boolean>path("angepasst")).isTrue();
        assertThat(gelesen.<List<String>>path("elemente.id")).containsExactly("chat", "suche", "erfassen");
        assertThat(gelesen.<List<String>>path("elemente.zustand"))
                .containsExactly("FAVORIT", "FAVORIT", "AUSGEBLENDET");
        assertThat(gelesen.<List<Integer>>path("elemente.position")).containsExactly(1, 2, null);

        Response ohneAnpassung = given().auth().oauth2(Testanmeldung.token(INHABER_VHF)).get(PFAD);
        assertThat(ohneAnpassung.statusCode()).isEqualTo(200);
        assertThat(ohneAnpassung.getHeader("ETag")).isEqualTo("\"0\"");
        assertThat(ohneAnpassung.<Boolean>path("angepasst")).isFalse();
        assertThat(ohneAnpassung.<List<Map<String, Object>>>path("elemente")).isEmpty();
    }

    @Test
    void alleVierArchivRollenKoennenLesen() {
        for (String benutzer : List.of("inhaber-urinet", "mitarbeiter-urinet", "treuhaender-urinet",
                "geschaeftsstelle-vhf-gsk")) {
            assertThat(given().auth().oauth2(Testanmeldung.token(benutzer)).get(PFAD).statusCode())
                    .as(benutzer).isEqualTo(200);
        }

    }

    @Test
    void pfadMitFremderBenutzerkennungIstNichtErreichbar() {
        String fremdeKennung = Testanmeldung.sub(MITARBEITER);
        assertThat(given().auth().oauth2(Testanmeldung.token(INHABER)).get(PFAD + "/" + fremdeKennung).statusCode())
                .isEqualTo(404);
    }

    @Test
    void uebergrosserPutWirdVorDerVerarbeitungAbgewiesen() {
        Response antwort = given().auth().oauth2(Testanmeldung.token(INHABER))
                .header("If-Match", "\"0\"").contentType("application/json")
                .body("{\"elemente\":[],\"fuelltext\":\"" + "x".repeat(8192) + "\"}").put(PFAD);
        assertThat(antwort.statusCode()).isEqualTo(413);
        assertThat(antwort.<String>path("fehlercode")).isEqualTo("DATEI_ZU_GROSS");
    }

    @Test
    void nichtSichtbareZustaendeBleibenBeimSpeichernErhalten() throws Exception {
        String sub = Testanmeldung.sub(MITARBEITER);
        try (Connection verbindung = datenbank.getConnection();
             PreparedStatement anpassung = verbindung.prepareStatement(
                     "insert into m_urinet.startseite_anpassung (benutzer, version) values (?, 1)");
             PreparedStatement element = verbindung.prepareStatement(
                     "insert into m_urinet.startseite_element (benutzer, element, zustand, position) "
                             + "values (?, 'verwaltung-benutzer', 'FAVORIT', 1)")) {
            anpassung.setString(1, sub);
            anpassung.executeUpdate();
            element.setString(1, sub);
            element.executeUpdate();
        }

        Response vorSpeichern = given().auth().oauth2(Testanmeldung.token(MITARBEITER)).get(PFAD);
        assertThat(vorSpeichern.statusCode()).isEqualTo(200);
        assertThat(vorSpeichern.<List<String>>path("katalog.id")).doesNotContain("verwaltung-benutzer");
        assertThat(vorSpeichern.<List<String>>path("elemente.id")).doesNotContain("verwaltung-benutzer");

        Response gespeichert = given().auth().oauth2(Testanmeldung.token(MITARBEITER))
                .header("If-Match", "\"1\"").contentType("application/json")
                .body(Map.of("elemente", List.of())).put(PFAD);

        assertThat(gespeichert.statusCode()).isEqualTo(200);
        assertThat(gespeichert.getHeader("ETag")).isEqualTo("\"2\"");
        assertThat(gespeichert.<List<Map<String, Object>>>path("elemente")).isEmpty();
        assertThat(elemente("m_urinet", sub)).containsExactly("verwaltung-benutzer");
    }

    @Test
    void datenmodellEnthaeltNurDieVorgesehenenSpalten() throws Exception {
        assertThat(spalten("m_urinet", "startseite_anpassung"))
                .containsExactlyInAnyOrder("benutzer", "version", "geaendert_am");
        assertThat(spalten("m_urinet", "startseite_element"))
                .containsExactlyInAnyOrder("benutzer", "element", "zustand", "position");
    }

    @Test
    void nichtMehrBekannteElementeWerdenNichtGelesenUndBeimSpeichernEntfernt() throws Exception {
        String sub = Testanmeldung.sub(INHABER);
        try (Connection verbindung = datenbank.getConnection();
             PreparedStatement anpassung = verbindung.prepareStatement(
                     "insert into m_urinet.startseite_anpassung (benutzer, version) values (?, 1)");
             PreparedStatement element = verbindung.prepareStatement(
                     "insert into m_urinet.startseite_element (benutzer, element, zustand) "
                             + "values (?, 'altes-element', 'AUSGEBLENDET')")) {
            anpassung.setString(1, sub);
            anpassung.executeUpdate();
            element.setString(1, sub);
            element.executeUpdate();
        }
        String token = Testanmeldung.token(INHABER);
        Response gelesen = given().auth().oauth2(token).get(PFAD);
        assertThat(gelesen.<List<Map<String, Object>>>path("elemente")).isEmpty();
        Response gespeichert = speichern(token, "\"1\"", "suche");
        assertThat(gespeichert.statusCode()).isEqualTo(200);
        assertThat(elemente("m_urinet", sub)).containsExactly("suche");
    }

    @Test
    void ungueltigeAnpassungenWerdenAbgewiesen() {
        Map<String, Object> suche = Map.of("id", "suche", "zustand", "FAVORIT", "position", 1);
        List<List<Map<String, Object>>> faelle = List.of(
                List.of(Map.of("id", "unbekannt", "zustand", "FAVORIT", "position", 1)),
                List.of(suche, suche),
                List.of(Map.of("id", "suche", "zustand", "FAVORIT", "position", 2)),
                List.of(Map.of("id", "suche", "zustand", "AUSGEBLENDET", "position", 1)));
        String token = Testanmeldung.token(INHABER);
        for (List<Map<String, Object>> elemente : faelle) {
            Response antwort = given().auth().oauth2(token).header("If-Match", "\"0\"")
                    .contentType("application/json").body(Map.of("elemente", elemente)).put(PFAD);
            assertThat(antwort.statusCode()).as("Fall %s", elemente).isEqualTo(400);
            assertThat(antwort.<String>path("fehlercode")).isEqualTo("ANFRAGE_UNGUELTIG");
        }
        assertThat(given().auth().oauth2(token).get(PFAD).getHeader("ETag")).isEqualTo("\"0\"");
    }

    @Test
    void betreiberMerkmalGiltNurFuerDenKonfiguriertenMandanten() {
        Response eigener = given().auth().oauth2(Testanmeldung.token(INHABER)).get("/api/v1/mandant/funktionen");
        Response anderer = given().auth().oauth2(Testanmeldung.token(INHABER_VHF)).get("/api/v1/mandant/funktionen");
        assertThat(eigener.statusCode()).isEqualTo(200);
        assertThat(anderer.statusCode()).isEqualTo(200);
        assertThat(eigener.<Boolean>path("betreiberMandant")).isTrue();
        assertThat(anderer.<Boolean>path("betreiberMandant")).isFalse();
    }

    @Test
    void nichtFreigeschaltetesWissenUndAbgeschalteteSteuerSindNichtSichtbar() {
        MandantCode mandant = new MandantCode("vhf-gsk");
        boolean vorher = wissenPort.lesen(mandant).orElseThrow();
        String token = Testanmeldung.token(INHABER_VHF);
        try {
            wissenPort.setzen(mandant, true);
            wissen.vergessen(mandant);
            Response gespeichert = speichern(token, "\"0\"", "wissen");
            assertThat(gespeichert.statusCode()).isEqualTo(200);

            wissenPort.setzen(mandant, false);
            wissen.vergessen(mandant);
            Response funktionen = given().auth().oauth2(token).get("/api/v1/mandant/funktionen");
            assertThat(funktionen.<Boolean>path("wissenVerfuegbar")).isFalse();
            assertThat(funktionen.<Boolean>path("steuerVerfuegbar")).isFalse();
            Response gelesen = given().auth().oauth2(token).get(PFAD);
            assertThat(gelesen.statusCode()).isEqualTo(200);
            assertThat(gelesen.<List<String>>path("katalog.id"))
                    .doesNotContain("wissen", "wissen-entwuerfe", "steuer");
            assertThat(gelesen.<List<String>>path("elemente.id")).doesNotContain("wissen");
            for (String id : List.of("wissen", "wissen-entwuerfe", "steuer")) {
                Response antwort = speichern(token, "\"0\"", id);
                assertThat(antwort.statusCode()).as(id).isEqualTo(403);
                assertThat(antwort.<String>path("fehlercode")).isEqualTo("NICHT_ERLAUBT");
            }

            wissenPort.setzen(mandant, true);
            wissen.vergessen(mandant);
            Response wiederSichtbar = given().auth().oauth2(token).get(PFAD);
            assertThat(wiederSichtbar.<List<String>>path("katalog.id")).contains("wissen");
            assertThat(wiederSichtbar.<List<String>>path("elemente.id")).contains("wissen");
        } finally {
            wissenPort.setzen(mandant, vorher);
            wissen.vergessen(mandant);
        }
    }

    @Test
    void openApiBeschreibtPflichtfelderUndNullableAenderungszeit() {
        Response openapi = given().get("/q/openapi?format=json");
        assertThat(openapi.statusCode()).isEqualTo(200);
        assertThat(openapi.<List<String>>path("components.schemas.Startseite.required"))
                .containsExactlyInAnyOrder("angepasst", "geaendertAm", "elemente", "katalog");
        assertThat(openapi.<List<String>>path("components.schemas.Startseite.properties.geaendertAm.type"))
                .containsExactlyInAnyOrder("string", "null");
        assertThat(openapi.<List<String>>path("components.schemas.StartseitenKatalogelement.required"))
                .containsExactlyInAnyOrder("id", "eingefuehrt");
    }

    private Response speichern(String token, String etag, String element) {
        return given().auth().oauth2(token).header("If-Match", etag).contentType("application/json")
                .body(Map.of("elemente", List.of(Map.of("id", element, "zustand", "FAVORIT", "position", 1))))
                .put(PFAD);
    }

    private void anpassungEntfernen(String benutzer) {
        String token = Testanmeldung.token(benutzer);
        Response aktuell = given().auth().oauth2(token).get(PFAD);
        if (aktuell.statusCode() == 200 && !"\"0\"".equals(aktuell.getHeader("ETag"))) {
            given().auth().oauth2(token).header("If-Match", aktuell.getHeader("ETag")).delete(PFAD);
        }
    }

    private void mandantSicherstellen(String code) throws Exception {
        try (Connection verbindung = datenbank.getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement("select 1 from public.mandant where code = ?")) {
            abfrage.setString(1, code);
            try (ResultSet zeile = abfrage.executeQuery()) {
                if (!zeile.next()) {
                    provisionierung.anlegen(code, null, null);
                }
            }
        }
    }

    private int anpassungen(String schema, String benutzer) throws Exception {
        try (Connection verbindung = datenbank.getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(
                     "select count(*) from " + schema + ".startseite_anpassung where benutzer = ?")) {
            abfrage.setString(1, benutzer);
            try (ResultSet zeile = abfrage.executeQuery()) {
                assertThat(zeile.next()).isTrue();
                return zeile.getInt(1);
            }
        }
    }

    private List<String> elemente(String schema, String benutzer) throws Exception {
        try (Connection verbindung = datenbank.getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(
                     "select element from " + schema + ".startseite_element where benutzer = ?")) {
            abfrage.setString(1, benutzer);
            try (ResultSet zeilen = abfrage.executeQuery()) {
                List<String> elemente = new java.util.ArrayList<>();
                while (zeilen.next()) {
                    elemente.add(zeilen.getString(1));
                }
                return elemente;
            }
        }
    }

    private Set<String> spalten(String schema, String tabelle) throws Exception {
        try (Connection verbindung = datenbank.getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(
                     "select column_name from information_schema.columns "
                             + "where table_schema = ? and table_name = ?")) {
            abfrage.setString(1, schema);
            abfrage.setString(2, tabelle);
            try (ResultSet zeilen = abfrage.executeQuery()) {
                Set<String> spalten = new TreeSet<>();
                while (zeilen.next()) {
                    spalten.add(zeilen.getString(1));
                }
                return spalten;
            }
        }
    }

    private long protokolle(String schema, String benutzer) throws Exception {
        try (Connection verbindung = datenbank.getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(
                     "select count(*) from " + schema + ".zugriff_protokoll where benutzer = ?")) {
            abfrage.setString(1, benutzer);
            try (ResultSet zeile = abfrage.executeQuery()) {
                assertThat(zeile.next()).isTrue();
                return zeile.getLong(1);
            }
        }
    }
}
