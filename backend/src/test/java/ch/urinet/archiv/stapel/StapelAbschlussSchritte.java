package ch.urinet.archiv.stapel;

import ch.urinet.archiv.ablage.application.AblagePort;
import ch.urinet.archiv.ablage.domain.AbgelegteDatei;
import ch.urinet.archiv.ablage.domain.DateiRolle;
import ch.urinet.archiv.ablage.domain.StapelSchluessel;
import ch.urinet.archiv.dokument.Testdokumente;
import ch.urinet.archiv.gemeinsam.Testanmeldung;
import ch.urinet.archiv.mandant.application.MandantBucket;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.stapel.application.StapelAbschluss;
import ch.urinet.archiv.verarbeitung.AuftragTestHilfe;
import ch.urinet.archiv.verarbeitung.VerarbeitungTestHilfe;
import ch.urinet.archiv.verarbeitung.VerarbeitungTestHilfe.Quelle;
import ch.urinet.archiv.mandant.application.MandantKontext;
import ch.urinet.archiv.verarbeitung.application.Auftrag;
import ch.urinet.archiv.verarbeitung.application.DokumentUeberwachung;
import ch.urinet.archiv.verarbeitung.application.ManifestVergleich;
import ch.urinet.archiv.verarbeitung.domain.Befund;
import ch.urinet.archiv.verarbeitung.domain.Nutzlast;
import io.agroal.api.AgroalDataSource;
import io.cucumber.java.After;
import io.cucumber.java.de.Angenommen;
import io.cucumber.java.de.Dann;
import io.cucumber.java.de.Wenn;
import io.restassured.http.ContentType;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.junit.jupiter.api.function.Executable;
import software.amazon.awssdk.core.ResponseBytes;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.ObjectLockRetention;
import software.amazon.awssdk.services.s3.model.ObjectLockRetentionMode;
import software.amazon.awssdk.services.s3.model.ObjectVersion;
import software.amazon.awssdk.services.s3.model.S3Exception;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertAll;

/**
 * Schritte zum Lebenszyklus des Stapel-Originals (Spec 09, Aufgabe 28.9; Req 5.3 bis 5.6 und 5.8). Legt Stapel und
 * Dokumente direkt in Datenbank und Object Storage (MinIO mit Object Lock) an, wie sie Empfang (28.5) und Trennung
 * (28.8) hinterlassen, und führt den Auftrag {@code STAPEL_ABSCHLUSS} über die echte Auftragsschlange aus. Nur
 * synthetische Inhalte (Req 16.15).
 */
public class StapelAbschlussSchritte {

    private static final DateTimeFormatter DATUM = DateTimeFormatter.ofPattern("dd.MM.yyyy");
    private static final ZoneId ZUERICH = ZoneId.of("Europe/Zurich");
    private static final String PDF = "application/pdf";

    /** Ein Teststapel: Mandant, ID, SHA-256 des Originals; {@code dokumente} zählt die Seitenbereiche. */
    private record Stapel(String mandant, UUID id, String sha256, int[] dokumente) {
    }

    @Inject
    Instance<AgroalDataSource> datenbank;

    @Inject
    AuftragTestHilfe auftraege;

    @Inject
    VerarbeitungTestHilfe verarbeitung;

    @Inject
    MandantBucket buckets;

    @Inject
    AblagePort ablage;

    @Inject
    ManifestVergleich manifest;

    @Inject
    S3Client s3;

    @Inject
    DokumentUeberwachung ueberwachung;

    @Inject
    StapelAbschluss abschluss;

    @Inject
    MandantKontext kontext;

    @ConfigProperty(name = "archiv.ablage.bucket-praefix")
    String bucketPraefix;

    private final Map<String, Stapel> stapel = new HashMap<>();
    private final Map<String, UUID> dokumente = new HashMap<>();
    private final Map<String, String> dokumentMandant = new HashMap<>();
    private final Map<String, Instant> gemerkteSperren = new HashMap<>();
    private final List<Long> fremdeAuftraege = new ArrayList<>();

