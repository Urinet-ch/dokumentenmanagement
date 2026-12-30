package ch.urinet.archiv.integration.adapter.out.persistence;

import ch.urinet.archiv.dokument.Testdokumente;
import ch.urinet.archiv.gemeinsam.Testanmeldung;
import ch.urinet.archiv.integration.FeedHorizontTesthilfe;
import ch.urinet.archiv.ki.domain.Vektortext;
import ch.urinet.archiv.ki.KiWireMock;
import ch.urinet.archiv.mandant.application.MandantProvisionierung;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherheit.application.WebseitenSchluesselVerwaltung;
import ch.urinet.archiv.sicherheit.domain.ApiToken;
import io.agroal.api.AgroalDataSource;
import io.quarkus.arc.ClientProxy;
import io.quarkus.test.junit.QuarkusMock;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import io.restassured.response.Response;
import org.jboss.logging.Logger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

@QuarkusTest
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class WachsendeListenAbfragenTest {

    private static final Logger LOG = Logger.getLogger(WachsendeListenAbfragenTest.class);
    private static final MandantCode URINET = new MandantCode("urinet");
    private static final MandantCode VHF_GSK = new MandantCode("vhf-gsk");

    @Inject
    Instance<AgroalDataSource> datenbank;

    @Inject
    MandantProvisionierung provisionierung;

    @Inject
    WebseitenSchluesselVerwaltung webseitenSchluessel;

    private final String lauf = UUID.randomUUID().toString().replace("-", "");
    private final List<StapelProbe> stapel = new ArrayList<>();
    private final List<UUID> urinetDokumente = new ArrayList<>();
    private final List<UUID> vhfDokumente = new ArrayList<>();
    private final List<UUID> kontaktIds = new ArrayList<>();
    private final List<UUID> importIds = new ArrayList<>();
    private final List<UUID> exportIds = new ArrayList<>();
    private final List<UUID> wissensEntwurfIds = new ArrayList<>();
    private final List<UUID> wissensSeiteIds = new ArrayList<>();
    private final List<String> apiTokenIds = new ArrayList<>();
    private final List<ChatProbe> chatGespraeche = new ArrayList<>();
    private String webToken;

    private record StapelProbe(MandantCode mandant, UUID id, int seiten) {
    }

    private record ChatProbe(MandantCode mandant, UUID id) {
    }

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

    @AfterEach
    void testdatenEntfernen() throws SQLException {
        for (ChatProbe probe : chatGespraeche) {
            try (Connection verbindung = datenbank.get().getConnection();
                 PreparedStatement loeschen = verbindung.prepareStatement(
                         "delete from " + probe.mandant().schema() + ".chat_gespraech where id = ?")) {
                loeschen.setObject(1, probe.id());
                loeschen.executeUpdate();
            }
        }
        for (String id : apiTokenIds) {
            try (Connection verbindung = datenbank.get().getConnection();
                 PreparedStatement loeschen = verbindung.prepareStatement(
                         "delete from public.api_client where id = ?")) {
                loeschen.setString(1, id);
                loeschen.executeUpdate();
            }
        }
        for (UUID id : importIds) {
            try (Connection verbindung = datenbank.get().getConnection();
                 PreparedStatement loeschen = verbindung.prepareStatement(
                         "delete from " + URINET.schema() + ".import_lauf where id = ?")) {
                loeschen.setObject(1, id);
                loeschen.executeUpdate();
            }
        }
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement loeschen = verbindung.prepareStatement(
                     "delete from " + URINET.schema() + ".export where id = ?")) {
            for (UUID id : exportIds) {
                loeschen.setObject(1, id);
                loeschen.executeUpdate();
            }
        }
        for (String tabelle : List.of("wissens_entwurf", "wissensseite")) {
            List<UUID> ids = "wissens_entwurf".equals(tabelle) ? wissensEntwurfIds : wissensSeiteIds;
            if (!ids.isEmpty()) {
                try (Connection verbindung = datenbank.get().getConnection();
                     PreparedStatement loeschen = verbindung.prepareStatement(
                             "delete from " + URINET.schema() + "." + tabelle + " where id = any (?)")) {
                    loeschen.setArray(1, verbindung.createArrayOf("uuid", ids.toArray()));
                    loeschen.executeUpdate();
                }
            }
        }
        if (!kontaktIds.isEmpty()) {
            try (Connection verbindung = datenbank.get().getConnection();
                 PreparedStatement loeschen = verbindung.prepareStatement(
                         "delete from " + URINET.schema() + ".kontakt where id = any (?)")) {
                loeschen.setArray(1, verbindung.createArrayOf("uuid", kontaktIds.toArray()));
                loeschen.executeUpdate();
            }
        }
        for (StapelProbe probe : stapel) {
            try (Connection verbindung = datenbank.get().getConnection();
                 PreparedStatement loeschen = verbindung.prepareStatement(
                         "delete from " + probe.mandant().schema() + ".stapel_seite where stapel_id = ?")) {
                loeschen.setObject(1, probe.id());
                loeschen.executeUpdate();
            }
        }
        Testdokumente.loeschen(datenbank.get(), URINET.wert(), urinetDokumente);
        Testdokumente.loeschen(datenbank.get(), VHF_GSK.wert(), vhfDokumente);
        for (StapelProbe probe : stapel) {
            try (Connection verbindung = datenbank.get().getConnection();
                 PreparedStatement loeschen = verbindung.prepareStatement(
                         "delete from " + probe.mandant().schema() + ".stapel where id = ?")) {
                loeschen.setObject(1, probe.id());
                loeschen.executeUpdate();
            }
        }
    }

    @Test
    @Order(1)
    void stapelprotokollLaedtSeitenUndDokumentverweiseOhneWachstumDerAbfragen() throws Exception {
        UUID fuenfSeiten = stapelAnlegen(URINET, 5);
        UUID fuenfzigSeiten = stapelAnlegen(URINET, 50);
        UUID fremderStapel = stapelAnlegen(VHF_GSK, 5);

        messen(fuenfzigSeiten);
        messen(fuenfSeiten);
        Messung fuenf = messen(fuenfSeiten);
        Messung fuenfzig = messen(fuenfzigSeiten);

        assertThat(fuenf.seiten()).isEqualTo(5);
        assertThat(fuenf.dokumente()).isEqualTo(5);
        assertThat(fuenfzig.seiten()).isEqualTo(50);
        assertThat(fuenfzig.dokumente()).isEqualTo(50);
        assertThat(fuenf.abfragen()).isPositive().isEqualTo(fuenfzig.abfragen());
        LOG.infof("Listenabfragen Stapelprotokoll samt Seiten/Dokumenten: 5=%d, 50=%d",
                fuenf.abfragen(), fuenfzig.abfragen());

        Response inhaber = stapelLesen("inhaber-urinet", fuenfzigSeiten);
        Response mitarbeiter = stapelLesen("mitarbeiter-urinet", fuenfzigSeiten);
        assertThat(inhaber.jsonPath().getList("seiten")).hasSize(50);
        assertThat(inhaber.jsonPath().getList("dokumente")).hasSize(50);
        assertThat(mitarbeiter.statusCode()).isEqualTo(403);
        assertThat(mitarbeiter.asString()).doesNotContain(urinetDokumente.getLast().toString());
        assertThat(stapelLesen("geschaeftsstelle-vhf-gsk", fremderStapel).statusCode()).isEqualTo(200);
        assertThat(stapelLesen("inhaber-urinet", fremderStapel).statusCode()).isEqualTo(404);
    }

    @Test
    @Order(2)
    void importVorschauLaedtZeilenUndKontakteGebundelt() throws Exception {
        List<UUID> kontakte = kontakteAnlegen(50);
        UUID fuenfZeilen = importAnlegen(5, kontakte);
        UUID fuenfzigZeilen = importAnlegen(50, kontakte);

        messenImport(fuenfzigZeilen);
        messenImport(fuenfZeilen);
        MessungImport fuenf = messenImport(fuenfZeilen);
        MessungImport fuenfzig = messenImport(fuenfzigZeilen);

        assertThat(fuenf.zeilen()).isEqualTo(5);
        assertThat(fuenf.kontakte()).isEqualTo(5);
        assertThat(fuenfzig.zeilen()).isEqualTo(50);
        assertThat(fuenfzig.kontakte()).isEqualTo(50);
        assertThat(fuenf.abfragen()).isPositive().isEqualTo(fuenfzig.abfragen());
        LOG.infof("Listenabfragen Importvorschau samt Kontakten: 5=%d, 50=%d", fuenf.abfragen(), fuenfzig.abfragen());
    }

    @Test
    @Order(3)
    void webseitenDokumenteUndSucheLadenVerknuepfteAngabenOhneAbfragewachstum() throws Exception {
        webToken = webTokenAnlegen(URINET, "wachsende-listen-" + lauf);
        List<UUID> fuenf = webDokumenteAnlegen(URINET, 5, "klein", "KLEIN", false);
        List<UUID> fuenfzig = webDokumenteAnlegen(URINET, 50, "gross", "GROSS", true);
        List<UUID> fremdeDokumente = webDokumenteAnlegen(VHF_GSK, 1, "fremd", "VHF", false);
        String vhfToken = webTokenAnlegen(VHF_GSK, "wachsende-listen-vhf-" + lauf);
        KiWireMock.zuruecksetzen();

        websiteListe(webToken, "KLEIN");
        websiteListe(webToken, "GROSS");
        MessungWebsite listeFuenf = websiteListe(webToken, "KLEIN");
        MessungWebsite listeFuenfzig = websiteListe(webToken, "GROSS");

        assertThat(listeFuenf.eintraege()).isEqualTo(5);
        assertThat(listeFuenf.gesamt()).isEqualTo(5);
        assertThat(listeFuenfzig.eintraege()).isEqualTo(47);
        assertThat(listeFuenfzig.gesamt()).isEqualTo(47);
        assertThat(listeFuenf.abfragen()).isPositive().isEqualTo(listeFuenfzig.abfragen());
        assertThat(listeFuenfzig.titel()).containsExactly(
                "webtest-gross-00", "webtest-gross-01", "webtest-gross-02", "webtest-gross-03", "webtest-gross-04",
                "webtest-gross-05", "webtest-gross-06", "webtest-gross-07", "webtest-gross-08", "webtest-gross-09",
                "webtest-gross-10", "webtest-gross-11", "webtest-gross-12", "webtest-gross-13", "webtest-gross-14",
                "webtest-gross-15", "webtest-gross-16", "webtest-gross-17", "webtest-gross-18", "webtest-gross-19",
                "webtest-gross-20", "webtest-gross-21", "webtest-gross-22", "webtest-gross-23", "webtest-gross-24",
                "webtest-gross-25", "webtest-gross-26", "webtest-gross-27", "webtest-gross-28", "webtest-gross-29",
                "webtest-gross-30", "webtest-gross-31", "webtest-gross-32", "webtest-gross-33", "webtest-gross-34",
                "webtest-gross-35", "webtest-gross-36", "webtest-gross-37", "webtest-gross-38", "webtest-gross-39",
                "webtest-gross-40", "webtest-gross-41", "webtest-gross-42", "webtest-gross-43", "webtest-gross-44",
                "webtest-gross-45", "webtest-gross-46");
        assertThat(listeFuenf.titel()).containsExactly(
                "webtest-klein-00", "webtest-klein-01", "webtest-klein-02", "webtest-klein-03", "webtest-klein-04");
        for (int i = 47; i < 50; i++) {
            given().header("Authorization", "Bearer " + webToken).header("X-Archiv-Zugriff", "oeffentlich")
                    .get("/public/v1/dokumente/" + fuenfzig.get(i)).then().statusCode(404);
        }
        LOG.infof("Listenabfragen Webseiten-Dokumente samt Klassifikationen: 5=%d, 50=%d",
                listeFuenf.abfragen(), listeFuenfzig.abfragen());

        MessungWebsuche sucheFuenf = websiteSuche(webToken, "KLEIN");
        MessungWebsuche sucheFuenfzig = websiteSuche(webToken, "GROSS");
        assertThat(sucheFuenf.treffer()).isEqualTo(5);
        assertThat(sucheFuenf.degradiert()).isFalse();
        assertThat(sucheFuenfzig.treffer()).isEqualTo(30);
        assertThat(sucheFuenfzig.titel()).doesNotContain("webtest-gross-47", "webtest-gross-48", "webtest-gross-49");
        assertThat(sucheFuenf.abfragen()).isPositive().isEqualTo(sucheFuenfzig.abfragen());
        LOG.infof("Listenabfragen Webseiten-Suche samt Dokumentangaben: 5=%d, 50=%d",
                sucheFuenf.abfragen(), sucheFuenfzig.abfragen());

        Response keinFremderMandant = given().header("Authorization", "Bearer " + webToken)
                .header("X-Archiv-Zugriff", "oeffentlich").queryParam("ausgabe", "VHF")
                .get("/public/v1/dokumente");
        keinFremderMandant.then().statusCode(200);
        assertThat(keinFremderMandant.jsonPath().getInt("gesamt")).isZero();
        Response eigenerMandant = given().header("Authorization", "Bearer " + vhfToken)
                .header("X-Archiv-Zugriff", "oeffentlich").queryParam("ausgabe", "GROSS")
                .get("/public/v1/dokumente");
        eigenerMandant.then().statusCode(200);
        assertThat(eigenerMandant.jsonPath().getInt("gesamt")).isZero();
        Response vhfListe = given().header("Authorization", "Bearer " + vhfToken)
                .header("X-Archiv-Zugriff", "oeffentlich").queryParam("ausgabe", "VHF")
                .get("/public/v1/dokumente");
        vhfListe.then().statusCode(200);
        assertThat(vhfListe.jsonPath().getInt("gesamt")).isEqualTo(1);
        assertThat(fuenf).hasSize(5);
        assertThat(fuenfzig).hasSize(50);
        assertThat(fremdeDokumente).hasSize(1);
    }

    @Test
    @Order(4)
    void erfassungsFeedLaedtReferenzenOhneAbfragewachstum() throws Exception {
        String webseite = "wachsende-feed-" + lauf;
        String token = erfassungTokenAnlegen(URINET, webseite);
        List<UUID> fuenf = webDokumenteAnlegen(URINET, 5, "feed-klein", "FEED-KLEIN", false);
        List<UUID> fuenfzig = webDokumenteAnlegen(URINET, 50, "feed-gross", "FEED-GROSS", false);
        referenzenAnlegen(webseite, fuenf, "klein");
        referenzenAnlegen(webseite, fuenfzig, "gross");

        String cursorFuenf = erfassungFeed(token, null).cursor();
        dokumentVersionenErhoehen(fuenf);
        MessungFeed feedFuenf = erfassungFeed(token, cursorFuenf);
        String cursorFuenfzig = erfassungFeed(token, null).cursor();
        dokumentVersionenErhoehen(fuenfzig);
        MessungFeed feedFuenfzig = erfassungFeed(token, cursorFuenfzig);

        assertThat(feedFuenf.eintraege()).isEqualTo(5);
        assertThat(feedFuenf.referenzen()).containsExactlyInAnyOrder(
                "klein-00", "klein-01", "klein-02", "klein-03", "klein-04");
        assertThat(feedFuenfzig.eintraege()).isEqualTo(50);
        assertThat(feedFuenfzig.referenzen()).containsExactlyInAnyOrderElementsOf(
                java.util.stream.IntStream.range(0, 50).mapToObj(i -> "gross-" + String.format("%02d", i)).toList());
        assertThat(feedFuenf.abfragen()).isPositive().isEqualTo(feedFuenfzig.abfragen());
        LOG.infof("Listenabfragen Webseiten-Erfassungs-Feed samt Referenzen: 5=%d, 50=%d",
                feedFuenf.abfragen(), feedFuenfzig.abfragen());
    }

    @Test
    @Order(5)
    void exportlisteBleibtBeiWachsendenExportbestandenBegrenztUndGebundelt() throws Exception {
        exporteAnlegen(0, 5);
        MessungExport fuenf = exportListe();
        exporteAnlegen(5, 45);
        MessungExport fuenfzig = exportListe();

        assertThat(fuenf.ids()).containsExactlyElementsOf(
                exportIds.subList(0, 5).stream().map(UUID::toString).toList());
        assertThat(fuenfzig.ids()).containsExactlyElementsOf(
                exportIds.subList(0, 20).stream().map(UUID::toString).toList());
        assertThat(fuenf.abfragen()).isPositive().isEqualTo(fuenfzig.abfragen());
        LOG.infof("Listenabfragen Jahresexporte: 5=%d, 50=%d", fuenf.abfragen(), fuenfzig.abfragen());
    }

    @Test
    @Order(6)
    void wissensentwuerfeUndSeitenIndexLadenMitKonstanterAbfragezahl() throws Exception {
        List<UUID> fuenfEntwuerfe = wissensEntwuerfeAnlegen(5, "ERLEDIGT");
        List<UUID> fuenfzigEntwuerfe = wissensEntwuerfeAnlegen(50, "ABGELEHNT");
        MessungWissenEntwurf entwuerfeFuenf = wissensEntwurfListe("ERLEDIGT");
        MessungWissenEntwurf entwuerfeFuenfzig = wissensEntwurfListe("ABGELEHNT");

        assertThat(entwuerfeFuenf.ids()).containsExactlyElementsOf(
                fuenfEntwuerfe.stream().map(UUID::toString).toList());
        assertThat(entwuerfeFuenfzig.ids()).containsExactlyElementsOf(
                fuenfzigEntwuerfe.stream().map(UUID::toString).toList());
        assertThat(entwuerfeFuenf.abfragen()).isPositive().isEqualTo(entwuerfeFuenfzig.abfragen());
        LOG.infof("Listenabfragen Wissensentwürfe: 5=%d, 50=%d",
                entwuerfeFuenf.abfragen(), entwuerfeFuenfzig.abfragen());

        List<UUID> fuenfSeiten = wissensSeitenAnlegen(5, "klein");
        List<UUID> fuenfzigSeiten = wissensSeitenAnlegen(50, "gross");
        MessungWissenIndex seitenFuenf = wissensSeitenIndex("wissen-klein-" + lauf);
        MessungWissenIndex seitenFuenfzig = wissensSeitenIndex("wissen-gross-" + lauf);
        assertThat(seitenFuenf.gesamt()).isEqualTo(5);
        assertThat(seitenFuenf.ids()).containsExactlyElementsOf(fuenfSeiten.stream().map(UUID::toString).toList());
        assertThat(seitenFuenfzig.gesamt()).isEqualTo(50);
        assertThat(seitenFuenfzig.ids())
                .containsExactlyElementsOf(fuenfzigSeiten.stream().map(UUID::toString).toList());
        assertThat(seitenFuenf.abfragen()).isPositive().isEqualTo(seitenFuenfzig.abfragen());
        LOG.infof("Listenabfragen Wissensseiten-Index: 5=%d, 50=%d",
                seitenFuenf.abfragen(), seitenFuenfzig.abfragen());
    }

    @Test
    @Order(7)
    void vollstaendigkeitsberichtBleibtBeiWachsendemBestandGebundelt() throws Exception {
        long vorher = belegeImLueckenbericht();
        vollstaendigkeitsDokumenteAnlegen(1, 5);
        assertThat(belegeImLueckenbericht()).isEqualTo(vorher + 5);
        MessungVollstaendigkeit fuenf = vollstaendigkeitBericht();
        vollstaendigkeitsDokumenteAnlegen(6, 45);
        assertThat(belegeImLueckenbericht()).isEqualTo(vorher + 50);
        MessungVollstaendigkeit fuenfzig = vollstaendigkeitBericht();

        assertThat(fuenf.jahr()).isEqualTo(2026);
        assertThat(fuenf.kategorien()).isPositive();
        assertThat(fuenfzig.jahr()).isEqualTo(2026);
        assertThat(fuenfzig.kategorien()).isEqualTo(fuenf.kategorien());
        assertThat(fuenf.abfragen()).isPositive().isEqualTo(fuenfzig.abfragen());
        LOG.infof("Listenabfragen Vollständigkeitsbericht: 5=%d, 50=%d", fuenf.abfragen(), fuenfzig.abfragen());
    }

    @Test
    @Order(8)
    void steuermarkierungenUndHistorienLadenMitKonstanterAbfragezahl() throws Exception {
        UUID dokumentMitFuenf = steuerDokumentAnlegen();
        UUID dokumentMitFuenfzig = steuerDokumentAnlegen();
        List<UUID> markierungenFuenf = steuerMarkierungenAnlegen(dokumentMitFuenf, 5);
        List<UUID> markierungenFuenfzig = steuerMarkierungenAnlegen(dokumentMitFuenfzig, 50);
        steuerMarkierungsliste(dokumentMitFuenf);
        steuerMarkierungsliste(dokumentMitFuenfzig);
        MessungSteuerListe listeFuenf = steuerMarkierungsliste(dokumentMitFuenf);
        MessungSteuerListe listeFuenfzig = steuerMarkierungsliste(dokumentMitFuenfzig);

        assertThat(listeFuenf.ids()).containsExactlyElementsOf(markierungenFuenf.stream().map(UUID::toString).toList());
        assertThat(listeFuenfzig.ids())
                .containsExactlyElementsOf(markierungenFuenfzig.stream().map(UUID::toString).toList());
        assertThat(listeFuenf.abfragen()).isPositive().isEqualTo(listeFuenfzig.abfragen());
        LOG.infof("Listenabfragen Steuermarkierungen: 5=%d, 50=%d", listeFuenf.abfragen(), listeFuenfzig.abfragen());

        UUID dokumentHistorieFuenf = steuerDokumentAnlegen();
        UUID dokumentHistorieFuenfzig = steuerDokumentAnlegen();
        UUID markierungHistorieFuenf = steuerHistorieAnlegen(dokumentHistorieFuenf, 5);
        UUID markierungHistorieFuenfzig = steuerHistorieAnlegen(dokumentHistorieFuenfzig, 50);
        MessungSteuerHistorie historieFuenf = steuerHistorie(dokumentHistorieFuenf, markierungHistorieFuenf);
        MessungSteuerHistorie historieFuenfzig = steuerHistorie(dokumentHistorieFuenfzig, markierungHistorieFuenfzig);
        assertThat(historieFuenf.versionen()).containsExactly(1, 2, 3, 4, 5);
        assertThat(historieFuenfzig.versionen())
                .containsExactlyElementsOf(java.util.stream.IntStream.rangeClosed(1, 50).boxed().toList());
        assertThat(historieFuenf.abfragen()).isPositive().isEqualTo(historieFuenfzig.abfragen());
        LOG.infof("Listenabfragen Steuermarkierungshistorie: 5=%d, 50=%d",
                historieFuenf.abfragen(), historieFuenfzig.abfragen());
    }

    @Test
    @Order(9)
    void chatGespraecheLadenMitKonstanterAbfragezahl() throws Exception {
        String inhaberUrinet = Testanmeldung.sub("inhaber-urinet");
        List<UUID> gespraecheFuenf = chatGespraecheAnlegen(URINET, inhaberUrinet, 5, 0,
                Instant.parse("2800-01-01T00:00:00Z"));
        UUID leeresGespraech = chatGespraechAnlegen(URINET, inhaberUrinet,
                "listenprobe-" + lauf + "-leer", Instant.parse("3100-01-01T00:00:00Z"), 0);
        UUID fremdesGespraech = chatGespraechAnlegen(URINET, Testanmeldung.sub("mitarbeiter-urinet"),
                "listenprobe-" + lauf + "-fremd", Instant.parse("3000-01-01T00:00:00Z"), 1);
        UUID vhfGespraech = chatGespraechAnlegen(VHF_GSK, Testanmeldung.sub("inhaber-vhf-gsk"),
                "listenprobe-" + lauf + "-vhf", Instant.parse("3200-01-01T00:00:00Z"), 1);

        chatListe("inhaber-urinet");
        MessungChatListe listeFuenf = chatListe("inhaber-urinet");
        assertThat(listeFuenf.ids()).containsExactlyElementsOf(gespraecheFuenf.stream().map(UUID::toString).toList());
        assertThat(listeFuenf.titel()).containsExactlyElementsOf(chatTitel(5, 0));
        assertThat(listeFuenf.ids()).doesNotContain(leeresGespraech.toString(), fremdesGespraech.toString());

        List<UUID> gespraecheFuenfzig = new ArrayList<>(gespraecheFuenf);
        gespraecheFuenfzig.addAll(chatGespraecheAnlegen(URINET, inhaberUrinet, 45, 5,
                Instant.parse("2900-01-01T00:00:00Z")));
        chatListe("inhaber-urinet");
        MessungChatListe listeFuenfzig = chatListe("inhaber-urinet");
        List<UUID> neuesteZwanzig = gespraecheFuenfzig.subList(5, 25);
        assertThat(listeFuenfzig.ids()).containsExactlyElementsOf(neuesteZwanzig.stream().map(UUID::toString).toList());
        assertThat(listeFuenfzig.titel()).containsExactlyElementsOf(chatTitel(20, 5));
        assertThat(listeFuenfzig.ids()).doesNotContain(leeresGespraech.toString(), fremdesGespraech.toString());
        assertThat(listeFuenfzig.abfragen()).isPositive().isEqualTo(listeFuenf.abfragen());

        chatListe("inhaber-vhf-gsk");
        MessungChatListe listeVhf = chatListe("inhaber-vhf-gsk");
        assertThat(listeVhf.ids()).containsExactly(vhfGespraech.toString());

        UUID verlaufFuenf = chatGespraechAnlegen(URINET, inhaberUrinet,
                "listenprobe-" + lauf + "-verlauf-5", Instant.parse("3300-01-01T00:00:00Z"), 5);
        UUID verlaufFuenfzig = chatGespraechAnlegen(URINET, inhaberUrinet,
                "listenprobe-" + lauf + "-verlauf-50", Instant.parse("3300-02-01T00:00:00Z"), 50);
        chatVerlauf("inhaber-urinet", verlaufFuenf);
        chatVerlauf("inhaber-urinet", verlaufFuenfzig);
        MessungChatVerlauf historieFuenf = chatVerlauf("inhaber-urinet", verlaufFuenf);
        MessungChatVerlauf historieFuenfzig = chatVerlauf("inhaber-urinet", verlaufFuenfzig);
        assertThat(historieFuenf.inhalte()).containsExactlyElementsOf(chatInhalte(5));
        assertThat(historieFuenfzig.inhalte()).containsExactlyElementsOf(chatInhalte(50));
        assertThat(historieFuenf.abfragen()).isPositive().isEqualTo(historieFuenfzig.abfragen());
        LOG.infof("Listenabfragen Chatgespräche: 5=%d, 50=%d; Nachrichtenverlauf: 5=%d, 50=%d",
                listeFuenf.abfragen(), listeFuenfzig.abfragen(),
                historieFuenf.abfragen(), historieFuenfzig.abfragen());
    }

    private UUID stapelAnlegen(MandantCode mandant, int seiten) throws SQLException {
        UUID id = UUID.randomUUID();
        stapel.add(new StapelProbe(mandant, id, seiten));
        String schema = mandant.schema();
        String hash = id.toString().replace("-", "").repeat(2);
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement einfuegen = verbindung.prepareStatement("""
                     insert into %s.stapel
                         (id, profil, eingang, sha256, groesse, s3_schluessel, seiten, inhalt, trenn, ordner, leer,
                          dokumente, status, bilanz_ok, empfangen)
                     values (?, 'STAPEL', 'SFTP', ?, 1, ?, ?, ?, 0, 0, 0, ?, 'ANGEHALTEN', true, ?)
                     """.formatted(schema))) {
            einfuegen.setObject(1, id);
            einfuegen.setString(2, hash);
            einfuegen.setString(3, "eingang/stapel/" + id + ".pdf");
            einfuegen.setInt(4, seiten);
            einfuegen.setInt(5, seiten);
            einfuegen.setInt(6, seiten);
            einfuegen.setTimestamp(7, Timestamp.from(Instant.now()));
            einfuegen.executeUpdate();
        }

        List<UUID> dokumente = mandant.equals(URINET) ? urinetDokumente : vhfDokumente;
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement verknuepfen = verbindung.prepareStatement(
                     "update " + schema + ".dokument set stapel_id = ?, stapel_von = ?, stapel_bis = ? where id = ?");
             PreparedStatement seite = verbindung.prepareStatement("""
                     insert into %s.stapel_seite
                         (stapel_id, nr, typ, tinte_anteil, tinte_anteil_genau, knapp_leer, dokument_id,
                          seite_im_dokument)
                     values (?, ?, 'INHALT', 0, 0, false, ?, 1)
                     """.formatted(schema))) {
            for (int i = 1; i <= seiten; i++) {
                boolean verborgen = mandant.equals(URINET) && i == seiten && seiten == 50;
                UUID dokument = Testdokumente.anlegen(datenbank.get(), new Testdokumente.Angaben(mandant.wert(),
                        mandant.equals(URINET) ? "PROJEKTDOKUMENT" : "BULLETIN",
                        verborgen ? "PERSONAL" : "NORMAL", true,
                        Testanmeldung.sub("inhaber-" + mandant.wert()),
                        verborgen ? "anderer-benutzer" : null, "ARCHIVIERT"));
                dokumente.add(dokument);
                verknuepfen.setObject(1, id);
                verknuepfen.setInt(2, i);
                verknuepfen.setInt(3, i);
                verknuepfen.setObject(4, dokument);
                verknuepfen.addBatch();
                seite.setObject(1, id);
                seite.setInt(2, i);
                seite.setObject(3, dokument);
                seite.addBatch();
            }
            verknuepfen.executeBatch();
            seite.executeBatch();
        }
        return id;
    }

    private Messung messen(UUID id) {
        String messungId = UUID.randomUUID().toString();
        Response antwort = given().header(ListenAbfragenMessFilter.ANFRAGE_HEADER, messungId)
                .auth().oauth2(Testanmeldung.token("inhaber-urinet"))
                .get("/api/v1/stapel/" + id);
        antwort.then().statusCode(200);
        return new Messung(antwort.jsonPath().getList("seiten").size(),
                antwort.jsonPath().getList("dokumente").size(),
                Long.parseLong(antwort.getHeader(ListenAbfragenMessFilter.ANZAHL_HEADER)));
    }

    private Response stapelLesen(String benutzer, UUID id) {
        return given().auth().oauth2(Testanmeldung.token(benutzer)).get("/api/v1/stapel/" + id);
    }

    private List<UUID> webDokumenteAnlegen(MandantCode mandant, int anzahl, String prefix, String ausgabe,
                                          boolean mitVerborgenen) throws SQLException {
        List<UUID> ids = new ArrayList<>();
        for (int i = 0; i < anzahl; i++) {
            boolean verborgen = mitVerborgenen && i >= anzahl - 3;
            String vertraulichkeit = mitVerborgenen && i == anzahl - 3 ? "PERSONAL" : "NORMAL";
            UUID id = Testdokumente.anlegen(datenbank.get(), new Testdokumente.Angaben(mandant.wert(),
                    mandant.equals(URINET) ? "PROJEKTDOKUMENT" : "BULLETIN", vertraulichkeit, true,
                    "probe", null, "ARCHIVIERT"));
            (mandant.equals(URINET) ? urinetDokumente : vhfDokumente).add(id);
            ids.add(id);
            String zugriff = mitVerborgenen && i == anzahl - 2 ? "vorstand" : "oeffentlich";
            boolean veroeffentlicht = !(mitVerborgenen && i == anzahl - 1);
            float[] embedding = new float[KiWireMock.DIMENSION];
            embedding[0] = 1f;
            try (Connection verbindung = datenbank.get().getConnection();
                 PreparedStatement aktualisieren = verbindung.prepareStatement("""
                         update %s.dokument
                         set titel = ?, zusatz = ?::jsonb, volltext = ?, datum = date '2026-01-01' + ?,
                             archiviert = clock_timestamp()
                         where id = ?
                         """.formatted(mandant.schema()));
                 PreparedStatement chunk = verbindung.prepareStatement("""
                         insert into %s.chunk (dokument_id, nr, text, seite_von, seite_bis, embedding)
                         values (?, 1, ?, 1, 1, ?::public.halfvec)
                         """.formatted(mandant.schema()))) {
                aktualisieren.setString(1, "webtest-" + prefix + "-" + String.format("%02d", i));
                aktualisieren.setString(2, "{\"zugriff\":\"" + zugriff + "\",\"veroeffentlicht\":"
                        + veroeffentlicht + ",\"ausgabe\":\"" + ausgabe + "\",\"jahr\":2026}");
                aktualisieren.setString(3, "webtest-" + prefix + " Suchtext " + i);
                aktualisieren.setInt(4, i);
                aktualisieren.setObject(5, id);
                aktualisieren.executeUpdate();
                chunk.setObject(1, id);
                chunk.setString(2, "webtest-" + prefix + " Abschnittstext " + i);
                chunk.setString(3, Vektortext.text(embedding));
                chunk.executeUpdate();
            }
        }
        return ids;
    }

    private String webTokenAnlegen(MandantCode mandant, String webseite) {
        String text = webseitenSchluessel.erstellen(mandant.wert(), webseite, "lesen", "oeffentlich", false)
                .token().text();
        apiTokenIds.add(ApiToken.lesen(text).orElseThrow().id());
        return text;
    }

    private String erfassungTokenAnlegen(MandantCode mandant, String webseite) {
        String text = webseitenSchluessel.erstellen(mandant.wert(), webseite, "erfassung", null, false)
                .token().text();
        apiTokenIds.add(ApiToken.lesen(text).orElseThrow().id());
        return text;
    }

    private void referenzenAnlegen(String webseite, List<UUID> dokumente, String prefix) throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement einfuegen = verbindung.prepareStatement(
                     "insert into " + URINET.schema() + ".webseite_referenz "
                             + "(webseite, referenz, dokument_id, sha256) values (?, ?, ?, ?)")) {
            for (int i = 0; i < dokumente.size(); i++) {
                einfuegen.setString(1, webseite);
                einfuegen.setString(2, prefix + "-" + String.format("%02d", i));
                einfuegen.setObject(3, dokumente.get(i));
                einfuegen.setString(4, lauf + lauf);
                einfuegen.addBatch();
            }
            einfuegen.executeBatch();
        }
    }

    private void dokumentVersionenErhoehen(List<UUID> dokumente) throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement aktualisieren = verbindung.prepareStatement(
                     "update " + URINET.schema() + ".dokument set version = version + 1 where id = any (?)")) {
            aktualisieren.setArray(1, verbindung.createArrayOf("uuid", dokumente.toArray()));
            aktualisieren.executeUpdate();
        }
    }

    private MessungFeed erfassungFeed(String token, String cursor) throws SQLException {
        FeedHorizontTesthilfe.warten(datenbank.get(), URINET);
        String messungId = UUID.randomUUID().toString();
        var anfrage = given().header(ListenAbfragenMessFilter.ANFRAGE_HEADER, messungId)
                .header("Authorization", "Bearer " + token);
        if (cursor != null) {
            anfrage.queryParam("seit", cursor);
        }
        Response antwort = anfrage.get("/public/v1/erfassung/aenderungen");
        antwort.then().statusCode(200);
        return new MessungFeed(antwort.jsonPath().getList("eintraege").size(),
                antwort.jsonPath().getList("eintraege.referenz"),
                antwort.jsonPath().getString("cursor"),
                Long.parseLong(antwort.getHeader(ListenAbfragenMessFilter.ANZAHL_HEADER)));
    }

    private void exporteAnlegen(int abIndex, int anzahl) throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement einfuegen = verbindung.prepareStatement("""
                     insert into %s.export (id, geschaeftsjahr, status, benutzer, rolle, erstellt)
                     values (?, ?, 'FEHLER', 'listenprobe', 'INHABER', ?)
                     """.formatted(URINET.schema()))) {
            for (int i = abIndex; i < abIndex + anzahl; i++) {
                UUID id = UUID.randomUUID();
                exportIds.add(id);
                einfuegen.setObject(1, id);
                einfuegen.setInt(2, 2500 - i);
                einfuegen.setTimestamp(3, Timestamp.from(Instant.parse("2500-01-01T00:00:00Z").minusSeconds(i)));
                einfuegen.addBatch();
            }
            einfuegen.executeBatch();
        }
    }

    private MessungExport exportListe() {
        String messungId = UUID.randomUUID().toString();
        Response antwort = given().header(ListenAbfragenMessFilter.ANFRAGE_HEADER, messungId)
                .auth().oauth2(Testanmeldung.token("inhaber-urinet")).get("/api/v1/exporte");
        antwort.then().statusCode(200);
        return new MessungExport(antwort.jsonPath().getList("id", String.class),
                Long.parseLong(antwort.getHeader(ListenAbfragenMessFilter.ANZAHL_HEADER)));
    }

    private List<UUID> wissensEntwuerfeAnlegen(int anzahl, String status) throws SQLException {
        List<UUID> ids = new ArrayList<>();
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement einfuegen = verbindung.prepareStatement("""
                     insert into %s.wissens_entwurf (id, anlass, status, erstellt_von, erstellt)
                     values (?, 'MANUELL', ?, 'probe', ?)
                     """.formatted(URINET.schema()))) {
            for (int i = 0; i < anzahl; i++) {
                UUID id = UUID.randomUUID();
                ids.add(id);
                wissensEntwurfIds.add(id);
                einfuegen.setObject(1, id);
                einfuegen.setString(2, status);
                einfuegen.setTimestamp(3, Timestamp.from(Instant.parse("2800-01-01T00:00:00Z").minusSeconds(i)));
                einfuegen.addBatch();
            }
            einfuegen.executeBatch();
        }
        return ids;
    }

    private MessungWissenEntwurf wissensEntwurfListe(String status) {
        String messungId = UUID.randomUUID().toString();
        Response antwort = given().header(ListenAbfragenMessFilter.ANFRAGE_HEADER, messungId)
                .auth().oauth2(Testanmeldung.token("inhaber-urinet"))
                .queryParam("status", status).get("/api/v1/wissensentwuerfe");
        antwort.then().statusCode(200);
        return new MessungWissenEntwurf(antwort.jsonPath().getList("entwurf.id", String.class),
                Long.parseLong(antwort.getHeader(ListenAbfragenMessFilter.ANZAHL_HEADER)));
    }

    private List<UUID> wissensSeitenAnlegen(int anzahl, String groesse) throws SQLException {
        List<UUID> ids = new ArrayList<>();
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement einfuegen = verbindung.prepareStatement("""
                     insert into %s.wissensseite
                         (id, pfad, typ, titel, beschreibung, tags, status, vertraulichkeit,
                          vertraulichkeit_mindest, inhalt, version, erzeugt_von, erzeugt_am, freigegeben_von,
                          freigegeben_am)
                     values (?, ?, 'Konzept', ?, 'Synthetische Beschreibung', array[?]::text[], 'AKTIV',
                             'NORMAL', 'NORMAL', 'Synthetischer Inhalt', 1, 'probe', now(), 'probe', now())
                     """.formatted(URINET.schema()))) {
            for (int i = 0; i < anzahl; i++) {
                UUID id = UUID.randomUUID();
                ids.add(id);
                wissensSeiteIds.add(id);
                einfuegen.setObject(1, id);
                einfuegen.setString(2, "listenprobe/" + lauf + "/" + groesse + "/" + i);
                einfuegen.setString(3, "webtest-wissen-" + groesse + "-" + String.format("%02d", i));
                einfuegen.setString(4, "wissen-" + groesse + "-" + lauf);
                einfuegen.addBatch();
            }
            einfuegen.executeBatch();
        }
        return ids;
    }

    private MessungWissenIndex wissensSeitenIndex(String tag) {
        String messungId = UUID.randomUUID().toString();
        Response antwort = given().header(ListenAbfragenMessFilter.ANFRAGE_HEADER, messungId)
                .auth().oauth2(Testanmeldung.token("inhaber-urinet"))
                .queryParam("tag", tag).queryParam("groesse", 100).get("/api/v1/wissensseiten");
        antwort.then().statusCode(200);
        List<Map<String, Object>> gruppen = antwort.jsonPath().getList("gruppen");
        List<String> ids = gruppen.stream()
                .filter(gruppe -> "Konzept".equals(gruppe.get("typ")))
                .flatMap(gruppe -> seitenIds(gruppe.get("seiten")))
                .toList();
        return new MessungWissenIndex(antwort.jsonPath().getLong("gesamt"), ids,
                Long.parseLong(antwort.getHeader(ListenAbfragenMessFilter.ANZAHL_HEADER)));
    }

    /** Ausgangsrechnungen mit Nummer: nur sie erfasst die Folgenregel des Mandanten. */
    private void vollstaendigkeitsDokumenteAnlegen(int abNummer, int anzahl) throws SQLException {
        for (int i = 0; i < anzahl; i++) {
            UUID id = Testdokumente.anlegen(datenbank.get(), new Testdokumente.Angaben(URINET.wert(),
                    "AUSGANGSRECHNUNG", "NORMAL", true, "probe", null, "ARCHIVIERT"));
            urinetDokumente.add(id);
            try (Connection verbindung = datenbank.get().getConnection();
                 PreparedStatement aktualisieren = verbindung.prepareStatement(
                         "update " + URINET.schema() + ".dokument set datum = date '2026-01-01', geschaeftsjahr = 2026, "
                                 + "archiviert = clock_timestamp() where id = ?")) {
                aktualisieren.setObject(1, id);
                aktualisieren.executeUpdate();
            }
            try (Connection verbindung = datenbank.get().getConnection();
                 PreparedStatement finanz = verbindung.prepareStatement("insert into " + URINET.schema()
                         + ".dokument_finanz (dokument_id, belegnummer, betrag, waehrung) values (?, ?, 1.00, 'CHF')")) {
                finanz.setObject(1, id);
                finanz.setString(2, "2026-%03d".formatted(abNummer + i));
                finanz.executeUpdate();
            }
        }
    }

    /** Der Vollständigkeitsbericht nennt keine Belegzahl; der Lückenbericht beruht auf derselben Abfrage und nennt sie. */
    private long belegeImLueckenbericht() {
        Response antwort = given().auth().oauth2(Testanmeldung.token("inhaber-urinet"))
                .queryParam("geschaeftsjahr", 2026).get("/api/v1/berichte/luecken");
        antwort.then().statusCode(200);
        return antwort.jsonPath().getLong("kategorien.belege.sum()");
    }

    private MessungVollstaendigkeit vollstaendigkeitBericht() {
        String messungId = UUID.randomUUID().toString();
        Response antwort = given().header(ListenAbfragenMessFilter.ANFRAGE_HEADER, messungId)
                .auth().oauth2(Testanmeldung.token("inhaber-urinet"))
                .queryParam("geschaeftsjahr", 2026).get("/api/v1/vollstaendigkeit");
        antwort.then().statusCode(200);
        return new MessungVollstaendigkeit(antwort.jsonPath().getInt("geschaeftsjahr"),
                antwort.jsonPath().getList("kategorien").size(),
                Long.parseLong(antwort.getHeader(ListenAbfragenMessFilter.ANZAHL_HEADER)));
    }

    private UUID steuerDokumentAnlegen() throws SQLException {
        UUID id = Testdokumente.anlegen(datenbank.get(), new Testdokumente.Angaben(URINET.wert(),
                "PROJEKTDOKUMENT", "NORMAL", true, "probe", null, "ARCHIVIERT"));
        urinetDokumente.add(id);
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement aktualisieren = verbindung.prepareStatement(
                     "update " + URINET.schema() + ".dokument set archiviert = clock_timestamp() where id = ?")) {
            aktualisieren.setObject(1, id);
            aktualisieren.executeUpdate();
        }
        return id;
    }

    private List<UUID> steuerMarkierungenAnlegen(UUID dokument, int anzahl) throws SQLException {
        List<UUID> ids = new ArrayList<>();
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement markierung = verbindung.prepareStatement("""
                     insert into %s.steuer_markierung (id, dokument_id, erstellt_von, erstellt_am)
                     values (?, ?, 'probe', ?)
                     """.formatted(URINET.schema()));
             PreparedStatement version = verbindung.prepareStatement("""
                     insert into %s.steuer_markierung_version
                         (markierung_id, version, steuerjahr, kategorie_code, kategorie_name, kategorie_bereich,
                          status, betrag_uebernommen, waehrung, betrag_quelle, teilbetrag, begruendung,
                          konfigurationsversion, geaendert_von, zeit_utc)
                     values (?, 1, 2026, 'listenprobe', 'Listenprobe', 'FIRMA', 'VORGESCHLAGEN',
                             1.00, 'CHF', 'DOKUMENT', false, null, 'test', 'probe', ?)
                     """.formatted(URINET.schema()))) {
            for (int i = 0; i < anzahl; i++) {
                UUID id = UUID.randomUUID();
                ids.add(id);
                Instant erstellt = Instant.parse("2026-01-01T00:00:00Z").plusSeconds(i);
                markierung.setObject(1, id);
                markierung.setObject(2, dokument);
                markierung.setTimestamp(3, Timestamp.from(erstellt));
                markierung.addBatch();
                version.setObject(1, id);
                version.setTimestamp(2, Timestamp.from(erstellt));
                version.addBatch();
            }
            markierung.executeBatch();
            version.executeBatch();
        }
        return ids;
    }

    private UUID steuerHistorieAnlegen(UUID dokument, int anzahl) throws SQLException {
        UUID id = steuerMarkierungenAnlegen(dokument, 1).getFirst();
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement version = verbindung.prepareStatement("""
                     insert into %s.steuer_markierung_version
                         (markierung_id, version, steuerjahr, kategorie_code, kategorie_name, kategorie_bereich,
                          status, status_vorher, betrag_uebernommen, waehrung, betrag_quelle, teilbetrag,
                          begruendung, konfigurationsversion, geaendert_von, zeit_utc)
                     values (?, ?, 2026, 'listenprobe', 'Listenprobe', 'FIRMA', 'VORGESCHLAGEN',
                             'VORGESCHLAGEN', 1.00, 'CHF', 'DOKUMENT', false, null, 'test', 'probe', ?)
                     """.formatted(URINET.schema()))) {
            for (int nummer = 2; nummer <= anzahl; nummer++) {
                version.setObject(1, id);
                version.setInt(2, nummer);
                version.setTimestamp(3, Timestamp.from(Instant.parse("2026-02-01T00:00:00Z")
                        .plusSeconds(nummer)));
                version.addBatch();
            }
            version.executeBatch();
        }
        return id;
    }

    private MessungSteuerListe steuerMarkierungsliste(UUID dokument) {
        String messungId = UUID.randomUUID().toString();
        Response antwort = given().header(ListenAbfragenMessFilter.ANFRAGE_HEADER, messungId)
                .auth().oauth2(Testanmeldung.token("inhaber-urinet"))
                .get("/api/v1/dokumente/" + dokument + "/steuer-markierungen");
        antwort.then().statusCode(200);
        return new MessungSteuerListe(antwort.jsonPath().getList("id", String.class),
                Long.parseLong(antwort.getHeader(ListenAbfragenMessFilter.ANZAHL_HEADER)));
    }

    private MessungSteuerHistorie steuerHistorie(UUID dokument, UUID markierung) {
        String messungId = UUID.randomUUID().toString();
        Response antwort = given().header(ListenAbfragenMessFilter.ANFRAGE_HEADER, messungId)
                .auth().oauth2(Testanmeldung.token("inhaber-urinet"))
                .get("/api/v1/dokumente/" + dokument + "/steuer-markierungen/" + markierung + "/historie");
        antwort.then().statusCode(200);
        return new MessungSteuerHistorie(antwort.jsonPath().getList("version", Integer.class),
                Long.parseLong(antwort.getHeader(ListenAbfragenMessFilter.ANZAHL_HEADER)));
    }

    private List<UUID> chatGespraecheAnlegen(MandantCode mandant, String benutzer, int anzahl, int abIndex,
                                              Instant geaendert) throws SQLException {
        List<UUID> ids = new ArrayList<>();
        for (int i = abIndex; i < abIndex + anzahl; i++) {
            ids.add(chatGespraechAnlegen(mandant, benutzer, chatTitel(i), geaendert.minusSeconds(i), 1));
        }
        return ids;
    }

    private UUID chatGespraechAnlegen(MandantCode mandant, String benutzer, String titel, Instant geaendert,
                                       int nachrichten) throws SQLException {
        UUID id = UUID.randomUUID();
        chatGespraeche.add(new ChatProbe(mandant, id));
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement gespraech = verbindung.prepareStatement("""
                     insert into %s.chat_gespraech
                         (id, benutzer, titel, modus, erstellt, geaendert, verlauf_vollstaendig)
                     values (?, ?, ?, 'ARCHIV', ?, ?, true)
                     """.formatted(mandant.schema()));
             PreparedStatement nachricht = verbindung.prepareStatement("""
                     insert into %s.chat_nachricht (gespraech_id, rolle, inhalt, zeit)
                     values (?, 'BENUTZER', ?, ?)
                     """.formatted(mandant.schema()))) {
            gespraech.setObject(1, id);
            gespraech.setString(2, benutzer);
            gespraech.setString(3, titel);
            gespraech.setTimestamp(4, Timestamp.from(geaendert));
            gespraech.setTimestamp(5, Timestamp.from(geaendert));
            gespraech.executeUpdate();
            for (int i = 0; i < nachrichten; i++) {
                nachricht.setObject(1, id);
                nachricht.setString(2, chatInhalt(i));
                nachricht.setTimestamp(3, Timestamp.from(geaendert.plusSeconds(i)));
                nachricht.addBatch();
            }
            nachricht.executeBatch();
        }
        return id;
    }

    private MessungChatListe chatListe(String benutzer) {
        String messungId = UUID.randomUUID().toString();
        Response antwort = given().header(ListenAbfragenMessFilter.ANFRAGE_HEADER, messungId)
                .auth().oauth2(Testanmeldung.token(benutzer)).get("/api/v1/chat/gespraeche");
        antwort.then().statusCode(200);
        return new MessungChatListe(antwort.jsonPath().getList("id", String.class),
                antwort.jsonPath().getList("titel", String.class),
                Long.parseLong(antwort.getHeader(ListenAbfragenMessFilter.ANZAHL_HEADER)));
    }

    private MessungChatVerlauf chatVerlauf(String benutzer, UUID gespraech) {
        String messungId = UUID.randomUUID().toString();
        Response antwort = given().header(ListenAbfragenMessFilter.ANFRAGE_HEADER, messungId)
                .auth().oauth2(Testanmeldung.token(benutzer))
                .get("/api/v1/chat/gespraeche/" + gespraech);
        antwort.then().statusCode(200);
        return new MessungChatVerlauf(antwort.jsonPath().getList("nachrichten.inhalt", String.class),
                Long.parseLong(antwort.getHeader(ListenAbfragenMessFilter.ANZAHL_HEADER)));
    }

    private String chatTitel(int index) {
        return "listenprobe-" + lauf + "-chat-" + index;
    }

    private List<String> chatTitel(int anzahl, int abIndex) {
        return java.util.stream.IntStream.range(abIndex, abIndex + anzahl).mapToObj(this::chatTitel).toList();
    }

    private String chatInhalt(int index) {
        return "listenprobe-" + lauf + "-frage-" + index;
    }

    private List<String> chatInhalte(int anzahl) {
        return java.util.stream.IntStream.range(0, anzahl).mapToObj(this::chatInhalt).toList();
    }

    private static java.util.stream.Stream<String> seitenIds(Object wert) {
        if (!(wert instanceof List<?> seiten)) {
            return java.util.stream.Stream.empty();
        }
        return seiten.stream()
                .map(seite -> seite instanceof Map<?, ?> map ? map.get("id") : null)
                .filter(java.util.Objects::nonNull)
                .map(Object::toString);
    }

    private MessungWebsite websiteListe(String token, String ausgabe) {
        String messungId = UUID.randomUUID().toString();
        Response antwort = given().header(ListenAbfragenMessFilter.ANFRAGE_HEADER, messungId)
                .header("Authorization", "Bearer " + token).header("X-Archiv-Zugriff", "oeffentlich")
                .queryParam("ausgabe", ausgabe).queryParam("pro_seite", 100).queryParam("sortierung", "titel")
                .get("/public/v1/dokumente");
        antwort.then().statusCode(200);
        List<String> titel = antwort.jsonPath().getList("eintraege.titel");
        return new MessungWebsite(titel.size(), antwort.jsonPath().getInt("gesamt"), titel,
                Long.parseLong(antwort.getHeader(ListenAbfragenMessFilter.ANZAHL_HEADER)));
    }

    private MessungWebsuche websiteSuche(String token, String ausgabe) {
        String messungId = UUID.randomUUID().toString();
        Response antwort = given().header(ListenAbfragenMessFilter.ANFRAGE_HEADER, messungId)
                .header("Authorization", "Bearer " + token).header("X-Archiv-Zugriff", "oeffentlich")
                .queryParam("q", "Suchtext").queryParam("ausgabe", ausgabe).get("/public/v1/suche");
        antwort.then().statusCode(200);
        return new MessungWebsuche(antwort.jsonPath().getList("treffer").size(),
                antwort.jsonPath().getList("treffer.titel"),
                antwort.jsonPath().getBoolean("degradiert"),
                Long.parseLong(antwort.getHeader(ListenAbfragenMessFilter.ANZAHL_HEADER)));
    }

    private List<UUID> kontakteAnlegen(int anzahl) {
        List<UUID> ids = new ArrayList<>();
        for (int i = 0; i < anzahl; i++) {
            Response erstellt = given().auth().oauth2(Testanmeldung.token("inhaber-urinet"))
                    .contentType("application/json")
                    .body(java.util.Map.of("typ", "ORGANISATION", "name", "Listenprobe " + lauf + " " + i))
                    .post("/api/v1/kontakte");
            erstellt.then().statusCode(201);
            UUID id = UUID.fromString(erstellt.jsonPath().getString("id"));
            kontaktIds.add(id);
            ids.add(id);
        }
        return ids;
    }

    private UUID importAnlegen(int zeilen, List<UUID> kontakte) throws SQLException {
        UUID id = UUID.randomUUID();
        importIds.add(id);
        String schema = URINET.schema();
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement laufEinfuegen = verbindung.prepareStatement("""
                     insert into %s.import_lauf
                         (id, art, vollexport, dateiname, sha256, zeichensatz, trennzeichen, kopfzeile, zeilen,
                          fehler, status, benutzer, erstellt, neu, geaendert, unveraendert, dubletten, inaktiv)
                     values (?, 'kontakt', false, ?, ?, 'UTF-8', ';', '[\"name\"]'::jsonb, ?, 0, 'VORSCHAU',
                             ?, now(), ?, 0, 0, 0, 0)
                     """.formatted(schema));
             PreparedStatement zeileEinfuegen = verbindung.prepareStatement("""
                     insert into %s.import_zeile (lauf_id, nr, daten, ergebnis, kontakt_id)
                     values (?, ?, ?::jsonb, 'NEU', ?)
                     """.formatted(schema))) {
            laufEinfuegen.setObject(1, id);
            laufEinfuegen.setString(2, "listenprobe-" + lauf + ".csv");
            laufEinfuegen.setString(3, lauf.repeat(2));
            laufEinfuegen.setInt(4, zeilen);
            laufEinfuegen.setString(5, Testanmeldung.sub("inhaber-urinet"));
            laufEinfuegen.setInt(6, zeilen);
            laufEinfuegen.executeUpdate();
            for (int i = 0; i < zeilen; i++) {
                zeileEinfuegen.setObject(1, id);
                zeileEinfuegen.setInt(2, i + 1);
                zeileEinfuegen.setString(3, "{\"werte\":[\"Listenprobe " + i + "\"]}");
                zeileEinfuegen.setObject(4, kontakte.get(i));
                zeileEinfuegen.addBatch();
            }
            zeileEinfuegen.executeBatch();
        }
        return id;
    }

    private MessungImport messenImport(UUID id) {
        String messungId = UUID.randomUUID().toString();
        Response antwort = given().header(ListenAbfragenMessFilter.ANFRAGE_HEADER, messungId)
                .auth().oauth2(Testanmeldung.token("inhaber-urinet"))
                .queryParam("seite", 0).queryParam("groesse", 100)
                .get("/api/v1/importe/" + id);
        antwort.then().statusCode(200);
        return new MessungImport(antwort.jsonPath().getList("eintraege").size(),
                antwort.jsonPath().getMap("kontakte").size(),
                Long.parseLong(antwort.getHeader(ListenAbfragenMessFilter.ANZAHL_HEADER)));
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

    private record Messung(int seiten, int dokumente, long abfragen) {
    }

    private record MessungImport(int zeilen, int kontakte, long abfragen) {
    }

    private record MessungWebsite(int eintraege, int gesamt, List<String> titel, long abfragen) {
    }

    private record MessungWebsuche(int treffer, List<String> titel, boolean degradiert, long abfragen) {
    }

    private record MessungFeed(int eintraege, List<String> referenzen, String cursor, long abfragen) {
    }

    private record MessungExport(List<String> ids, long abfragen) {
    }

    private record MessungWissenEntwurf(List<String> ids, long abfragen) {
    }

    private record MessungWissenIndex(long gesamt, List<String> ids, long abfragen) {
    }

    private record MessungVollstaendigkeit(int jahr, int kategorien, long abfragen) {
    }

    private record MessungSteuerListe(List<String> ids, long abfragen) {
    }

    private record MessungSteuerHistorie(List<Integer> versionen, long abfragen) {
    }

    private record MessungChatListe(List<String> ids, List<String> titel, long abfragen) {
    }

    private record MessungChatVerlauf(List<String> inhalte, long abfragen) {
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
