package ch.urinet.archiv.stapel;

import ch.urinet.archiv.ablage.TestAblage;
import ch.urinet.archiv.dokument.Testdokumente;
import ch.urinet.archiv.gemeinsam.Testanmeldung;
import ch.urinet.archiv.konfiguration.application.KonfigurationCache;
import ch.urinet.archiv.mandant.application.MandantProvisionierung;
import ch.urinet.archiv.mandant.domain.MandantCode;
import io.agroal.api.AgroalDataSource;
import io.cucumber.java.After;
import io.cucumber.java.de.Angenommen;
import io.cucumber.java.de.Dann;
import io.cucumber.java.de.Wenn;
import io.restassured.response.Response;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;

import java.security.MessageDigest;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertAll;

public class StapelWebSchritte {

    private static final MandantCode URINET = new MandantCode("urinet");
    private static final MandantCode VHF_GSK = new MandantCode("vhf-gsk");
    private static final String VORSCHAU_TEST_IP = "192.0.2.42";

    @Inject
    MandantProvisionierung provisionierung;

    @Inject
    Instance<AgroalDataSource> datenbank;

    @Inject
    KonfigurationCache konfigurationCache;

    private final UUID urinetStapel = UUID.randomUUID();
    private final UUID vhfStapel = UUID.randomUUID();
    private final Map<String, Long> protokollStand = new HashMap<>();
    private Response antwort;
    private boolean testmandantenBereit;
    private UUID stapelDokument;
    private UUID vhfStapelDokument;
    private String originalSchluessel;
    private String vhfOriginalSchluessel;
    private String vorschauMandant;
    private String vorschauBenutzer;
    private UUID vorschauStapel;
    private UUID vorschauDokument;
    private Instant protokollZeitpunkt;
    private int steuerjahr;
    private boolean jahresfreigabeAktiv;
    private int konfigurationsversion;

    @Angenommen("Web-Stapel für beide Testmandanten liegen vor")
    public void stapelVorbereiten() throws SQLException {
        testmandantenBereit = true;
        stapelEintragen(URINET, urinetStapel, "ANGEHALTEN", true);
        stapelEintragen(VHF_GSK, vhfStapel, "ANGEHALTEN", false);
    }

    @Angenommen("das Original des urinet Stapels ist für die Vorschau hinterlegt")
    public void vorschauOriginalHinterlegen() throws Exception {
        originalHinterlegen("urinet", urinetStapel);
    }

    @Angenommen("das Original des vhf-gsk Stapels ist für die Vorschau hinterlegt")
    public void vhfVorschauOriginalHinterlegen() throws Exception {
        originalHinterlegen("vhf-gsk", vhfStapel);
    }

    @Angenommen("ein archiviertes Dokument verweist auf den urinet Stapel")
    public void stapelDokumentAnlegen() throws SQLException {
        stapelDokument = Testdokumente.anlegen(datenbank.get(), new Testdokumente.Angaben("urinet", "QUITTUNG",
                "NORMAL", true, "probe", null, "ARCHIVIERT"));
        try (Connection verbindung = datenbank.get().getConnection(); PreparedStatement aendern =
                verbindung.prepareStatement("""
                        update m_urinet.dokument set stapel_id = ?, stapel_von = 1, stapel_bis = 1 where id = ?
                        """)) {
            aendern.setObject(1, urinetStapel);
            aendern.setObject(2, stapelDokument);
            assertThat(aendern.executeUpdate()).isEqualTo(1);
        }
    }

    @Angenommen("die Vorschauseite verweist auf ein archiviertes Dokument")
    public void vorschauseiteDokumentAnlegen() throws SQLException {
        vorschauseiteDokumentAnlegen("urinet", true);
    }

    @Angenommen("die Vorschauseite von «{word}» verweist auf ein bestätigtes Dokument")
    public void vorschauseiteBestaetigtesDokumentAnlegen(String mandant) throws SQLException {
        vorschauseiteDokumentAnlegen(mandant, true);
    }

    @Angenommen("die Vorschauseite von «{word}» verweist auf ein unbestätigtes Dokument")
    public void vorschauseiteUnbestaetigtesDokumentAnlegen(String mandant) throws SQLException {
        vorschauseiteDokumentAnlegen(mandant, false);
    }

