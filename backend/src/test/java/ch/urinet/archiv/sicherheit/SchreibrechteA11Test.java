package ch.urinet.archiv.sicherheit;

import ch.urinet.archiv.gemeinsam.Testanmeldung;
import ch.urinet.archiv.mandant.application.MandantProvisionierung;
import io.agroal.api.AgroalDataSource;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

@QuarkusTest
@Tag("spec-01")
@Tag("teilnachweis-2.6")
class SchreibrechteA11Test {
    private record Operation(String methode, String pfad) {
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

    @Inject AgroalDataSource datenbank;
    @Inject MandantProvisionierung provisionierung;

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
    }

    @Test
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
    void dokumentartAenderungErfordertDieAktuelleVersion() {
        String token = Testanmeldung.token("inhaber-urinet");
        String liste = "/api/v1/dokumentarten";
        String pfad = liste + "/QUITTUNG";
        var vorher = given().auth().oauth2(token).get(liste);
        assertThat(vorher.statusCode()).isEqualTo(200);
        String etag = vorher.getHeader("ETag");
        int andereVersion = Integer.parseInt(etag.replace("\"", "")) + 1;
        String body = "{\"name\":\"Synthetische Probe\"}";

        assertThat(given().auth().oauth2(token).contentType("application/json").body(body).patch(pfad).statusCode())
                .isEqualTo(428);
        assertThat(given().auth().oauth2(token).header("If-Match", "\"" + andereVersion + "\"")
                .contentType("application/json").body(body).patch(pfad).statusCode()).isEqualTo(412);

        var nachher = given().auth().oauth2(token).get(liste);
        assertThat(nachher.statusCode()).isEqualTo(200);
        assertThat(nachher.getHeader("ETag")).isEqualTo(etag);
        assertThat(nachher.asString()).isEqualTo(vorher.asString());
    }

}
