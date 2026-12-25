package ch.urinet.archiv.sicherheit;

import ch.urinet.archiv.gemeinsam.Testanmeldung;
import ch.urinet.archiv.mandant.application.MandantProvisionierung;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.agroal.api.AgroalDataSource;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertAll;

@QuarkusTest
@Tag("spec-01")
@Tag("teilnachweis-2.6")
class SchreibrechteA11Test {
    private record Operation(String methode, String pfad) {
    }

    private record Versionsfall(String pfad, String lesepfad, String body, String ausnahme) {
    }

    private static final Set<String> RESSOURCEN = Set.of("DokumentartResource", "ArtKlassifikationResource",
            "BelegnummerAliasResource", "KlassifikationResource", "KonfigurationsdateiResource", "RegelResource");
    private static final Set<String> SCHREIBMETHODEN = Set.of("POST", "PUT", "PATCH", "DELETE");
    private static final List<Operation> OPERATIONEN = List.of(
            new Operation("POST", "/api/v1/dokumentarten"),
            new Operation("POST", "/api/v1/dokumentarten/{art}/klassifikationen"),
            new Operation("DELETE", "/api/v1/dokumentarten/{art}/klassifikationen/{code}"),
            new Operation("PATCH", "/api/v1/dokumentarten/{art}/klassifikationen/{code}"),
            new Operation("DELETE", "/api/v1/dokumentarten/{code}"),
            new Operation("PATCH", "/api/v1/dokumentarten/{code}"),
            new Operation("PUT", "/api/v1/dokumente/belegnummer-aliase"),
            new Operation("DELETE", "/api/v1/dokumente/belegnummer-aliase/{art}/{alias}"),
            new Operation("POST", "/api/v1/klassifikationen"),
            new Operation("DELETE", "/api/v1/klassifikationen/{code}"),
            new Operation("PATCH", "/api/v1/klassifikationen/{code}"),
            new Operation("POST", "/api/v1/klassifikationen/{code}/werte"),
            new Operation("DELETE", "/api/v1/klassifikationen/{code}/werte/{wert}"),
            new Operation("PATCH", "/api/v1/klassifikationen/{code}/werte/{wert}"),
            new Operation("PUT", "/api/v1/konfiguration"),
            new Operation("PATCH", "/api/v1/konfiguration/ki-texte"),
            new Operation("POST", "/api/v1/konfiguration/pruefen"),
            new Operation("POST", "/api/v1/konfiguration/vergleichen"),
            new Operation("POST", "/api/v1/regeln"),
            new Operation("DELETE", "/api/v1/regeln/{code}"),
            new Operation("PATCH", "/api/v1/regeln/{code}"));

    private static final Map<Operation, Versionsfall> VERSIONSFAELLE = Map.ofEntries(
            Map.entry(new Operation("DELETE", "/api/v1/dokumentarten/{art}/klassifikationen/{code}"),
                    new Versionsfall("/api/v1/dokumentarten/QUITTUNG/klassifikationen/{zuordnung}",
                            "/api/v1/dokumentarten/QUITTUNG/klassifikationen", null, null)),
            Map.entry(new Operation("PATCH", "/api/v1/dokumentarten/{art}/klassifikationen/{code}"),
                    new Versionsfall("/api/v1/dokumentarten/QUITTUNG/klassifikationen/{zuordnung}",
                            "/api/v1/dokumentarten/QUITTUNG/klassifikationen", "{\"pflicht\":true}", null)),
            Map.entry(new Operation("DELETE", "/api/v1/dokumentarten/{code}"),
                    new Versionsfall("/api/v1/dokumentarten/QUITTUNG", "/api/v1/dokumentarten", null, null)),
            Map.entry(new Operation("PATCH", "/api/v1/dokumentarten/{code}"),
                    new Versionsfall("/api/v1/dokumentarten/QUITTUNG", "/api/v1/dokumentarten",
                            "{\"name\":\"Synthetische Probe\"}", null)),
            Map.entry(new Operation("PUT", "/api/v1/dokumente/belegnummer-aliase"),
                    new Versionsfall(null, null, null, "BelegnummerAliasResource verwendet keinen Versionskopf.")),
            Map.entry(new Operation("DELETE", "/api/v1/dokumente/belegnummer-aliase/{art}/{alias}"),
                    new Versionsfall(null, null, null, "BelegnummerAliasResource verwendet keinen Versionskopf.")),
            Map.entry(new Operation("DELETE", "/api/v1/klassifikationen/{code}"),
                    new Versionsfall("/api/v1/klassifikationen/{klasse}", "/api/v1/klassifikationen", null, null)),
            Map.entry(new Operation("PATCH", "/api/v1/klassifikationen/{code}"),
                    new Versionsfall("/api/v1/klassifikationen/{klasse}", "/api/v1/klassifikationen",
                            "{\"name\":\"Synthetische Probe\"}", null)),
            Map.entry(new Operation("DELETE", "/api/v1/klassifikationen/{code}/werte/{wert}"),
                    new Versionsfall("/api/v1/klassifikationen/{klasse}/werte/probe", "/api/v1/klassifikationen",
                            null, null)),
            Map.entry(new Operation("PATCH", "/api/v1/klassifikationen/{code}/werte/{wert}"),
                    new Versionsfall("/api/v1/klassifikationen/{klasse}/werte/probe", "/api/v1/klassifikationen",
                            "{\"name\":\"Synthetische Probe\"}", null)),
            Map.entry(new Operation("PUT", "/api/v1/konfiguration"),
                    new Versionsfall(null, null, null, "Spec 05, 7.6: Die Datei verwendet ihre Basisversion.")),
            Map.entry(new Operation("PATCH", "/api/v1/konfiguration/ki-texte"),
                    new Versionsfall("/api/v1/konfiguration/ki-texte", "/api/v1/konfiguration/ki-texte",
                            "{\"rolle\":\"Probe\",\"feldregeln\":\"Probe\",\"grund\":\"Probe\"}", null)),
            Map.entry(new Operation("DELETE", "/api/v1/regeln/{code}"),
                    new Versionsfall("/api/v1/regeln/ausgangsrechnung_folge", "/api/v1/regeln", null, null)),
            Map.entry(new Operation("PATCH", "/api/v1/regeln/{code}"),
                    new Versionsfall("/api/v1/regeln/ausgangsrechnung_folge", "/api/v1/regeln",
                            "{\"meldung\":\"Synthetische Probe\"}", null)));