    @After
    public void aufraeumen() {
        Map<String, List<UUID>> jeMandant = new HashMap<>();
        dokumente.forEach((name, id) -> jeMandant.computeIfAbsent(dokumentMandant.get(name), m -> new ArrayList<>())
                .add(id));
        assertAll("Stapelabschluss zurücksetzen",
                () -> assertAll("Dokumente entfernen", jeMandant.entrySet().stream().<Executable>map(eintrag -> () ->
                        Testdokumente.loeschen(datenbank.get(), eintrag.getKey(), eintrag.getValue()))),
                () -> assertAll("Stapel entfernen", stapel.values().stream().<Executable>map(s -> () ->
                        assertAll("Stapel zurücksetzen",
                                () -> ausfuehren("delete from " + schema(s.mandant()) + ".stapel where id = ?", s.id()),
                                () -> ablage.loeschenStapelEingang(new MandantCode(s.mandant()), s.id()),
                                () -> ausfuehren("delete from public.auftrag where typ = 'STAPEL_ABSCHLUSS' "
                                        + "and nutzlast ->> 'stapelId' = ?", s.id().toString())))));
        stapel.clear();
        dokumente.clear();
        gemerkteSperren.clear();
    }

    @Angenommen("der Stapel-Abschluss ist bereit")
    public void bereit() throws Exception {
        auftraege.vorbereiten();
        for (String mandant : List.of("urinet", "vhf-gsk")) {
            buckets.einrichten(bucket(mandant));
        }
    }

    @Angenommen("im Mandanten «{word}» liegt der getrennte Stapel «{word}»")
    public void getrennterStapel(String mandant, String name) throws Exception {
        anlegen(mandant, name, Instant.now());
    }

    @Angenommen("zum Stapel «{word}» gehört das archivierte Dokument «{word}» mit gesetzlicher Pflicht bis «{word}»")
    public void archiviertMitPflicht(String stapelName, String name, String bis) throws SQLException {
        dokument(stapelName, name, "ARCHIVIERT", "QUITTUNG", LocalDate.parse(bis, DATUM));
    }

    @Angenommen("zum Stapel «{word}» gehört das archivierte Dokument «{word}» ohne gesetzliche Pflicht")
    public void archiviertOhnePflicht(String stapelName, String name) throws SQLException {
        // OFFERTE hat in den Testmandanten keine gesetzliche Pflicht
        dokument(stapelName, name, "ARCHIVIERT", "OFFERTE", LocalDate.of(2030, 12, 31));
    }

    @Angenommen("zum Stapel «{word}» gehört das verworfene Dokument «{word}»")
    public void verworfen(String stapelName, String name) throws SQLException {
        dokument(stapelName, name, "VERWORFEN", null, null);
    }

    @Angenommen("zum Stapel «{word}» gehört das Dokument «{word}» im Eingangskorb")
    public void imEingangskorb(String stapelName, String name) throws Exception {
        Stapel s = stapel(stapelName);
        UUID id = verarbeitung.anlegen(s.mandant(), "SCAN", "EINGANGSKORB", List.of(new Quelle(DateiRolle.ORIGINAL, 1,
                "pdf", PDF, ("%PDF-1.4\n% synthetisches Stapeldokument " + UUID.randomUUID() + "\n%%EOF\n")
                .getBytes(StandardCharsets.US_ASCII))));
        int nr = naechsteSeite(s);
        ausfuehren("update " + schema(s.mandant()) + ".dokument set erstellt_von = ?, stapel_id = ?, stapel_von = ?, "
                + "stapel_bis = ? where id = ?", Testanmeldung.sub("inhaber-urinet"), s.id(), nr, nr, id);
        dokumente.put(name, id);
        dokumentMandant.put(name, s.mandant());
    }

