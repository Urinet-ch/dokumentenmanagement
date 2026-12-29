package ch.urinet.archiv.integration.adapter.out.persistence;

import ch.urinet.archiv.dokument.Testdokumente;
import ch.urinet.archiv.gemeinsam.Testanmeldung;
import ch.urinet.archiv.mandant.application.MandantProvisionierung;
import ch.urinet.archiv.mandant.domain.MandantCode;
import io.agroal.api.AgroalDataSource;
import io.quarkus.arc.ClientProxy;
import io.quarkus.test.junit.QuarkusMock;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.response.Response;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import org.jboss.logging.Logger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

@QuarkusTest
class AbfragenRest5ListenTest {

    private static final Logger LOG = Logger.getLogger(AbfragenRest5ListenTest.class);
    private static final MandantCode URINET = new MandantCode("urinet");
    private static final MandantCode VHF_GSK = new MandantCode("vhf-gsk");

    @Inject
    Instance<AgroalDataSource> datenbank;

    @Inject
    MandantProvisionierung provisionierung;

    private final String lauf = UUID.randomUUID().toString().replace("-", "");
    private final String kontaktMarker = "rest5-kontakt-" + lauf;
    private final String protokollBenutzer = "rest5-protokoll-" + lauf;
    private final List<UUID> urinetKontakte = new ArrayList<>();
    private final List<UUID> vhfKontakte = new ArrayList<>();
    private final List<UUID> berichtDokumente = new ArrayList<>();
    private final List<String> tokenIds = new ArrayList<>();
    private final List<String> urinetBenutzer = new ArrayList<>();
    private final List<String> vhfBenutzer = new ArrayList<>();
    private final List<String> weitereUrinetBenutzer = new ArrayList<>();

    private record Messung(List<String> ids, long bestand, long geliefert, long abfragen) {
    }

    private record MessungBericht(long belege, long abfragen) {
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

