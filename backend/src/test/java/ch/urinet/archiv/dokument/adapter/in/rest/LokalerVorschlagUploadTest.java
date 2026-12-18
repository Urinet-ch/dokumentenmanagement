package ch.urinet.archiv.dokument.adapter.in.rest;

import ch.urinet.archiv.ablage.TestAblage;
import ch.urinet.archiv.dokument.Testdateien;
import ch.urinet.archiv.dokument.Testdokumente;
import ch.urinet.archiv.gemeinsam.Testanmeldung;
import ch.urinet.archiv.ki.application.KorrekturZaehlerPort;
import ch.urinet.archiv.ki.domain.Feld;
import ch.urinet.archiv.mandant.application.MandantProvisionierung;
import ch.urinet.archiv.mandant.application.MandantRegister;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherheit.application.ApiTokenVerwaltung;
import com.github.tomakehurst.wiremock.WireMockServer;
import io.agroal.api.AgroalDataSource;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.builder.MultiPartSpecBuilder;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;
import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

@QuarkusTest
class LokalerVorschlagUploadTest {
    @Inject MandantProvisionierung provisionierung;
    @Inject MandantRegister register;
    @Inject ApiTokenVerwaltung tokens;
    @Inject KorrekturZaehlerPort zaehler;
    @Inject Instance<AgroalDataSource> datenbank;

    private final List<UUID> urinet = new ArrayList<>();
    private final List<UUID> zweiter = new ArrayList<>();

    @BeforeEach
    void mandanten() {
        for (String code : List.of("urinet", "vhf-gsk")) {
            if (!register.existiert(new MandantCode(code))) {
                provisionierung.anlegen(code, null, null);
            }
        }
    }

    @AfterEach
    void aufraeumen() throws Exception {
        for (String code : List.of("urinet", "vhf-gsk")) {
            List<UUID> ids = code.equals("urinet") ? urinet : zweiter;
            try (var verbindung = datenbank.get().getConnection();
                 var loeschen = verbindung.prepareStatement(
                         "delete from public.auftrag where nutzlast->>'dokumentId' = any (?)")) {
                loeschen.setArray(1, verbindung.createArrayOf("text", ids.stream().map(UUID::toString).toArray()));
                loeschen.executeUpdate();
            }
            Testdokumente.loeschen(datenbank.get(), code, ids);
            TestAblage.loeschen(code, "eingang/",
                    pfad -> ids.stream().anyMatch(id -> pfad.contains("/" + id + "/")));
        }
    }

    @Test
    void vorschlagNaheGrenzeWirdFuerBeideMandantenGespeichert() throws Exception {
        for (String code : List.of("urinet", "vhf-gsk")) {
            byte[] pdf = Testdateien.pdf();
            String json = json(pdf);
            json += " ".repeat(65535 - json.getBytes(StandardCharsets.UTF_8).length);
            String token = tokens.erstellen(code, "Vorschlagstest", "import").token().text();
            var antwort = given().auth().oauth2(token)
                    .multiPart("dateien", "beleg.pdf", pdf, "application/pdf")
                    .multiPart(new MultiPartSpecBuilder(json).controlName("vorschlag")
                            .mimeType("application/json").build())
                    .when().post("/api/v1/dokumente");
            assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(202);
            assertThat(antwort.jsonPath().getString("[0].vorschlag")).isEqualTo("ANGENOMMEN");
            UUID id = UUID.fromString(antwort.jsonPath().getString("[0].id"));
            (code.equals("urinet") ? urinet : zweiter).add(id);
        }
    }

    @Test
    void vorschlagAnDerGrenzeBleibtAuchMitFehlendemWertGueltig() throws Exception {
        byte[] pdf = Testdateien.pdf();
        StringBuilder json = new StringBuilder(json(pdf).replace("\"felder\":{}", "\"felder\":{"));
        json.setLength(json.length() - 1);
        for (int i = 0; i < 64; i++) {
            if (i > 0) {
                json.append(',');
            }
            json.append("\"zusatz.a").append(i).append("\":{\"wert\":\"")
                    .append("x".repeat(i == 63 ? 794 : 1000)).append("\"}");
        }
        json.append(",\"zusatz.leer\":{}}}");
        assertThat(json.toString().getBytes(StandardCharsets.UTF_8)).hasSize(65536);
        String token = tokens.erstellen("urinet", "Vorschlagstest", "import").token().text();
        var antwort = given().auth().oauth2(token)
                .multiPart("dateien", "beleg.pdf", pdf, "application/pdf")
                .multiPart(new MultiPartSpecBuilder(json.toString()).controlName("vorschlag")
                        .mimeType("application/json").build())
                .when().post("/api/v1/dokumente");
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(202);
        assertThat(antwort.jsonPath().getString("[0].vorschlag")).isEqualTo("ANGENOMMEN");
        urinet.add(UUID.fromString(antwort.jsonPath().getString("[0].id")));
    }

