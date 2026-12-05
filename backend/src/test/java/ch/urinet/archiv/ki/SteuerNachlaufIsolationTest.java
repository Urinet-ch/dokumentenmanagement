package ch.urinet.archiv.ki;

import ch.urinet.archiv.dokument.Testdokumente;
import ch.urinet.archiv.gemeinsam.Testanmeldung;
import ch.urinet.archiv.ki.application.SteuerVorschlagAblage;
import ch.urinet.archiv.ki.application.SteuerNachlaufPort;
import ch.urinet.archiv.mandant.application.MandantKontext;
import ch.urinet.archiv.mandant.application.MandantProvisionierung;
import ch.urinet.archiv.mandant.application.MandantVerweigert;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.verarbeitung.application.Auftrag;
import ch.urinet.archiv.verarbeitung.application.SteuerKiNachlaufHandler;
import ch.urinet.archiv.verarbeitung.domain.AuftragFehler;
import ch.urinet.archiv.verarbeitung.domain.Nutzlast;
import io.agroal.api.AgroalDataSource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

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
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.not;

@QuarkusTest
@Tag("start-4")
@TestProfile(SteuerNachlaufIsolationTest.BudgetProfil.class)
class SteuerNachlaufIsolationTest {

    @Inject
    AgroalDataSource datenbank;

    @Inject
    MandantProvisionierung provisionierung;

    @Inject
    MandantKontext kontext;

    @Inject
    SteuerVorschlagAblage ablage;

    @Inject
    SteuerNachlaufPort steuerNachlauf;