    @Angenommen("die Vorschauseite hat keinen Dokumentverweis")
    public void vorschauseiteOhneDokumentverweis() throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection(); PreparedStatement aendern =
                verbindung.prepareStatement("""
                        update m_urinet.stapel_seite
                        set dokument_id = null, seite_im_dokument = null
                        where stapel_id = ? and nr = 1
                        """)) {
            aendern.setObject(1, urinetStapel);
            assertThat(aendern.executeUpdate()).isEqualTo(1);
        }
    }

    @Wenn("«{word}» die Stapel des Mandanten abruft")
    public void stapelAbrufen(String benutzer) {
        antwort = given().auth().oauth2(Testanmeldung.token(benutzer)).when().get("/api/v1/stapel");
    }

    @Dann("ist nur der Stapel des eigenen Mandanten sichtbar")
    public void eigenerStapelSichtbar() {
        antwort.then().statusCode(200);
        assertThat(antwort.jsonPath().getList("id", String.class)).containsExactly(urinetStapel.toString());
    }

    @Wenn("«{word}» das Protokoll des eigenen Stapels abruft")
    public void eigenesProtokollAbrufen(String benutzer) {
        antwort = given().auth().oauth2(Testanmeldung.token(benutzer)).when()
                .get("/api/v1/stapel/" + urinetStapel);
    }

    @Wenn("«{word}» das Dokument mit Stapelverweis abruft")
    public void dokumentMitStapelverweisAbrufen(String benutzer) {
        antwort = given().auth().oauth2(Testanmeldung.token(benutzer)).when()
                .get("/api/v1/dokumente/" + stapelDokument);
    }

    @Dann("enthält das Dokument den Stapelverweis")
    public void dokumentDtoEnthaeltStapelId() {
        antwort.then().statusCode(200);
        assertThat(antwort.jsonPath().getString("stapelId")).isEqualTo(urinetStapel.toString());
    }

    @Wenn("«{word}» das Protokoll des fremden Stapels abruft")
    public void fremdesProtokollAbrufen(String benutzer) {
        antwort = given().auth().oauth2(Testanmeldung.token(benutzer)).when()
                .get("/api/v1/stapel/" + vhfStapel);
    }

    @Wenn("«{word}» die Vorschau des fremden Stapels abruft")
    public void fremdeVorschauAbrufen(String benutzer) {
        antwort = given().auth().oauth2(Testanmeldung.token(benutzer)).when()
                .get("/api/v1/stapel/" + vhfStapel + "/seiten/1/vorschau");
    }

    @Wenn("«{word}» die Vorschau des eigenen Stapels abruft")
    public void eigeneVorschauAbrufen(String benutzer) {
        vorschauAnfordern(benutzer);
    }

    @Wenn("«{word}» die Vorschau des eigenen Stapels ohne Proxy-Header abruft")
    public void eigeneVorschauOhneProxyHeaderAbrufen(String benutzer) {
        vorschauKontextSetzen(benutzer);
        antwort = given().auth().oauth2(Testanmeldung.token(benutzer))
                .when().get("/api/v1/stapel/" + vorschauStapel + "/seiten/1/vorschau");
    }

    @Wenn("«{word}» die Vorschau des eigenen Stapels zweimal abruft")
    public void eigeneVorschauZweimalAbrufen(String benutzer) {
        vorschauAnfordern(benutzer);
        vorschauAnfordern(benutzer);
    }

    @Dann("antwortet die Vorschau mit HTTP {int} und Inhaltstyp «{word}»")
    public void vorschauStatusUndInhaltstyp(int status, String inhaltstyp) {
        antwort.then().statusCode(status).contentType(inhaltstyp);
        assertThat(antwort.asByteArray()).isNotEmpty();
    }

    @Wenn("«{word}» den fremden Stapel neu analysiert")
    public void fremdenStapelNeuAnalysieren(String benutzer) {
        antwort = given().auth().oauth2(Testanmeldung.token(benutzer)).when()
                .post("/api/v1/stapel/" + vhfStapel + "/neu-analysieren");
    }

    @Wenn("«{word}» den fremden Stapel als ein Dokument übernimmt")
    public void fremdenStapelAlsEinDokumentUebernehmen(String benutzer) {
        antwort = given().auth().oauth2(Testanmeldung.token(benutzer)).when()
                .post("/api/v1/stapel/" + vhfStapel + "/als-ein-dokument");
    }

    @Dann("ist die knapp leere Seite im Protokoll markiert")
    public void knappLeereSeiteMarkiert() {
        antwort.then().statusCode(200);
        assertThat(antwort.jsonPath().getBoolean("seiten[0].knappLeer")).isTrue();
    }

    @Dann("ist der fremde Stapel nicht auffindbar")
    public void fremderStapelNichtAuffindbar() {
        antwort.then().statusCode(404);
    }

    @Dann("antwortet das Archiv mit HTTP {int}")
    public void statusPruefen(int status) {
        antwort.then().statusCode(status);
    }

    @Wenn("«{word}» den Stapel neu analysiert")
    public void stapelNeuAnalysieren(String benutzer) {
        antwort = given().auth().oauth2(Testanmeldung.token(benutzer)).when()
                .post("/api/v1/stapel/" + urinetStapel + "/neu-analysieren");
    }

    @Wenn("«{word}» den Stapel als ein Dokument übernimmt")
    public void alsEinDokumentUebernehmen(String benutzer) {
        UUID stapel = benutzer.endsWith("vhf-gsk") ? vhfStapel : urinetStapel;
        antwort = given().auth().oauth2(Testanmeldung.token(benutzer)).when()
                .post("/api/v1/stapel/" + stapel + "/als-ein-dokument");
    }

    @Angenommen("der Stand der Stapel-Zugriffsprotokolle von «{word}» ist gemerkt")
    public void zugriffsprotokollStandMerken(String mandant) throws SQLException {
        protokollZeitpunkt = Instant.now();
        try (Connection verbindung = datenbank.get().getConnection(); PreparedStatement abfrage =
                verbindung.prepareStatement("select coalesce(max(id), 0) from " + schema(mandant)
                        + ".zugriff_protokoll"); var zeile = abfrage.executeQuery()) {
            assertThat(zeile.next()).isTrue();
            protokollStand.put(mandant, zeile.getLong(1));
        }
    }

    @Dann("sind {int} Seitenvorschau-Einträge für «{word}» vorhanden")
    public void seitenvorschauenProtokolliert(int anzahl, String benutzer) throws SQLException {
        seitenvorschauEintraegePruefen(anzahl, benutzer, vorschauDokument, VORSCHAU_TEST_IP);
        antwort.then().statusCode(200).contentType("image/png");
        assertThat(antwort.header("Cache-Control")).contains("no-store");
    }

    @Dann("ist die Quell-IP der Seitenvorschau nicht vorhanden")
    public void vorschauOhneQuellIpProtokolliert() throws SQLException {
        seitenvorschauEintraegePruefen(1, vorschauBenutzer, vorschauDokument, null);
    }

    @Dann("ist eine Seitenvorschau ohne Dokumentverweis protokolliert")
    public void vorschauOhneDokumentverweisProtokolliert() throws SQLException {
        seitenvorschauEintraegePruefen(1, vorschauBenutzer, null, VORSCHAU_TEST_IP);
    }

    private void seitenvorschauEintraegePruefen(int anzahl, String benutzer, UUID dokumentId, String ip)
            throws SQLException {
        String schema = schema(vorschauMandant);
        long stand = java.util.Objects.requireNonNull(protokollStand.get(vorschauMandant),
                "Protokollstand nicht gemerkt");
        try (Connection verbindung = datenbank.get().getConnection(); PreparedStatement abfrage =
                verbindung.prepareStatement("""
                        select benutzer, rolle, aktion, dokument_id, zeit,
                               ip = ?::inet as ip_gleich, ip is null as ip_fehlt,
                               details->>'stapelId' as stapel_id
                        from %s.zugriff_protokoll
                        where id > ? and benutzer = ? and aktion = 'ANZEIGEN'
                          and details->>'stapelId' = ?
                          and dokument_id is not distinct from ?::uuid
                        order by id
                        """.formatted(schema))) {
            abfrage.setString(1, ip);
            abfrage.setLong(2, stand);
            abfrage.setString(3, Testanmeldung.sub(benutzer));
            abfrage.setString(4, vorschauStapel.toString());
            abfrage.setObject(5, dokumentId);
            try (var zeilen = abfrage.executeQuery()) {
                for (int i = 0; i < anzahl; i++) {
                    assertThat(zeilen.next()).isTrue();
                    assertThat(zeilen.getString("benutzer")).isEqualTo(Testanmeldung.sub(benutzer));
                    assertThat(zeilen.getString("rolle"))
                            .isEqualTo(rolle(benutzer));
                    assertThat(zeilen.getString("aktion")).isEqualTo("ANZEIGEN");
                    assertThat(zeilen.getObject("dokument_id", UUID.class)).isEqualTo(dokumentId);
                    Instant zeit = zeilen.getTimestamp("zeit").toInstant();
                    assertThat(zeit).isAfter(protokollZeitpunkt.minusSeconds(1))
                            .isBefore(Instant.now().plusSeconds(1));
                    if (ip == null) {
                        assertThat(zeilen.getBoolean("ip_fehlt")).isTrue();
                    } else {
                        assertThat(zeilen.getBoolean("ip_gleich")).isTrue();
                    }
                    assertThat(zeilen.getString("stapel_id")).isEqualTo(vorschauStapel.toString());
                }
                assertThat(zeilen.next()).isFalse();
            }
        }
    }

    @Angenommen("die Vorschauseite ist für ein synthetisches Steuerjahr markiert")
    public void vorschauseiteSteuerjahrMarkieren() throws SQLException {
        steuerjahr = ThreadLocalRandom.current().nextInt(2000, 9999);
        UUID markierung = UUID.randomUUID();
        String schema = schema("urinet");
        String inhaber = Testanmeldung.sub("inhaber-urinet");
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement markierungEintrag = verbindung.prepareStatement("""
                     insert into %s.steuer_markierung (id, dokument_id, erstellt_von, erstellt_am)
                     values (?, ?, ?, now())
                     """.formatted(schema));
             PreparedStatement versionEintrag = verbindung.prepareStatement("""
                     insert into %s.steuer_markierung_version
                         (markierung_id, version, steuerjahr, kategorie_code, kategorie_name, kategorie_bereich,
                          status, status_vorher, betrag_uebernommen, waehrung, betrag_quelle, teilbetrag,
                          begruendung, konfigurationsversion, geaendert_von, zeit_utc)
                     values (?, 1, ?, 'TEST', 'Synthetische Kategorie', 'PRIVAT', 'BESTAETIGT', null, 0,
                             'CHF', 'DOKUMENT', false, null, 'test', ?, now())
                     """.formatted(schema))) {
            markierungEintrag.setObject(1, markierung);
            markierungEintrag.setObject(2, stapelDokument);
            markierungEintrag.setString(3, inhaber);
            markierungEintrag.executeUpdate();
            versionEintrag.setObject(1, markierung);
            versionEintrag.setInt(2, steuerjahr);
            versionEintrag.setString(3, inhaber);
            versionEintrag.executeUpdate();
        }
    }

    @Angenommen("urinet ist für die Stapelprüfung als Privatmandant konfiguriert")
    public void privatmandantKonfigurieren() throws SQLException {
        String sql = """
                with aktuell as (
                    select quelle, inhalt from %s.konfiguration_version order by version desc limit 1
                ), geaendert as (
                    select quelle, jsonb_set(inhalt, '{steuer,mandantenart}', '"PRIVAT"'::jsonb, true) as inhalt
                    from aktuell
                )
                insert into %s.konfiguration_version (version, wer, grund, quelle, inhalt, sha256)
                select (select max(version) + 1 from %s.konfiguration_version), 'synthetischer-test',
                       'Stapelvorschau', quelle, inhalt,
                       encode(sha256(convert_to(inhalt::text, 'UTF8')), 'hex')
                from geaendert
                returning version
                """.formatted(URINET.schema(), URINET.schema(), URINET.schema());
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(sql);
             var zeile = abfrage.executeQuery()) {
            assertThat(zeile.next()).isTrue();
            konfigurationsversion = zeile.getInt(1);
        }
        konfigurationCache.invalidieren(URINET);
    }

    @Angenommen("eine synthetische Jahresfreigabe für den Treuhänder der Vorschau ist aktiv")
    public void jahresfreigabeAktivieren() {
        String treuhaender = Testanmeldung.sub("treuhaender-urinet");
        var freigabe = given().auth().oauth2(Testanmeldung.token("inhaber-urinet"))
                .contentType("application/json")
                .body("{\"jahr\":" + steuerjahr + ",\"treuhaenderId\":\"" + treuhaender + "\"}")
                .post("/api/v1/steuer/jahresfreigaben");
        assertThat(freigabe.statusCode()).as(freigabe.asString()).isEqualTo(204);
        jahresfreigabeAktiv = true;
    }

    @Dann("die Vorschau antwortet mit HTTP 404 ohne Protokolleintrag")
    public void vorschauNichtSichtbarOhneEintrag() throws SQLException {
        antwort.then().statusCode(404);
        String schema = schema(vorschauMandant);
        long stand = java.util.Objects.requireNonNull(protokollStand.get(vorschauMandant),
                "Protokollstand nicht gemerkt");
        try (Connection verbindung = datenbank.get().getConnection(); PreparedStatement abfrage =
                verbindung.prepareStatement("""
                        select count(*) from %s.zugriff_protokoll
                        where id > ? and benutzer = ? and aktion = 'ANZEIGEN'
                          and details->>'stapelId' = ?
                        """.formatted(schema))) {
            abfrage.setLong(1, stand);
            abfrage.setString(2, Testanmeldung.sub(vorschauBenutzer));
            abfrage.setString(3, vorschauStapel.toString());
            try (var zeile = abfrage.executeQuery()) {
                assertThat(zeile.next()).isTrue();
                assertThat(zeile.getLong(1)).isZero();
            }
        }
    }

    @Dann("antwortet die Vorschau mit HTTP 500 ohne Bild")
    public void vorschauProtokollFehler() {
        antwort.then().statusCode(500);
        assertThat(antwort.contentType()).isNotEqualTo("image/png");
    }

    @Dann("ist eine Verweigerung «{word}» für «{word}» im Zugriffsprotokoll vermerkt")
    public void verweigerungProtokolliert(String aktion, String benutzer) throws SQLException {
        String mandant = benutzer.endsWith("vhf-gsk") ? "vhf-gsk" : "urinet";
        long stand = java.util.Objects.requireNonNull(protokollStand.get(mandant), "Protokollstand nicht gemerkt");
        try (Connection verbindung = datenbank.get().getConnection(); PreparedStatement abfrage =
                verbindung.prepareStatement("select count(*) from " + schema(mandant) + ".zugriff_protokoll "
                        + "where id > ? and benutzer = ? and aktion = 'VERWEIGERT' "
                        + "and details->>'grund' = ? and details->>'fehlercode' = 'NICHT_ERLAUBT'")) {
            abfrage.setLong(1, stand);
            abfrage.setString(2, Testanmeldung.sub(benutzer));
            abfrage.setString(3, aktion);
            try (var zeile = abfrage.executeQuery()) {
                assertThat(zeile.next()).isTrue();
                assertThat(zeile.getLong(1)).isEqualTo(1);
            }
        }
    }

    @Angenommen("für den angehaltenen Stapel läuft bereits der Auftrag «{word}»")
    public void laufenderStapelAuftrag(String aktion) throws SQLException {
        assertThat(stapelStatus(URINET, urinetStapel)).isEqualTo("ANGEHALTEN");
        String nutzlast = switch (aktion) {
            case "NEU_ANALYSIEREN" -> "{\"stapelId\":\"" + urinetStapel + "\",\"neuAnalysieren\":true}";
            case "ALS_EIN_DOKUMENT" -> "{\"stapelId\":\"" + urinetStapel + "\",\"alsEinDokument\":true}";
            default -> throw new IllegalArgumentException("Unbekannte Stapelaktion");
        };
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement befehl = verbindung.prepareStatement("""
                     insert into public.auftrag (mandant, typ, nutzlast, status, versuche, gestartet, lebenszeichen)
                     values ('urinet', 'STAPEL_TRENNEN', cast(? as jsonb), 'LAEUFT', 1, now(), now())
                     """)) {
            befehl.setString(1, nutzlast);
            befehl.executeUpdate();
        }
    }

    @Wenn("«{word}» fordert den Auftrag «{word}» für den Stapel erneut an")
    public void stapelAuftragErneutAnfordern(String benutzer, String aktion) {
        String pfad = switch (aktion) {
            case "NEU_ANALYSIEREN" -> "neu-analysieren";
            case "ALS_EIN_DOKUMENT" -> "als-ein-dokument";
            default -> throw new IllegalArgumentException("Unbekannte Stapelaktion");
        };
        antwort = given().auth().oauth2(Testanmeldung.token(benutzer)).when()
                .post("/api/v1/stapel/" + urinetStapel + "/" + pfad);
    }

    @Dann("bleibt genau ein laufender Stapelauftrag für den angehaltenen Stapel bestehen")
    public void genauEinLaufenderAuftragBleibt() throws SQLException {
        antwort.then().statusCode(409);
        assertThat(antwort.jsonPath().getString("fehlercode")).isEqualTo("STAPEL_STATUS");
        assertThat(antwort.jsonPath().getString("detail")).contains("Auftrag");
        assertThat(stapelStatus(URINET, urinetStapel)).isEqualTo("ANGEHALTEN");
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement("""
                     select count(*) from public.auftrag
                     where typ = 'STAPEL_TRENNEN' and mandant = 'urinet' and status = 'LAEUFT'
                       and nutzlast ->> 'stapelId' = ?
                     """)) {
            abfrage.setString(1, urinetStapel.toString());
            try (var ergebnis = abfrage.executeQuery()) {
                assertThat(ergebnis.next()).isTrue();
                assertThat(ergebnis.getInt(1)).isEqualTo(1);
            }
        }
    }

    @After
    public void testdatenEntfernen() {
        if (!testmandantenBereit) {
            return;
        }
        assertAll("Stapel-Webdaten entfernen",
                () -> {
                    if (jahresfreigabeAktiv) {
                        var widerruf = given().auth().oauth2(Testanmeldung.token("inhaber-urinet"))
                                .post("/api/v1/steuer/jahresfreigaben/" + steuerjahr + "/"
                                        + Testanmeldung.sub("treuhaender-urinet") + "/widerrufen");
                        assertThat(widerruf.statusCode()).as(widerruf.asString()).isEqualTo(204);
                        jahresfreigabeAktiv = false;
                    }
                },
                () -> {
                    try (Connection verbindung = datenbank.get().getConnection();
                         PreparedStatement loeschen = verbindung.prepareStatement("""
                                 delete from public.auftrag
                                 where typ = 'STAPEL_TRENNEN'
                                   and nutzlast ->> 'stapelId' in (?, ?)
                                 """)) {
                        loeschen.setString(1, urinetStapel.toString());
                        loeschen.setString(2, vhfStapel.toString());
                        loeschen.executeUpdate();
                    }
                },
                () -> {
                    if (stapelDokument != null) {
                        Testdokumente.loeschen(datenbank.get(), "urinet", java.util.List.of(stapelDokument));
                        stapelDokument = null;
                    }
                },
                () -> {
                    if (vhfStapelDokument != null) {
                        Testdokumente.loeschen(datenbank.get(), "vhf-gsk", java.util.List.of(vhfStapelDokument));
                        vhfStapelDokument = null;
                    }
                },
                () -> {
                    if (konfigurationsversion > 0) {
                        try (Connection verbindung = datenbank.get().getConnection()) {
                            verbindung.setAutoCommit(false);
                            try (var befehl = verbindung.createStatement()) {
                                befehl.execute("set local session_replication_role = replica");
                                try (PreparedStatement loeschen = verbindung.prepareStatement(
                                        "delete from m_urinet.konfiguration_version where version = ?")) {
                                    loeschen.setInt(1, konfigurationsversion);
                                    loeschen.executeUpdate();
                                }
                                verbindung.commit();
                            } catch (SQLException e) {
                                verbindung.rollback();
                                throw e;
                            } finally {
                                verbindung.setAutoCommit(true);
                            }
                        }
                        konfigurationCache.invalidieren(URINET);
                        konfigurationsversion = 0;
                    }
                },
                () -> stapelLoeschen(URINET, urinetStapel),
                () -> stapelLoeschen(VHF_GSK, vhfStapel),
                () -> {
                    if (originalSchluessel != null) {
                        TestAblage.loeschen("urinet", originalSchluessel, originalSchluessel::equals);
                        originalSchluessel = null;
                    }
                    if (vhfOriginalSchluessel != null) {
                        TestAblage.loeschen("vhf-gsk", vhfOriginalSchluessel, vhfOriginalSchluessel::equals);
                        vhfOriginalSchluessel = null;
                    }
                });
    }

    private void stapelEintragen(MandantCode mandant, UUID id, String status, boolean knappLeer)
            throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement befehl = verbindung.prepareStatement("""
                     insert into %s.stapel
                         (id, profil, eingang, sha256, groesse, s3_schluessel, seiten, inhalt, trenn, ordner, leer,
                          dokumente, status, bilanz_ok, empfangen)
                     values (?, 'STAPEL', 'SFTP', ?, 1, ?, 1, ?, 0, 0, ?, 0, ?, true, ?)
                     """.formatted(mandant.schema()))) {
            befehl.setObject(1, id);
            befehl.setString(2, id.toString().replace("-", "").repeat(2));
            befehl.setString(3, "eingang/stapel/" + id + ".pdf");
            befehl.setInt(4, knappLeer ? 0 : 1);
            befehl.setInt(5, knappLeer ? 1 : 0);
            befehl.setString(6, status);
            befehl.setTimestamp(7, Timestamp.from(Instant.now()));
            befehl.executeUpdate();
        }
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement befehl = verbindung.prepareStatement("""
                     insert into %s.stapel_seite
                         (stapel_id, nr, typ, tinte_anteil, tinte_anteil_genau, knapp_leer)
                     values (?, 1, ?, ?, ?, ?)
                     """.formatted(mandant.schema()))) {
            befehl.setObject(1, id);
            befehl.setString(2, knappLeer ? "LEER" : "INHALT");
            befehl.setBigDecimal(3, knappLeer ? new java.math.BigDecimal("0.00001") : java.math.BigDecimal.ZERO);
            befehl.setBigDecimal(4, knappLeer ? new java.math.BigDecimal("0.000000000001") : java.math.BigDecimal.ZERO);
            befehl.setBoolean(5, knappLeer);
            befehl.executeUpdate();
        }
    }

    private String stapelStatus(MandantCode mandant, UUID id) throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(
                     "select status from %s.stapel where id = ?".formatted(mandant.schema()))) {
            abfrage.setObject(1, id);
            try (var ergebnis = abfrage.executeQuery()) {
                assertThat(ergebnis.next()).isTrue();
                return ergebnis.getString(1);
            }
        }
    }

    private static String schema(String mandant) {
        return new MandantCode(mandant).schema();
    }

    private void vorschauAnfordern(String benutzer) {
        vorschauKontextSetzen(benutzer);
        antwort = given().auth().oauth2(Testanmeldung.token(benutzer))
                .header("X-Real-Ip", VORSCHAU_TEST_IP)
                .when().get("/api/v1/stapel/" + vorschauStapel + "/seiten/1/vorschau");
    }

    private void vorschauKontextSetzen(String benutzer) {
        vorschauMandant = benutzer.endsWith("vhf-gsk") ? "vhf-gsk" : "urinet";
        vorschauBenutzer = benutzer;
        vorschauStapel = vorschauMandant.equals("vhf-gsk") ? vhfStapel : urinetStapel;
        vorschauDokument = vorschauMandant.equals("vhf-gsk") ? vhfStapelDokument : stapelDokument;
    }

    private void vorschauseiteDokumentAnlegen(String mandant, boolean bestaetigt) throws SQLException {
        UUID stapel = mandant.equals("vhf-gsk") ? vhfStapel : urinetStapel;
        String art = mandant.equals("vhf-gsk") ? "BULLETIN" : "QUITTUNG";
        String inhaber = Testanmeldung.sub("inhaber-" + mandant);
        UUID dokument = Testdokumente.anlegen(datenbank.get(), new Testdokumente.Angaben(mandant, art,
                "NORMAL", bestaetigt, inhaber, null, bestaetigt ? "ARCHIVIERT" : "EINGANGSKORB"));
        if (mandant.equals("vhf-gsk")) {
            vhfStapelDokument = dokument;
        } else {
            stapelDokument = dokument;
        }
        String schema = schema(mandant);
        try (Connection verbindung = datenbank.get().getConnection(); PreparedStatement aendern =
                verbindung.prepareStatement("""
                        update %s.dokument set stapel_id = ?, stapel_von = 1, stapel_bis = 1 where id = ?
                        """.formatted(schema))) {
            aendern.setObject(1, stapel);
            aendern.setObject(2, dokument);
            assertThat(aendern.executeUpdate()).isEqualTo(1);
        }
        try (Connection verbindung = datenbank.get().getConnection(); PreparedStatement aendern =
                verbindung.prepareStatement("""
                        update %s.stapel_seite
                        set typ = 'INHALT', knapp_leer = false, dokument_id = ?, seite_im_dokument = 1
                        where stapel_id = ? and nr = 1
                        """.formatted(schema))) {
            aendern.setObject(1, dokument);
            aendern.setObject(2, stapel);
            assertThat(aendern.executeUpdate()).isEqualTo(1);
        }
        try (Connection verbindung = datenbank.get().getConnection(); PreparedStatement aendern =
                verbindung.prepareStatement("""
                        update %s.stapel set inhalt = 1, leer = 0, dokumente = 1 where id = ?
                        """.formatted(schema))) {
            aendern.setObject(1, stapel);
            assertThat(aendern.executeUpdate()).isEqualTo(1);
        }
    }

    private void originalHinterlegen(String mandant, UUID stapel) throws Exception {
        byte[] pdf = StapelRundlaufPdf.erzeugen();
        String sha256 = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(pdf));
        String schluessel = "eingang/stapel/" + stapel + ".pdf";
        String version = TestAblage.ablegen(mandant, schluessel, pdf);
        String schema = schema(mandant);
        try (Connection verbindung = datenbank.get().getConnection(); PreparedStatement aendern =
                verbindung.prepareStatement("""
                        update %s.stapel set sha256 = ?, groesse = ?, s3_schluessel = ?, s3_version = ?
                        where id = ?
                        """.formatted(schema))) {
            aendern.setString(1, sha256);
            aendern.setLong(2, pdf.length);
            aendern.setString(3, schluessel);
            aendern.setString(4, version);
            aendern.setObject(5, stapel);
            assertThat(aendern.executeUpdate()).isEqualTo(1);
        }
        if (mandant.equals("vhf-gsk")) {
            vhfOriginalSchluessel = schluessel;
        } else {
            originalSchluessel = schluessel;
        }
    }

    private static String rolle(String benutzer) {
        if (benutzer.startsWith("treuhaender-")) {
            return "TREUHAENDER";
        }
        if (benutzer.startsWith("geschaeftsstelle-")) {
            return "GESCHAEFTSSTELLE";
        }
        return "INHABER";
    }

    private void stapelLoeschen(MandantCode mandant, UUID id) throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement befehl = verbindung.prepareStatement(
                     "delete from %s.stapel_seite where stapel_id = ?".formatted(mandant.schema()))) {
            befehl.setObject(1, id);
            befehl.executeUpdate();
        }
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement befehl = verbindung.prepareStatement(
                     "delete from %s.stapel where id = ?".formatted(mandant.schema()))) {
            befehl.setObject(1, id);
            befehl.executeUpdate();
        }
    }
}