    @Inject AgroalDataSource datenbank;
    @Inject MandantProvisionierung provisionierung;

    private String testToken;
    private String testKlasse;
    private String testZuordnung;
    private boolean zuordnungAngelegt;

    @BeforeEach
    void mandanten() throws Exception {
        for (String code : List.of("urinet", "vhf-gsk")) {
            try (Connection verbindung = datenbank.getConnection();
                 PreparedStatement abfrage = verbindung.prepareStatement(
                         "select 1 from public.mandant where code = ?")) {
                abfrage.setString(1, code);
                try (var ergebnis = abfrage.executeQuery()) {
                    if (!ergebnis.next()) {
                        provisionierung.anlegen(code, null, null);
                    }
                }
            }
        }
    }

    @Test
    void alleSchreiboperationenDerRessourcenSindEingetragen() {
        Set<Operation> inventar = EndpunktWaechterTest.inventarEndpunkte().stream()
                .filter(e -> RESSOURCEN.contains(e.ressource()) && SCHREIBMETHODEN.contains(e.methode()))
                .map(e -> new Operation(e.methode(), e.pfad())).collect(Collectors.toSet());
        assertThat(OPERATIONEN).doesNotHaveDuplicates();
        assertThat(inventar).containsExactlyInAnyOrderElementsOf(OPERATIONEN);
        assertThat(VERSIONSFAELLE.keySet()).containsExactlyInAnyOrderElementsOf(OPERATIONEN.stream()
                .filter(operation -> !operation.methode().equals("POST")).toList());
        VERSIONSFAELLE.forEach((operation, fall) -> {
            if (fall.ausnahme() != null) {
                assertThat(fall.ausnahme()).as("%s", operation).isNotBlank();
                assertThat(fall.pfad()).isNull();
            } else {
                assertThat(fall.pfad()).as("%s", operation).isNotBlank();
                assertThat(fall.lesepfad()).as("%s", operation).isNotBlank();
                assertThat(fall.body() != null).as("%s", operation).isEqualTo(!operation.methode().equals("DELETE"));
            }
        });
    }

    @Test
    void versionsfaelleStimmenMitOpenApiUeberein() throws Exception {
        JsonNode pfade = new ObjectMapper().readTree(Path.of("../frontend/openapi/openapi.json").toFile()).path("paths");
        VERSIONSFAELLE.forEach((operation, fall) -> {
            JsonNode dokumentation = pfade.path(operation.pfad()).path(operation.methode().toLowerCase(Locale.ROOT));
            assertThat(dokumentation.isMissingNode()).as("%s", operation).isFalse();
            boolean hatKopf = false;
            for (JsonNode parameter : dokumentation.path("parameters")) {
                if ("If-Match".equalsIgnoreCase(parameter.path("name").asText())
                        && "header".equals(parameter.path("in").asText())) {
                    hatKopf = true;
                }
            }
            assertThat(hatKopf).as("%s", operation).isEqualTo(fall.ausnahme() == null);
            if (fall.ausnahme() == null) {
                assertThat(dokumentation.path("responses").has("412")).as("%s", operation).isTrue();
                assertThat(dokumentation.path("responses").has("428")).as("%s", operation).isTrue();
            }
        });
    }

