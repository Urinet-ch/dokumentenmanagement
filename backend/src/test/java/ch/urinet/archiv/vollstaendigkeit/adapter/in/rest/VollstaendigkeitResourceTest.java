package ch.urinet.archiv.vollstaendigkeit.adapter.in.rest;

import ch.urinet.archiv.gemeinsam.Testanmeldung;
import ch.urinet.archiv.ki.adapter.out.chat.KonfigurierteLuecken;
import ch.urinet.archiv.ki.application.chat.Lueckenbericht;
import ch.urinet.archiv.mandant.application.MandantProvisionierung;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherheit.domain.Sichtregel;
import ch.urinet.archiv.vollstaendigkeit.application.VollstaendigkeitBericht;
import ch.urinet.archiv.vollstaendigkeit.application.VollstaendigkeitBerichtDaten;
import ch.urinet.archiv.vollstaendigkeit.application.VollstaendigkeitBestand;
import ch.urinet.archiv.vollstaendigkeit.adapter.out.crypto.HmacVollstaendigkeitIdentitaet;
import io.agroal.api.AgroalDataSource;
import io.quarkus.arc.ClientProxy;
import io.quarkus.test.junit.QuarkusMock;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.util.List;
import java.util.UUID;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.equalTo;

@QuarkusTest
class VollstaendigkeitResourceTest {

    private record ApiFehler(String type, String title, String detail, String fehlercode) { }

    @Inject MandantProvisionierung provisionierung;
    @Inject AgroalDataSource datenbank;
    @Inject VollstaendigkeitBericht bericht;
    @Inject KonfigurierteLuecken luecken;

    @Test
    void kennungenBleibenImMandantenStabilUndSindZwischenMandantenVerschieden() throws Exception {
        mandantenAnlegen();
        KonfigurierteLuecken original = ClientProxy.unwrap(luecken);
        var kategorie = new Lueckenbericht.Kategorie(Lueckenbericht.Regel.ERWARTET, "TEST", "MONAT",
                null, 0, null, 1, List.of(new Lueckenbericht.Reihe(null, null, null, 0, 1, List.of("2003-02"))));
        var quelle = new Lueckenbericht.BerichtIntern(2003,
                List.of(new Lueckenbericht.KategorieIntern(kategorie, "synthetische_regel",
                        List.of("synthetische gruppe"))), 0);
        QuarkusMock.installMockForType(new KonfigurierteLuecken(null, null, null) {
            @Override
            public Bericht erstellen(MandantCode mandant, int jahr, Sichtregel sicht) {
                return quelle.extern();
            }

            @Override
            public BerichtIntern erstellenIntern(MandantCode mandant, int jahr, Sichtregel sicht) {
                return quelle;
            }
        }, KonfigurierteLuecken.class);
        try {
            var urinet = kennungen(Testanmeldung.token("inhaber-urinet"));
            var urinetErneut = kennungen(Testanmeldung.token("inhaber-urinet"));
            var vhf = kennungen(Testanmeldung.token("inhaber-vhf-gsk"));

            assertThat(urinet).isEqualTo(urinetErneut);
            assertThat(urinet.gruppe()).isNotEqualTo(vhf.gruppe());
            assertThat(urinet.luecke()).isNotEqualTo(vhf.luecke());
            assertThat(geheimnis("m_urinet")).hasSize(32).isNotEqualTo(geheimnis("m_vhf_gsk"));
        } finally {
            QuarkusMock.installMockForType(original, KonfigurierteLuecken.class);
        }
    }

