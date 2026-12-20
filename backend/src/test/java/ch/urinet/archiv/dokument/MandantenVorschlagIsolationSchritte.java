package ch.urinet.archiv.dokument;

import ch.urinet.archiv.ablage.TestAblage;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherheit.application.ApiTokenVerwaltung;
import io.agroal.api.AgroalDataSource;
import io.cucumber.java.After;
import io.cucumber.java.de.Dann;
import io.restassured.builder.MultiPartSpecBuilder;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;

import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertAll;

public class MandantenVorschlagIsolationSchritte {
    @Inject ApiTokenVerwaltung tokens;
    @Inject Instance<AgroalDataSource> datenbank;

    private final Map<String, List<UUID>> dokumente = new HashMap<>();

    @Dann("bleiben Vorschläge mit Import-Token beim jeweiligen Mandanten")
    public void vorschlaege() throws Exception {
        for (String mandant : List.of("urinet", "vhf-gsk")) {
            String anderer = mandant.equals("urinet") ? "vhf-gsk" : "urinet";
            byte[] pdf = Testdateien.pdf();
            String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(pdf));
            String json = "{\"format\":\"urinet-vorschlag-v1\",\"sha256\":\"" + hash
                    + "\",\"modell\":\"Test\",\"felder\":{}}";
            String token = tokens.erstellen(mandant, "Isolationsprobe", "import").token().text();
            var abgelehnt = upload(token, pdf, json.replace("\"felder\":{}",
                    "\"mandant\":\"" + anderer + "\",\"felder\":{}"));
            merken(mandant, abgelehnt);
            assertThat(abgelehnt.statusCode()).as(abgelehnt.asString()).isEqualTo(422);
            assertThat(abgelehnt.jsonPath().getString("fehlercode")).isEqualTo("VORSCHLAG_UNGUELTIG");

            var angenommen = upload(token, pdf, json);
            merken(mandant, angenommen);
            assertThat(angenommen.statusCode()).as(angenommen.asString()).isEqualTo(202);
            assertThat(angenommen.jsonPath().getString("[0].status")).isEqualTo("NEU");
            assertThat(angenommen.jsonPath().getString("[0].vorschlag")).isEqualTo("ANGENOMMEN");
            UUID id = UUID.fromString(angenommen.jsonPath().getString("[0].id"));
            assertThat(anzahl(mandant, id)).isEqualTo(1);
            assertThat(anzahl(anderer, id)).isZero();
        }
    }

    private io.restassured.response.Response upload(String token, byte[] pdf, String json) {
        return given().auth().oauth2(token)
                .multiPart("dateien", "beleg.pdf", pdf, "application/pdf")
                .multiPart(new MultiPartSpecBuilder(json).controlName("vorschlag")
                        .mimeType("application/json").build())
                .when().post("/api/v1/dokumente");
    }

    private void merken(String mandant, io.restassured.response.Response antwort) {
        if (antwort.statusCode() == 202 && "NEU".equals(antwort.jsonPath().getString("[0].status"))) {
            dokumente.computeIfAbsent(mandant, m -> new ArrayList<>())
                    .add(UUID.fromString(antwort.jsonPath().getString("[0].id")));
        }
    }

    private long anzahl(String mandant, UUID id) throws Exception {
        String schema = new MandantCode(mandant).schema();
        try (var verbindung = datenbank.get().getConnection();
             var abfrage = verbindung.prepareStatement("select count(*) from " + schema + ".dokument where id = ?")) {
            abfrage.setObject(1, id);
            try (var ergebnis = abfrage.executeQuery()) {
                ergebnis.next();
                return ergebnis.getLong(1);
            }
        }
    }

    @After("@kbisolation-vorschlag")
    public void aufraeumen() {
        assertAll(dokumente.entrySet().stream().map(eintrag -> () -> {
            List<UUID> ids = eintrag.getValue();
            try (var verbindung = datenbank.get().getConnection();
                 var loeschen = verbindung.prepareStatement(
                         "delete from public.auftrag where nutzlast->>'dokumentId' = any (?)")) {
                loeschen.setArray(1, verbindung.createArrayOf("text", ids.stream().map(UUID::toString).toArray()));
                loeschen.executeUpdate();
            }
            Testdokumente.loeschen(datenbank.get(), eintrag.getKey(), ids);
            TestAblage.loeschen(eintrag.getKey(), "eingang/",
                    pfad -> ids.stream().anyMatch(id -> pfad.contains("/" + id + "/")));
        }));
    }
}