    @Test
    @Tag("req-5.2")
    @Tag("mf-09")
    void schreiboperationenVerweigernNichtBerechtigtenRollen() {
        for (String benutzer : List.of("mitarbeiter-urinet", "treuhaender-urinet", "geschaeftsstelle-vhf-gsk")) {
            String token = Testanmeldung.token(benutzer);
            for (Operation operation : OPERATIONEN) {
                String pfad = operation.pfad().replaceAll("\\{[^}]+}", "PROBE");
                var anfrage = given().auth().oauth2(token).header("If-Match", "\"0\"")
                        .contentType("application/json");
                if (!operation.methode().equals("DELETE")) {
                    anfrage.body("{}");
                }
                int status = anfrage.request(operation.methode(), pfad).statusCode();
                assertThat(status).as("%s %s %s", benutzer, operation.methode(), operation.pfad()).isEqualTo(403);
            }
        }

    }

    @Test
    void einstellungsaenderungenErfordernDieAktuelleVersion() {
        testToken = Testanmeldung.token("inhaber-urinet");
        String code = "probe_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        String zuordnungen = "/api/v1/dokumentarten/QUITTUNG/klassifikationen";
        klassifikationAnlegen(testToken, code);
        testKlasse = code;
        klassifikationAnlegen(testToken, code + "_z");
        testZuordnung = code + "_z";
        var zugeordnet = given().auth().oauth2(testToken).header("If-Match", aktuelleVersion(testToken))
                .contentType("application/json")
                .body("{\"klassifikation\":\"" + testZuordnung + "\",\"pflicht\":false}").post(zuordnungen);
        assertThat(zugeordnet.statusCode()).as(zugeordnet.asString()).isEqualTo(201);
        zuordnungAngelegt = true;
        assertAll(VERSIONSFAELLE.entrySet().stream().filter(e -> e.getValue().ausnahme() == null)
                .map(e -> () -> versionsfallPruefen(testToken, testKlasse, testZuordnung, e.getKey(), e.getValue())));
    }

    private static void klassifikationAnlegen(String token, String code) {
        var angelegt = given().auth().oauth2(token).header("If-Match", aktuelleVersion(token))
                .contentType("application/json").body("""
                        {"code":"%s","name":"Probe","werte":[{"code":"probe","name":"Probe"}],
                         "mehrfach":false,"kiVorschlag":false,"suchfilter":true,"oeffentlichFilter":false}
                        """.formatted(code)).post("/api/v1/klassifikationen");
        assertThat(angelegt.statusCode()).as(angelegt.asString()).isEqualTo(201);
    }

    @AfterEach
    void testdatenEntfernen() {
        if (zuordnungAngelegt) {
            var entfernt = given().auth().oauth2(testToken).header("If-Match", aktuelleVersion(testToken))
                    .delete("/api/v1/dokumentarten/QUITTUNG/klassifikationen/" + testZuordnung);
            assertThat(entfernt.statusCode()).as(entfernt.asString()).isEqualTo(204);
        }
        for (String code : new String[] {testKlasse, testZuordnung}) {
            if (code == null) {
                continue;
            }
            var geloescht = given().auth().oauth2(testToken).header("If-Match", aktuelleVersion(testToken))
                    .delete("/api/v1/klassifikationen/" + code);
            assertThat(geloescht.statusCode()).as(geloescht.asString()).isEqualTo(204);
        }
    }

    private static String aktuelleVersion(String token) {
        var antwort = given().auth().oauth2(token).get("/api/v1/dokumentarten");
        assertThat(antwort.statusCode()).isEqualTo(200);
        assertThat(antwort.getHeader("ETag")).isNotBlank();
        return antwort.getHeader("ETag");
    }

    private static void versionsfallPruefen(String token, String klasse, String zuordnung,
                                             Operation operation, Versionsfall fall) {
        String pfad = fall.pfad().replace("{klasse}", klasse).replace("{zuordnung}", zuordnung);
        for (boolean veraltet : List.of(false, true)) {
            var vorher = given().auth().oauth2(token).get(fall.lesepfad());
            assertThat(vorher.statusCode()).as("%s", operation).isEqualTo(200);
            String etag = aktuelleVersion(token);
            int version = Integer.parseInt(etag.replace("\"", ""));
            assertThat(version).isPositive();
            var anfrage = given().auth().oauth2(token);
            if (veraltet) {
                anfrage.header("If-Match", "\"" + (version - 1) + "\"");
            }
            if (fall.body() != null) {
                anfrage.contentType("application/json").body(fall.body());
            }
            var antwort = anfrage.request(operation.methode(), pfad);
            var nachher = given().auth().oauth2(token).get(fall.lesepfad());
            assertAll(
                    () -> assertThat(antwort.statusCode()).as("%s, veraltet=%s", operation, veraltet)
                            .isEqualTo(veraltet ? 412 : 428),
                    () -> assertThat(nachher.statusCode()).as("%s", operation).isEqualTo(200),
                    () -> assertThat(nachher.asString()).as("%s, veraltet=%s", operation, veraltet)
                            .isEqualTo(vorher.asString()),
                    () -> assertThat(aktuelleVersion(token)).as("%s, veraltet=%s", operation, veraltet)
                            .isEqualTo(etag));
        }
    }
}