    @Angenommen("im Mandanten «{word}» ist das Stapel-Original «{word}» am «{word}» um «{word}» archiviert")
    public void archiviertAm(String mandant, String name, String datum, String uhrzeit) throws Exception {
        Instant zeit = LocalDate.parse(datum, DATUM).atTime(LocalTime.parse(uhrzeit)).atZone(ZUERICH).toInstant();
        Stapel s = anlegen(mandant, name, zeit.minusSeconds(3600));
        dokument(name, name + "-dokument", "ARCHIVIERT", "QUITTUNG", LocalDate.of(2037, 12, 31));
        abschliessen(s);
        ausfuehren("update " + schema(mandant) + ".stapel set abgeschlossen = ? where id = ?", Timestamp.from(zeit),
                s.id());
    }

    @Angenommen("die gespeicherte Prüfsumme des Stapels «{word}» wird verfälscht")
    public void verfaelscht(String name) throws SQLException {
        Stapel s = stapel(name);
        ausfuehren("update " + schema(s.mandant()) + ".stapel set sha256 = ? where id = ?", "0".repeat(64), s.id());
    }

    @Wenn("der Abschluss für den Stapel «{word}» läuft")
    public void abschlussLaeuft(String name) throws Exception {
        abschliessen(stapel(name));
    }

    @Angenommen("die Sperre des Stapel-Originals von «{word}» ist gemerkt")
    public void sperreMerken(String name) throws SQLException, InterruptedException {
        Stapel s = stapel(name);
        gemerkteSperren.put(name, sperre(s.mandant(), archivSchluessel(s), archivVersion(s))
                .orElseThrow(() -> new IllegalStateException("Sperre des Stapel-Originals fehlt"))
                .retainUntilDate());
        // S3 speichert Sekunden; das Testprofil kappt die Sperre auf P1D.
        Thread.sleep(1000 - System.currentTimeMillis() % 1000 + 100);
    }

    @Wenn("die Aufbewahrung des archivierten Dokuments «{word}» bis «{word}» verlängert wird")
    public void fristVerlaengern(String name, String bis) throws Exception {
        int geschaeftsjahr = LocalDate.parse(bis).getYear() - 10;
        dokumentAendern(name, Map.of("datum", LocalDate.of(geschaeftsjahr, 3, 10).toString(),
                "geschaeftsjahr", geschaeftsjahr, "grund", "Synthetische Friständerung"));
    }

    @Wenn("eine frühere Aufbewahrung bis «{word}» für das archivierte Dokument «{word}» nachgeführt wird")
    public void fristFrueherNachfuehren(String bis, String name) throws Exception {
        int geschaeftsjahr = LocalDate.parse(bis).getYear() - 10;
        dokumentAendern(name, Map.of("datum", LocalDate.of(geschaeftsjahr, 3, 10).toString(),
                "geschaeftsjahr", geschaeftsjahr, "grund", "Synthetische Friständerung"));
    }

    @Wenn("die gesetzliche Pflicht des archivierten Dokuments «{word}» bis «{word}» neu entsteht")
    public void pflichtEntsteht(String name, String bis) throws Exception {
        dokumentAendern(name, Map.of("art", "QUITTUNG", "grund", "Synthetischer Artwechsel"));
    }

    @Dann("ist die Sperre des Stapel-Originals von «{word}» verlängert und bis «{word}» nachgeführt")
    public void sperreVerlaengert(String name, String bis) throws SQLException {
        Stapel s = stapel(name);
        ObjectLockRetention retention = sperre(s.mandant(), archivSchluessel(s), archivVersion(s))
                .orElseThrow(() -> new IllegalStateException("Sperre des Stapel-Originals fehlt"));
        assertThat(retention.mode()).isEqualTo(ObjectLockRetentionMode.GOVERNANCE);
        assertThat(retention.retainUntilDate()).isAfter(gemerkteSperren.get(name));
        assertThat(wert("select sperre_bis from " + schema(s.mandant()) + ".stapel where id = ?", s.id()))
                .isEqualTo(Date.valueOf(retention.retainUntilDate().minusNanos(1).atZone(ZUERICH).toLocalDate()));
        assertThat(wert("select gesetzliche_pflicht from " + schema(s.mandant()) + ".stapel where id = ?", s.id()))
                .isEqualTo(true);
        assertThat(wert("select aufbewahren_bis from " + schema(s.mandant()) + ".stapel where id = ?", s.id()))
                .isEqualTo(Date.valueOf(LocalDate.parse(bis)));
    }

