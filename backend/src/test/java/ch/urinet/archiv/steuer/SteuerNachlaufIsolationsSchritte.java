package ch.urinet.archiv.steuer;

import ch.urinet.archiv.dokument.Testdokumente;
import ch.urinet.archiv.gemeinsam.Testanmeldung;
import ch.urinet.archiv.mandant.application.MandantProvisionierung;
import io.agroal.api.AgroalDataSource;
import io.cucumber.java.After;
import io.cucumber.java.de.Angenommen;
import io.cucumber.java.de.Dann;
import io.cucumber.java.de.Wenn;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

public class SteuerNachlaufIsolationsSchritte {

    @Inject
    Instance<AgroalDataSource> datenbank;

    @Inject
    MandantProvisionierung provisionierung;

    private UUID urinet;
    private UUID vhf;
    private final List<Integer> status = new ArrayList<>();

    @Angenommen("beide Mandanten besitzen je ein archiviertes Testdokument")
    public void archivierteDokumente() throws Exception {
        for (String code : List.of("urinet", "vhf-gsk")) {
            try (Connection verbindung = datenbank.get().getConnection();
                 PreparedStatement abfrage = verbindung.prepareStatement(
                         "select 1 from public.mandant where code = ? and aktiv")) {
                abfrage.setString(1, code);
                try (ResultSet ergebnis = abfrage.executeQuery()) {
                    if (!ergebnis.next()) {
                        provisionierung.anlegen(code, null, null);
                    }
                }
            }
        }
        urinet = Testdokumente.anlegen(datenbank.get(),
                new Testdokumente.Angaben("urinet", null, "NORMAL", true, "test", null, "ARCHIVIERT"));
        vhf = Testdokumente.anlegen(datenbank.get(),
                new Testdokumente.Angaben("vhf-gsk", null, "NORMAL", true, "test", null, "ARCHIVIERT"));
    }

    @Wenn("beide Inhaber das fremde Dokument für einen Steuer-Nachlauf auswählen")
    public void fremdeAuswahl() {
        for (var fall : List.of(new Fall("inhaber-urinet", urinet, vhf),
                new Fall("inhaber-vhf-gsk", vhf, urinet))) {
            String token = Testanmeldung.token(fall.benutzer());
            given().auth().oauth2(token).get("/api/v1/dokumente/" + fall.eigen())
                    .then().statusCode(200);
            status.add(given().auth().oauth2(token).contentType("application/json")
                    .body(Map.of("dokumente", List.of(fall.fremd())))
                    .post("/api/v1/steuer-nachlaeufe").statusCode());
            status.add(given().auth().oauth2(token).contentType("application/json")
                    .body(Map.of("dokumente", List.of(fall.eigen(), fall.fremd())))
                    .post("/api/v1/steuer-nachlaeufe").statusCode());
        }
    }

    @Dann("wird jede fremde Auswahl als nicht gefunden abgewiesen")
    public void fremdeAuswahlAbgewiesen() {
        assertThat(status).containsExactly(404, 404, 404, 404);
    }

    @After("@steuer-nachlauf-isolation")
    public void aufraeumen() throws Exception {
        if (urinet != null) {
            Testdokumente.loeschen(datenbank.get(), "urinet", List.of(urinet));
        }
        if (vhf != null) {
            Testdokumente.loeschen(datenbank.get(), "vhf-gsk", List.of(vhf));
        }
        status.clear();
    }

    private record Fall(String benutzer, UUID eigen, UUID fremd) {
    }
}
