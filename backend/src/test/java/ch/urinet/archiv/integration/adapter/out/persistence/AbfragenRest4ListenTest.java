package ch.urinet.archiv.integration.adapter.out.persistence;

import ch.urinet.archiv.benutzer.adapter.out.stub.IdentitaetsDienstStub;
import ch.urinet.archiv.benutzer.application.IdentitaetsDienst;
import ch.urinet.archiv.gemeinsam.Testanmeldung;
import ch.urinet.archiv.mandant.application.MandantProvisionierung;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import io.agroal.api.AgroalDataSource;
import io.quarkus.arc.ClientProxy;
import io.quarkus.test.junit.QuarkusMock;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.response.Response;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import org.jboss.logging.Logger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

@QuarkusTest
class AbfragenRest4ListenTest {

    private static final Logger LOG = Logger.getLogger(AbfragenRest4ListenTest.class);
    private static final MandantCode URINET = new MandantCode("urinet");
    private static final MandantCode VHF_GSK = new MandantCode("vhf-gsk");

    @Inject
    Instance<AgroalDataSource> datenbank;

    @Inject
    MandantProvisionierung provisionierung;

    @BeforeEach
    void testmandantenBereitstellen() throws SQLException {
        AgroalDataSource original = ClientProxy.unwrap(datenbank.get());
        QuarkusMock.installMockForType(new SqlAbfragenZaehler(original).datenquelle(), AgroalDataSource.class);
        for (String code : List.of(URINET.wert(), VHF_GSK.wert())) {
            if (!mandantVorhanden(code)) {
                provisionierung.anlegen(code, null, null);
            }
        }
    }

    @Test
    void benutzerlisteWaechstOhneMehrAbfragenUndBleibtMandantengetrennt() throws SQLException {
        String lauf = UUID.randomUUID().toString().substring(0, 8);
        String fuenfMarker = "rest4-fuenf-" + lauf;
        String fuenfzigMarker = "rest4-fuenfzig-" + lauf;
        IdentitaetsDienstStub identitaet = new IdentitaetsDienstStub();
        List<String> fuenfIds = benutzerAnlegen(identitaet, URINET, fuenfMarker, 5);
        List<String> fuenfzigIds = benutzerAnlegen(identitaet, URINET, fuenfzigMarker, 50);
        List<String> fremdeIds = benutzerAnlegen(identitaet, VHF_GSK, fuenfzigMarker, 1);
        QuarkusMock.installMockForType(identitaet, IdentitaetsDienst.class);

        MessungBenutzer fuenf = benutzerListe("inhaber-urinet", fuenfMarker);
        MessungBenutzer fuenfzig = benutzerListe("inhaber-urinet", fuenfzigMarker);

        assertThat(fuenf.ids()).containsExactlyElementsOf(fuenfIds);
        assertThat(fuenf.status()).containsOnly("AKTIV");
        assertThat(fuenfzig.ids()).containsExactlyElementsOf(fuenfzigIds);
        assertThat(fuenfzig.status()).containsOnly("AKTIV");
        assertThat(fuenf.abfragen()).isPositive().isEqualTo(fuenfzig.abfragen());
        LOG.infof("Listenabfragen Benutzer: Einträge 5/50, SQL %d/%d",
                fuenf.abfragen(), fuenfzig.abfragen());
        pruefeGegenprobe("Benutzer", fuenf.abfragen(), fuenfzig.abfragen(), 5, 50);

        MessungBenutzer vhf = benutzerListe("inhaber-vhf-gsk", fuenfzigMarker);
        assertThat(vhf.ids()).containsExactlyElementsOf(fremdeIds);
        assertThat(vhf.ids()).doesNotContainAnyElementsOf(fuenfzigIds);
        given().auth().oauth2(Testanmeldung.token("mitarbeiter-urinet"))
                .get("/api/v1/benutzer").then().statusCode(403);
    }

    private List<String> benutzerAnlegen(IdentitaetsDienstStub identitaet, MandantCode mandant,
                                          String marker, int anzahl) {
        List<String> ids = new ArrayList<>();
        for (int i = 0; i < anzahl; i++) {
            String id = "listenprobe-" + UUID.randomUUID();
            ids.add(id);
            identitaet.testBenutzerSetzen(mandant.wert(), new IdentitaetsDienst.Benutzer(
                    id, marker + "-" + "%02d".formatted(i), id + "@example.invalid", "Probe", "Benutzer",
                    true, Set.of(Rolle.MITARBEITER), Set.of(), false, false));
        }
        return ids;
    }