    @Dann("ist die Sperre des Stapel-Originals von «{word}» unverändert und die Vorgabe bleibt «{word}»")
    public void sperreUnveraendert(String name, String bis) throws SQLException {
        Stapel s = stapel(name);
        ObjectLockRetention retention = sperre(s.mandant(), archivSchluessel(s), archivVersion(s))
                .orElseThrow(() -> new IllegalStateException("Sperre des Stapel-Originals fehlt"));
        assertThat(retention.retainUntilDate()).isEqualTo(gemerkteSperren.get(name));
        assertThat(wert("select sperre_bis from " + schema(s.mandant()) + ".stapel where id = ?", s.id()))
                .isEqualTo(Date.valueOf(retention.retainUntilDate().minusNanos(1).atZone(ZUERICH).toLocalDate()));
        assertThat(wert("select gesetzliche_pflicht from " + schema(s.mandant()) + ".stapel where id = ?", s.id()))
                .isEqualTo(true);
        assertThat(wert("select aufbewahren_bis from " + schema(s.mandant()) + ".stapel where id = ?", s.id()))
                .isEqualTo(Date.valueOf(LocalDate.parse(bis)));
    }

    @Dann("ist das Stapel-Original von «{word}» gesperrt und die Vorgabe bis «{word}» nachgeführt")
    public void neuGesperrt(String name, String bis) throws SQLException {
        Stapel s = stapel(name);
        ObjectLockRetention retention = sperre(s.mandant(), archivSchluessel(s), archivVersion(s))
                .orElseThrow(() -> new IllegalStateException("Sperre des Stapel-Originals fehlt"));
        assertThat(retention.mode()).isEqualTo(ObjectLockRetentionMode.GOVERNANCE);
        assertThat(retention.retainUntilDate()).isAfter(Instant.now());
        assertThat(wert("select sperre_bis from " + schema(s.mandant()) + ".stapel where id = ?", s.id()))
                .isEqualTo(Date.valueOf(retention.retainUntilDate().minusNanos(1).atZone(ZUERICH).toLocalDate()));
        assertThat(wert("select gesetzliche_pflicht from " + schema(s.mandant()) + ".stapel where id = ?", s.id()))
                .isEqualTo(true);
        assertThat(wert("select aufbewahren_bis from " + schema(s.mandant()) + ".stapel where id = ?", s.id()))
                .isEqualTo(Date.valueOf(LocalDate.parse(bis)));
    }

    @Wenn("der Abschluss für den Stapel «{word}» im Mandanten «{word}» eingereiht und abgearbeitet wird")
    public void abschlussImFremdenMandanten(String name, String mandant) throws Exception {
        fremdeAuftraege.add(auftraege.rohEinreihen(mandant, StapelAbschluss.TYP,
                "{\"" + StapelAbschluss.STAPEL_ID + "\": \"" + stapel(name).id() + "\"}"));
        auftraege.abarbeiten();
    }

    @Wenn("«{word}» das Dokument «{word}» des Stapels verwirft")
    public void verwirft(String benutzer, String name) throws SQLException {
        UUID id = dokumente.get(name);
        String mandant = dokumentMandant.get(name);
        Object version = wert("select version from " + schema(mandant) + ".dokument where id = ?", id);
        given().auth().oauth2(Testanmeldung.token(benutzer)).header("If-Match", "\"" + version + "\"")
                .contentType(ContentType.JSON).body(Map.of("grund", "Fehlscan"))
                .when().post("/api/v1/dokumente/" + id + "/verwerfen")
                .then().statusCode(204);
    }