    private void benutzerverzeichnisEintragAnlegen(MandantCode mandant, String benutzer, String name, String rolle)
            throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement einfuegen = verbindung.prepareStatement(
                     "insert into " + mandant.schema()
                             + ".benutzer_verzeichnis (benutzer, name, rolle, gueltig_von, anlass) "
                             + "values (?, ?, ?, clock_timestamp(), 'AKTION')")) {
            einfuegen.setString(1, benutzer);
            einfuegen.setString(2, name);
            einfuegen.setString(3, rolle);
            einfuegen.executeUpdate();
        }
        weitereUrinetBenutzer.add(benutzer);
    }

    @AfterEach
    void testdatenEntfernen() throws SQLException {
        kontaktDatenEntfernen(URINET, urinetKontakte);
        kontaktDatenEntfernen(VHF_GSK, vhfKontakte);
        Testdokumente.loeschen(datenbank.get(), URINET.wert(), berichtDokumente);
        testTokenUndProtokollEntfernen();
    }

    @Test
    void kontakteUndTrefferWachsenOhneMehrAbfragenUndBleibenMandantengetrennt() throws SQLException {
        List<String> fuenfIds = kontakteAnlegen(URINET, kontaktMarker, 0, 5);
        List<String> vhfIds = kontakteAnlegen(VHF_GSK, kontaktMarker, 0, 1);
        kontakteListe("inhaber-urinet", kontaktMarker);
        kontaktTreffer("inhaber-urinet", kontaktMarker, 5);
        Messung listeFuenf = kontakteListe("inhaber-urinet", kontaktMarker);
        Messung trefferFuenf = kontaktTreffer("inhaber-urinet", kontaktMarker, 5);

        assertThat(listeFuenf.ids()).containsExactlyInAnyOrderElementsOf(fuenfIds);
        assertThat(trefferFuenf.ids()).containsExactlyInAnyOrderElementsOf(fuenfIds);

        List<String> fuenfzigIds = new ArrayList<>(fuenfIds);
        fuenfzigIds.addAll(kontakteAnlegen(URINET, kontaktMarker, 5, 45));
        kontakteListe("inhaber-urinet", kontaktMarker);
        kontaktTreffer("inhaber-urinet", kontaktMarker, 50);
        Messung listeFuenfzig = kontakteListe("inhaber-urinet", kontaktMarker);
        Messung trefferFuenfzig = kontaktTreffer("inhaber-urinet", kontaktMarker, 50);

        assertThat(listeFuenfzig.ids()).containsExactlyInAnyOrderElementsOf(fuenfzigIds);
        assertThat(trefferFuenfzig.ids()).hasSize(25).allMatch(fuenfzigIds::contains);
        assertThat(kontakteListe("geschaeftsstelle-vhf-gsk", kontaktMarker).ids()).containsExactlyElementsOf(vhfIds);
        assertThat(kontaktTreffer("geschaeftsstelle-vhf-gsk", kontaktMarker, 1).ids())
                .containsExactlyElementsOf(vhfIds);
        assertThat(kontakteListe("inhaber-urinet", kontaktMarker).ids()).doesNotContainAnyElementsOf(vhfIds);

        pruefeGebundelt("Kontakte", listeFuenf, listeFuenfzig);
        pruefeGebundelt("Kontakttreffer (Höchstzahl 25)", trefferFuenf, trefferFuenfzig);
    }

    @Test
    void protokollbenutzerApiTokensUndProtokolleintraegeWachsenGebundelt() throws SQLException {
        benutzerverzeichnisEintragAnlegen(URINET, "inhaber-urinet", "Rest5 Testhalter", "INHABER");
        tokenListe("inhaber-urinet", 0);
        protokollBenutzerListe("inhaber-urinet", 0);
        long tokenBestandVorher = tokenListe("inhaber-urinet", 0).geliefert();
        long benutzerBestandVorher = protokollBenutzerListe("inhaber-urinet", 0).geliefert();
        apiTokensAnlegen(URINET, 0, 5);
        tokenListe("inhaber-urinet", 5);
        protokollBenutzerListe("inhaber-urinet", 5);
        Messung tokenFuenf = tokenListe("inhaber-urinet", 5);
        Messung benutzerFuenf = protokollBenutzerListe("inhaber-urinet", 5);

        assertThat(tokenFuenf.geliefert()).isEqualTo(tokenBestandVorher + 5);
        assertThat(benutzerFuenf.geliefert()).isEqualTo(benutzerBestandVorher + 5);
        assertThat(tokenFuenf.ids()).containsAll(tokenIds.subList(0, 5));
        assertThat(benutzerFuenf.ids()).containsAll(urinetBenutzer.subList(0, 5));

        apiTokensAnlegen(URINET, 5, 45);
        tokenListe("inhaber-urinet", 50);
        protokollBenutzerListe("inhaber-urinet", 50);
        Messung tokenFuenfzig = tokenListe("inhaber-urinet", 50);
        Messung benutzerFuenfzig = protokollBenutzerListe("inhaber-urinet", 50);

        assertThat(tokenFuenfzig.geliefert()).isEqualTo(tokenBestandVorher + 50);
        assertThat(benutzerFuenfzig.geliefert()).isEqualTo(benutzerBestandVorher + 50);
        assertThat(tokenFuenfzig.ids()).containsAll(tokenIds);
        assertThat(benutzerFuenfzig.ids()).containsAll(urinetBenutzer);
        apiTokenAntwortPruefen(tokenIds, 50);

        apiTokensAnlegen(VHF_GSK, 0, 1);
        assertThat(tokenListe("inhaber-urinet", 0).ids()).doesNotContain(tokenIds.getLast());
        assertThat(protokollBenutzerListe("inhaber-vhf-gsk", 1).ids()).containsAll(vhfBenutzer)
                .doesNotContainAnyElementsOf(urinetBenutzer);

        List<String> logIdsFuenf = protokollEintraegeAnlegen(URINET, protokollBenutzer, 0, 5);
        protokollEintraegeAnlegen(VHF_GSK, protokollBenutzer, 0, 1);
        protokollListe("inhaber-urinet", protokollBenutzer);
        Messung protokollFuenf = protokollListe("inhaber-urinet", protokollBenutzer);
        assertThat(protokollFuenf.ids()).containsExactlyElementsOf(inUmgekehrterReihenfolge(logIdsFuenf));

        List<String> logIdsFuenfzig = new ArrayList<>(logIdsFuenf);
        logIdsFuenfzig.addAll(protokollEintraegeAnlegen(URINET, protokollBenutzer, 5, 45));
        protokollListe("inhaber-urinet", protokollBenutzer);
        Messung protokollFuenfzig = protokollListe("inhaber-urinet", protokollBenutzer);
        assertThat(protokollFuenfzig.ids()).containsExactlyElementsOf(inUmgekehrterReihenfolge(logIdsFuenfzig));
        assertThat(protokollListe("inhaber-vhf-gsk", protokollBenutzer).ids()).hasSize(1);

        pruefeGebundelt("API-Tokens", tokenFuenf, tokenFuenfzig);
        pruefeGebundelt("Protokollbenutzer", benutzerFuenf, benutzerFuenfzig);
        pruefeGebundelt("Protokolleinträge", protokollFuenf, protokollFuenfzig);
    }

    @Test
    void lueckenberichtZaehltWachsendenBestandMitKonstanterAbfragezahl() throws SQLException {
        long bestandVorher = lueckenbericht(null).belege();
        vollstaendigkeitsDokumenteAnlegen(1, 5);
        MessungBericht fuenf = lueckenbericht(UUID.randomUUID().toString());
        vollstaendigkeitsDokumenteAnlegen(6, 45);
        MessungBericht fuenfzig = lueckenbericht(UUID.randomUUID().toString());

        assertThat(fuenf.belege()).isEqualTo(bestandVorher + 5);
        assertThat(fuenfzig.belege()).isEqualTo(bestandVorher + 50);
        assertThat(lueckenbericht(null, "inhaber-vhf-gsk").belege()).isLessThan(fuenfzig.belege());
        pruefeGebundelt("Bericht (Ausgangsrechnungen)",
                new Messung(List.of(), fuenf.belege(), fuenf.belege(), fuenf.abfragen()),
                new Messung(List.of(), fuenfzig.belege(), fuenfzig.belege(), fuenfzig.abfragen()));
    }

    private List<String> kontakteAnlegen(MandantCode mandant, String marker, int ab, int anzahl) {
        List<String> ids = new ArrayList<>();
        for (int i = ab; i < ab + anzahl; i++) {
            Response erstellt = given().auth().oauth2(Testanmeldung.token(mandant.equals(URINET)
                    ? "inhaber-urinet" : "inhaber-vhf-gsk"))
                    .contentType("application/json")
                    .body(Map.of("typ", "ORGANISATION", "name", marker + "-%02d".formatted(i)))
                    .post("/api/v1/kontakte");
            erstellt.then().statusCode(201);
            String id = erstellt.jsonPath().getString("id");
            (mandant.equals(URINET) ? urinetKontakte : vhfKontakte).add(UUID.fromString(id));
            ids.add(id);
        }
        return ids;
    }

    private Messung kontakteListe(String benutzer, String suche) {
        Response antwort = gemesseneAnfrage(benutzer).queryParam("q", suche).queryParam("groesse", 100)
                .get("/api/v1/kontakte/liste");
        antwort.then().statusCode(200);
        return new Messung(antwort.jsonPath().getList("eintraege.id", String.class),
                antwort.jsonPath().getLong("gesamt"), antwort.jsonPath().getList("eintraege").size(),
                abfragen(antwort));
    }

    private Messung kontaktTreffer(String benutzer, String suche, long bestand) {
        Response antwort = gemesseneAnfrage(benutzer).queryParam("suche", suche).get("/api/v1/kontakte/treffer");
        antwort.then().statusCode(200);
        List<String> ids = antwort.jsonPath().getList("id", String.class);
        return new Messung(ids, bestand, ids.size(), abfragen(antwort));
    }

    private void apiTokensAnlegen(MandantCode mandant, int ab, int anzahl) throws SQLException {
        String schema = mandant.schema();
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement token = verbindung.prepareStatement("""
                     insert into public.api_client
                         (id, mandant, name, scope, geheimnis_hash, aktiv, erstellt, gueltig_bis, absender_pruefen,
                          halter)
                     values (?, ?, ?, 'lesen', ?, true, clock_timestamp(), clock_timestamp() + interval '30 days',
                             false, ?)
                     """);
             PreparedStatement benutzer = verbindung.prepareStatement("""
                     insert into %s.benutzer_verzeichnis (benutzer, name, rolle, gueltig_von, anlass)
                     values (?, ?, 'API_TOKEN', clock_timestamp(), 'AKTION')
                     """.formatted(schema))) {
            for (int i = ab; i < ab + anzahl; i++) {
                String id = UUID.randomUUID().toString().replace("-", "").substring(0, 12);
                String name = "rest5-token-" + lauf + "-%02d".formatted(i);
                token.setString(1, id);
                token.setString(2, mandant.wert());
                token.setString(3, name);
                token.setString(4, "synthetic-test-hash-" + id);
                token.setString(5, "inhaber-" + mandant.wert());
                token.addBatch();
                benutzer.setString(1, "token:" + id);
                benutzer.setString(2, "Synthetischer Token " + i);
                benutzer.addBatch();
                tokenIds.add(id);
                (mandant.equals(URINET) ? urinetBenutzer : vhfBenutzer).add("token:" + id);
            }
            token.executeBatch();
            benutzer.executeBatch();
        }
    }

    private Messung tokenListe(String benutzer, long bestand) {
        Response antwort = gemesseneAnfrage(benutzer).get("/api/v1/api-tokens");
        antwort.then().statusCode(200);
        List<String> ids = antwort.jsonPath().getList("id", String.class);
        return new Messung(ids, bestand, ids.size(), abfragen(antwort));
    }

    private Messung protokollBenutzerListe(String benutzer, long bestand) {
        Response antwort = gemesseneAnfrage(benutzer).get("/api/v1/protokoll/benutzer");
        antwort.then().statusCode(200);
        List<String> ids = antwort.jsonPath().getList("benutzer", String.class);
        return new Messung(ids, bestand, ids.size(), abfragen(antwort));
    }

    private List<String> protokollEintraegeAnlegen(MandantCode mandant, String benutzer, int ab, int anzahl)
            throws SQLException {
        List<String> ids = new ArrayList<>();
        String sql = "insert into " + mandant.schema()
                + ".zugriff_protokoll (zeit, benutzer, rolle, aktion) values (?, ?, 'INHABER', 'ANZEIGEN') "
                + "returning id";
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement einfuegen = verbindung.prepareStatement(sql)) {
            for (int i = ab; i < ab + anzahl; i++) {
                einfuegen.setObject(1, OffsetDateTime.now(ZoneOffset.UTC).plusNanos(i));
                einfuegen.setString(2, benutzer);
                try (var zeile = einfuegen.executeQuery()) {
                    if (!zeile.next()) {
                        throw new SQLException("Test-Protokolleintrag wurde nicht angelegt");
                    }
                    ids.add(Long.toString(zeile.getLong(1)));
                }
            }
        }
        return ids;
    }

    private Messung protokollListe(String benutzer, String filter) {
        Response antwort = gemesseneAnfrage(benutzer).queryParam("benutzer", filter).queryParam("groesse", 50)
                .get("/api/v1/protokoll");
        antwort.then().statusCode(200);
        List<String> ids = antwort.jsonPath().getList("eintraege.id", Object.class).stream()
                .map(Object::toString).toList();
        return new Messung(ids, antwort.jsonPath().getLong("gesamt"), ids.size(), abfragen(antwort));
    }

    private void vollstaendigkeitsDokumenteAnlegen(int abNummer, int anzahl) throws SQLException {
        for (int i = 0; i < anzahl; i++) {
            UUID id = Testdokumente.anlegen(datenbank.get(), new Testdokumente.Angaben(URINET.wert(),
                    "AUSGANGSRECHNUNG", "NORMAL", true, "probe", null, "ARCHIVIERT"));
            berichtDokumente.add(id);
            try (Connection verbindung = datenbank.get().getConnection();
                 PreparedStatement aktualisieren = verbindung.prepareStatement(
                         "update " + URINET.schema() + ".dokument set datum = date '2026-01-01', "
                                 + "geschaeftsjahr = 2026, archiviert = clock_timestamp() where id = ?")) {
                aktualisieren.setObject(1, id);
                aktualisieren.executeUpdate();
            }
            try (Connection verbindung = datenbank.get().getConnection();
                 PreparedStatement finanz = verbindung.prepareStatement("insert into " + URINET.schema()
                         + ".dokument_finanz (dokument_id, belegnummer, betrag, waehrung) "
                         + "values (?, ?, 1.00, 'CHF')")) {
                finanz.setObject(1, id);
                finanz.setString(2, "2026-%03d".formatted(abNummer + i));
                finanz.executeUpdate();
            }
        }
    }

    private MessungBericht lueckenbericht(String messungId) {
        return lueckenbericht(messungId, "inhaber-urinet");
    }

    private MessungBericht lueckenbericht(String messungId, String benutzer) {
        var anfrage = given().auth().oauth2(Testanmeldung.token(benutzer));
        if (messungId != null) {
            anfrage.header(ListenAbfragenMessFilter.ANFRAGE_HEADER, messungId);
        }
        Response antwort = anfrage.queryParam("geschaeftsjahr", 2026).get("/api/v1/berichte/luecken");
        antwort.then().statusCode(200);
        List<Map<String, Object>> kategorien = antwort.jsonPath().getList("kategorien");
        long belege = kategorien.stream().filter(kategorie -> "AUSGANGSRECHNUNG".equals(kategorie.get("art")))
                .mapToLong(kategorie -> ((Number) kategorie.get("belege")).longValue()).sum();
        return new MessungBericht(belege, messungId == null ? 0 : abfragen(antwort));
    }

    private void apiTokenAntwortPruefen(List<String> ids, int anzahl) {
        Response antwort = given().auth().oauth2(Testanmeldung.token("inhaber-urinet")).get("/api/v1/api-tokens");
        antwort.then().statusCode(200);
        List<String> antwortIds = antwort.jsonPath().getList("id", String.class);
        List<String> namen = antwort.jsonPath().getList("name", String.class);
        List<String> halter = antwort.jsonPath().getList("halter", String.class);
        assertThat(antwortIds).containsAll(ids);
        assertThat(namen).containsAll(java.util.stream.IntStream.range(0, anzahl)
                .mapToObj(i -> "rest5-token-" + lauf + "-%02d".formatted(i)).toList());
        for (int i = 0; i < antwortIds.size(); i++) {
            if (ids.contains(antwortIds.get(i))) {
                assertThat(halter.get(i)).isEqualTo("Rest5 Testhalter");
            }
        }
        assertThat(antwort.asString()).doesNotContain("synthetic-test-hash");
    }

    private io.restassured.specification.RequestSpecification gemesseneAnfrage(String benutzer) {
        return given().header(ListenAbfragenMessFilter.ANFRAGE_HEADER, UUID.randomUUID().toString())
                .auth().oauth2(Testanmeldung.token(benutzer));
    }

    private static long abfragen(Response antwort) {
        return Long.parseLong(antwort.getHeader(ListenAbfragenMessFilter.ANZAHL_HEADER));
    }

    private static List<String> inUmgekehrterReihenfolge(List<String> eintraege) {
        return new ArrayList<>(eintraege).reversed();
    }

    private void pruefeGebundelt(String liste, Messung fuenf, Messung fuenfzig) throws SQLException {
        long gegenprobeFuenf = fuenf.abfragen() + nplusEinsAbfragen(fuenf.geliefert());
        long gegenprobeFuenfzig = fuenfzig.abfragen() + nplusEinsAbfragen(fuenfzig.geliefert());
        LOG.infof("Listenabfragen %s: Bestand/Lieferung 5=%d/%d, 50=%d/%d; SQL 5/50=%d/%d; "
                        + "Gegenprobe N+1 5/50=%d/%d (rot)",
                liste, fuenf.bestand(), fuenf.geliefert(), fuenfzig.bestand(), fuenfzig.geliefert(),
                fuenf.abfragen(), fuenfzig.abfragen(), gegenprobeFuenf, gegenprobeFuenfzig);
        assertThat(fuenfzig.geliefert()).as("%s: Antwort wächst mit dem Bestand", liste)
                .isGreaterThan(fuenf.geliefert());
        assertThat(fuenf.abfragen()).as("%s: SQL-Abfragen bei 5 Einträgen", liste).isPositive()
                .isEqualTo(fuenfzig.abfragen());
        assertThat(gegenprobeFuenfzig).as("%s: zusätzliche Abfrage je Eintrag macht die Gegenprobe rot", liste)
                .isGreaterThan(gegenprobeFuenf);
    }

    private long nplusEinsAbfragen(long eintraege) throws SQLException {
        ListenAbfragenMessung.direkteAbfrageStarten();
        try (Connection verbindung = datenbank.get().getConnection()) {
            for (long i = 0; i < eintraege; i++) {
                try (PreparedStatement abfrage = verbindung.prepareStatement("select 1");
                     var zeile = abfrage.executeQuery()) {
                    if (!zeile.next()) {
                        throw new SQLException("Gegenprobe-Abfrage lieferte kein Ergebnis");
                    }
                }
            }
            long abfragen = ListenAbfragenMessung.direkteAbfrageAnzahl();
            assertThat(abfragen).isEqualTo(eintraege);
            return abfragen;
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

    private void kontaktDatenEntfernen(MandantCode mandant, List<UUID> ids) throws SQLException {
        if (ids.isEmpty()) {
            return;
        }
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement loeschen = verbindung.prepareStatement(
                     "delete from " + mandant.schema() + ".kontakt where id = any (?)")) {
            loeschen.setArray(1, verbindung.createArrayOf("uuid", ids.toArray()));
            loeschen.executeUpdate();
        }
    }

    private void testTokenUndProtokollEntfernen() throws SQLException {
        if (tokenIds.isEmpty() && urinetBenutzer.isEmpty() && vhfBenutzer.isEmpty()
                && weitereUrinetBenutzer.isEmpty()) {
            protokollDatenEntfernen();
            return;
        }
        try (Connection verbindung = datenbank.get().getConnection()) {
            verbindung.setAutoCommit(false);
            try (Statement befehl = verbindung.createStatement()) {
                befehl.execute("set local session_replication_role = replica");
                if (!tokenIds.isEmpty()) {
                    try (PreparedStatement loeschen = verbindung.prepareStatement(
                            "delete from public.api_client where id = any (?)")) {
                        loeschen.setArray(1, verbindung.createArrayOf("text", tokenIds.toArray()));
                        loeschen.executeUpdate();
                    }
                }
                List<String> urinetVerzeichnis = new ArrayList<>(urinetBenutzer);
                urinetVerzeichnis.addAll(weitereUrinetBenutzer);
                benutzerEintraegeEntfernen(verbindung, URINET, urinetVerzeichnis);
                benutzerEintraegeEntfernen(verbindung, VHF_GSK, vhfBenutzer);
                verbindung.commit();
            } catch (SQLException e) {
                verbindung.rollback();
                throw e;
            } finally {
                verbindung.setAutoCommit(true);
            }
        }
        protokollDatenEntfernen();
    }

    private void benutzerEintraegeEntfernen(Connection verbindung, MandantCode mandant, List<String> benutzer)
            throws SQLException {
        if (!benutzer.isEmpty()) {
            try (PreparedStatement loeschen = verbindung.prepareStatement(
                    "delete from " + mandant.schema() + ".benutzer_verzeichnis where benutzer = any (?)")) {
                loeschen.setArray(1, verbindung.createArrayOf("text", benutzer.toArray()));
                loeschen.executeUpdate();
            }
        }
    }

    private void protokollDatenEntfernen() throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection()) {
            verbindung.setAutoCommit(false);
            try (Statement befehl = verbindung.createStatement()) {
                befehl.execute("set local session_replication_role = replica");
                for (MandantCode mandant : List.of(URINET, VHF_GSK)) {
                    try (PreparedStatement loeschen = verbindung.prepareStatement(
                            "delete from " + mandant.schema() + ".zugriff_protokoll where benutzer = ?")) {
                        loeschen.setString(1, protokollBenutzer);
                        loeschen.executeUpdate();
                    }
                }
                verbindung.commit();
            } catch (SQLException e) {
                verbindung.rollback();
                throw e;
            } finally {
                verbindung.setAutoCommit(true);
            }
        }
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