    @Test
    void falschePruefsummeUndMehrereDateienWerdenAbgelehnt() throws Exception {
        byte[] pdf = Testdateien.pdf();
        String token = tokens.erstellen("urinet", "Vorschlagstest", "import").token().text();
        var falsch = given().auth().oauth2(token)
                .multiPart("dateien", "beleg.pdf", pdf, "application/pdf")
                .multiPart(new MultiPartSpecBuilder(json(Testdateien.pdf())).controlName("vorschlag")
                        .mimeType("application/json").build())
                .when().post("/api/v1/dokumente");
        assertThat(falsch.statusCode()).as(falsch.asString()).isEqualTo(422);
        assertThat(falsch.jsonPath().getString("fehlercode")).isEqualTo("VORSCHLAG_UNGUELTIG");
        var mehrere = given().auth().oauth2(token)
                .multiPart("dateien", "eins.pdf", pdf, "application/pdf")
                .multiPart("dateien", "zwei.pdf", Testdateien.pdf(), "application/pdf")
                .multiPart(new MultiPartSpecBuilder(json(pdf)).controlName("vorschlag")
                        .mimeType("application/json").build())
                .when().post("/api/v1/dokumente");
        assertThat(mehrere.statusCode()).as(mehrere.asString()).isEqualTo(422);
        assertThat(mehrere.jsonPath().getString("fehlercode")).isEqualTo("VORSCHLAG_UNGUELTIG");
    }

    @Test
    void formatGroesseUndMehrfacheVorschlaegeWerdenAbgelehnt() throws Exception {
        byte[] pdf = Testdateien.pdf();
        String token = tokens.erstellen("urinet", "Vorschlagstest", "import").token().text();
        String json = json(pdf);
        for (String ungueltig : List.of(json.replace("\"felder\":{}", "\"unbekannt\":1,\"felder\":{}"),
                json + " ".repeat(65537))) {
            var antwort = given().auth().oauth2(token)
                    .multiPart("dateien", "beleg.pdf", pdf, "application/pdf")
                    .multiPart(new MultiPartSpecBuilder(ungueltig).controlName("vorschlag")
                            .mimeType("application/json").build())
                    .when().post("/api/v1/dokumente");
            assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(422);
            assertThat(antwort.jsonPath().getString("fehlercode")).isEqualTo("VORSCHLAG_UNGUELTIG");
        }
        var doppelt = given().auth().oauth2(token)
                .multiPart("dateien", "beleg.pdf", pdf, "application/pdf")
                .multiPart(new MultiPartSpecBuilder(json).controlName("vorschlag")
                        .mimeType("application/json").build())
                .multiPart(new MultiPartSpecBuilder(json).controlName("vorschlag")
                        .mimeType("application/json").build())
                .when().post("/api/v1/dokumente");
        assertThat(doppelt.statusCode()).as(doppelt.asString()).isEqualTo(422);
        assertThat(doppelt.jsonPath().getString("fehlercode")).isEqualTo("VORSCHLAG_UNGUELTIG");
        var ohneDatei = given().auth().oauth2(token)
                .multiPart(new MultiPartSpecBuilder(json).controlName("vorschlag")
                        .mimeType("application/json").build())
                .when().post("/api/v1/dokumente");
        assertThat(ohneDatei.statusCode()).as(ohneDatei.asString()).isEqualTo(422);
        assertThat(ohneDatei.jsonPath().getString("fehlercode")).isEqualTo("VORSCHLAG_UNGUELTIG");
    }