    @Wenn("die Aufträge abgearbeitet sind")
    public void abarbeiten() throws Exception {
        auftraege.abarbeiten();
    }

    @Wenn("ein doppelter Abschluss des Stapels «{word}» nach dem letzten Fehlversuch aufgibt")
    public void doppelterAbschlussGibtAuf(String name) throws Exception {
        Stapel s = stapel(name);
        Auftrag auftrag = new Auftrag(0, new MandantCode(s.mandant()), StapelAbschluss.TYP,
                new Nutzlast(Map.of(StapelAbschluss.STAPEL_ID, s.id())), 2);
        // in einem eigenen Thread ohne Request-Kontext wie der Aufräumer des Workers
        CompletableFuture.runAsync(() -> kontext.mit(new MandantCode(s.mandant()),
                () -> abschluss.nachLetztemFehlversuch(auftrag, UUID.randomUUID()))).get(30, TimeUnit.SECONDS);
    }

    @Dann("meldet die Überwachung für den Stapel «{word}» einen offenen Abschluss")
    public void ueberwachungMeldet(String name) throws Exception {
        assertThat(ueberwachungBefunde(stapel(name))).contains(Befund.STAPEL_ABSCHLUSS_OFFEN);
    }

    @Dann("meldet die Überwachung für den Stapel «{word}» nichts")
    public void ueberwachungMeldetNichts(String name) throws Exception {
        assertThat(ueberwachungBefunde(stapel(name))).isEmpty();
    }

    @Dann("nennt das Stapelprotokoll von «{word}» keinen gescheiterten Abschluss")
    public void keinGescheiterterAbschluss(String name) throws SQLException {
        Stapel s = stapel(name);
        assertThat((String) wert("select meldungen::text from " + schema(s.mandant()) + ".stapel where id = ?", s.id()))
                .doesNotContain("gescheitert");
    }

    private List<String> ueberwachungBefunde(Stapel s) throws Exception {
        return CompletableFuture.supplyAsync(() -> ueberwachung.laengerAls(new MandantCode(s.mandant()), Duration.ZERO))
                .get(30, TimeUnit.SECONDS).stream().filter(b -> b.gegenstand().equals(s.id().toString()))
                .map(Befund::status).toList();
    }

    @Dann("ist für den Stapel «{word}» ein Abschluss eingereiht")
    public void eingereiht(String name) throws SQLException {
        Stapel s = stapel(name);
        assertThat(((Number) wert("select count(*) from public.auftrag where typ = 'STAPEL_ABSCHLUSS' and mandant = ? "
                + "and nutzlast ->> 'stapelId' = ?", s.mandant(), s.id().toString())).intValue()).isEqualTo(1);
    }

    @Dann("ist der Abschluss im fremden Mandanten nicht erledigt")
    public void fremderAbschlussNichtErledigt() throws SQLException {
        AuftragTestHilfe.Zeile zeile = auftraege.zeile(fremdeAuftraege.getLast());
        assertThat(zeile.status()).isNotEqualTo("FERTIG");
        assertThat(zeile.versuche()).isPositive();
    }

    @Dann("ist der Stapel «{word}» im Status «{word}»")
    public void status(String name, String status) throws SQLException {
        Stapel s = stapel(name);
        assertThat(wert("select status from " + schema(s.mandant()) + ".stapel where id = ?", s.id()))
                .isEqualTo(status);
    }

    @Dann("liegt das Original von «{word}» ohne Sperre unter eingang\\/")
    public void imEingang(String name) {
        Stapel s = stapel(name);
        List<ObjectVersion> versionen = versionen(s.mandant(), StapelSchluessel.eingang(s.id()));
        assertThat(versionen).hasSize(1);
        assertThat(sha256(s.mandant(), StapelSchluessel.eingang(s.id()), versionen.getFirst().versionId()))
                .isEqualTo(s.sha256());
        assertThat(sperre(s.mandant(), StapelSchluessel.eingang(s.id()), versionen.getFirst().versionId())).isEmpty();
    }

