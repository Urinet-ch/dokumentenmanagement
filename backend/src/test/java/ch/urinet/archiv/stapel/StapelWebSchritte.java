package ch.urinet.archiv.stapel;

import ch.urinet.archiv.ablage.TestAblage;
import ch.urinet.archiv.dokument.Testdokumente;
import ch.urinet.archiv.gemeinsam.Testanmeldung;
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

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Map;
import java.util.UUID;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertAll;

public class StapelWebSchritte {

    private static final MandantCode URINET = new MandantCode("urinet");
    private static final MandantCode VHF_GSK = new MandantCode("vhf-gsk");

    @Inject
    MandantProvisionierung provisionierung;

    @Inject
    Instance<AgroalDataSource> datenbank;

    private final UUID urinetStapel = UUID.randomUUID();
    private final UUID vhfStapel = UUID.randomUUID();
    private final Map<String, Long> protokollStand = new HashMap<>();
    private Response antwort;
    private boolean testmandantenBereit;
    private UUID stapelDokument;
    private String originalSchluessel;
    private Instant protokollZeitpunkt;

    @Angenommen("Web-Stapel für beide Testmandanten liegen vor")
    public void stapelVorbereiten() throws SQLException {
        testmandantenBereit = true;
        stapelEintragen(URINET, urinetStapel, "ANGEHALTEN", true);
        stapelEintragen(VHF_GSK, vhfStapel, "ANGEHALTEN", false);
    }

    @Angenommen("das Original des urinet Stapels ist für die Vorschau hinterlegt")
    public void vorschauOriginalHinterlegen() throws Exception {
        byte[] pdf = StapelRundlaufPdf.erzeugen();
        String sha256 = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(pdf));
        originalSchluessel = "eingang/stapel/" + urinetStapel + ".pdf";
        String version = TestAblage.ablegen("urinet", originalSchluessel, pdf);
        try (Connection verbindung = datenbank.get().getConnection(); PreparedStatement aendern =
                verbindung.prepareStatement("""
                        update m_urinet.stapel set sha256 = ?, groesse = ?, s3_schluessel = ?, s3_version = ?
                        where id = ?
                        """)) {
            aendern.setString(1, sha256);
            aendern.setLong(2, pdf.length);
            aendern.setString(3, originalSchluessel);
            aendern.setString(4, version);
            aendern.setObject(5, urinetStapel);
            assertThat(aendern.executeUpdate()).isEqualTo(1);
        }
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
        try (Connection verbindung = datenbank.get().getConnection(); PreparedStatement aendern =
                verbindung.prepareStatement("""
                        update m_urinet.stapel_seite
                        set typ = 'INHALT', knapp_leer = false, dokument_id = ?, seite_im_dokument = 1
                        where stapel_id = ? and nr = 1
                        """)) {
            aendern.setObject(1, stapelDokument);
            aendern.setObject(2, urinetStapel);
            assertThat(aendern.executeUpdate()).isEqualTo(1);
        }
        try (Connection verbindung = datenbank.get().getConnection(); PreparedStatement aendern =
                verbindung.prepareStatement("""
                        update m_urinet.stapel set inhalt = 1, leer = 0, dokumente = 1 where id = ?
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
        antwort = given().auth().oauth2(Testanmeldung.token(benutzer)).when()
                .get("/api/v1/stapel/" + urinetStapel + "/seiten/1/vorschau");
    }

    @Wenn("«{word}» die Vorschau des eigenen Stapels mit Cache-Anfrage abruft")
    public void eigeneVorschauMitCacheAbrufen(String benutzer) {
        antwort = given().auth().oauth2(Testanmeldung.token(benutzer))
                .header("Cache-Control", "no-cache")
                .when().get("/api/v1/stapel/" + urinetStapel + "/seiten/1/vorschau");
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

    @Dann("ist genau ein Seitenvorschau-Eintrag für «{word}» vorhanden")
    public void seitenvorschauEinmalProtokolliert(String benutzer) throws SQLException {
        String schema = schema("urinet");
        long stand = java.util.Objects.requireNonNull(protokollStand.get("urinet"), "Protokollstand nicht gemerkt");
        try (Connection verbindung = datenbank.get().getConnection(); PreparedStatement abfrage =
                verbindung.prepareStatement("""
                        select benutzer, rolle, aktion, dokument_id, zeit, details->>'stapelId'
                        from %s.zugriff_protokoll
                        where id > ? and benutzer = ? and aktion = 'ANZEIGEN'
                          and details->>'stapelId' = ?
                        """.formatted(schema))) {
            abfrage.setLong(1, stand);
            abfrage.setString(2, Testanmeldung.sub(benutzer));
            abfrage.setString(3, urinetStapel.toString());
            try (var zeilen = abfrage.executeQuery()) {
                assertThat(zeilen.next()).isTrue();
                assertThat(zeilen.getString("benutzer")).isEqualTo(Testanmeldung.sub(benutzer));
                assertThat(zeilen.getString("rolle")).isEqualTo("INHABER");
                assertThat(zeilen.getString("aktion")).isEqualTo("ANZEIGEN");
                assertThat(zeilen.getObject("dokument_id", UUID.class)).isEqualTo(stapelDokument);
                Instant zeit = zeilen.getTimestamp("zeit").toInstant();
                assertThat(zeit).isAfter(protokollZeitpunkt.minusSeconds(1))
                        .isBefore(Instant.now().plusSeconds(1));
                assertThat(zeilen.getString(6)).isEqualTo(urinetStapel.toString());
                assertThat(zeilen.next()).isFalse();
            }
        }
        antwort.then().statusCode(200).contentType("image/png");
        assertThat(antwort.header("Cache-Control")).contains("no-store");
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
                () -> stapelLoeschen(URINET, urinetStapel),
                () -> stapelLoeschen(VHF_GSK, vhfStapel),
                () -> {
                    if (originalSchluessel != null) {
                        TestAblage.loeschen("urinet", originalSchluessel, originalSchluessel::equals);
                        originalSchluessel = null;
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
