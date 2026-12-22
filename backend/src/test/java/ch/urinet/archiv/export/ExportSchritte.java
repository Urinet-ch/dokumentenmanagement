package ch.urinet.archiv.export;

import ch.urinet.archiv.ablage.TestAblage;
import ch.urinet.archiv.ablage.domain.Pruefsumme;
import ch.urinet.archiv.dokument.Testdokumente;
import ch.urinet.archiv.export.domain.ExportDateiname;
import ch.urinet.archiv.gemeinsam.Testanmeldung;
import ch.urinet.archiv.mandant.application.MandantProvisionierung;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherheit.ProblemDetails;
import ch.urinet.archiv.verarbeitung.AuftragTestHilfe;
import ch.urinet.archiv.verarbeitung.application.AuftragAufraeumen;
import io.agroal.api.AgroalDataSource;
import io.cucumber.datatable.DataTable;
import io.cucumber.java.After;
import io.cucumber.java.de.Angenommen;
import io.cucumber.java.de.Dann;
import io.cucumber.java.de.Und;
import io.cucumber.java.de.Wenn;
import io.restassured.response.Response;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVRecord;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.junit.jupiter.api.function.Executable;
import software.amazon.awssdk.services.s3.model.LifecycleRule;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.StringReader;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertAll;

/**
 * Schritte zu Spec 02, Aufgabe 6.5 (Req 7.1–7.6): synthetische Belege mit Dateien unter {@code archiv/} in MinIO, wie
 * nach der Archivierung (Schlüssel und Versionen in {@code dokument} bzw. {@code dokument_datei}), dazu synthetische
 * Tages-Manifeste unter {@code manifest/}. Der Auftrag {@code EXPORT_JAHR} läuft über den echten Worker
 * ({@link AuftragTestHilfe#abarbeiten()}).
 */
public class ExportSchritte {

    private static final Pattern GUELTIG = Pattern.compile("[?&]X-Amz-Expires=(\\d+)");
    private static final Pattern PLATZHALTER = Pattern.compile("\\{(sha )?([A-Z_]+)}");

    private record Beleg(String mandant, UUID id, int jahr, String schluessel, String sha256) {
    }

    @Inject
    Instance<AgroalDataSource> datenbank;

    @Inject
    AuftragTestHilfe auftraege;

    @Inject
    AuftragAufraeumen aufraeumen;

    @Inject
    MandantProvisionierung provisionierung;

    @ConfigProperty(name = "archiv.entwicklung.mailpit-port")
    Optional<Integer> mailpitPort;

    private final Map<String, Beleg> belege = new LinkedHashMap<>();
    private final List<String[]> manifeste = new ArrayList<>();
    private final Map<String, Long> protokollStand = new HashMap<>();
    private final Map<String, List<UUID>> steuerMarkierungen = new HashMap<>();
    private final Map<String, String> vorherigeKonfigurationen = new HashMap<>();
    private Response antwort;
    private UUID exportId;
    private Map<String, byte[]> zip;
    private Integer freigegebenesJahr;
    private String downloadAdresse;
    private final List<UUID> privatExportIds = new ArrayList<>();
    private Integer privatFreigabe;
    private boolean privatMandantNeu;

    @Angenommen("der Privatmandant mit dem unveränderten Seed ist angelegt")
    public void privatmandantAnlegen() throws SQLException {
        if (!vorhanden("fabian-aschwanden")) {
            provisionierung.anlegen("fabian-aschwanden", null, null);
            privatMandantNeu = true;
        }
    }

    @Angenommen("der Inhaber gibt dem privaten Testtreuhänder das Jahr {int} frei")
    public void privateFreigabe(int jahr) {
        given().auth().oauth2(Testanmeldung.token("inhaber-kbexport-test")).contentType("application/json")
                .body(Map.of("jahr", jahr, "treuhaenderId", Testanmeldung.sub("treuhaender-kbexport-test")))
                .post("/api/v1/steuer/jahresfreigaben").then().statusCode(204);
        privatFreigabe = jahr;
    }

    @Dann("«{word}» lädt das ZIP mit «{word}» und ohne «{word}» und «{word}» herunter")
    public void privatesZipHerunterladen(String benutzer, String enthalten, String fehlt, String fehltAuch)
            throws Exception {
        Response status = given().auth().oauth2(Testanmeldung.token(benutzer))
                .get("/api/v1/exporte/" + exportId);
        assertThat(status.statusCode()).as(status.asString()).isEqualTo(200);
        assertThat(status.jsonPath().getString("status")).isEqualTo("FERTIG");
        String url = status.jsonPath().getString("url");
        byte[] datei;
        if (url.startsWith("/")) {
            Response download = given().auth().oauth2(Testanmeldung.token(benutzer)).get(url);
            assertThat(download.statusCode()).isEqualTo(200);
            datei = download.asByteArray();
        } else {
            try (HttpClient http = HttpClient.newHttpClient()) {
                HttpResponse<byte[]> download = http.send(HttpRequest.newBuilder(URI.create(url)).GET().build(),
                        HttpResponse.BodyHandlers.ofByteArray());
                assertThat(download.statusCode()).isEqualTo(200);
                datei = download.body();
            }
        }
        assertThat(Pruefsumme.von(datei)).isEqualTo(status.jsonPath().getString("sha256"));
        try (ZipInputStream ein = new ZipInputStream(new ByteArrayInputStream(datei), StandardCharsets.UTF_8)) {
            String belegliste = null;
            for (ZipEntry e = ein.getNextEntry(); e != null; e = ein.getNextEntry()) {
                if ("belegliste.csv".equals(e.getName())) {
                    belegliste = new String(ein.readAllBytes(), StandardCharsets.UTF_8);
                }
            }
            assertThat(belegliste).isNotNull().contains(belege.get(enthalten).id().toString())
                    .doesNotContain(belege.get(fehlt).id().toString(), belege.get(fehltAuch).id().toString());
        }
    }

    @After(value = "@infra-jahresfreigabe-privat-export", order = 0)
    public void privatExportAufraeumen() {
        assertAll("Privaten Testexport zurücksetzen",
                () -> {
                    if (privatFreigabe != null) {
                        given().auth().oauth2(Testanmeldung.token("inhaber-kbexport-test"))
                                .post("/api/v1/steuer/jahresfreigaben/" + privatFreigabe + "/"
                                        + Testanmeldung.sub("treuhaender-kbexport-test") + "/widerrufen")
                                .then().statusCode(204);
                    }
                },
                this::steuerMarkierungenLoeschen,
                () -> assertAll("Archivdateien entfernen", belege.values().stream().<Executable>map(b -> () ->
                        TestAblage.loeschen(b.mandant(), "archiv/" + b.jahr() + "/" + b.id() + "/", k -> true))),
                () -> Testdokumente.loeschen(datenbank.get(), "fabian-aschwanden",
                        belege.values().stream().map(Beleg::id).toList()),
                () -> assertAll("Exporte entfernen", privatExportIds.stream().<Executable>map(id -> () ->
                        assertAll("Export entfernen",
                                () -> ausfuehren("delete from public.auftrag where typ = 'EXPORT_JAHR' "
                                        + "and nutzlast ->> 'exportId' = ?", id.toString()),
                                () -> ausfuehren("delete from m_fabian_aschwanden.export where id = ?", id),
                                () -> TestAblage.loeschen("fabian-aschwanden", "exporte/" + id + ".zip", k -> true)))),
                () -> {
                    if (privatMandantNeu) {
                        ausfuehren("drop schema m_fabian_aschwanden cascade");
                        ausfuehren("delete from public.mandant where code = ?", "fabian-aschwanden");
                    }
                });
        privatFreigabe = null;
        privatMandantNeu = false;
        privatExportIds.clear();
        belege.clear();
        steuerMarkierungen.clear();
    }