    @Test
    void vorschlaegeUndNachlaufSindMandantengetrenntUndNurFuerBerechtigte() throws Exception {
        for (String code : List.of("urinet", "vhf-gsk")) {
            try (Connection verbindung = datenbank.getConnection();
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
        for (var fall : List.of(new MandantenFall("urinet", "vhf-gsk"),
                new MandantenFall("vhf-gsk", "urinet"))) {
            CompletableFuture.supplyAsync(() -> kontext.mit(new MandantCode(fall.eigen()),
                    () -> ablage.kategorien(new MandantCode(fall.eigen())))).join();
            assertThatThrownBy(() -> CompletableFuture.supplyAsync(() ->
                    kontext.mit(new MandantCode(fall.eigen()),
                            () -> ablage.kategorien(new MandantCode(fall.fremd())))).join())
                    .hasRootCauseInstanceOf(MandantVerweigert.class);
        }
        List<UUID> urinet = new ArrayList<>();
        List<UUID> vhf = new ArrayList<>();
        List<Long> auftraege = new ArrayList<>();
        try {
            String tokenA = Testanmeldung.token("inhaber-urinet");
            String tokenB = Testanmeldung.token("inhaber-vhf-gsk");
            UUID vorschlagA = dokument(urinet, "urinet", "EINGANGSKORB", Testanmeldung.sub("inhaber-urinet"));
            UUID vorschlagB = dokument(vhf, "vhf-gsk", "EINGANGSKORB", Testanmeldung.sub("inhaber-vhf-gsk"));
            vorschlagEintragen("m_urinet", vorschlagA, "KATEGORIE_A");
            vorschlagEintragen("m_vhf_gsk", vorschlagB, "KATEGORIE_B");

            for (var fall : List.of(new Fall(tokenA, vorschlagA, vorschlagB, "KATEGORIE_A"),
                    new Fall(tokenB, vorschlagB, vorschlagA, "KATEGORIE_B"))) {
                given().auth().oauth2(fall.token()).get("/api/v1/dokumente/" + fall.eigen())
                        .then().statusCode(200).body("vorschlag.steuerVorschlaege[0].kategorieCode",
                                equalTo(fall.kategorie()));
                given().auth().oauth2(fall.token()).get("/api/v1/dokumente/" + fall.fremd())
                        .then().statusCode(404);
                given().auth().oauth2(fall.token()).get("/api/v1/dokumente/" + UUID.randomUUID())
                        .then().statusCode(404);
            }
            UUID mitarbeiterVorschlag = dokument(urinet, "urinet", "EINGANGSKORB",
                    Testanmeldung.sub("mitarbeiter-urinet"));
            vorschlagEintragen("m_urinet", mitarbeiterVorschlag, "KATEGORIE_A");
            given().auth().oauth2(Testanmeldung.token("mitarbeiter-urinet"))
                    .get("/api/v1/dokumente/" + mitarbeiterVorschlag)
                    .then().statusCode(200).body("vorschlag", not(hasKey("steuerVorschlaege")));
            given().auth().oauth2(tokenA).get("/api/v1/dokumente/" + mitarbeiterVorschlag)
                    .then().statusCode(200).body("vorschlag.steuerVorschlaege[0].kategorieCode",
                            equalTo("KATEGORIE_A"));

            UUID archivA = dokument(urinet, "urinet", "ARCHIVIERT", "test");
            UUID archivB = dokument(vhf, "vhf-gsk", "ARCHIVIERT", "test");
            for (var fall : List.of(new Fall(tokenA, archivA, archivB, ""),
                    new Fall(tokenB, archivB, archivA, ""))) {
                nachlauf(fall.token(), List.of(fall.fremd())).then().statusCode(404);
                nachlauf(fall.token(), List.of(UUID.randomUUID())).then().statusCode(404);
                nachlauf(fall.token(), List.of(fall.eigen(), fall.fremd())).then().statusCode(404);
                long auftrag = nachlauf(fall.token(), List.of(fall.eigen()))
                        .then().statusCode(202).extract().jsonPath().getLong("auftraege[0]");
                auftraege.add(auftrag);
                try (Connection verbindung = datenbank.getConnection();
                     PreparedStatement abfrage = verbindung.prepareStatement(
                             "select nutzlast->>'dokument1', nutzlast->>'dokument2' from public.auftrag where id = ?")) {
                    abfrage.setLong(1, auftrag);
                    try (ResultSet ergebnis = abfrage.executeQuery()) {
                        assertThat(ergebnis.next()).isTrue();
                        assertThat(ergebnis.getString(1)).isEqualTo(fall.eigen().toString());
                        assertThat(ergebnis.getString(2)).isNull();
                    }
                }
                String code = fall.token().equals(tokenA) ? "urinet" : "vhf-gsk";
                auftragFuerFortschrittVorbereiten(auftrag);
                CompletableFuture.runAsync(() -> kontext.mit(new MandantCode(code),
                        () -> steuerNachlauf.fortschrittSichern(new Auftrag(auftrag, new MandantCode(code),
                                SteuerKiNachlaufHandler.TYP,
                                new Nutzlast(Map.of("dokument1", fall.eigen())), 1), 1))).join();
                budgetErschoepftMarkieren(auftrag);
                given().auth().oauth2(fall.token()).get("/api/v1/steuer-nachlaeufe/" + auftrag)
                        .then().statusCode(200).body("status", equalTo("BUDGET_ERSCHOEPFT"))
                        .body("abgeschlossen", equalTo(1)).body("gesamt", equalTo(1))
                        .body("fortsetzbar", equalTo(true));
                String fremdesToken = fall.token().equals(tokenA) ? tokenB : tokenA;
                given().auth().oauth2(fremdesToken).get("/api/v1/steuer-nachlaeufe/" + auftrag)
                        .then().statusCode(404);
                given().auth().oauth2(fall.token()).post("/api/v1/steuer-nachlaeufe/" + auftrag + "/fortsetzen")
                        .then().statusCode(202);
                given().auth().oauth2(fall.token()).get("/api/v1/steuer-nachlaeufe/" + auftrag)
                        .then().statusCode(200).body("status", equalTo("OFFEN"))
                        .body("abgeschlossen", equalTo(1)).body("gesamt", equalTo(1))
                        .body("fortsetzbar", equalTo(false));
            }
            nachlauf(Testanmeldung.token("mitarbeiter-urinet"), List.of(archivA)).then().statusCode(403);
            nachlauf(Testanmeldung.token("treuhaender-urinet"), List.of(archivA)).then().statusCode(403);
        } finally {
            for (long id : auftraege) {
                try (Connection verbindung = datenbank.getConnection();
                     PreparedStatement loeschen = verbindung.prepareStatement("delete from public.auftrag where id = ?")) {
                    loeschen.setLong(1, id);
                    loeschen.executeUpdate();
                }
            }
            Testdokumente.loeschen(datenbank, "urinet", urinet);
            Testdokumente.loeschen(datenbank, "vhf-gsk", vhf);
        }
    }

    private UUID dokument(List<UUID> ids, String mandant, String status, String erfasser) throws Exception {
        UUID id = Testdokumente.anlegen(datenbank,
                new Testdokumente.Angaben(mandant, null, "NORMAL", "ARCHIVIERT".equals(status), erfasser, null, status));
        ids.add(id);
        return id;
    }

    private void vorschlagEintragen(String schema, UUID id, String kategorie) throws Exception {
        try (Connection verbindung = datenbank.getConnection();
             PreparedStatement update = verbindung.prepareStatement("update " + schema
                     + ".dokument set ki_vorschlag = jsonb_build_object('steuerVorschlaege', "
                     + "jsonb_build_array(jsonb_build_object('kategorieCode', ?))) where id = ?")) {
            update.setString(1, kategorie);
            update.setObject(2, id);
            update.executeUpdate();
        }
    }

    private void auftragFuerFortschrittVorbereiten(long id) throws Exception {
        try (Connection verbindung = datenbank.getConnection();
             PreparedStatement update = verbindung.prepareStatement("""
                     update public.auftrag
                     set status = 'LAEUFT', versuche = 1, fehler = null
                     where id = ?
                     """)) {
            update.setLong(1, id);
            assertThat(update.executeUpdate()).isEqualTo(1);
        }
    }

    private void budgetErschoepftMarkieren(long id) throws Exception {
        try (Connection verbindung = datenbank.getConnection();
             PreparedStatement update = verbindung.prepareStatement(
                     "update public.auftrag set status = 'FEHLER', fehler = ? where id = ?")) {
            update.setString(1, AuftragFehler.neu("budget_erschoepft").text());
            update.setLong(2, id);
            assertThat(update.executeUpdate()).isEqualTo(1);
        }
    }

    private static io.restassured.response.Response nachlauf(String token, List<UUID> ids) {
        return given().auth().oauth2(token).contentType("application/json")
                .body(Map.of("dokumente", ids)).post("/api/v1/steuer-nachlaeufe");
    }

    private record Fall(String token, UUID eigen, UUID fremd, String kategorie) { }

    private record MandantenFall(String eigen, String fremd) { }

    public static class BudgetProfil implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of("archiv.steuer.nachlauf.monatsbudget-tokens", "100000",
                    "archiv.rolle", "api");
        }
    }
}