    @Dann("ist der Eingang von Stapel «{word}» leer")
    public void eingangLeer(String name) {
        Stapel s = stapel(name);
        assertThat(versionen(s.mandant(), StapelSchluessel.eingang(s.id()))).isEmpty();
    }

    @Dann("liegt unter archiv\\/ nichts von Stapel «{word}»")
    public void archivLeer(String name) {
        Stapel s = stapel(name);
        assertThat(versionen(s.mandant(), archivSchluessel(s))).isEmpty();
    }

    @Dann("liegt das Original von «{word}» mit derselben Prüfsumme unter archiv\\/, gesperrt im Modus GOVERNANCE")
    public void archiviertGesperrt(String name) throws SQLException {
        Stapel s = stapel(name);
        String version = archivVersion(s);
        Optional<ObjectLockRetention> sperre = sperre(s.mandant(), archivSchluessel(s), version);
        assertThat(sperre).isPresent();
        assertThat(sperre.get().mode()).isEqualTo(ObjectLockRetentionMode.GOVERNANCE);
        assertThat(sperre.get().retainUntilDate()).isAfter(Instant.now());
        assertThat(wert("select sperre_bis from " + schema(s.mandant()) + ".stapel where id = ?", s.id()))
                .isNotNull();
    }

    @Dann("liegt das Original von «{word}» mit derselben Prüfsumme unter archiv\\/, ohne Sperre")
    public void archiviertOhneSperre(String name) throws SQLException {
        Stapel s = stapel(name);
        String version = archivVersion(s);
        assertThat(sperre(s.mandant(), archivSchluessel(s), version)).isEmpty();
        assertThat(wert("select sperre_bis from " + schema(s.mandant()) + ".stapel where id = ?", s.id())).isNull();
    }

    @Dann("lässt sich das archivierte Original von «{word}» nicht löschen")
    public void nichtLoeschbar(String name) throws SQLException {
        Stapel s = stapel(name);
        String version = archivVersion(s);
        assertThatThrownBy(() -> s3.deleteObject(b -> b.bucket(bucket(s.mandant())).key(archivSchluessel(s))
                .versionId(version))).isInstanceOf(S3Exception.class);
        assertThat(sha256(s.mandant(), archivSchluessel(s), version)).isEqualTo(s.sha256());
    }

    @Dann("nennt das Stapelprotokoll von «{word}» die Prüfsumme und {string}")
    public void protokoll(String name, String text) throws SQLException {
        Stapel s = stapel(name);
        String meldungen = (String) wert("select meldungen::text from " + schema(s.mandant()) + ".stapel where id = ?",
                s.id());
        assertThat(meldungen).contains(s.sha256()).contains(text);
    }

    @Dann("enthält das Tages-Manifest im Mandanten «{word}» das Original von «{word}» mit seiner Prüfsumme")
    public void imManifest(String mandant, String name) throws Exception {
        Stapel s = stapel(name);
        Instant abgeschlossen = ((Timestamp) wert("select abgeschlossen from " + schema(mandant) + ".stapel where id = ?",
                s.id())).toInstant();
        // in einem eigenen Thread ohne Request-Kontext wie der Prüflauf im Worker
        ManifestVergleich.Manifest gelesen = CompletableFuture.supplyAsync(() -> manifest.lesen(
                new MandantCode(mandant), manifest.zustaendig(new MandantCode(mandant), abgeschlossen).orElseThrow()))
                .get(30, TimeUnit.SECONDS);
        assertThat(gelesen).isInstanceOf(ManifestVergleich.Eintraege.class);
        assertThat(((ManifestVergleich.Eintraege) gelesen).sha256())
                .containsEntry(new ManifestVergleich.Eintrag(s.id(), "stapel", 1), s.sha256());
    }

