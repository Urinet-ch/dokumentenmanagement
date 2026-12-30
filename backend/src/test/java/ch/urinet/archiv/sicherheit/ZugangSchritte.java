package ch.urinet.archiv.sicherheit;

import ch.urinet.archiv.ablage.TestAblage;
import ch.urinet.archiv.gemeinsam.Testanmeldung;
import ch.urinet.archiv.mandant.application.MandantBucket;
import ch.urinet.archiv.mandant.application.MandantDatenbank;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.protokoll.domain.ProtokollAktion;
import ch.urinet.archiv.sicherheit.adapter.in.start.ZugangStartTesthilfe;
import ch.urinet.archiv.sicherheit.application.ZugangZustandCache;
import io.agroal.api.AgroalDataSource;
import io.quarkus.arc.InjectableInstance;
import io.micrometer.core.instrument.MeterRegistry;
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

    @Inject
    MeterRegistry kennzahlen;

    private Response antwort;
    private long zugangAenderungenVorher;
    private long verweigerungenVorher;
    private double sperrzaehlerVorher;
    private ZugangStartTesthilfe.Ergebnis notausErgebnis;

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
        zugangAenderungenVorher = protokollAnzahl(ProtokollAktion.ZUGANG_GEAENDERT);
        verweigerungenVorher = protokollAnzahl(ProtokollAktion.VERWEIGERT);
        sperrzaehlerVorher = kennzahlen.find("archiv.zugang.verweigert").tag("grund", "NUR_TAILNET")
                .counter().count();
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

    @Wenn("«{word}» schaltet den Zugang ohne Passkey aus")
    public void ohnePasskeyAusschalten(String benutzer) {
        aendern(benutzer, false, true, false, true);
    }

    @Wenn("«{word}» ändert die Webseiten-Ausnahme ohne Passkey")
    public void webseitenAusnahmeOhnePasskeyAendern(String benutzer) {
        aendern(benutzer, false, false, false, false);
    }

    @Wenn("«{word}» den Zugang mit Passkey über Tailnet ohne Bestätigung einschaltet")
    public void ohneBestaetigungEinschalten(String benutzer) {
        Response stand = anfrage(benutzer, true).get(ZUGANG);
        assertThat(stand.statusCode()).isEqualTo(200);
        antwort = anfrageMitPasskey(benutzer, true)
                .header("If-Match", stand.getHeader("ETag"))
                .contentType("application/json")
                .body(Map.of("nurTailnet", true, "ausnahmeWebseiten", true, "bestaetigt", false))
                .put(ZUGANG);
    }

    @Wenn("«{word}» den Zugang mit Passkey über Tailnet einschaltet")
    public void mitPasskeyEinschalten(String benutzer) {
        aendern(benutzer, true, true, true, true);
    }

    @Wenn("«{word}» den Zugang mit Passkey über Tailnet ausschaltet")
    public void mitPasskeyAusschalten(String benutzer) {
        aendern(benutzer, true, true, false, true);
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(200);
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

    @Wenn("der Deploy-Notaus beim Start eingeschaltet ist")
    public void deployNotausStart() {
        notausErgebnis = ZugangStartTesthilfe.notausStarten(2);
    }

    @Wenn("die Länder-Sperre beim Start ausgeschaltet ist")
    public void landsperreAusStart() {
        notausErgebnis = ZugangStartTesthilfe.landsperreStarten(2, "aus");
    }

    @Dann("ist jeder Start zur Länder-Sperre protokolliert und der Alarm gedrosselt")
    public void landsperreProtokolliertUndAlarmiert() {
        assertThat(notausErgebnis.protokoll().eintraege()).hasSize(2)
                .allSatisfy(eintrag -> {
                    assertThat(eintrag.eintrag().aktion()).isEqualTo(ProtokollAktion.ZUGANG_NOTFALL);
                    assertThat(eintrag.eintrag().details().grund()).isEqualTo("ARCHIV_LANDSPERRE");
                });
        assertThat(notausErgebnis.alarme()).singleElement()
                .satisfies(alarm -> assertThat(alarm.status()).isEqualTo("ZUGANG_NOTFALL"));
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

    @Dann("ist die Zugangseinstellung mit altem und neuem Zustand protokolliert")
    public void zugangsaenderungProtokolliert() throws SQLException {
        assertThat(protokollAnzahl(ProtokollAktion.ZUGANG_GEAENDERT)).isEqualTo(zugangAenderungenVorher + 1);
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(
                     "select benutzer, rolle, ip::text, details::text from " + new MandantCode("urinet").schema()
                             + ".zugriff_protokoll where aktion = ? order by zeit desc limit 1")) {
            abfrage.setString(1, ProtokollAktion.ZUGANG_GEAENDERT.name());
            try (var zeile = abfrage.executeQuery()) {
                assertThat(zeile.next()).isTrue();
                assertThat(zeile.getString("benutzer")).isNotBlank();
                assertThat(zeile.getString("rolle")).isEqualTo("INHABER");
                assertThat(zeile.getString("ip")).isNull();
                assertThat(zeile.getString("details"))
                        .contains("NUR_TAILNET=false->true", "AUSNAHME_WEBSEITEN=true->true");
            }
        }
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement version = verbindung.prepareStatement(
                     "select version from public.zugang_einstellung where id = 1");
             var zeile = version.executeQuery()) {
            assertThat(zeile.next()).isTrue();
            String schluessel = "zugang:version-" + zeile.getInt(1) + ":ZUGANG_GEAENDERT";
            try (PreparedStatement alarm = verbindung.prepareStatement(
                    "select count(*) from " + new MandantCode("urinet").schema()
                            + ".alarm where schluessel = ? and erledigt is null")) {
                alarm.setString(1, schluessel);
                try (var alarmZeile = alarm.executeQuery()) {
                    assertThat(alarmZeile.next()).isTrue();
                    assertThat(alarmZeile.getLong(1)).isEqualTo(1);
                }
            }
        }
    }

    @Dann("ist die gesperrte Anfrage gezählt, aber nicht protokolliert")
    public void sperreNurAlsKennzahlErfasst() throws SQLException {
        double zaehler = kennzahlen.find("archiv.zugang.verweigert").tag("grund", "NUR_TAILNET")
                .counter().count();
        assertThat(zaehler).isEqualTo(sperrzaehlerVorher + 1);
        assertThat(protokollAnzahl(ProtokollAktion.VERWEIGERT)).isEqualTo(verweigerungenVorher);
    }

    @Dann("ist der Zugang geöffnet, jeder Start protokolliert und alarmiert")
    public void notausStartProtokolliertUndAlarmiert() {
        assertThat(notausErgebnis.cache().notausAktiv()).isTrue();
        assertThat(notausErgebnis.cache().nurTailnet()).isFalse();
        assertThat(notausErgebnis.protokoll().eintraege()).hasSize(2)
                .allSatisfy(eintrag -> assertThat(eintrag.eintrag().aktion())
                        .isEqualTo(ProtokollAktion.ZUGANG_NOTFALL));
        assertThat(notausErgebnis.alarme()).extracting(alarm -> alarm.status())
                .containsExactly("ZUGANG_NOTFALL");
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

    private long protokollAnzahl(ProtokollAktion aktion) throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(
                     "select count(*) from " + new MandantCode("urinet").schema()
                             + ".zugriff_protokoll where aktion = ?")) {
            abfrage.setString(1, aktion.name());
            try (var zeile = abfrage.executeQuery()) {
                assertThat(zeile.next()).isTrue();
                return zeile.getLong(1);
            }
        }
    }
}