    @Test
    void vorschlagNurMitImportTokenUndUploadOhneVorschlagUnveraendert() throws Exception {
        byte[] pdf = Testdateien.pdf();
        String benutzer = Testanmeldung.token("geschaeftsstelle-vhf-gsk");
        var verboten = given().auth().oauth2(benutzer)
                .multiPart("dateien", "beleg.pdf", pdf, "application/pdf")
                .multiPart(new MultiPartSpecBuilder(json(pdf)).controlName("vorschlag")
                        .mimeType("application/json").build())
                .when().post("/api/v1/dokumente");
        assertThat(verboten.statusCode()).as(verboten.asString()).isEqualTo(403);
        var ohne = given().auth().oauth2(benutzer)
                .multiPart("dateien", "beleg.pdf", pdf, "application/pdf")
                .when().post("/api/v1/dokumente");
        assertThat(ohne.statusCode()).as(ohne.asString()).isEqualTo(202);
        assertThat(ohne.jsonPath().getMap("[0]")).doesNotContainKey("vorschlag");
        zweiter.add(UUID.fromString(ohne.jsonPath().getString("[0].id")));
    }

    @Test
    @Tag("spec-09")
    @Tag("req-17.2")
    void vorschlagMitMandantenangabeWirdNichtAngenommen() throws Exception {
        byte[] pdf = Testdateien.pdf();
        String token = tokens.erstellen("urinet", "Vorschlagstest", "import").token().text();
        String json = json(pdf);
        for (String vorschlag : List.of(
                json.replace("\"felder\":{}", "\"mandant\":\"vhf-gsk\",\"felder\":{}"),
                json.replace("\"felder\":{}", "\"felder\":{\"mandant\":{\"wert\":\"vhf-gsk\"}}"))) {
            var antwort = given().auth().oauth2(token)
                    .multiPart("dateien", "beleg.pdf", pdf, "application/pdf")
                    .multiPart(new MultiPartSpecBuilder(vorschlag).controlName("vorschlag")
                            .mimeType("application/json").build())
                    .when().post("/api/v1/dokumente");
            if (antwort.statusCode() == 202 && "NEU".equals(antwort.jsonPath().getString("[0].status"))) {
                urinet.add(UUID.fromString(antwort.jsonPath().getString("[0].id")));
            }
            assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(422);
            assertThat(antwort.jsonPath().getString("fehlercode")).isEqualTo("VORSCHLAG_UNGUELTIG");
        }
    }

    @Test
    @Tag("spec-09")
    @Tag("req-17.1")
    void vorschlagMitGeneratorTokenWirdNichtAngenommen() throws Exception {
        byte[] pdf = Testdateien.pdf();
        String token = tokens.erstellen("urinet", "Vorschlagstest", "generator").token().text();
        var antwort = given().auth().oauth2(token)
                .multiPart("dateien", "beleg.pdf", pdf, "application/pdf")
                .multiPart(new MultiPartSpecBuilder(json(pdf)).controlName("vorschlag")
                        .mimeType("application/json").build())
                .when().post("/api/v1/dokumente");
        if (antwort.statusCode() == 202 && "NEU".equals(antwort.jsonPath().getString("[0].status"))) {
            urinet.add(UUID.fromString(antwort.jsonPath().getString("[0].id")));
        }
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(403);
    }