    @Dann("meldet der Prüflauf im Mandanten «{word}» für den Stapel «{word}» keine Abweichung")
    public void keineAbweichung(String mandant, String name) throws SQLException {
        assertThat(abweichungen(mandant, stapel(name).id())).isEmpty();
    }

    @Dann("meldet der Prüflauf im Mandanten «{word}» für den Stapel «{word}» «{word}» und «{word}»")
    public void abweichungen(String mandant, String name, String erste, String zweite) throws SQLException {
        assertThat(abweichungen(mandant, stapel(name).id())).containsExactlyInAnyOrder(erste, zweite);
    }

    private Stapel anlegen(String mandant, String name, Instant empfangen) throws Exception {
        UUID id = UUID.randomUUID();
        Path datei = Files.createTempFile("stapel-", ".pdf");
        AbgelegteDatei abgelegt;
        try {
            Files.writeString(datei, "%PDF-1.4\n% synthetischer Stapel " + id + "\n%%EOF\n", StandardCharsets.US_ASCII);
            abgelegt = ablage.ablegenStapelEingang(new MandantCode(mandant), id, datei);
        } finally {
            Files.deleteIfExists(datei);
        }
        ausfuehren("insert into " + schema(mandant) + ".stapel (id, profil, eingang, sha256, groesse, s3_schluessel, "
                        + "s3_version, status, empfangen) values (?, 'STAPEL', 'SFTP', ?, ?, ?, ?, 'GETRENNT', ?)",
                id, abgelegt.sha256(), abgelegt.groesse(), abgelegt.schluessel(), abgelegt.versionId(),
                Timestamp.from(empfangen));
        Stapel s = new Stapel(mandant, id, abgelegt.sha256(), new int[]{0});
        stapel.put(name, s);
        return s;
    }

    private void dokument(String stapelName, String name, String status, String art, LocalDate aufbewahrenBis)
            throws SQLException {
        Stapel s = stapel(stapelName);
        UUID id = UUID.randomUUID();
        int nr = naechsteSeite(s);
        ausfuehren("insert into " + schema(s.mandant()) + ".dokument (id, eingang, quelle, erstellt_von, status, art, "
                        + "titel, datum, geschaeftsjahr, aufbewahren_bis, stapel_id, stapel_von, stapel_bis) "
                        + "values (?, ?, 'SCAN', 'test-stapel', ?, ?, 'Synthetisches Testdokument', "
                        + "'2027-03-10', 2027, ?, ?, ?, ?)", id, Timestamp.from(Instant.now()), status, art,
                aufbewahrenBis == null ? null : Date.valueOf(aufbewahrenBis), s.id(), nr, nr);
        ausfuehren("insert into " + schema(s.mandant())
                        + ".dokument_finanz (dokument_id, richtung, betrag, waehrung) values (?, 'AUSGABE', 12.00, 'CHF')",
                id);
        dokumente.put(name, id);
        dokumentMandant.put(name, s.mandant());
    }

    private void dokumentAendern(String dokumentName, Map<String, Object> felder) throws SQLException {
        String mandant = dokumentMandant.get(dokumentName);
        UUID dokumentId = dokumente.get(dokumentName);
        Object version = wert("select version from " + schema(mandant) + ".dokument where id = ?", dokumentId);
        given().auth().oauth2(Testanmeldung.token("inhaber-" + mandant))
                .header("If-Match", "\"" + version + "\"")
                .contentType(ContentType.JSON).body(felder)
                .when().patch("/api/v1/dokumente/" + dokumentId)
                .then().statusCode(200);
    }

    private void abschliessen(Stapel s) throws Exception {
        long auftrag = auftraege.rohEinreihen(s.mandant(), StapelAbschluss.TYP,
                "{\"" + StapelAbschluss.STAPEL_ID + "\": \"" + s.id() + "\"}");
        auftraege.abarbeiten();
        assertThat(auftraege.zeile(auftrag).status()).isEqualTo("FERTIG");
    }

