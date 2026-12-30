package ch.urinet.archiv.sicherheit.adapter.in.rest;

import ch.urinet.archiv.gemeinsam.Testanmeldung;
import ch.urinet.archiv.mandant.application.MandantFehler;
import ch.urinet.archiv.mandant.application.MandantProvisionierung;
import ch.urinet.archiv.sicherheit.LeseTokenTestbestand;
import ch.urinet.archiv.sicherheit.application.ZugangZustandCache;
import io.agroal.api.AgroalDataSource;
import io.quarkus.test.common.http.TestHTTPResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@QuarkusTest
@TestProfile(QuellAdresseHttpTest.NichtVertrauenswuerdigesProxyNetz.class)
@Tag("start-2")
class QuellAdresseHttpTest {

    public static class NichtVertrauenswuerdigesProxyNetz implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of("archiv.api-token.vertrauenswuerdige-proxies", "192.0.2.0/24",
                    "archiv.lese-token.vertrauenswuerdige-proxies", "192.0.2.1/32");
        }
    }

    @TestHTTPResource("/")
    URI basis;

    @Inject
    AgroalDataSource datenbank;

    @Inject
    MandantProvisionierung provisionierung;

    @Inject
    LeseTokenTestbestand tokens;

    @Inject
    ZugangZustandCache zugangZustand;

    private final HttpClient client = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();

    @BeforeEach
    void mandantAnlegen() {
        try {
            provisionierung.anlegen("urinet", null, null);
        } catch (MandantFehler e) {
            assertThat(e.grund()).isEqualTo(MandantFehler.Grund.MANDANT_EXISTIERT);
        }
    }

    @AfterEach
    void tokensEntfernen() {
        tokens.aufraeumen();
    }

    @Test
    @Tag("spec-15")
    @Tag("req-8.1")
    void leseTokenMitNichtVertrauenswuerdigemPeerWirdAbgewiesen() throws Exception {
        tokens.leseTokenAnlegen("urinet", "herkunft");
        URI endpoint = URI.create("http://127.0.0.1:" + basis.getPort() + "/api/v1/dokumentarten");
        HttpRequest anfrage = HttpRequest.newBuilder(endpoint)
                .header("Authorization", "Bearer " + tokens.wert("herkunft"))
                .header("X-Archiv-Zugangsweg", "tailnet")
                .header("X-Forwarded-For", "192.0.2.1")
                .header("X-Real-Ip", "192.0.2.1")
                .GET().build();

        HttpResponse<String> antwort = client.send(anfrage, HttpResponse.BodyHandlers.ofString());
        assertThat(antwort.statusCode()).isEqualTo(401);
        assertThat(antwort.body()).contains("NICHT_ANGEMELDET");
    }

    @Test
    void protokolliertVerbindungsadresseStattHeaderBeiNichtVertrauenswuerdigemPeer() throws Exception {
        String anmeldung = Testanmeldung.token("mitarbeiter-urinet");
        String benutzer = Testanmeldung.sub("mitarbeiter-urinet");
        long stand = letzterEintrag();
        URI endpoint = URI.create("http://127.0.0.1:" + basis.getPort() + "/api/v1/rollen");
        HttpRequest anfrage = HttpRequest.newBuilder(endpoint)
                .header("Authorization", "Bearer " + anmeldung)
                .header("X-Real-Ip", "203.0.113.17")
                .GET()
                .build();

        assertThat(client.send(anfrage, HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(403);
        assertThat(protokollierteAdressen(stand, benutzer)).containsExactly("127.0.0.1/32");
    }

    @Test
    @Tag("spec-16")
    @Tag("req-4.3")
    void nichtVertrauenswuerdigerPeerKannTailnetNichtMitQuelladressenkopfVortaeuschen() throws Exception {
        zugangEinschalten(true);
        try {
            URI endpoint = URI.create("http://127.0.0.1:" + basis.getPort() + "/api/v1/dokumentarten");
            HttpRequest anfrage = HttpRequest.newBuilder(endpoint)
                    .header("X-Archiv-Zugangsweg", "tailnet")
                    .header("X-Real-Ip", "192.0.2.1")
                    .GET().build();

            HttpResponse<String> antwort = client.send(anfrage, HttpResponse.BodyHandlers.ofString());

            assertThat(antwort.statusCode()).isEqualTo(403);
            assertThat(antwort.body()).isEqualTo("Forbidden");
            assertThat(antwort.headers().firstValue("Content-Type")).contains("text/plain");
            assertThat(antwort.headers().firstValue("Cache-Control")).contains("no-store");
            assertThat(antwort.headers().firstValue("Set-Cookie")).isEmpty();
        } finally {
            zugangEinschalten(false);
        }
    }

    private void zugangEinschalten(boolean nurTailnet) throws SQLException {
        try (Connection verbindung = datenbank.getConnection();
             PreparedStatement aendern = verbindung.prepareStatement(
                     "update public.zugang_einstellung set nur_tailnet = ?, ausnahme_webseiten = false, "
                             + "version = version + 1 where id = 1")) {
            aendern.setBoolean(1, nurTailnet);
            assertThat(aendern.executeUpdate()).isEqualTo(1);
        }
        zugangZustand.abgleichen();
    }

    private long letzterEintrag() throws SQLException {
        try (Connection verbindung = datenbank.getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(
                     "select coalesce(max(id), 0) from m_urinet.zugriff_protokoll");
             ResultSet ergebnis = abfrage.executeQuery()) {
            ergebnis.next();
            return ergebnis.getLong(1);
        }
    }

    private List<String> protokollierteAdressen(long stand, String benutzer) throws SQLException {
        List<String> adressen = new ArrayList<>();
        try (Connection verbindung = datenbank.getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(
                     "select ip::text from m_urinet.zugriff_protokoll "
                             + "where id > ? and benutzer = ? and aktion = 'VERWEIGERT' order by id")) {
            abfrage.setLong(1, stand);
            abfrage.setString(2, benutzer);
            try (ResultSet ergebnis = abfrage.executeQuery()) {
                while (ergebnis.next()) {
                    adressen.add(ergebnis.getString(1));
                }
            }
        }
        return adressen;
    }
}