    @After("@infra-export-mail-testaufraeumen")
    public void aufraeumen() {
        Map<String, List<UUID>> jeMandant = new HashMap<>();
        for (Beleg b : belege.values()) {
            jeMandant.computeIfAbsent(b.mandant(), m -> new ArrayList<>()).add(b.id());
        }
        assertAll("Jahresexport zurücksetzen",
                () -> {
                    if (freigegebenesJahr != null) jahresfreigabeWiderrufen(freigegebenesJahr);
                },
                this::steuerMarkierungenLoeschen,
                this::konfigurationenWiederherstellen,
                () -> assertAll("Archivdateien entfernen", belege.values().stream().<Executable>map(b -> () ->
                        TestAblage.loeschen(b.mandant(), "archiv/" + b.jahr() + "/" + b.id() + "/", k -> true))),
                () -> assertAll("Dokumente entfernen", jeMandant.entrySet().stream().<Executable>map(e -> () ->
                        assertAll("Mandant zurücksetzen",
                                () -> beziehungenLoeschen(e.getKey(), e.getValue()),
                                () -> Testdokumente.loeschen(datenbank.get(), e.getKey(), e.getValue())))),
                () -> assertAll("Manifeste entfernen", manifeste.stream().<Executable>map(m -> () ->
                        assertAll("Manifest zurücksetzen",
                                () -> manifestLoeschen(m[0], LocalDate.parse(m[1])),
                                () -> TestAblage.loeschen(m[0], "manifest/" + m[1] + ".", k -> true)))),
                () -> assertAll("Exporte entfernen", List.of("urinet", "vhf-gsk").stream().<Executable>map(mandant -> () -> {
                    if (vorhanden(mandant)) {
                        assertAll("Mandant zurücksetzen",
                                () -> ausfuehren("delete from " + schema(mandant) + ".export"),
                                () -> TestAblage.loeschen(mandant, "exporte/", k -> true));
                    }
                })),
                () -> ausfuehren("delete from public.auftrag where typ = 'EXPORT_JAHR'"));
        belege.clear();
        manifeste.clear();
        protokollStand.clear();
        steuerMarkierungen.clear();
        vorherigeKonfigurationen.clear();
        exportId = null;
        zip = null;
        freigegebenesJahr = null;
        downloadAdresse = null;
    }

