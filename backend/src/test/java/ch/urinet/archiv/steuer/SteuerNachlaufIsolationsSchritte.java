package ch.urinet.archiv.steuer;

import ch.urinet.archiv.dokument.Testdokumente;
import ch.urinet.archiv.gemeinsam.Testanmeldung;
import ch.urinet.archiv.mandant.application.MandantKontext;
import ch.urinet.archiv.mandant.application.MandantProvisionierung;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.verarbeitung.application.AuftragService;
import ch.urinet.archiv.verarbeitung.application.SteuerKiNachlaufHandler;
import ch.urinet.archiv.verarbeitung.domain.Nutzlast;
import io.agroal.api.AgroalDataSource;
import io.cucumber.java.After;
import io.cucumber.java.de.Angenommen;
import io.cucumber.java.de.Dann;
import io.cucumber.java.de.Wenn;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import org.junit.jupiter.api.function.Executable;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertAll;

public class SteuerNachlaufIsolationsSchritte {

    @Inject
    Instance<AgroalDataSource> datenbank;

    @Inject
    MandantProvisionierung provisionierung;

    @Inject
    MandantKontext kontext;

    @Inject
    AuftragService auftragService;

    private UUID urinet;
    private UUID vhf;
    private final List<Integer> status = new ArrayList<>();
    private final Map<String, Long> nachlaufIds = new java.util.HashMap<>();
    private final List<Long> auftraege = new ArrayList<>();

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
        for (var fall : List.of(new Fall("inhaber-urinet", "urinet", urinet, vhf),
                new Fall("inhaber-vhf-gsk", "vhf-gsk", vhf, urinet))) {
            String token = Testanmeldung.token(fall.benutzer());
            given().auth().oauth2(token).get("/api/v1/dokumente/" + fall.eigen())
                    .then().statusCode(200);
            status.add(given().auth().oauth2(token).contentType("application/json")
                    .body(Map.of("dokumente", List.of(fall.fremd())))
                    .post("/api/v1/steuer-nachlaeufe").statusCode());
            var eigeneAntwort = given().auth().oauth2(token).contentType("application/json")
                    .body(Map.of("dokumente", List.of(fall.eigen(), fall.fremd())))
                    .post("/api/v1/steuer-nachlaeufe");
            status.add(eigeneAntwort.statusCode());
            if (eigeneAntwort.statusCode() == 202) {
                auftraege.add(eigeneAntwort.jsonPath().getLong("auftraege[0]"));
            }
        }
    }

    @Dann("wird jede fremde Auswahl als nicht gefunden abgewiesen")
    public void fremdeAuswahlAbgewiesen() {
        assertThat(status).containsExactly(404, 404, 404, 404);
    }

    @Wenn("beide Inhaber je einen eigenen Steuer-Nachlauf haben")
    public void eigeneNachlaeufeStarten() {
        for (var fall : List.of(new Fall("inhaber-urinet", "urinet", urinet, vhf),
                new Fall("inhaber-vhf-gsk", "vhf-gsk", vhf, urinet))) {
            long auftragId = CompletableFuture.supplyAsync(() ->
                    kontext.mit(new MandantCode(fall.mandant()), () -> auftragService.einreihen(
                            SteuerKiNachlaufHandler.TYP, new Nutzlast(Map.of("dokument1", fall.eigen()))))).join();
            nachlaufIds.put(fall.benutzer(), auftragId);
            auftraege.add(auftragId);
        }
    }

    @Dann("sehen beide Inhaber nur ihren eigenen Nachlaufstatus")
    public void eigenerNachlaufstatus() {
        for (var fall : List.of(new Fall("inhaber-urinet", "urinet", urinet, vhf),
                new Fall("inhaber-vhf-gsk", "vhf-gsk", vhf, urinet))) {
            String token = Testanmeldung.token(fall.benutzer());
            long eigenerAuftrag = nachlaufIds.get(fall.benutzer());
            given().auth().oauth2(token).get("/api/v1/steuer-nachlaeufe/" + eigenerAuftrag)
                    .then().statusCode(200).body("auftragId",
                            org.hamcrest.Matchers.equalTo(Math.toIntExact(eigenerAuftrag)))
                    .body("gesamt", org.hamcrest.Matchers.equalTo(1));
            Long fremderAuftrag = nachlaufIds.entrySet().stream()
                    .filter(eintrag -> !eintrag.getKey().equals(fall.benutzer()))
                    .map(Map.Entry::getValue).findFirst().orElseThrow();
            given().auth().oauth2(token).get("/api/v1/steuer-nachlaeufe/" + fremderAuftrag)
                    .then().statusCode(404);
        }
    }

    private static io.restassured.response.Response nachlauf(String token, List<UUID> ids) {
        return given().auth().oauth2(token).contentType("application/json")
                .body(Map.of("dokumente", ids)).post("/api/v1/steuer-nachlaeufe");
    }

    @After("@infra-steuer-nachlauf-isolation-testaufraeumen")
    public void aufraeumen() {
        assertAll("Steuernachlauf zurücksetzen",
                () -> assertAll("Aufträge entfernen", auftraege.stream().<Executable>map(auftrag -> () -> {
                    try (Connection verbindung = datenbank.get().getConnection();
                         PreparedStatement loeschen = verbindung.prepareStatement(
                                 "delete from public.auftrag where id = ?")) {
                        loeschen.setLong(1, auftrag);
                        loeschen.executeUpdate();
                    }
                })),
                () -> {
                    if (urinet != null) Testdokumente.loeschen(datenbank.get(), "urinet", List.of(urinet));
                },
                () -> {
                    if (vhf != null) Testdokumente.loeschen(datenbank.get(), "vhf-gsk", List.of(vhf));
                });
        status.clear();
        nachlaufIds.clear();
        auftraege.clear();
    }

    private record Fall(String benutzer, String mandant, UUID eigen, UUID fremd) {
    }
}