    private String archivVersion(Stapel s) throws SQLException {
        List<ObjectVersion> versionen = versionen(s.mandant(), archivSchluessel(s));
        assertThat(versionen).as("genau eine Version unter archiv/").hasSize(1);
        String version = versionen.getFirst().versionId();
        assertThat(wert("select archiv_version from " + schema(s.mandant()) + ".stapel where id = ?", s.id()))
                .isEqualTo(version);
        assertThat(sha256(s.mandant(), archivSchluessel(s), version)).isEqualTo(s.sha256());
        return version;
    }

    private String archivSchluessel(Stapel s) {
        try {
            Instant empfangen = ((Timestamp) wert("select empfangen from " + schema(s.mandant()) + ".stapel where id = ?",
                    s.id())).toInstant();
            return new StapelSchluessel(empfangen.atZone(ZUERICH).getYear(), s.id()).archiv();
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    private List<String> abweichungen(String mandant, UUID id) throws SQLException {
        List<String> arten = new ArrayList<>();
        try (Connection v = datenbank.get().getConnection(); PreparedStatement p = v.prepareStatement(
                "select art from " + schema(mandant) + ".prueflauf_abweichung where dokument_id = ?")) {
            p.setObject(1, id);
            try (ResultSet r = p.executeQuery()) {
                while (r.next()) {
                    arten.add(r.getString(1));
                }
            }
        }
        return arten;
    }

    private List<ObjectVersion> versionen(String mandant, String key) {
        List<ObjectVersion> versionen = new ArrayList<>();
        for (var seite : s3.listObjectVersionsPaginator(b -> b.bucket(bucket(mandant)).prefix(key))) {
            seite.versions().stream().filter(v -> v.key().equals(key)).forEach(versionen::add);
            assertThat(seite.deleteMarkers().stream().filter(m -> m.key().equals(key))).as("Löschmarken").isEmpty();
        }
        return versionen;
    }

    private String sha256(String mandant, String key, String version) {
        try {
            ResponseBytes<GetObjectResponse> inhalt = s3.getObjectAsBytes(b -> b.bucket(bucket(mandant)).key(key)
                    .versionId(version));
            return VerarbeitungTestHilfe.sha256(inhalt.asByteArray());
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private Optional<ObjectLockRetention> sperre(String mandant, String key, String version) {
        try {
            return Optional.ofNullable(s3.getObjectRetention(b -> b.bucket(bucket(mandant)).key(key).versionId(version))
                    .retention()).filter(r -> r.retainUntilDate() != null && r.retainUntilDate().isAfter(Instant.now()));
        } catch (S3Exception e) {
            return Optional.empty();
        }
    }

    private int naechsteSeite(Stapel s) {
        return ++s.dokumente()[0];
    }

    private Stapel stapel(String name) {
        Stapel s = stapel.get(name);
        assertThat(s).as("Stapel «" + name + "»").isNotNull();
        return s;
    }

    private String bucket(String mandant) {
        return new MandantCode(mandant).bucket(bucketPraefix);
    }

    private static String schema(String mandant) {
        return new MandantCode(mandant).schema();
    }

    private Object wert(String sql, Object... parameter) throws SQLException {
        try (Connection v = datenbank.get().getConnection(); PreparedStatement p = v.prepareStatement(sql)) {
            for (int i = 0; i < parameter.length; i++) {
                p.setObject(i + 1, parameter[i]);
            }
            try (ResultSet r = p.executeQuery()) {
                assertThat(r.next()).isTrue();
                return r.getObject(1);
            }
        }
    }

    private void ausfuehren(String sql, Object... parameter) throws SQLException {
        try (Connection v = datenbank.get().getConnection(); PreparedStatement p = v.prepareStatement(sql)) {
            for (int i = 0; i < parameter.length; i++) {
                p.setObject(i + 1, parameter[i]);
            }
            p.executeUpdate();
        }
    }
}