    @Test
    void vorschlagMitAdresseBeimUpload() throws Exception {
        WireMockServer ziel = new WireMockServer(options().dynamicPort()
                .bindAddress(InetAddress.getLoopbackAddress().getHostAddress()));
        ziel.start();
        try {
            byte[] pdf = Testdateien.pdf();
            String token = tokens.erstellen("urinet", "Vorschlagstest", "import").token().text();
            String adresse = ziel.baseUrl() + "/probe";
            String grundlage = json(pdf);
            String ungueltig = grundlage.replace("\"felder\":{}",
                    "\"url\":\"" + adresse + "\",\"felder\":{}");
            var abgelehnt = given().auth().oauth2(token)
                    .multiPart("dateien", "beleg.pdf", pdf, "application/pdf")
                    .multiPart(new MultiPartSpecBuilder(ungueltig).controlName("vorschlag")
                            .mimeType("application/json").build())
                    .when().post("/api/v1/dokumente");
            if (abgelehnt.statusCode() == 202 && "NEU".equals(abgelehnt.jsonPath().getString("[0].status"))) {
                urinet.add(UUID.fromString(abgelehnt.jsonPath().getString("[0].id")));
            }
            assertThat(abgelehnt.statusCode()).isEqualTo(422);
            assertThat(abgelehnt.jsonPath().getString("fehlercode")).isEqualTo("VORSCHLAG_UNGUELTIG");

            String text = grundlage.replace("\"felder\":{}",
                    "\"felder\":{\"titel\":{\"wert\":\"" + adresse + "\"}}");
            var angenommen = given().auth().oauth2(token)
                    .multiPart("dateien", "beleg.pdf", pdf, "application/pdf")
                    .multiPart(new MultiPartSpecBuilder(text).controlName("vorschlag")
                            .mimeType("application/json").build())
                    .when().post("/api/v1/dokumente");
            if (angenommen.statusCode() == 202 && "NEU".equals(angenommen.jsonPath().getString("[0].status"))) {
                urinet.add(UUID.fromString(angenommen.jsonPath().getString("[0].id")));
            }
            assertThat(angenommen.statusCode()).isEqualTo(202);
            assertThat(angenommen.jsonPath().getString("[0].vorschlag")).isEqualTo("ANGENOMMEN");
            assertThat(ziel.getAllServeEvents()).isEmpty();
        } finally {
            ziel.stop();
        }
    }

    @Test
    void lokaleKorrekturquoteImInternenMonitoring() {
        zaehler.zaehlenLokal(new MandantCode("urinet"), Set.of(Feld.TITEL), Set.of(Feld.TITEL));
        zaehler.zaehlenLokal(new MandantCode("vhf-gsk"), Set.of(Feld.TITEL), Set.of());
        List<String> anmeldungen = new ArrayList<>();
        for (String benutzer : List.of("inhaber-urinet", "mitarbeiter-urinet", "treuhaender-urinet",
                "inhaber-vhf-gsk", "geschaeftsstelle-vhf-gsk")) {
            anmeldungen.add(Testanmeldung.token(benutzer));
        }
        for (String mandant : List.of("urinet", "vhf-gsk")) {
            for (String scope : List.of("import", "generator")) {
                anmeldungen.add(tokens.erstellen(mandant, "Kennzahlentest", scope).token().text());
            }
        }
        for (String anmeldung : anmeldungen) {
            String metriken = given().auth().oauth2(anmeldung).when().get("/q/metrics")
                    .then().statusCode(200).extract().asString();
            for (String mandant : List.of("urinet", "vhf-gsk")) {
                assertThat(metriken).containsPattern("(?m)^archiv_ki_lokal_feld_korrekturquote\\{"
                        + "(?=[^}]*feld=\"titel\")(?=[^}]*mandant=\"" + mandant + "\")[^}]*}");
            }
        }
    }

    @Test
    void andereTextteileBleibenBegrenzt() {
        String token = tokens.erstellen("urinet", "Vorschlagstest", "import").token().text();
        var antwort = given().auth().oauth2(token)
                .multiPart("dateien", "beleg.pdf", Testdateien.pdf(), "application/pdf")
                .multiPart("hinweis", "x".repeat(4097))
                .when().post("/api/v1/dokumente");
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(413);
    }

    @Test
    void jsonTextteilOhneVorschlagBleibtBegrenzt() {
        String token = tokens.erstellen("urinet", "Vorschlagstest", "import").token().text();
        var antwort = given().auth().oauth2(token)
                .multiPart("dateien", "beleg.pdf", Testdateien.pdf(), "application/pdf")
                .multiPart(new MultiPartSpecBuilder("\"" + "x".repeat(4097) + "\"").controlName("hinweis")
                        .mimeType("application/json").build())
                .when().post("/api/v1/dokumente");
        if (antwort.statusCode() == 202 && "NEU".equals(antwort.jsonPath().getString("[0].status"))) {
            urinet.add(UUID.fromString(antwort.jsonPath().getString("[0].id")));
        }
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(413);
    }

    private static String json(byte[] pdf) throws Exception {
        String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(pdf));
        return "{\"format\":\"urinet-vorschlag-v1\",\"sha256\":\"" + hash
                + "\",\"modell\":\"Test\",\"felder\":{}}";
    }
}
