package ch.urinet.archiv.integration;

import ch.urinet.archiv.gemeinsam.Testanmeldung;
import ch.urinet.archiv.sicherheit.application.ApiTokenVerwaltung;
import ch.urinet.archiv.sicherheit.application.WebseitenSchluesselVerwaltung;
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
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

public class MailAbsenderEinstellungenSchritte {
    private static final String PFAD = "/api/v1/einstellungen/mail-absender";
    private final String praefix = "kbs" + UUID.randomUUID().toString().replace("-", "");
    private final List<String> tokenIds = new ArrayList<>();
    private final List<Response> verweigert = new ArrayList<>();

    @Inject Instance<AgroalDataSource> datenbank;
    @Inject ApiTokenVerwaltung tokens;
    @Inject WebseitenSchluesselVerwaltung webseiten;

    private Response antwort;

    @Angenommen("eine synthetische Absenderadresse ist im ersten Mandanten zugelassen")
    public void zulassen() throws SQLException {
        long vorher = protokollAnzahl();
        assertThat(aendern("inhaber-urinet", "POST", adresse(0)).statusCode()).isEqualTo(204);
        assertThat(protokollAnzahl()).isGreaterThan(vorher);
        protokollDetailsPruefen();
    }

    @Wenn("der zweite Mandant dieselbe Absenderadresse zulassen will")
    public void kollidieren() {
        antwort = aendern("inhaber-vhf-gsk", "POST", adresse(0));
    }

    @Dann("wird die Adresse neutral abgelehnt und die Listen bleiben getrennt")
    public void getrennt() {
        assertThat(antwort.statusCode()).isEqualTo(422);
        assertThat(antwort.jsonPath().getString("befunde[0].meldung"))
                .isEqualTo("Adresse kann nicht zugelassen werden.");
        assertThat(antwort.asString()).doesNotContain("\"urinet\"", "\"vhf-gsk\"");
        Response stand = lesen("inhaber-urinet");
        assertThat(stand.jsonPath().getString("mandant")).isEqualTo("urinet");
        assertThat(stand.asString()).doesNotContain("passwort", "\"host\"", "\"port\"");
        assertThat(stand.jsonPath().<String>getList("adressen")).contains(adresse(0));
        assertThat(lesen("inhaber-vhf-gsk").jsonPath().<String>getList("adressen")).doesNotContain(adresse(0));
    }

    @Dann("der erste Mandant kann die Adresse entfernen und die Änderung ist protokolliert")
    public void entfernen() throws SQLException {
        long vorher = protokollAnzahl();
        assertThat(aendern("inhaber-urinet", "DELETE", adresse(0)).statusCode()).isEqualTo(204);
        assertThat(lesen("inhaber-urinet").jsonPath().<String>getList("adressen")).doesNotContain(adresse(0));
        assertThat(protokollAnzahl()).isGreaterThan(vorher);
        protokollDetailsPruefen();
    }

    @Wenn("andere Rollen und Schlüssel die Absenderliste lesen oder ändern wollen")
    public void andereRollenUndSchluessel() {
        List<String> zugang = new ArrayList<>();
        for (String rolle : List.of("mitarbeiter-urinet", "treuhaender-urinet", "geschaeftsstelle-vhf-gsk")) {
            zugang.add(Testanmeldung.token(rolle));
        }
        var api = tokens.erstellen("urinet", "Absenderprobe", "import");
        tokenIds.add(api.client().id());
        zugang.add(api.token().text());
        var seite = webseiten.erstellen("urinet", "absenderprobe", "lesen", "oeffentlich", false);
        tokenIds.add(seite.client().id());
        zugang.add(seite.token().text());
        var erfassung = webseiten.erstellen("urinet", "absenderprobe", "erfassung", null, false);
        tokenIds.add(erfassung.client().id());
        zugang.add(erfassung.token().text());
        var generator = tokens.erstellen("urinet", "Absenderprobe Generator", "generator");
        tokenIds.add(generator.client().id());
        zugang.add(generator.token().text());
        for (String token : zugang) {
            verweigert.add(given().auth().oauth2(token).get(PFAD));
            verweigert.add(anfrage(token, "POST", adresse(1)));
            verweigert.add(anfrage(token, "DELETE", adresse(1)));
        }
    }

    @Dann("werden alle diese Absenderanfragen abgelehnt")
    public void abgelehnt() {
        assertThat(verweigert).hasSize(21).allSatisfy(r -> assertThat(r.statusCode()).isEqualTo(403));
    }

    @Dann("ungültige Adressen und eine einundzwanzigste Adresse werden abgelehnt")
    public void grenzen() {
        assertThat(aendern("inhaber-urinet", "POST", "*@example.invalid").statusCode()).isEqualTo(422);
        List<String> bisher = lesen("inhaber-urinet").jsonPath().getList("adressen");
        for (int i = 0; i < 20 - bisher.size(); i++) {
            assertThat(aendern("inhaber-urinet", "POST", adresse(i)).statusCode()).isEqualTo(204);
        }
        Response zuViel = aendern("inhaber-urinet", "POST", adresse(99));
        assertThat(zuViel.statusCode()).isEqualTo(422);
        assertThat(zuViel.asString()).contains("Höchstens 20");
        assertThat(lesen("inhaber-urinet").jsonPath().<String>getList("adressen")).hasSize(20);
    }

    @After("@mail-absender-einstellungen")
    public void aufraeumen() throws SQLException {
        try (Connection c = datenbank.get().getConnection();
             PreparedStatement adressen = c.prepareStatement("delete from public.mail_absender where adresse like ?");
             PreparedStatement clients = c.prepareStatement("delete from public.api_client where id = ?")) {
            adressen.setString(1, praefix + "%");
            adressen.executeUpdate();
            for (String id : tokenIds) {
                clients.setString(1, id);
                clients.executeUpdate();
            }
        }
    }

    private static Response lesen(String benutzer) {
        return given().auth().oauth2(Testanmeldung.token(benutzer)).get(PFAD);
    }

    private static Response aendern(String benutzer, String methode, String adresse) {
        return anfrage(Testanmeldung.token(benutzer), methode, adresse);
    }

    private static Response anfrage(String token, String methode, String adresse) {
        var anfrage = given().auth().oauth2(token).contentType("application/json").body(Map.of("adresse", adresse));
        return methode.equals("POST") ? anfrage.post(PFAD) : anfrage.delete(PFAD);
    }

    private String adresse(int nummer) {
        return praefix + nummer + "@example.invalid";
    }

    private long protokollAnzahl() throws SQLException {
        try (Connection c = datenbank.get().getConnection();
             PreparedStatement abfrage = c.prepareStatement(
                     "select count(*) from m_urinet.zugriff_protokoll where aktion = 'KONFIGURATION_AENDERN' "
                             + "and details->>'grund' like 'mail.absender.anzahl:%'");
             var zeile = abfrage.executeQuery()) {
            zeile.next();
            return zeile.getLong(1);
        }
    }

    private void protokollDetailsPruefen() throws SQLException {
        try (Connection c = datenbank.get().getConnection();
             PreparedStatement abfrage = c.prepareStatement(
                     "select benutzer, details::text from m_urinet.zugriff_protokoll "
                             + "where aktion = 'KONFIGURATION_AENDERN' "
                             + "and details->>'grund' like 'mail.absender.anzahl:%' order by id desc limit 1");
             var zeile = abfrage.executeQuery()) {
            assertThat(zeile.next()).isTrue();
            assertThat(zeile.getString(1)).isNotBlank();
            assertThat(zeile.getString(2)).contains("mail.absender.anzahl").doesNotContain(adresse(0));
        }
    }
}
