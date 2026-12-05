package ch.urinet.archiv.steuerunterlagen;

import ch.urinet.archiv.gemeinsam.Testanmeldung;
import ch.urinet.archiv.mandant.domain.MandantCode;
import io.agroal.api.AgroalDataSource;
import io.cucumber.java.After;
import io.cucumber.java.de.Angenommen;
import io.cucumber.java.de.Dann;
import io.cucumber.java.de.Wenn;
import io.restassured.response.Response;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

/** REST- und Mandantentrennungs-Gegenproben für Jahresfreigaben mit synthetischen Identitäten. */
public class SteuerJahresfreigabeSchritte {

    private static final String PFAD = "/api/v1/steuer/jahresfreigaben";

    @Inject
    Instance<AgroalDataSource> datenbank;

    private String treuhaenderId;
    private Response antwort;
    private boolean freigabeAngelegt;
    private long protokollStand;
    private record Testfreigabe(String inhaber, int jahr, String treuhaenderId) {
    }

    private final List<Testfreigabe> aktiveTestfreigaben = new ArrayList<>();

    @Angenommen("eine synthetische Jahresfreigabe für das Jahr {int}")
    public void synthetischeFreigabe(int jahr) throws SQLException {
        assertThat(jahr).isBetween(1, 9999);
        treuhaenderId = "synthetisch-" + UUID.randomUUID();
        freigabeAngelegt = false;
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(
                     "select coalesce(max(id), 0) from m_urinet.zugriff_protokoll");
             ResultSet zeile = abfrage.executeQuery()) {
            assertThat(zeile.next()).isTrue();
            protokollStand = zeile.getLong(1);
        }
    }

    @Wenn("«{word}» das Jahr {int} für den synthetischen Treuhänder freigibt")
    public void freigeben(String benutzer, int jahr) {
        antwort = given().auth().oauth2(Testanmeldung.token(benutzer))
                .contentType("application/json")
                .body("{\"jahr\":" + jahr + ",\"treuhaenderId\":\"" + treuhaenderId + "\"}")
                .post(PFAD);
        if (antwort.statusCode() == 204) {
            freigabeAngelegt = true;
        }
    }

    @Wenn("«{word}» die Jahresfreigabe für das Jahr {int} widerruft")
    public void widerrufen(String benutzer, int jahr) {
        antwort = given().auth().oauth2(Testanmeldung.token(benutzer))
                .post(PFAD + "/" + jahr + "/" + treuhaenderId + "/widerrufen");
        if (antwort.statusCode() == 204) {
            freigabeAngelegt = false;
        }
    }

    @Wenn("«{word}» gibt das Jahr {int} für «{word}» frei")
    public void treuhaenderFreigeben(String inhaber, int jahr, String treuhaender) {
        String id = Testanmeldung.sub(treuhaender);
        antwort = given().auth().oauth2(Testanmeldung.token(inhaber))
                .contentType("application/json")
                .body("{\"jahr\":" + jahr + ",\"treuhaenderId\":\"" + id + "\"}")
                .post(PFAD);
        if (antwort.statusCode() == 204) {
            aktiveTestfreigaben.add(new Testfreigabe(inhaber, jahr, id));
        }
    }

    @Wenn("«{word}» das Jahr {int} für «{word}» freigibt")
    public void treuhaenderFreigebenNatuerlicheWortstellung(String inhaber, int jahr, String treuhaender) {
        treuhaenderFreigeben(inhaber, jahr, treuhaender);
    }

    @Wenn("«{word}» widerruft das Jahr {int} für «{word}»")
    public void treuhaenderWiderrufen(String inhaber, int jahr, String treuhaender) {
        String id = Testanmeldung.sub(treuhaender);
        antwort = given().auth().oauth2(Testanmeldung.token(inhaber))
                .post(PFAD + "/" + jahr + "/" + id + "/widerrufen");
        if (antwort.statusCode() == 204) {
            aktiveTestfreigaben.removeIf(f -> f.inhaber().equals(inhaber) && f.jahr() == jahr
                    && f.treuhaenderId().equals(id));
        }
    }

    @Dann("antwortet die Jahresfreigabe mit HTTP {int}")
    public void statusPruefen(int status) {
        assertThat(antwort).isNotNull();
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(status);
    }

    @Dann("liegt diese Jahresfreigabe ausschliesslich im eigenen Mandantenschema")
    public void mandantenschemaPruefen() throws SQLException {
        MandantCode code = new MandantCode("urinet");
        assertThat(anzahl(code, 2025)).isPositive();
        String andererMandant = code.wert().equals("urinet") ? "vhf-gsk" : "urinet";
        assertThat(anzahl(new MandantCode(andererMandant), 2025)).isZero();
    }

    @Dann("Freigabe und Widerruf stehen im Zugriffsprotokoll")
    public void freigabeUndWiderrufProtokolliert() throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement("""
                     select count(*) from m_urinet.zugriff_protokoll
                     where id > ? and aktion = 'AENDERN' and benutzer = ?
                     """)) {
            abfrage.setLong(1, protokollStand);
            abfrage.setString(2, Testanmeldung.sub("inhaber-urinet"));
            try (ResultSet zeile = abfrage.executeQuery()) {
                assertThat(zeile.next()).isTrue();
                assertThat(zeile.getLong(1)).isEqualTo(2);
            }
        }
    }

    @After("@spec-11")
    public void testfreigabeWiderrufen() {
        if (freigabeAngelegt && treuhaenderId != null) {
            Response widerruf = given().auth().oauth2(Testanmeldung.token("inhaber-urinet"))
                    .post(PFAD + "/2025/" + treuhaenderId + "/widerrufen");
            assertThat(widerruf.statusCode()).as(widerruf.asString()).isEqualTo(204);
            freigabeAngelegt = false;
        }
    }

    @After("@spec-01")
    public void dokumentTestfreigabenWiderrufen() {
        aktiveTestfreigaben.forEach(freigabe -> given().auth().oauth2(Testanmeldung.token(freigabe.inhaber()))
                .post(PFAD + "/" + freigabe.jahr() + "/" + freigabe.treuhaenderId() + "/widerrufen")
                .then().statusCode(204));
        aktiveTestfreigaben.clear();
    }

    private long anzahl(MandantCode mandant, int jahr) throws SQLException {
        String sql = "select count(*) from " + mandant.schema()
                + ".steuer_jahresfreigabe where mandant = ? and jahr = ? and treuhaender_id = ?";
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(sql)) {
            abfrage.setString(1, mandant.wert());
            abfrage.setInt(2, jahr);
            abfrage.setString(3, treuhaenderId);
            try (ResultSet zeile = abfrage.executeQuery()) {
                if (!zeile.next()) {
                    throw new IllegalStateException("Zählabfrage lieferte keine Zeile");
                }
                return zeile.getLong(1);
            }
        }
    }
}
