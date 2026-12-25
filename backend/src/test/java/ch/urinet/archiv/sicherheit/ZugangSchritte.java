package ch.urinet.archiv.sicherheit;

import ch.urinet.archiv.ablage.TestAblage;
import ch.urinet.archiv.gemeinsam.Testanmeldung;
import ch.urinet.archiv.mandant.application.MandantBucket;
import ch.urinet.archiv.mandant.application.MandantDatenbank;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherheit.application.ZugangZustandCache;
import io.agroal.api.AgroalDataSource;
import io.quarkus.arc.InjectableInstance;
import io.cucumber.java.After;
import io.cucumber.java.Before;
import io.cucumber.java.de.Dann;
import io.cucumber.java.de.Wenn;
import io.restassured.response.Response;
import jakarta.inject.Inject;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

public class ZugangSchritte {

    private static final String ZUGANG = "/api/v1/verwaltung/zugang";

    @Inject
    InjectableInstance<AgroalDataSource> datenbank;

    @Inject
    ZugangZustandCache zustand;

    @Inject
    MandantDatenbank mandantDatenbank;

    @Inject
    MandantBucket mandantBucket;

    private Response antwort;

    @Before("@infra-zugang-testdaten")
    public void vorbereiten() throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement aktivieren = verbindung.prepareStatement(
                     "insert into public.mandant (code, name, schema_name, bucket, aktiv) "
                             + "values (?, ?, ?, ?, true) on conflict (code) do update set aktiv = true")) {
            aktivieren.setString(1, "urinet");
            aktivieren.setString(2, "UriNet Archiv");
            aktivieren.setString(3, new MandantCode("urinet").schema());
            aktivieren.setString(4, TestAblage.bucket("urinet"));
            assertThat(aktivieren.executeUpdate()).isEqualTo(1);
        }
        mandantBucket.einrichten(TestAblage.bucket("urinet"));
        mandantDatenbank.schemaAnlegen(new MandantCode("urinet").schema());
        ruecksetzen();
    }

    @After("@infra-zugang-testdaten")
    public void aufraeumen() throws SQLException {
        ruecksetzen();
    }

    @Wenn("«{word}» die Zugangseinstellung ändert")
    public void ohneRechtAendern(String benutzer) {
        antwort = given().auth().oauth2(Testanmeldung.token(benutzer)).header("If-Match", "\"0\"")
                .contentType("application/json")
                .body(Map.of("nurTailnet", true, "ausnahmeWebseiten", true, "bestaetigt", true))
                .put(ZUGANG);
    }

    @Wenn("«{word}» den Zugang ohne Passkey einschaltet")
    public void ohnePasskeyEinschalten(String benutzer) {
        aendern(benutzer, false, false, true, true);
    }

    @Wenn("«{word}» den Zugang mit Passkey über Tailnet einschaltet")
    public void mitPasskeyEinschalten(String benutzer) {
        aendern(benutzer, true, true, true, true);
    }

    @Wenn("«{word}» den Zugang mit Passkey ohne Tailnet einschaltet")
    public void ohneTailnetEinschalten(String benutzer) {
        aendern(benutzer, true, false, true, true);
    }

    @Wenn("«{word}» die Zugangseinstellung abfragt")
    public void zugangAbfragen(String benutzer) {
        antwort = anfrage(benutzer, false).get(ZUGANG);
    }

    @Wenn("«{word}» die API ohne Tailnet-Merkmal und mit Quelladressenkopf aufruft")
    public void apiOhneTailnet(String benutzer) {
        antwort = anfrage(benutzer, false).header("X-Real-Ip", "test-address").get("/api/v1/dokumentarten");
    }

    @Wenn("«{word}» die Web-App-Hülle ohne Tailnet-Merkmal aufruft")
    public void webAppOhneTailnet(String benutzer) {
        antwort = anfrage(benutzer, false).get("/");
    }

    @Wenn("«{word}» die API über das Tailnet-Merkmal aufruft")
    public void apiMitTailnet(String benutzer) {
        antwort = anfrage(benutzer, true).get("/api/v1/dokumentarten");
    }

    @Wenn("«{word}» die Webseiten-Schnittstelle ohne Tailnet aufruft")
    public void webseiteOhneTailnet(String benutzer) {
        antwort = anfrage(benutzer, false).get("/public/v1/chat");
    }

    @Wenn("«{word}» die Webseiten-Ausnahme über Tailnet aufhebt")
    public void webseitenAusnahmeAufheben(String benutzer) {
        Response stand = anfrage(benutzer, true).get(ZUGANG);
        assertThat(stand.statusCode()).isEqualTo(200);
        antwort = anfrageMitPasskey(benutzer, true)
                .header("If-Match", stand.getHeader("ETag"))
                .contentType("application/json")
                .body(Map.of("nurTailnet", true, "ausnahmeWebseiten", false, "bestaetigt", true))
                .put(ZUGANG);
        assertThat(antwort.statusCode()).isEqualTo(200);
        assertThat(antwort.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(antwort.getHeaders().getValues("Set-Cookie")).isEmpty();
    }

    @Wenn("der Liveness-Endpunkt ohne Tailnet aufgerufen wird")
    public void livenessOhneTailnet() {
        antwort = given().get("/q/health/live");
    }

    @Dann("ist die Zugangsantwort HTTP {int} mit Fehlercode «{word}»")
    public void zugangFehler(int status, String code) {
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(status);
        assertThat(antwort.<String>path("fehlercode")).isEqualTo(code);
    }

    @Dann("ist der Zugangszustand «nurTailnet» «{word}» und «ausnahmeWebseiten» «{word}»")
    public void zugangszustand(String nurTailnet, String ausnahmeWebseiten) {
        assertThat(antwort.statusCode()).isEqualTo(200);
        assertThat(antwort.<Boolean>path("nurTailnet")).isEqualTo(Boolean.valueOf(nurTailnet));
        assertThat(antwort.<Boolean>path("ausnahmeWebseiten")).isEqualTo(Boolean.valueOf(ausnahmeWebseiten));
        assertThat(antwort.getHeader("ETag")).isNotBlank();
        assertThat(antwort.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(antwort.getHeaders().getValues("Set-Cookie")).isEmpty();
    }

    @Dann("ist die neutrale Sperrantwort HTTP {int}")
    public void neutraleSperrantwort(int status) {
        assertThat(antwort.statusCode()).isEqualTo(status);
        assertThat(antwort.getHeader("Content-Type")).isEqualTo("text/plain");
        assertThat(antwort.getBody().asString()).isEqualTo("Forbidden");
        assertThat(antwort.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(antwort.getHeaders().getValues("Set-Cookie")).isEmpty();
    }

    @Dann("ist die Webseitenantwort nicht die neutrale Sperrantwort")
    public void webseitenantwortNichtGesperrt() {
        assertThat(antwort.getBody().asString()).isNotEqualTo("Forbidden");
    }

    @Dann("ist die API-Antwort HTTP {int}")
    public void apiAntwort(int status) {
        assertThat(antwort.statusCode()).isEqualTo(status);
    }

    @Dann("ist die Liveness-Antwort HTTP {int}")
    public void livenessAntwort(int status) {
        assertThat(antwort.statusCode()).isEqualTo(status);
    }

    private void aendern(String benutzer, boolean passkey, boolean tailnet, boolean nurTailnet,
                         boolean ausnahmeWebseiten) {
        Response stand = anfrage(benutzer, tailnet).get(ZUGANG);
        assertThat(stand.statusCode()).as(stand.asString()).isEqualTo(200);
        antwort = (passkey ? anfrageMitPasskey(benutzer, tailnet) : anfrage(benutzer, tailnet))
                .header("If-Match", stand.getHeader("ETag"))
                .contentType("application/json")
                .body(Map.of("nurTailnet", nurTailnet, "ausnahmeWebseiten", ausnahmeWebseiten, "bestaetigt", true))
                .put(ZUGANG);
        assertThat(antwort.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(antwort.getHeaders().getValues("Set-Cookie")).isEmpty();
    }

    private static io.restassured.specification.RequestSpecification anfrage(String benutzer, boolean tailnet) {
        var anfrage = given().auth().oauth2(Testanmeldung.token(benutzer));
        if (tailnet) {
            anfrage.header("X-Archiv-Zugangsweg", "tailnet");
        }
        return anfrage;
    }

    private static io.restassured.specification.RequestSpecification anfrageMitPasskey(String benutzer,
                                                                                         boolean tailnet) {
        var anfrage = given().auth().oauth2(Testanmeldung.passkeyToken(benutzer));
        if (tailnet) {
            anfrage.header("X-Archiv-Zugangsweg", "tailnet");
        }
        return anfrage;
    }

    private void ruecksetzen() throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement aendern = verbindung.prepareStatement(
                     "update public.zugang_einstellung set nur_tailnet = false, ausnahme_webseiten = true, "
                             + "version = version + 1, geaendert_von = null where id = 1")) {
            assertThat(aendern.executeUpdate()).isEqualTo(1);
        }
        zustand.abgleichen();
        assertThat(zustand.stand()).isPresent();
    }
}