    @Test
    void rechtePersistenzUndProtokollierung() throws Exception {
        for (String code : List.of("urinet", "vhf-gsk")) {
            try (Connection c = datenbank.getConnection();
                 PreparedStatement s = c.prepareStatement("select 1 from public.mandant where code = ?")) {
                s.setString(1, code);
                try (var zeilen = s.executeQuery()) {
                    if (!zeilen.next()) {
                        provisionierung.anlegen(code, null, null);
                    }
                }
            }
        }
        String teil = UUID.randomUUID().toString().replace("-", "");
        String schluessel = teil + teil;
        VollstaendigkeitBericht original = ClientProxy.unwrap(bericht);
        QuarkusMock.installMockForType(new VollstaendigkeitBericht(null, null, null, null,
                new HmacVollstaendigkeitIdentitaet()) {
            @Override
            public VollstaendigkeitBerichtDaten erstellen(MandantCode mandant, int jahr, Sichtregel sicht) {
                return new VollstaendigkeitBerichtDaten(jahr, new VollstaendigkeitBestand.Stand(0, 0, true, 0),
                        false, false, List.of(new VollstaendigkeitBerichtDaten.Kategorie("testregel", "TEST",
                        List.of(new VollstaendigkeitBerichtDaten.Luecke(schluessel, null, "01", null)))));
            }
        }, VollstaendigkeitBericht.class);
        String pfad = "/api/v1/vollstaendigkeit/testregel/2003/luecken/" + schluessel;
        try {
            String inhaber = Testanmeldung.token("inhaber-urinet");
            String treuhaender = Testanmeldung.token("treuhaender-urinet");
            String mitarbeiter = Testanmeldung.token("mitarbeiter-urinet");
            String geschaeftsstelle = Testanmeldung.token("geschaeftsstelle-vhf-gsk");
            String inhaberVhf = Testanmeldung.token("inhaber-vhf-gsk");
            long verweigertUrinet = verweigerungen("m_urinet");
            long verweigertVhf = verweigerungen("m_vhf_gsk");
            given().auth().oauth2(inhaber).queryParam("geschaeftsjahr", 2003)
                    .get("/api/v1/vollstaendigkeit").then().statusCode(200)
                    .body("kategorien[0].luecken[0].schluessel", equalTo(schluessel));
            given().auth().oauth2(treuhaender).queryParam("geschaeftsjahr", 2003)
                    .get("/api/v1/vollstaendigkeit").then().statusCode(200);
            given().auth().oauth2(geschaeftsstelle).queryParam("geschaeftsjahr", 2003)
                    .get("/api/v1/vollstaendigkeit").then().statusCode(200);
            given().auth().oauth2(mitarbeiter).queryParam("geschaeftsjahr", 2003)
                    .get("/api/v1/vollstaendigkeit").then().statusCode(403);
            given().auth().oauth2(treuhaender).contentType(ContentType.JSON)
                    .body("{\"text\":\"Synthetischer Grund\"}").put(pfad).then().statusCode(403);
            given().auth().oauth2(mitarbeiter).contentType(ContentType.JSON)
                    .body("{\"text\":\"Synthetischer Grund\"}").put(pfad).then().statusCode(403);
            given().auth().oauth2(inhaber).contentType(ContentType.JSON)
                    .body("{\"text\":\"Synthetischer Grund\"}").put(pfad).then().statusCode(204);
            given().auth().oauth2(inhaber).contentType(ContentType.JSON)
                    .body("{\"text\":\"Synthetischer Grund\"}").put(pfad).then().statusCode(409);
            String unbekannterSchluessel = UUID.randomUUID().toString().replace("-", "")
                    + UUID.randomUUID().toString().replace("-", "");
            String unbekannterPfad = "/api/v1/vollstaendigkeit/testregel/2003/luecken/" + unbekannterSchluessel;
            Response fremdeBegruendung = given().auth().oauth2(inhaberVhf).delete(pfad);
            Response unbekannteBegruendung = given().auth().oauth2(inhaberVhf).delete(unbekannterPfad);
            assertThat(fremdeBegruendung.statusCode()).isEqualTo(404);
            assertThat(unbekannteBegruendung.statusCode()).isEqualTo(404);
            assertThat(apiFehler(fremdeBegruendung)).isEqualTo(apiFehler(unbekannteBegruendung));
            assertThat(fremdeBegruendung.asString()).doesNotContain(schluessel);
            given().auth().oauth2(inhaberVhf).contentType(ContentType.JSON)
                    .body("{\"text\":\"Anderer synthetischer Grund\"}").put(pfad).then().statusCode(204);
            given().auth().oauth2(inhaberVhf).delete(pfad).then().statusCode(204);
            given().auth().oauth2(inhaber).contentType(ContentType.JSON)
                    .body("{\"text\":\"Synthetischer Grund\"}").put(pfad).then().statusCode(409);
            try (Connection c = datenbank.getConnection();
                 PreparedStatement s = c.prepareStatement("select count(*) from m_vhf_gsk.luecke_begruendung "
                         + "where schluessel = ? and zurueckgezogen is null")) {
                s.setString(1, schluessel);
                try (var zeilen = s.executeQuery()) {
                    assertThat(zeilen.next()).isTrue();
                    assertThat(zeilen.getInt(1)).isZero();
                }
            }
            given().auth().oauth2(geschaeftsstelle).contentType(ContentType.JSON)
                    .body("{\"text\":\"Anderer synthetischer Grund\"}").put(pfad).then().statusCode(403);
            given().auth().oauth2(treuhaender).delete(pfad).then().statusCode(403);
            given().auth().oauth2(mitarbeiter).delete(pfad).then().statusCode(403);
            given().auth().oauth2(geschaeftsstelle).delete(pfad).then().statusCode(403);
            assertThat(verweigerungen("m_urinet")).isEqualTo(verweigertUrinet + 4);
            assertThat(verweigerungen("m_vhf_gsk")).isEqualTo(verweigertVhf + 2);
            given().auth().oauth2(inhaber).delete(pfad).then().statusCode(204);
            given().auth().oauth2(inhaber).delete(pfad).then().statusCode(404);
            try (Connection c = datenbank.getConnection();
                 PreparedStatement s = c.prepareStatement("select details::text from m_urinet.zugriff_protokoll "
                         + "where aktion = 'AENDERN' and details->>'sha256' = ?")) {
                s.setString(1, schluessel);
                try (var zeilen = s.executeQuery()) {
                    int anzahl = 0;
                    while (zeilen.next()) {
                        assertThat(zeilen.getString(1)).doesNotContain("Synthetischer Grund");
                        anzahl++;
                    }
                    assertThat(anzahl).isEqualTo(2);
                }
            }
        } finally {
            QuarkusMock.installMockForType(original, VollstaendigkeitBericht.class);
            try (Connection c = datenbank.getConnection()) {
                for (String schema : List.of("m_urinet", "m_vhf_gsk")) {
                    try (PreparedStatement s = c.prepareStatement(
                            "delete from " + schema + ".luecke_begruendung where schluessel = ?")) {
                        s.setString(1, schluessel);
                        s.executeUpdate();
                    }
                }
            }
        }
    }