    private void beziehungenLoeschen(String mandant, List<UUID> ids) throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection()) {
            verbindung.setAutoCommit(false);
            try (Statement befehl = verbindung.createStatement()) {
                befehl.execute("set local session_replication_role = replica");
                try (PreparedStatement loeschen = verbindung.prepareStatement("delete from " + schema(mandant)
                        + ".dokument_beziehung where von_id = any (?) or zu_id = any (?)")) {
                    loeschen.setArray(1, verbindung.createArrayOf("uuid", ids.toArray()));
                    loeschen.setArray(2, verbindung.createArrayOf("uuid", ids.toArray()));
                    loeschen.executeUpdate();
                }
                verbindung.commit();
            } catch (SQLException fehler) {
                verbindung.rollback();
                throw fehler;
            }
        }
    }

    @After("@infra-export-wissensquelle-testaufraeumen")
    public void wissensquelleAufraeumen() throws SQLException {
        aufraeumen();
    }

    /** Setzt nach «der Mandant … ist privat konfiguriert» die vorherige Konfiguration wieder ein. */
    @After("@infra-privat-konfiguration-testaufraeumen")
    public void privatKonfigurationAufraeumen() {
        konfigurationenWiederherstellen();
        vorherigeKonfigurationen.clear();
    }

    @After("@infra-jahresfreigabe-widerruf-export-testaufraeumen")
    public void widerrufExportAufraeumen() {
        assertAll("Widerrufsexport zurücksetzen",
                this::konfigurationenWiederherstellen,
                this::einzelnenExportLoeschen);
        vorherigeKonfigurationen.clear();
        exportId = null;
    }

    private void einzelnenExportLoeschen() throws SQLException {
        if (exportId != null) {
            try (Connection verbindung = datenbank.get().getConnection()) {
                verbindung.setAutoCommit(false);
                try {
                    try (PreparedStatement auftragLoeschen = verbindung.prepareStatement(
                            "delete from public.auftrag where mandant = 'urinet' and typ = 'EXPORT_JAHR' "
                                    + "and nutzlast ->> 'exportId' = ?")) {
                        auftragLoeschen.setString(1, exportId.toString());
                        auftragLoeschen.executeUpdate();
                    }
                    try (PreparedStatement exportLoeschen = verbindung.prepareStatement(
                            "delete from " + schema("urinet") + ".export where id = ?")) {
                        exportLoeschen.setObject(1, exportId, Types.OTHER);
                        exportLoeschen.executeUpdate();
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
    }

    @After("@infra-export-privat-jahreszuordnung")
    public void privatenJahreszuordnungsexportAufraeumen() {
        if (exportId != null) {
            assertAll("Privaten Testexport entfernen",
                    () -> auftraege.ausfuehren("delete from public.auftrag where typ = 'EXPORT_JAHR' "
                            + "and nutzlast ->> 'exportId' = '" + exportId + "'"),
                    () -> ausfuehren("delete from m_steuer_privat.export where id = ?", exportId),
                    () -> TestAblage.loeschen("steuer-privat", "exporte/" + exportId + ".zip", k -> true));
        }
    }

    @Dann("enthält der Jahresexport von «{word}» den bestätigten Beleg «{}»")
    public void privaterExportEnthaeltBestaetigtenBeleg(String mandant, String titel) throws Exception {
        Response liste = given().auth().oauth2(Testanmeldung.token("inhaber-" + mandant)).get("/api/v1/exporte");
        assertThat(liste.statusCode()).as(liste.asString()).isEqualTo(200);
        assertThat(liste.jsonPath().getString("find { it.id == '" + exportId + "' }.status")).isEqualTo("FERTIG");
        UUID dokumentId;
        try (Connection v = datenbank.get().getConnection(); PreparedStatement p = v.prepareStatement(
                "select id from " + schema(mandant) + ".dokument where titel = ? and bestaetigt is not null")) {
            p.setString(1, titel);
            try (ResultSet z = p.executeQuery()) {
                assertThat(z.next()).isTrue();
                dokumentId = z.getObject(1, UUID.class);
                assertThat(z.next()).isFalse();
            }
        }
        String[] ablage = ablage(mandant);
        boolean gefunden = false;
        try (ZipInputStream ein = new ZipInputStream(new ByteArrayInputStream(
                TestAblage.lesen(mandant, ablage[0], ablage[1])), StandardCharsets.UTF_8)) {
            for (ZipEntry e = ein.getNextEntry(); e != null; e = ein.getNextEntry()) {
                if ("belegliste.csv".equals(e.getName())) {
                    gefunden = true;
                    assertThat(new String(ein.readAllBytes(), StandardCharsets.UTF_8)).contains(dokumentId.toString());
                }
            }
        }
        assertThat(gefunden).isTrue();
    }

    @Angenommen("im Mandanten «{word}» gibt es keinen offenen Export")
    public void keinOffenerExport(String mandant) throws SQLException {
        ausfuehren("delete from " + schema(mandant) + ".export");
        ausfuehren("delete from public.auftrag where typ = 'EXPORT_JAHR'");
    }

    @Angenommen("der Mandant «{word}» ist privat konfiguriert")
    public void privatKonfigurieren(String mandant) throws SQLException {
        String s = schema(mandant);
        String konfiguration;
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(
                     "select inhalt::text from " + s + ".konfiguration_version order by version desc limit 1");
             ResultSet ergebnis = abfrage.executeQuery()) {
            assertThat(ergebnis.next()).as("Konfiguration von " + mandant).isTrue();
            konfiguration = ergebnis.getString(1);
        }
        vorherigeKonfigurationen.putIfAbsent(mandant, konfiguration);
        String sql = """
                with naechste as (
                    select coalesce(max(version), 0) + 1 as nummer from %s.konfiguration_version
                ), neu as (
                    select nummer, jsonb_set(
                        jsonb_set(?::jsonb, '{steuer,mandantenart}', '"PRIVAT"'::jsonb, true),
                        '{version}', to_jsonb(nummer), true) as inhalt
                    from naechste
                )
                insert into %s.konfiguration_version (version, wer, quelle, inhalt, sha256)
                select nummer, 'synthetischer-test', 'DATEI', inhalt,
                    encode(sha256(convert_to(inhalt::text, 'UTF8')), 'hex')
                from neu
                """.formatted(s, s);
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement einfuegen = verbindung.prepareStatement(sql)) {
            einfuegen.setString(1, konfiguration);
            assertThat(einfuegen.executeUpdate()).isEqualTo(1);
        }
    }

    @Angenommen("«{word}» hat eine bestätigte private Steuermarkierung für das Jahr {int}")
    public void steuerMarkierungAnlegen(String name, int jahr) throws SQLException {
        steuerMarkierungAnlegen(name, jahr, "BESTAETIGT");
    }

    @Angenommen("«{word}» hat eine private Steuermarkierung im Status «{word}» für das Jahr {int}")
    public void steuerMarkierungAnlegen(String name, String status, int jahr) throws SQLException {
        if (!List.of("VORGESCHLAGEN", "ABGELEHNT").contains(status)) {
            throw new IllegalArgumentException("Unzulässiger Teststatus: " + status);
        }
        steuerMarkierungAnlegen(name, jahr, status);
    }

    @Angenommen("«{word}» hat eine bestätigte private Steuermarkierung für das Jahr {int} mit einer später abgelehnten Version")
    public void steuerMarkierungSpaeterAbgelehnt(String name, int jahr) throws SQLException {
        UUID id = steuerMarkierungAnlegen(name, jahr, "BESTAETIGT");
        String s = schema(belege.get(name).mandant());
        ausfuehren("""
                insert into %s.steuer_markierung_version
                    (markierung_id, version, steuerjahr, kategorie_code, kategorie_name, kategorie_bereich, status,
                     status_vorher, betrag_uebernommen, waehrung, betrag_quelle, teilbetrag, begruendung,
                     konfigurationsversion, geaendert_von, zeit_utc)
                select markierung_id, 2, steuerjahr, kategorie_code, kategorie_name, kategorie_bereich, 'ABGELEHNT',
                       status, betrag_uebernommen, waehrung, betrag_quelle, teilbetrag, begruendung,
                       konfigurationsversion, ?, now()
                from %s.steuer_markierung_version where markierung_id = ? and version = 1
                """.formatted(s, s), Testanmeldung.sub("inhaber-urinet"), id);
    }

    private UUID steuerMarkierungAnlegen(String name, int jahr, String status) throws SQLException {
        Beleg beleg = belege.get(name);
        UUID id = UUID.randomUUID();
        String s = schema(beleg.mandant());
        ausfuehren("insert into " + s + ".steuer_markierung (id, dokument_id, erstellt_von, erstellt_am) "
                        + "values (?, ?, ?, now())",
                id, beleg.id(), Testanmeldung.sub("inhaber-urinet"));
        ausfuehren("insert into " + s + ".steuer_markierung_version "
                        + "(markierung_id, version, steuerjahr, kategorie_code, kategorie_name, "
                        + "kategorie_bereich, status, status_vorher, betrag_uebernommen, waehrung, "
                        + "betrag_quelle, teilbetrag, begruendung, konfigurationsversion, geaendert_von, zeit_utc) "
                        + "values (?, 1, ?, 'PRIVAT_A', 'Privat A', 'PRIVAT', ?, null, "
                        + "0, 'CHF', 'DOKUMENT', false, null, 'synthetischer-test', ?, now())",
                id, jahr, status, Testanmeldung.sub("inhaber-urinet"));
        steuerMarkierungen.computeIfAbsent(beleg.mandant(), ignoriert -> new ArrayList<>()).add(id);
        return id;
    }

    @Angenommen("der Inhaber hat dem Treuhänder die Jahresfreigabe für {int} erteilt")
    public void jahresfreigabeErteilen(int jahr) {
        given().auth().oauth2(Testanmeldung.token("inhaber-urinet")).contentType("application/json")
                .body(Map.of("jahr", jahr, "treuhaenderId", Testanmeldung.sub("treuhaender-urinet")))
                .post("/api/v1/steuer/jahresfreigaben").then().statusCode(204);
        freigegebenesJahr = jahr;
    }

    @Wenn("der Inhaber die Jahresfreigabe für {int} widerruft")
    public void jahresfreigabeWiderrufen(int jahr) {
        freigabeWiderrufen(jahr);
        freigegebenesJahr = null;
    }

    @Wenn("«{word}» die zuvor ausgegebene Download-Adresse abruft")
    public void downloadAdresseAbrufen(String benutzer) {
        antwort = given().auth().oauth2(Testanmeldung.token(benutzer)).when().get(downloadAdresse);
    }

    @Dann("die Adresse verweist auf den geschützten API-Download")
    public void geschuetzterApiDownload() {
        assertThat(antwort.statusCode()).isEqualTo(200);
        downloadAdresse = antwort.jsonPath().getString("url");
        assertThat(downloadAdresse).isEqualTo("/api/v1/exporte/" + exportId + "/datei");
    }

    @Dann("der Privatmandanten-Download liefert das ZIP")
    public void privatDownload() {
        Response abruf = given().auth().oauth2(Testanmeldung.token("treuhaender-urinet"))
                .when().get(downloadAdresse);
        assertThat(abruf.statusCode()).isEqualTo(200);
        assertThat(Pruefsumme.von(abruf.asByteArray())).isEqualTo(antwort.jsonPath().getString("sha256"));
    }

    @Dann("die Antwort verrät keine Export- oder Dokumentdaten")
    public void keineDatenLecken() {
        assertThat(antwort.statusCode()).isIn(403, 404);
        assertThat(antwort.asString()).doesNotContain(exportId.toString(), "B_RECHNUNG", "B_LOHN", "B_ORIGINAL",
                "belegliste.csv", "sha256", "X-Amz");
    }

    @Dann("das ZIP enthält nur die sichtbaren Belege «{word}» und «{word}», nicht aber «{word}»")
    public void sichtbareBelege(String sichtbar1, String sichtbar2, String unsichtbar) throws Exception {
        List<String> dateinamen = zip().keySet().stream().filter(n -> n.startsWith("belege/")).toList();
        assertThat(dateinamen).hasSize(2);
        assertThat(dateinamen).contains(
                "belege/2025-03-14_AUSGANGSRECHNUNG_2025-007_Mueller-Soehne-AG.pdf",
                "belege/2025-06-30_LOHNABRECHNUNG_" + belege.get(sichtbar2).id() + "_ohne-partner.pdf");
        assertThat(dateinamen).noneMatch(n -> n.contains("2025-09-01_LIEFERANTENBELEG_F0003"));
        String belegliste = new String(zip().get("belegliste.csv"), StandardCharsets.UTF_8);
        assertThat(belegliste).contains(belege.get(sichtbar1).id().toString(), belege.get(sichtbar2).id().toString())
                .doesNotContain(belege.get(unsichtbar).id().toString());
    }

    @Dann("das ZIP enthält keine Tages-Manifeste und keine Verweise darauf in den Prüfsummen")
    public void keineTagesManifeste() throws Exception {
        Map<String, byte[]> inhalt = zip();
        assertThat(inhalt.keySet()).noneMatch(name -> name.startsWith("manifeste/"));
        assertThat(new String(inhalt.get("pruefsummen.sha256"), StandardCharsets.US_ASCII))
                .doesNotContain("manifeste/");
    }

    private void freigabeWiderrufen(int jahr) {
        given().auth().oauth2(Testanmeldung.token("inhaber-urinet"))
                .when().post("/api/v1/steuer/jahresfreigaben/" + jahr + "/"
                        + Testanmeldung.sub("treuhaender-urinet") + "/widerrufen")
                .then().statusCode(204);
    }

    private void steuerMarkierungenLoeschen() {
        assertAll("Steuermarkierungen entfernen", steuerMarkierungen.entrySet().stream().<Executable>map(eintrag -> () -> {
            try (Connection verbindung = datenbank.get().getConnection()) {
                verbindung.setAutoCommit(false);
                try {
                    try (Statement befehl = verbindung.createStatement()) {
                        befehl.execute("set local session_replication_role = replica");
                    }
                    try (PreparedStatement loeschen = verbindung.prepareStatement(
                            "delete from " + schema(eintrag.getKey())
                                    + ".steuer_markierung_version where markierung_id = any (?)")) {
                        loeschen.setArray(1, verbindung.createArrayOf("uuid", eintrag.getValue().toArray()));
                        loeschen.executeUpdate();
                    }
                    try (PreparedStatement loeschen = verbindung.prepareStatement(
                            "delete from " + schema(eintrag.getKey()) + ".steuer_markierung where id = any (?)")) {
                        loeschen.setArray(1, verbindung.createArrayOf("uuid", eintrag.getValue().toArray()));
                        loeschen.executeUpdate();
                    }
                    verbindung.commit();
                } catch (SQLException fehler) {
                    verbindung.rollback();
                    throw fehler;
                }
            }
        }));
    }

    private void konfigurationenWiederherstellen() {
        assertAll("Konfigurationen wiederherstellen", vorherigeKonfigurationen.entrySet().stream()
                .<Executable>map(eintrag -> () -> {
                    String s = schema(eintrag.getKey());
                    String sql = """
                            with naechste as (
                                select coalesce(max(version), 0) + 1 as nummer from %s.konfiguration_version
                            ), neu as (
                                select nummer, jsonb_set(?::jsonb, '{version}', to_jsonb(nummer), true) as inhalt
                                from naechste
                            )
                            insert into %s.konfiguration_version (version, wer, quelle, inhalt, sha256)
                            select nummer, 'synthetischer-test', 'DATEI', inhalt,
                                encode(sha256(convert_to(inhalt::text, 'UTF8')), 'hex')
                            from neu
                            """.formatted(s, s);
                    try (Connection verbindung = datenbank.get().getConnection();
                         PreparedStatement einfuegen = verbindung.prepareStatement(sql)) {
                        einfuegen.setString(1, eintrag.getValue());
                        assertThat(einfuegen.executeUpdate()).isEqualTo(1);
                    }
                }));
    }

    @Angenommen("im Mandanten «{word}» liegen diese Belege:")
    public void belegeAnlegen(String mandant, DataTable tabelle) throws SQLException {
        String s = schema(mandant);
        for (Map<String, String> z : tabelle.asMaps()) {
            String name = z.get("name");
            int jahr = Integer.parseInt(z.get("jahr"));
            UUID id = Testdokumente.anlegen(datenbank.get(), new Testdokumente.Angaben(mandant, z.get("art"),
                    z.get("vertraulichkeit"), true, Testanmeldung.sub("inhaber-urinet"), null, z.get("status")));
            boolean ohnePdfa = "ja".equals(z.get("pdfa_fehlt"));
            String schluessel = "archiv/" + jahr + "/" + id + "/" + (ohnePdfa ? "1-original.pdf" : "pdfa.pdf");
            byte[] inhalt = ((ohnePdfa ? "Original " : "PDF/A ") + name).getBytes(StandardCharsets.UTF_8);
            String version = TestAblage.ablegen(mandant, schluessel, inhalt);
            String sha = Pruefsumme.von(inhalt);
            boolean archiviert = "ARCHIVIERT".equals(z.get("status"));
            ausfuehren("update " + s + ".dokument set datum = ?, geschaeftsjahr = ?, partner_name = ?, pdfa_fehlt = ?, "
                            + "archiviert = ?, s3_pdfa = ?, s3_version_pdfa = ?, sha256_pdfa = ? where id = ?",
                    LocalDate.parse(z.get("datum")), jahr, z.get("partner"), ohnePdfa,
                    archiviert ? OffsetDateTime.now() : null, ohnePdfa ? null : schluessel,
                    ohnePdfa ? null : version, ohnePdfa ? null : sha, id);
            if (z.get("eingang") != null) {
                ausfuehren("update " + s + ".dokument set eingang = ? where id = ?",
                        OffsetDateTime.parse(z.get("eingang")), id);
            }
            if (ohnePdfa) {
                ausfuehren("insert into " + s + ".dokument_datei (dokument_id, nr, rolle, sha256, s3_schluessel, "
                        + "s3_version, mime, groesse) values (?, 1, 'ORIGINAL', ?, ?, ?, 'application/pdf', ?)",
                        id, sha, schluessel, version, (long) inhalt.length);
            }

            if (z.get("betrag") != null) {
                ausfuehren("insert into " + s + ".dokument_finanz (dokument_id, belegnummer, richtung, betrag) "
                        + "values (?, ?, ?, ?)", id, z.get("belegnummer"), z.get("richtung"),
                        new BigDecimal(z.get("betrag")));
            }
            belege.put(name, new Beleg(mandant, id, jahr, schluessel, sha));
        }
    }

    @Angenommen("der Beleg «{word}» ist als Wissensquelle markiert")
    public void belegMarkieren(String name) throws SQLException {
        Beleg beleg = belege.get(name);
        Testdokumente.alsWissensquelleMarkieren(datenbank.get(), beleg.mandant(), beleg.id());
    }

    @Angenommen("«{word}» ist die unbestätigte Hauptfassung von «{word}» mit Geschäftsjahr {int}")
    public void hauptfassungImEingang(String neu, String alt, int jahr) throws SQLException {
        Beleg haupt = belege.get(neu);
        Beleg fassung = belege.get(alt);
        String s = schema(haupt.mandant());
        ausfuehren("update " + s + ".dokument set hauptfassung = false where id = ?", fassung.id());
        ausfuehren("update " + s + ".dokument set bestaetigt = null, geschaeftsjahr = ? where id = ?",
                jahr == 0 ? null : jahr, haupt.id());
        ausfuehren("insert into " + s + ".dokument_beziehung (id, von_id, zu_id, typ, erstellt_von) "
                        + "values (?, ?, ?, 'FASSUNG', 'synthetischer-test')",
                UUID.randomUUID(), fassung.id(), haupt.id());
    }

    @Angenommen("«{word}» ist Hauptfassung von «{word}»")
    public void hauptfassungVon(String hauptName, String beilageName) throws SQLException {
        Beleg haupt = belege.get(hauptName);
        Beleg beilage = belege.get(beilageName);
        String s = schema(haupt.mandant());
        ausfuehren("update " + s + ".dokument set hauptfassung = false where id = ?", beilage.id());
        ausfuehren("insert into " + s + ".dokument_beziehung (id, von_id, zu_id, typ, erstellt_von) "
                       + "values (?, ?, ?, 'FASSUNG', 'synthetischer-test')",
                UUID.randomUUID(), beilage.id(), haupt.id());
    }

    @Dann("das ZIP verrät nichts über das Dokument «{word}»")
    public void dokumentNichtImZip(String name) throws Exception {
        String id = belege.get(name).id().toString();
        for (Map.Entry<String, byte[]> datei : zip().entrySet()) {
            assertThat(datei.getKey()).doesNotContain(id);
            assertThat(new String(datei.getValue(), StandardCharsets.UTF_8)).doesNotContain(id);
        }
    }

    @Dann("die Belegliste enthält das Dokument «{word}» nicht")
    public void dokumentNichtInBelegliste(String name) throws Exception {
        assertThat(new String(zip().get("belegliste.csv"), StandardCharsets.UTF_8))
                .doesNotContain(belege.get(name).id().toString());
    }

    @Dann("die Belegliste enthält das Dokument «{word}»")
    public void dokumentInBelegliste(String name) throws Exception {
        assertThat(new String(zip().get("belegliste.csv"), StandardCharsets.UTF_8))
                .contains(belege.get(name).id().toString());
    }

    @Angenommen("im Mandanten «{word}» liegen die Manifeste vom {word} und vom {word} mit Zeitstempel «{word}»")
    public void manifesteAnlegen(String mandant, String erstes, String zweites, String dienst) throws SQLException {
        for (String tag : List.of(erstes, zweites)) {
            manifestAnlegen(mandant, tag, dienst);
        }
    }

    @Angenommen("im Mandanten «{word}» liegt das Manifest vom {word} mit Zeitstempel «{word}»")
    public void manifestAnlegen(String mandant, String tag, String dienst) throws SQLException {
        {
            LocalDate datum = LocalDate.parse(tag);
            manifestLoeschen(mandant, datum);
            manifeste.add(new String[]{mandant, tag});
            Map<String, String[]> teile = new LinkedHashMap<>();
            for (String endung : List.of("json", "sig", dienst + ".tsr", dienst + ".kette.pem")) {
                byte[] inhalt = ("Manifest " + tag + " " + endung).getBytes(StandardCharsets.UTF_8);
                String key = "manifest/" + tag + "." + endung;
                teile.put(endung, new String[]{key, TestAblage.ablegen(mandant, key, inhalt), Pruefsumme.von(inhalt)});
            }
            String s = schema(mandant);
            ausfuehren("insert into " + s + ".manifest (datum, von, bis, sha256, vorher_sha256, anzahl, protokolle, "
                            + "s3_schluessel, s3_version, sig_sha256, sig_s3_version) values (?, null, ?, ?, null, 0, "
                            + "'{}'::jsonb, ?, ?, ?, ?)", datum, OffsetDateTime.now(), teile.get("json")[2],
                    teile.get("json")[0], teile.get("json")[1], teile.get("sig")[2], teile.get("sig")[1]);
            String[] tsr = teile.get(dienst + ".tsr");
            String[] kette = teile.get(dienst + ".kette.pem");
            ausfuehren("insert into " + s + ".manifest_zeitstempel (datum, dienst, gen_time, tsr_sha256, s3_schluessel, "
                            + "s3_version, pruefdaten) values (?, ?, ?, ?, ?, ?, cast(? as jsonb))", datum, dienst,
                    OffsetDateTime.now(), tsr[2], tsr[0], tsr[1], "[{\"art\":\"kette\",\"sha256\":\"" + kette[2]
                            + "\",\"s3_version\":\"" + kette[1] + "\"}]");
        }
    }

    @Angenommen("im Mandanten «{word}» wurde «{word}» am {word} archiviert")
    public void archiviertAm(String mandant, String name, String tag) throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection()) {
            verbindung.setAutoCommit(false);
            try (Statement trigger = verbindung.createStatement();
                 PreparedStatement aendern = verbindung.prepareStatement(
                         "update " + schema(mandant) + ".dokument set archiviert = ? where id = ?")) {
                trigger.execute("set local session_replication_role = replica");
                aendern.setObject(1, OffsetDateTime.parse(tag + "T10:00:00+01:00"));
                aendern.setObject(2, belege.get(name).id());
                assertThat(aendern.executeUpdate()).isEqualTo(1);
                verbindung.commit();
            } catch (SQLException e) {
                verbindung.rollback();
                throw e;
            }
        }
    }

    @Wenn("«{word}» den Jahresexport mit dem Body «{}» anfordert")
    public void anfordernRoh(String benutzer, String body) {
        antwort = given().auth().oauth2(Testanmeldung.token(benutzer)).contentType("application/json")
                .body(body).when().post("/api/v1/exporte");
    }

    @Wenn("«{word}» den Export «{word}» abruft")
    public void abrufenRoh(String benutzer, String id) {
        antwort = given().auth().oauth2(Testanmeldung.token(benutzer)).when().get("/api/v1/exporte/" + id);
    }

    @Wenn("«{word}» den geschützten Download des Exports abruft")
    public void geschuetztenDownloadAbrufen(String benutzer) {
        antwort = given().auth().oauth2(Testanmeldung.token(benutzer))
                .when().get("/api/v1/exporte/" + exportId + "/datei");
    }

    @Und("«{word}» erhält für einen unbekannten Export dieselbe Antwort beim «{word}»")
    public void unbekannterExportGleicheAntwort(String benutzer, String abruf) {
        String suffix = switch (abruf) {
            case "Status" -> "";
            case "Download" -> "/datei";
            default -> throw new IllegalArgumentException("Unbekannte Abrufart");
        };
        Response unbekannt = given().auth().oauth2(Testanmeldung.token(benutzer))
                .when().get("/api/v1/exporte/" + UUID.randomUUID() + suffix);
        assertThat(ProblemDetails.pruefen(unbekannt, antwort.statusCode()))
                .isEqualTo(ProblemDetails.pruefen(antwort, antwort.statusCode()));
        for (String feld : List.of("type", "title", "detail")) {
            assertThat(unbekannt.jsonPath().getString(feld)).isEqualTo(antwort.jsonPath().getString(feld));
        }
    }

    @Und("Mitarbeiter und Geschäftsstelle erhalten beim Exportabruf dieselbe Rollenverweigerung")
    public void exportAbrufRollenverweigerung() {
        for (String benutzer : List.of("mitarbeiter-urinet", "geschaeftsstelle-vhf-gsk")) {
            for (String suffix : List.of("", "/datei")) {
                String token = Testanmeldung.token(benutzer);
                Response vorhanden = given().auth().oauth2(token)
                        .when().get("/api/v1/exporte/" + exportId + suffix);
                Response unbekannt = given().auth().oauth2(token)
                        .when().get("/api/v1/exporte/" + UUID.randomUUID() + suffix);
                assertThat(ProblemDetails.pruefen(vorhanden, 403)).isEqualTo("NICHT_ERLAUBT");
                assertThat(ProblemDetails.pruefen(unbekannt, 403)).isEqualTo("NICHT_ERLAUBT");
                for (String feld : List.of("type", "title", "detail")) {
                    assertThat(unbekannt.jsonPath().getString(feld)).isEqualTo(vorhanden.jsonPath().getString(feld));
                }
            }
        }
    }

    @Wenn("«{word}» den Jahresexport {int} anfordert")
    public void anfordern(String benutzer, int jahr) {
        antwort = given().auth().oauth2(Testanmeldung.token(benutzer)).contentType("application/json")
                .body(Map.of("geschaeftsjahr", jahr)).when().post("/api/v1/exporte");
        if (antwort.statusCode() == 202) {
            exportId = UUID.fromString(antwort.jsonPath().getString("id"));
            if (benutzer.endsWith("-kbexport-test")) privatExportIds.add(exportId);
        }
    }

    @Wenn("«{word}» die Liste der Exporte abruft")
    public void liste(String benutzer) {
        antwort = given().auth().oauth2(Testanmeldung.token(benutzer)).when().get("/api/v1/exporte");
    }

    @Dann("die Exportliste enthält den aktuellen Export nicht")
    public void exportNichtSichtbar() {
        assertThat(antwort.statusCode()).isEqualTo(200);
        assertThat(antwort.asString()).doesNotContain(exportId.toString());
    }

    @Dann("die Exportliste hat keinen Protokolleintrag erzeugt")
    public void listeOhneProtokolleintrag() throws SQLException {
        long stand = protokollStandGemerkt("urinet");
        try (Connection v = datenbank.get().getConnection(); PreparedStatement p = v.prepareStatement(
                "select count(*) from " + schema("urinet") + ".zugriff_protokoll where id > ?")) {
            p.setLong(1, stand);
            try (ResultSet z = p.executeQuery()) {
                assertThat(z.next()).isTrue();
                assertThat(z.getLong(1)).isZero();
            }
        }
    }

    @Angenommen("ein Export eines anderen Treuhänders für Jahr {int}")
    public void exportAndererTreuhander(int jahr) throws SQLException {
        exportId = UUID.randomUUID();
        ausfuehren("insert into " + schema("urinet")
                        + ".export (id, geschaeftsjahr, status, benutzer, rolle) values (?, ?, 'FEHLER', ?, 'TREUHAENDER')",
                exportId, jahr, "synthetischer-anderer-treuhaender");
    }

    @Dann("antwortet das Archiv auf die Anforderung mit 202 und Status «{word}»")
    public void angenommen(String status) {
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(202);
        assertThat(antwort.jsonPath().getString("status")).isEqualTo(status);
        assertThat(antwort.jsonPath().getString("url")).isNull();
    }

    @Dann("antwortet das Archiv auf die Anforderung mit {int} «{word}»")
    public void abgelehnt(int status, String fehlercode) {
        assertThat(ProblemDetails.pruefen(antwort, status)).isEqualTo(fehlercode);
    }

    @Und("für «{word}» ist ein Auftrag «{word}» eingereiht")
    public void eingereiht(String mandant, String typ) throws SQLException {
        assertThat(auftraegeVon(mandant, typ)).isEqualTo(1);
    }

    @Und("für «{word}» ist kein Auftrag «{word}» eingereiht")
    public void nichtEingereiht(String mandant, String typ) throws SQLException {
        assertThat(auftraegeVon(mandant, typ)).isZero();
    }

    @Wenn("der Worker die Aufträge abarbeitet")
    public void abarbeiten() throws Exception {
        auftraege.abarbeiten();
    }

    @Wenn("der Worker mitten im Export abstürzt und seit {int} Minuten kein Lebenszeichen mehr gab")
    public void workerAbgestuerzt(int minuten) throws SQLException {
        // wie nach einem Absturz der JVM (z. B. Metaspace-OOM): LAEUFT, Lebenszeichen bleibt stehen
        auftraege.aendern(exportAuftrag(), "status = 'LAEUFT', gestartet = now() - interval '" + minuten
                + " minutes', lebenszeichen = now() - interval '" + minuten + " minutes', nicht_vor = null");
    }

    @Wenn("das Archiv verwaiste Aufträge aufräumt")
    public void verwaisteAufraeumen() {
        aufraeumen.aufraeumen();
    }

    @Wenn("die Wartezeit des Auftrags abgelaufen ist")
    public void wartezeitAbgelaufen() throws SQLException {
        auftraege.aendern(exportAuftrag(), "nicht_vor = now() - interval '1 second'");
    }

    @Dann("steht der Export «{word}» ohne Fehler-ID in der Liste")
    public void ohneFehlerId(String status) {
        Response liste = exportListe();
        String stelle = "find { it.id == '" + exportId + "' }.";
        assertThat(liste.jsonPath().getString(stelle + "status")).isEqualTo(status);
        assertThat(liste.jsonPath().getString(stelle + "fehlerId")).isNull();
        assertThat(liste.jsonPath().getString(stelle + "fehlerArt")).isNull();
    }

    @Dann("steht der Export «{word}» mit der Fehlerart «{word}» und der Fehler-ID des Auftrags in der Liste")
    public void mitFehlerId(String status, String art) throws SQLException {
        Response liste = exportListe();
        String stelle = "find { it.id == '" + exportId + "' }.";
        assertThat(liste.jsonPath().getString(stelle + "status")).isEqualTo(status);
        assertThat(liste.jsonPath().getString(stelle + "fehlerArt")).isEqualTo(art);
        String auftragFehler = String.valueOf(auftraege.zeile(exportAuftrag()).fehler());
        assertThat(auftragFehler).startsWith("verwaist fehler-id=");
        assertThat(liste.jsonPath().getString(stelle + "fehlerId")).isEqualTo(auftraege.zeile(exportAuftrag()).fehlerId());
    }

    @Dann("der Auftrag «{word}» läuft weiter")
    public void auftragLaeuft(String typ) throws SQLException {
        assertThat(auftraege.zeile(exportAuftrag()).status()).isEqualTo("LAEUFT");
        assertThat(auftraege.zeile(exportAuftrag()).versuche()).isZero();
    }

    private Response exportListe() {
        Response liste = given().auth().oauth2(Testanmeldung.token("inhaber-urinet")).when().get("/api/v1/exporte");
        assertThat(liste.statusCode()).isEqualTo(200);
        return liste;
    }

    private long exportAuftrag() throws SQLException {
        Object id = auftraege.wertAus("select max(id) from public.auftrag where typ = 'EXPORT_JAHR'");
        return ((Number) id).longValue();
    }

    @Dann("ist der Export «{word}» mit {int} Belegen")
    public void fertig(String status, int anzahl) {
        Response liste = given().auth().oauth2(Testanmeldung.token("inhaber-urinet")).when().get("/api/v1/exporte");
        assertThat(liste.statusCode()).isEqualTo(200);
        assertThat(liste.jsonPath().getString("find { it.id == '" + exportId + "' }.status")).isEqualTo(status);
        assertThat(liste.jsonPath().getInt("find { it.id == '" + exportId + "' }.anzahl")).isEqualTo(anzahl);
        assertThat(liste.jsonPath().getString("find { it.id == '" + exportId + "' }.url")).isNull();
    }

    @Und("das ZIP enthält genau diese Dateien:")
    public void dateien(DataTable tabelle) throws Exception {
        List<String> erwartet = tabelle.asMaps().stream().map(z -> ersetzen(z.get("datei"))).toList();
        assertThat(zip().keySet()).containsExactlyInAnyOrderElementsOf(erwartet);
    }

    @Und("das ZIP enthält diese Dateien:")
    public void enthaelt(DataTable tabelle) throws Exception {
        assertThat(zip().keySet()).containsAll(tabelle.asMaps().stream().map(z -> ersetzen(z.get("datei"))).toList());
    }

    @Und("das ZIP enthält keine Datei «{}»")
    public void enthaeltNicht(String datei) throws Exception {
        assertThat(zip().keySet()).doesNotContain(datei);
    }

    @Und("im ZIP hat «{}» den Inhalt «{}»")
    public void inhalt(String datei, String text) throws Exception {
        assertThat(new String(zip().get(ersetzen(datei)), StandardCharsets.UTF_8)).isEqualTo(text);
    }

    @Und("«belegliste.csv» im ZIP ist UTF-8 mit BOM, Semikolon und CRLF und hat diese Zeilen:")
    public void belegliste(DataTable tabelle) throws Exception {
        byte[] roh = zip().get("belegliste.csv");
        assertThat(Arrays.copyOf(roh, 3)).containsExactly(0xEF, 0xBB, 0xBF);
        String text = new String(roh, 3, roh.length - 3, StandardCharsets.UTF_8);
        assertThat(text).endsWith("\r\n").doesNotContain("\r\n\n");
        assertThat(text.replace("\r\n", "")).doesNotContain("\n");
        List<CSVRecord> zeilen = CSVFormat.DEFAULT.builder().setDelimiter(';').get().parse(new StringReader(text))
                .getRecords();
        List<List<String>> erwartet = tabelle.asLists().stream()
                .map(z -> z.stream().map(w -> w == null ? "" : ersetzen(w)).toList()).toList();
        assertThat(zeilen.stream().map(CSVRecord::toList).toList()).containsExactlyInAnyOrderElementsOf(erwartet);
        assertThat(zeilen.getFirst().toList()).isEqualTo(erwartet.getFirst());
    }

    @Und("«pruefsummen.sha256» im ZIP nennt jede andere Datei des ZIP mit ihrer SHA-256")
    public void pruefsummen() throws Exception {
        Map<String, byte[]> dateien = zip();
        String text = new String(dateien.get("pruefsummen.sha256"), StandardCharsets.US_ASCII);
        Map<String, String> summen = new LinkedHashMap<>();
        for (String zeile : text.split("\n")) {
            String[] teile = zeile.split(" {2}", 2);
            assertThat(teile[0]).matches("[0-9a-f]{64}");
            assertThat(summen.put(teile[1], teile[0])).as("doppelt: " + teile[1]).isNull();
        }
        assertThat(text).endsWith("\n");
        assertThat(summen.keySet()).containsExactlyInAnyOrderElementsOf(dateien.keySet().stream()
                .filter(n -> !n.equals("pruefsummen.sha256")).toList());
        summen.forEach((name, sha) -> assertThat(Pruefsumme.von(dateien.get(name))).as(name).isEqualTo(sha));
    }

    @Dann("folgt jeder Name unter «belege\\/» im ZIP dem Muster «<datum>_<art>_<belegnummer|id>_<partner>.pdf» nur mit ASCII ohne Leerzeichen")
    public void muster() throws Exception {
        List<String> namen = zip().keySet().stream().filter(n -> n.startsWith("belege/")).toList();
        assertThat(namen).hasSize(3);
        for (String n : namen) {
            String name = n.substring("belege/".length());
            assertThat(name).matches(ExportDateiname.MUSTER).endsWith(".pdf").doesNotContain(" ");
            assertThat(name.chars().allMatch(c -> c > ' ' && c <= '~')).as(name).isTrue();
        }
    }

    @Wenn("«{word}» den Export abruft")
    public void abrufen(String benutzer) {
        antwort = given().auth().oauth2(Testanmeldung.token(benutzer)).when().get("/api/v1/exporte/" + exportId);
    }

    @Wenn("der Export vor {int} Stunden fertig geworden ist")
    public void zurueckdatieren(int stunden) throws SQLException {
        ausfuehren("update " + schema("urinet") + ".export set fertig = ? where id = ?",
                OffsetDateTime.now().minusHours(stunden), exportId);
    }

    @Dann("liefert das Archiv eine Adresse, die höchstens bis 24 Stunden nach der Fertigstellung gilt und nicht zwischengespeichert wird")
    public void adresse() {
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(200);
        assertThat(antwort.header("Cache-Control")).contains("no-store");
        assertThat(antwort.jsonPath().getString("status")).isEqualTo("FERTIG");
        Instant fertig = Instant.parse(antwort.jsonPath().getString("fertig"));
        Instant gueltigBis = Instant.parse(antwort.jsonPath().getString("gueltigBis"));
        assertThat(gueltigBis).isEqualTo(fertig.plus(24, ChronoUnit.HOURS));
        String url = antwort.jsonPath().getString("url");
        assertThat(url).contains("versionId=", "exporte/" + exportId + ".zip");
        Matcher gueltig = GUELTIG.matcher(url);
        assertThat(gueltig.find()).isTrue();
        long sekunden = Long.parseLong(gueltig.group(1));
        assertThat(sekunden).isPositive().isLessThanOrEqualTo(Instant.now().until(gueltigBis, ChronoUnit.SECONDS) + 1);
    }

    @Und("die Adresse liefert das ZIP mit der SHA-256 des Exports")
    public void zipUeberAdresse() throws Exception {
        try (HttpClient http = HttpClient.newHttpClient()) {
            HttpResponse<byte[]> abruf = http.send(HttpRequest.newBuilder(URI.create(antwort.jsonPath().getString("url")))
                    .GET().build(), HttpResponse.BodyHandlers.ofByteArray());
            assertThat(abruf.statusCode()).isEqualTo(200);
            assertThat(abruf.headers().firstValue("Content-Disposition").orElse(""))
                    .contains("jahresexport-urinet-2025.zip");
            assertThat(Pruefsumme.von(abruf.body())).isEqualTo(antwort.jsonPath().getString("sha256"));
        }
    }

    @Und("hat der Inhaber eine Mail zum Export erhalten, die nur den Link auf die Seite «Export» und die Export-ID nennt")
    public void mail() {
        String mailpit = "http://localhost:" + mailpitPort.orElseThrow();
        Response nachrichten = given().baseUri(mailpit).queryParam("query", "subject:\"" + exportId + "\"")
                .when().get("/api/v1/search");
        assertThat(nachrichten.statusCode()).isEqualTo(200);
        List<String> ids = nachrichten.jsonPath().getList("messages.ID");
        assertThat(ids).as(nachrichten.asString()).hasSize(1);
        Response nachricht = given().baseUri(mailpit).when().get("/api/v1/message/" + ids.getFirst());
        assertThat(nachricht.jsonPath().<String>getList("To.Address")).containsExactly("inhaber@example.invalid");
        String text = nachricht.jsonPath().getString("Text");
        assertThat(text).contains(exportId.toString(), "http://localhost:8080/export");
        assertThat(text).doesNotContain("X-Amz", "versionId", "exporte/", "Müller", "2025-007", "PDF/A", "HYPERLINK",
                antwort.jsonPath().getString("sha256"));
        assertThat(nachricht.jsonPath().getList("Attachments")).isEmpty();
    }

    @Dann("liefert das Archiv den Export mit Status «{word}» ohne Adresse")
    public void ohneAdresse(String status) {
        assertThat(antwort.statusCode()).isEqualTo(200);
        assertThat(antwort.jsonPath().getString("status")).isEqualTo(status);
        assertThat(antwort.jsonPath().getString("url")).isNull();
    }

    @Angenommen("der Stand des Zugriffsprotokolls für den Export von «{word}» ist gemerkt")
    public void standMerken(String mandant) throws SQLException {
        protokollStand.put(mandant, protokollStand(mandant));
    }

    @Dann("enthält das Zugriffsprotokoll von «{word}» für den Export genau diese neuen Einträge:")
    public void protokoll(String mandant, DataTable tabelle) throws SQLException {
        String sha = zipSha(mandant);
        List<List<String>> ist = new ArrayList<>();
        try (Connection v = datenbank.get().getConnection(); PreparedStatement p = v.prepareStatement(
                "select benutzer, rolle, aktion, details ->> 'sha256' from " + schema(mandant)
                        + ".zugriff_protokoll where dokument_id = ? order by id")) {
            p.setObject(1, exportId, Types.OTHER);
            try (ResultSet z = p.executeQuery()) {
                while (z.next()) {
                    ist.add(Arrays.asList(z.getString(1), z.getString(2), z.getString(3),
                            z.getString(4) == null ? "" : z.getString(4).equals(sha) ? "ZIP" : z.getString(4)));
                }
            }
        }
        List<List<String>> erwartet = tabelle.asMaps().stream().map(z -> Arrays.asList(
                Testanmeldung.sub(z.get("benutzer")), z.get("rolle"), z.get("aktion"),
                z.get("sha256") == null ? "" : z.get("sha256"))).toList();
        assertThat(ist).containsExactlyElementsOf(erwartet);
    }

    @Und("das Zugriffsprotokoll von «{word}» hat genau einen neuen Eintrag VERWEIGERT von «{word}»")
    public void verweigert(String mandant, String benutzer) throws SQLException {
        long stand = protokollStandGemerkt(mandant);
        List<String[]> neu = new ArrayList<>();
        try (Connection v = datenbank.get().getConnection(); PreparedStatement p = v.prepareStatement(
                "select benutzer, aktion, details ->> 'fehlercode' from " + schema(mandant)
                        + ".zugriff_protokoll where id > ? order by id")) {
            p.setLong(1, stand);
            try (ResultSet z = p.executeQuery()) {
                while (z.next()) {
                    neu.add(new String[]{z.getString(1), z.getString(2), z.getString(3)});
                }
            }
        }
        assertThat(neu).hasSize(1);
        assertThat(neu.getFirst()).containsExactly(Testanmeldung.sub(benutzer), "VERWEIGERT", "NICHT_ERLAUBT");
    }

    @Dann("antwortet der Abruf des Exports so:")
    public void abrufMatrix(DataTable tabelle) {
        for (Map<String, String> z : tabelle.asMaps()) {
            Response r = given().auth().oauth2(Testanmeldung.token(z.get("benutzer"))).when()
                    .get("/api/v1/exporte/" + exportId);
            int status = Integer.parseInt(z.get("status"));
            if (status == 200) {
                assertThat(r.statusCode()).as(z.get("benutzer")).isEqualTo(200);
                assertThat(r.jsonPath().getString("url")).as(z.get("benutzer")).isNotBlank();
            } else {
                assertThat(ProblemDetails.pruefen(r, status)).as(z.get("benutzer")).isEqualTo(z.get("fehlercode"));
            }
        }
    }

    @Dann("liegt das ZIP ohne Sperre unter «exporte\\/<id>.zip» im Bucket von «{word}»")
    public void ohneSperre(String mandant) throws SQLException {
        String[] ablage = ablage(mandant);
        assertThat(ablage[0]).isEqualTo("exporte/" + exportId + ".zip");
        assertThat(TestAblage.versionen(mandant, ablage[0])).containsExactly(ablage[0] + "@" + ablage[1]);
        assertThat(TestAblage.gesperrt(mandant, ablage[0], ablage[1])).isFalse();
    }

    @Und("der Bucket von «{word}» entfernt alles unter «exporte\\/» nach {int} Tagen")
    public void lebenszyklus(String mandant, int tage) {
        List<LifecycleRule> regeln = TestAblage.lebenszyklus(mandant).stream()
                .filter(r -> r.filter() != null && "exporte/".equals(r.filter().prefix())).toList();
        assertThat(regeln).singleElement().satisfies(r -> {
            assertThat(r.statusAsString()).isEqualTo("Enabled");
            assertThat(r.expiration().days()).isEqualTo(tage);
            assertThat(r.noncurrentVersionExpiration().noncurrentDays()).isEqualTo(1);
        });
    }

    private Map<String, byte[]> zip() throws SQLException, IOException {
        if (zip == null) {
            String[] ablage = ablage("urinet");
            zip = new LinkedHashMap<>();
            try (ZipInputStream ein = new ZipInputStream(new ByteArrayInputStream(
                    TestAblage.lesen("urinet", ablage[0], ablage[1])), StandardCharsets.UTF_8)) {
                for (ZipEntry e = ein.getNextEntry(); e != null; e = ein.getNextEntry()) {
                    assertThat(zip.put(e.getName(), ein.readAllBytes())).as("doppelt: " + e.getName()).isNull();
                }
            }
        }
        return zip;
    }

    /** Schlüssel und Versions-ID des ZIP aus {@code export}. */
    private String[] ablage(String mandant) throws SQLException {
        try (Connection v = datenbank.get().getConnection(); PreparedStatement p = v.prepareStatement(
                "select s3_schluessel, s3_version, sha256 from " + schema(mandant) + ".export where id = ?")) {
            p.setObject(1, exportId, Types.OTHER);
            try (ResultSet z = p.executeQuery()) {
                assertThat(z.next()).as("Export " + exportId).isTrue();
                assertThat(z.getString(1)).as("Export fertig").isNotNull();
                return new String[]{z.getString(1), z.getString(2), z.getString(3)};
            }
        }
    }

    private String zipSha(String mandant) throws SQLException {
        return ablage(mandant)[2];
    }

    /** {@code {NAME}} → Dokument-ID, {@code {sha NAME}} → SHA-256 der Datei des Belegs. */
    private String ersetzen(String text) {
        Matcher m = PLATZHALTER.matcher(text);
        StringBuilder aus = new StringBuilder();
        while (m.find()) {
            Beleg b = belege.get(m.group(2));
            assertThat(b).as("Beleg " + m.group(2)).isNotNull();
            m.appendReplacement(aus, m.group(1) == null ? b.id().toString() : b.sha256());
        }
        return m.appendTail(aus).toString();
    }

    private long auftraegeVon(String mandant, String typ) throws SQLException {
        try (Connection v = datenbank.get().getConnection(); PreparedStatement p = v.prepareStatement(
                "select count(*) from public.auftrag where mandant = ? and typ = ?")) {
            p.setString(1, mandant);
            p.setString(2, typ);
            try (ResultSet z = p.executeQuery()) {
                z.next();
                return z.getLong(1);
            }
        }
    }

    private long protokollStandGemerkt(String mandant) {
        Long stand = protokollStand.get(mandant);
        assertThat(stand).as("Stand des Zugriffsprotokolls von " + mandant + " gemerkt").isNotNull();
        return stand;
    }

    private long protokollStand(String mandant) throws SQLException {
        try (Connection v = datenbank.get().getConnection(); Statement befehl = v.createStatement();
             ResultSet z = befehl.executeQuery("select coalesce(max(id), 0) from " + schema(mandant)
                     + ".zugriff_protokoll")) {
            z.next();
            return z.getLong(1);
        }
    }

    private void manifestLoeschen(String mandant, LocalDate datum) throws SQLException {
        if (!vorhanden(mandant)) {
            return;
        }
        String s = schema(mandant);
        try (Connection v = datenbank.get().getConnection()) {
            v.setAutoCommit(false);
            try (Statement befehl = v.createStatement()) {
                // manifest und manifest_zeitstempel sind nur Einfügen; replica schaltet die Trigger ab (nur in Tests)
                befehl.execute("set local session_replication_role = replica");
                for (String tabelle : List.of("manifest_zeitstempel", "manifest")) {
                    try (PreparedStatement p = v.prepareStatement("delete from " + s + "." + tabelle + " where datum = ?")) {
                        p.setObject(1, datum);
                        p.executeUpdate();
                    }
                }
                v.commit();
            } catch (SQLException e) {
                v.rollback();
                throw e;
            } finally {
                v.setAutoCommit(true);
            }
        }
    }

    private boolean vorhanden(String mandant) throws SQLException {
        try (Connection v = datenbank.get().getConnection(); PreparedStatement p = v.prepareStatement(
                "select 1 from public.mandant where code = ?")) {
            p.setString(1, mandant);
            try (ResultSet z = p.executeQuery()) {
                return z.next();
            }
        }
    }

    private void ausfuehren(String sql, Object... werte) throws SQLException {
        try (Connection v = datenbank.get().getConnection(); PreparedStatement p = v.prepareStatement(sql)) {
            for (int i = 0; i < werte.length; i++) {
                if (werte[i] instanceof UUID uuid) {
                    p.setObject(i + 1, uuid, Types.OTHER);
                } else if (werte[i] instanceof OffsetDateTime zeit) {
                    p.setObject(i + 1, zeit, Types.TIMESTAMP_WITH_TIMEZONE);
                } else {
                    p.setObject(i + 1, werte[i]);
                }
            }
            p.executeUpdate();
        }
    }

    private static String schema(String mandant) {
        return new MandantCode(mandant).schema();
    }
}