    private MessungBenutzer benutzerListe(String benutzer, String suche) {
        String messungId = UUID.randomUUID().toString();
        Response antwort = given().header(ListenAbfragenMessFilter.ANFRAGE_HEADER, messungId)
                .auth().oauth2(Testanmeldung.token(benutzer))
                .queryParam("q", suche).get("/api/v1/benutzer");
        antwort.then().statusCode(200);
        return new MessungBenutzer(antwort.jsonPath().getList("id", String.class),
                antwort.jsonPath().getList("status", String.class),
                Long.parseLong(antwort.getHeader(ListenAbfragenMessFilter.ANZAHL_HEADER)));
    }

    private void pruefeGegenprobe(String liste, long fuenfAbfragen, long fuenfzigAbfragen,
                                   int fuenfEintraege, int fuenfzigEintraege) throws SQLException {
        long fuenfZusatz = zusaetzlicheAbfragen(fuenfEintraege);
        long fuenfzigZusatz = zusaetzlicheAbfragen(fuenfzigEintraege);
        assertThat(fuenfZusatz).isEqualTo(fuenfEintraege);
        assertThat(fuenfzigZusatz).isEqualTo(fuenfzigEintraege);
        assertThat(fuenfAbfragen + fuenfZusatz).isNotEqualTo(fuenfzigAbfragen + fuenfzigZusatz);
        LOG.infof("Listenabfragen %s: Gegenprobe mit einer Zusatzabfrage je Eintrag rot (%d/%d)",
                liste, fuenfZusatz, fuenfzigZusatz);
    }

    private long zusaetzlicheAbfragen(int anzahl) throws SQLException {
        ListenAbfragenMessung.direkteAbfrageStarten();
        try (Connection verbindung = datenbank.get().getConnection()) {
            for (int i = 0; i < anzahl; i++) {
                try (PreparedStatement abfrage = verbindung.prepareStatement("select 1");
                     var zeile = abfrage.executeQuery()) {
                    assertThat(zeile.next()).isTrue();
                }
            }
            return ListenAbfragenMessung.direkteAbfrageAnzahl();
        } finally {
            ListenAbfragenMessung.direkteAbfrageBeenden();
        }
    }

    private boolean mandantVorhanden(String code) throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(
                     "select 1 from public.mandant where code = ?")) {
            abfrage.setString(1, code);
            try (var zeile = abfrage.executeQuery()) {
                return zeile.next();
            }
        }
    }

    private record MessungBenutzer(List<String> ids, List<String> status, long abfragen) {
    }

    private static final class SqlAbfragenZaehler {
        private final AgroalDataSource datenquelle;

        SqlAbfragenZaehler(AgroalDataSource original) {
            datenquelle = (AgroalDataSource) Proxy.newProxyInstance(AgroalDataSource.class.getClassLoader(),
                    new Class<?>[]{AgroalDataSource.class}, (proxy, method, args) -> {
                        Object ergebnis = aufrufen(original, method, args);
                        return ergebnis instanceof Connection verbindung ? verbindungBeobachten(verbindung) : ergebnis;
                    });
        }

        AgroalDataSource datenquelle() {
            return datenquelle;
        }

        private Connection verbindungBeobachten(Connection original) {
            return (Connection) Proxy.newProxyInstance(Connection.class.getClassLoader(),
                    new Class<?>[]{Connection.class}, (proxy, method, args) -> {
                        if (Set.of("prepareStatement", "prepareCall", "createStatement").contains(method.getName())) {
                            String sql = args != null && args.length > 0 && args[0] instanceof String text ? text : "";
                            ListenAbfragenMessung.zaehlenInAktiverAnfrage(sql);
                        }
                        return aufrufen(original, method, args);
                    });
        }

        private static Object aufrufen(Object ziel, java.lang.reflect.Method methode, Object[] args) throws Throwable {
            try {
                return methode.invoke(ziel, args);
            } catch (InvocationTargetException e) {
                throw e.getCause();
            }
        }
    }
}