    private long verweigerungen(String schema) throws Exception {
        try (Connection c = datenbank.getConnection();
             PreparedStatement s = c.prepareStatement("select count(*) from " + schema + ".zugriff_protokoll "
                     + "where aktion = 'VERWEIGERT' and details->>'grund' = 'A29' "
                     + "and details->>'fehlercode' = 'NICHT_ERLAUBT'");
             var zeilen = s.executeQuery()) {
            assertThat(zeilen.next()).isTrue();
            return zeilen.getLong(1);
        }
    }

    private ApiFehler apiFehler(Response antwort) {
        return new ApiFehler(antwort.jsonPath().getString("type"), antwort.jsonPath().getString("title"),
                antwort.jsonPath().getString("detail"), antwort.jsonPath().getString("fehlercode"));
    }

    private Kennungen kennungen(String token) {
        var antwort = given().auth().oauth2(token).queryParam("geschaeftsjahr", 2003)
                .get("/api/v1/vollstaendigkeit").then().statusCode(200).extract().jsonPath();
        return new Kennungen(antwort.getString("kategorien[0].luecken[0].gruppe"),
                antwort.getString("kategorien[0].luecken[0].schluessel"));
    }

    private byte[] geheimnis(String schema) throws Exception {
        try (Connection c = datenbank.getConnection();
             PreparedStatement s = c.prepareStatement("select geheimnis from " + schema
                     + ".vollstaendigkeit_identitaet_schluessel where id = 1");
             var zeilen = s.executeQuery()) {
            assertThat(zeilen.next()).isTrue();
            return zeilen.getBytes(1);
        }
    }

    private void mandantenAnlegen() throws Exception {
        for (String code : List.of("urinet", "vhf-gsk")) {
            try (Connection c = datenbank.getConnection();
                 PreparedStatement s = c.prepareStatement("select 1 from public.mandant where code = ?")) {
                s.setString(1, code);
                try (var zeilen = s.executeQuery()) {
                    if (!zeilen.next()) {
                        provisionierung.anlegen(code, null, null);
                    }
                }
            }
        }
    }

    private record Kennungen(String gruppe, String luecke) {
    }
}
