package ch.urinet.archiv.sicherung;

import ch.urinet.archiv.ablage.adapter.out.AblageEinstellungen;
import ch.urinet.archiv.ablage.adapter.out.s3.S3Ablage;
import ch.urinet.archiv.ablage.application.AblageService;
import ch.urinet.archiv.ablage.domain.Ablageort;
import ch.urinet.archiv.ablage.domain.DateiRolle;
import ch.urinet.archiv.ablage.domain.DateiSchluessel;
import ch.urinet.archiv.ablage.domain.ManifestTeil;
import ch.urinet.archiv.ablage.domain.Pruefsumme;
import ch.urinet.archiv.ablage.domain.Sperrfrist;
import ch.urinet.archiv.ablage.domain.Sperrvorgabe;
import ch.urinet.archiv.ablage.domain.ZuArchivieren;
import ch.urinet.archiv.dokument.application.DokumentVerwerfen;
import ch.urinet.archiv.mandant.application.MandantKontext;
import ch.urinet.archiv.mandant.application.MandantProvisionierung;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.protokoll.adapter.in.kommando.ManifestKommando;
import ch.urinet.archiv.protokoll.TsaTestPki;
import ch.urinet.archiv.protokoll.adapter.out.json.JacksonJsonLeser;
import ch.urinet.archiv.protokoll.application.FestgehalteneManifeste;
import ch.urinet.archiv.protokoll.application.ManifestDaten;
import ch.urinet.archiv.protokoll.application.ManifestErzeugen;
import ch.urinet.archiv.protokoll.application.ManifestPruefen;
import ch.urinet.archiv.protokoll.application.ManifestSchluessel;
import ch.urinet.archiv.protokoll.application.ZeitstempelPort;
import ch.urinet.archiv.protokoll.domain.ManifestFenster;
import ch.urinet.archiv.protokoll.domain.ManifestInhalt;
import ch.urinet.archiv.protokoll.domain.ManifestSignatur;
import ch.urinet.archiv.protokoll.domain.Pruefdaten;
import ch.urinet.archiv.protokoll.domain.ProtokollBlattAbgleich;
import ch.urinet.archiv.protokoll.domain.ProtokollHash;
import ch.urinet.archiv.protokoll.domain.Stempel;
import ch.urinet.archiv.sicherung.adapter.in.kommando.SicherungKommando;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import ch.urinet.archiv.verarbeitung.application.AuftragAlarmSpeicher;
import ch.urinet.archiv.verarbeitung.VerarbeitungTestHilfe;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.agroal.api.AgroalDataSource;
import io.quarkus.arc.InjectableInstance;
import io.quarkus.security.identity.CurrentIdentityAssociation;
import io.quarkus.security.runtime.QuarkusSecurityIdentity;
import io.quarkus.test.common.http.TestHTTPResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.bouncycastle.tsp.TSPAlgorithms;
import org.bouncycastle.tsp.TimeStampRequestGenerator;
import org.bouncycastle.tsp.TimeStampResponse;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.BucketVersioningStatus;
import software.amazon.awssdk.services.s3.model.ObjectLockMode;

import jakarta.inject.Inject;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/** Lokaler Export-/Datenbank-/Bucket-Roundtrip (Req 16.3, Teilnachweis Spec 04 Req 4.7). */
@QuarkusTest
@TestProfile(SicherungPaketRoundtripTest.ExternesRestoreProfil.class)
@Tag("start-2")
@EnabledIfSystemProperty(named = "archiv.restore.e2e", matches = "true")
class SicherungPaketRoundtripTest {

    private static final String QUELL_PRAEFIX = "urinet-archiv-a-";
    private static final String ZIEL_PRAEFIX = "urinet-archiv-p-";
    private static final List<String> MANDANTEN = restoreMandanten();
    private static final String MANIFEST = "manifest/2026-01-01.json";
    private static final LocalDate MANIFEST_DATUM = LocalDate.of(2026, 1, 1);
    private static final byte[] ORIGINAL = synthetischesPdf("synthetisches Original");
    private static final byte[] PDFA = ("%PDF-1.4\n% synthetische PDF/A-Arbeitsfassung\n"
            + "1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n"
            + "2 0 obj\n<< /Type /Pages /Kids [] /Count 0 >>\nendobj\n%%EOF\n")
            .getBytes(StandardCharsets.US_ASCII);

    @Inject
    S3Client s3;

    @Inject
    AblageEinstellungen einstellungen;

    @Inject
    MandantProvisionierung provisionierung;

    @Inject
    SicherungKommando sicherung;

    @Inject
    AgroalDataSource datenquelle;

    @Inject
    InjectableInstance<AgroalDataSource> datenquelleInstanz;

    @Inject
    ch.urinet.archiv.mandant.application.MandantRegister register;

    @Inject
    FestgehalteneManifeste festgehalteneManifeste;

    @Inject
    AuftragAlarmSpeicher auftragAlarmSpeicher;

    @Inject
    VerarbeitungTestHilfe testdokumente;

    @Inject
    AblageService ablageService;

    @Inject
    DokumentVerwerfen verwerfen;

    @Inject
    MandantKontext kontext;

    @Inject
    CurrentIdentityAssociation identitaeten;

    @TestHTTPResource("/q/health/ready")
    URI readiness;

    private static KeyPair manifestSchluesselErzeugen() throws Exception {
        String privatDatei = System.getProperty("archiv.restore.manifest.key-file");
        String oeffentlichDatei = System.getProperty("archiv.restore.manifest.public-file");
        if (privatDatei == null || privatDatei.isBlank() || oeffentlichDatei == null || oeffentlichDatei.isBlank()) {
            return KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
        }
        String privatPem = Files.readString(Path.of(privatDatei), StandardCharsets.US_ASCII);
        String oeffentlichPem = Files.readString(Path.of(oeffentlichDatei), StandardCharsets.US_ASCII);
        byte[] privatDer = Base64.getMimeDecoder().decode(pemInhalt(privatPem, "PRIVATE KEY"));
        byte[] oeffentlichDer = Base64.getMimeDecoder().decode(pemInhalt(oeffentlichPem, "PUBLIC KEY"));
        KeyFactory factory = KeyFactory.getInstance("Ed25519");
        return new KeyPair(factory.generatePublic(new X509EncodedKeySpec(oeffentlichDer)),
                factory.generatePrivate(new PKCS8EncodedKeySpec(privatDer)));
    }

    private static List<String> restoreMandanten() {
        String auswahl = System.getProperty("archiv.restore.mandanten");
        if (auswahl == null || auswahl.isBlank()) {
            return List.of("urinet", "fabian-aschwanden", "vhf-gsk");
        }
        List<String> mandanten = Arrays.stream(auswahl.split(",", -1)).map(String::strip).toList();
        if (mandanten.size() < 2 || mandanten.stream().anyMatch(String::isEmpty)
                || mandanten.stream().distinct().count() != mandanten.size()) {
            throw new IllegalArgumentException("Mindestens zwei verschiedene Restore-Mandanten sind nötig.");
        }
        mandanten.forEach(code -> new MandantCode(code));
        return mandanten;
    }

    private static String pemInhalt(String pem, String typ) {
        String anfang = "-----BEGIN " + typ + "-----";
        String ende = "-----END " + typ + "-----";
        int start = pem.indexOf(anfang);
        int stop = pem.indexOf(ende);
        if (start < 0 || stop < start) {
            throw new IllegalArgumentException("Ungültige synthetische Schlüsseldatei.");
        }
        return pem.substring(start + anfang.length(), stop);
    }

    @Test
    void quelleVorbereiten() throws Exception {
        Assumptions.assumeTrue("quelle".equals(System.getProperty("archiv.restore.phase")));

        Properties zustand = new Properties();
        KeyPair schluessel = manifestSchluesselErzeugen();
        String caDatei = System.getProperty("archiv.restore.test-ca-file");
        TsaTestPki testPki = caDatei == null ? null : TsaTestPki.neu("restore-uebung");
        if (testPki != null) {
            Files.writeString(Path.of(caDatei), testPki.caPem(), StandardCharsets.US_ASCII);
        }
        for (String code : MANDANTEN) {
            MandantCode mandantCode = new MandantCode(code);
            var mandant = provisionierung.anlegen(code, null, null);
            assertThat(mandant.bucket()).isEqualTo(mandantCode.bucket(QUELL_PRAEFIX));

            UUID id = UUID.randomUUID();
            String originalKey = "archiv/2026/" + id + "/1-original.pdf";
            String pdfaKey = "archiv/2026/" + id + "/pdfa.pdf";
            Instant archiviert = Instant.now();
            boolean stufeB = quellstufeB();
            Instant dokumentSperre = stufeB
                    ? Sperrfrist.retainUntil(Sperrvorgabe.unbefristet(), archiviert, Optional.empty()).orElseThrow()
                    : archiviert.plus(Duration.ofDays(2));
            String originalVersion = ablegenGesperrt(mandant.bucket(), originalKey, ORIGINAL, dokumentSperre);
            String pdfaVersion = ablegenGesperrt(mandant.bucket(), pdfaKey, PDFA, dokumentSperre);
            dokumentAnlegen(mandant.schema(), id, pdfaKey, pdfaVersion, originalKey, originalVersion,
                    stufeB ? archiviert : null, stufeB ? dokumentSperre : null);
            wissenAnlegen(mandant.schema(), id);
            restoreNeueDatenAnlegen(mandant.schema());
            restoreNeueDatenPruefen(mandant.schema());
            long[] wissen = wissenZaehlen(mandant.schema());
            assertThat(wissen).containsExactly(2, 3, 2);

            ManifestTestdaten manifest = manifestErzeugen(schluessel, code, testPki);
            assertThat(ProtokollBlattAbgleich.pruefen(manifest.protokolle(), Map.of(), Map.of(), java.util.Set.of()))
                    .isEmpty();
            Map<String, String> versionen = new HashMap<>();
            Instant manifestSperre =
                    Sperrfrist.tagesende(ManifestErzeugen.sperre(new ManifestDaten.Fristen(0, false, Optional.empty()),
                    ManifestFenster.tag(ManifestFenster.bis(MANIFEST_DATUM)), MANIFEST_DATUM,
                    mandant.geschaeftsjahresende().monatTag()).orElseThrow());
            for (var teil : manifest.teile().entrySet()) {
                versionen.put(teil.getKey(),
                        ablegenManifestGesperrt(mandant.bucket(), teil.getKey(), teil.getValue(), manifestSperre));
            }
            manifestFesthalten(mandant.schema(), manifest, versionen);
            String prefix = code + ".";
            zustand.setProperty(prefix + "wissen.seiten", Long.toString(wissen[0]));
            zustand.setProperty(prefix + "wissen.versionen", Long.toString(wissen[1]));
            zustand.setProperty(prefix + "wissen.quellen", Long.toString(wissen[2]));
            long dokumente = dokumenteZaehlen(mandant.schema());
            assertThat(dokumente).isEqualTo(1);
            zustand.setProperty(prefix + "dokument.anzahl", Long.toString(dokumente));
            zustand.setProperty(prefix + "dokument.id", id.toString());
            zustand.setProperty(prefix + "dokument.original.schluessel", originalKey);
            zustand.setProperty(prefix + "dokument.original.sha256", Pruefsumme.von(ORIGINAL));
            zustand.setProperty(prefix + "dokument.original.inhalt", Base64.getEncoder().encodeToString(ORIGINAL));
            zustand.setProperty(prefix + "dokument.pdfa.schluessel", pdfaKey);
            zustand.setProperty(prefix + "dokument.pdfa.sha256", Pruefsumme.von(PDFA));
            zustand.setProperty(prefix + "dokument.pdfa.inhalt", Base64.getEncoder().encodeToString(PDFA));
            zustand.setProperty(prefix + "manifest.version", versionen.get(MANIFEST));
            zustand.setProperty(prefix + "manifest.private",
                    Base64.getEncoder().encodeToString(schluessel.getPrivate().getEncoded()));
            zustand.setProperty(prefix + "manifest.public",
                    Base64.getEncoder().encodeToString(schluessel.getPublic().getEncoded()));
            auftraegeVorbereiten(code, zustand);
        }
        for (String aktion : List.of("archivieren", "verwerfen")) {
            UUID id = testdokumente.anlegen("urinet", "UPLOAD", "EINGANGSKORB", List.of(
                    new VerarbeitungTestHilfe.Quelle(DateiRolle.ORIGINAL, 1, "pdf", "application/pdf",
                            testOriginal(aktion))));
            assertThat(s3.listObjectVersions(r -> r.bucket(new MandantCode("urinet").bucket(QUELL_PRAEFIX))
                    .prefix(DateiSchluessel.ordner(Ablageort.EINGANG, VerarbeitungTestHilfe.JAHR, id))).versions())
                    .hasSize(1);
            zustand.setProperty("urinet." + aktion, id.toString());
        }
        zustandSpeichern(zustand);
    }

    @Test
    void quelleNachVollexportAendern() throws Exception {
        Assumptions.assumeTrue("zuwachs".equals(System.getProperty("archiv.restore.phase")));
        Properties zustand = zustandLaden();
        MandantCode mandant = new MandantCode("urinet");
        UUID archivId = UUID.fromString(zustand.getProperty("urinet.archivieren"));
        DateiSchluessel schluessel = DateiSchluessel.original(VerarbeitungTestHilfe.JAHR, archivId, 1, "pdf");
        String version = testdokumente.dateien("urinet", archivId).get("ORIGINAL-1")[2];
        ablageService.archivieren(mandant,
                List.of(new ZuArchivieren(schluessel, version, Pruefsumme.von(testOriginal("archivieren")))),
                Sperrvorgabe.unbefristet(), archiviert -> {
                    try (Connection c = datenquelle.getConnection();
                         PreparedStatement p = c.prepareStatement("update m_urinet.dokument_datei "
                                 + "set s3_schluessel = ?, s3_version = ? where dokument_id = ?")) {
                        p.setString(1, archiviert.dateien().getFirst().schluessel());
                        p.setString(2, archiviert.dateien().getFirst().versionId());
                        p.setObject(3, archivId);
                        assertThat(p.executeUpdate()).isEqualTo(1);
                        try (PreparedStatement d = c.prepareStatement("update m_urinet.dokument "
                                + "set status = 'ARCHIVIERT', archiviert = clock_timestamp(), "
                                + "sperre_bis = ?, pdfa_fehlt = true where id = ?")) {
                            d.setObject(1, archiviert.sperreBis().orElseThrow().minusNanos(1)
                                    .atZone(Sperrfrist.ZUERICH).toLocalDate());
                            d.setObject(2, archivId);
                            assertThat(d.executeUpdate()).isEqualTo(1);
                        }
                    } catch (java.sql.SQLException e) {
                        throw new IllegalStateException(e);
                    }
                });
        UUID verwerfenId = UUID.fromString(zustand.getProperty("urinet.verwerfen"));
        int versionNummer = ((Number) testdokumente.dokument("urinet", verwerfenId).get("version")).intValue();
        ohneAnfrage(() -> {
            kontext.mit(mandant, () -> {
                identitaeten.setIdentity(QuarkusSecurityIdentity.builder()
                        .setPrincipal(() -> "test-verarbeiten").addRole("inhaber")
                        .addAttribute("mandant", mandant.wert()).build());
                verwerfen.verwerfen(new Benutzer("test-verarbeiten", Rolle.INHABER),
                        verwerfenId, versionNummer, "Synthetische Restore-Übung");
            });
            return null;
        });
        for (String code : MANDANTEN) {
            UUID id = testdokumente.anlegen(code, "UPLOAD", "EINGANGSKORB", List.of(
                    new VerarbeitungTestHilfe.Quelle(DateiRolle.ORIGINAL, 1, "pdf", "application/pdf",
                            testOriginal("zuwachs-" + code))));
            zustand.setProperty(code + ".zuwachs", id.toString());
        }
        for (String aktion : List.of("archivieren", "verwerfen")) {
            UUID id = UUID.fromString(zustand.getProperty("urinet." + aktion));
            assertThat(s3.listObjectVersions(r -> r.bucket(mandant.bucket(QUELL_PRAEFIX))
                    .prefix(DateiSchluessel.ordner(Ablageort.EINGANG, VerarbeitungTestHilfe.JAHR, id))).versions())
                    .isEmpty();
        }
        for (String code : MANDANTEN) {
            zustand.setProperty(code + ".dokument.anzahl",
                    Long.toString(dokumenteZaehlen(new MandantCode(code).schema())));
        }
        zustandSpeichern(zustand);
    }

    private static byte[] testOriginal(String merkmal) {
        return ("%PDF-1.4\n% synthetisches Dokument " + merkmal + "\n"
                + "1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n"
                + "2 0 obj\n<< /Type /Pages /Kids [] /Count 0 >>\nendobj\n%%EOF\n")
                .getBytes(StandardCharsets.US_ASCII);
    }

    private static byte[] synthetischesPdf(String beschreibung) {
        byte[] kopf = ("%PDF-1.4\n% " + beschreibung + "\n"
                + "1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n"
                + "2 0 obj\n<< /Type /Pages /Kids [] /Count 0 >>\nendobj\n")
                .getBytes(StandardCharsets.US_ASCII);
        byte[] kommentar = "% synthetische Restore-Fixture\n".getBytes(StandardCharsets.US_ASCII);
        byte[] ende = "%%EOF\n".getBytes(StandardCharsets.US_ASCII);
        ByteArrayOutputStream inhalt = new ByteArrayOutputStream(2 * 1024 * 1024);
        inhalt.writeBytes(kopf);
        while (inhalt.size() + kommentar.length + ende.length < 2 * 1024 * 1024) {
            inhalt.writeBytes(kommentar);
        }
        inhalt.writeBytes(ende);
        return inhalt.toByteArray();
    }

    @Test
    void probeZielBucketsVorbereiten() {
        Assumptions.assumeTrue("probe-buckets".equals(System.getProperty("archiv.restore.phase")));

        for (String code : MANDANTEN) {
            String bucket = new MandantCode(code).bucket(ZIEL_PRAEFIX);
            s3.createBucket(b -> b.bucket(bucket).objectLockEnabledForBucket(true));
            s3.putBucketVersioning(b -> b.bucket(bucket)
                    .versioningConfiguration(v -> v.status(BucketVersioningStatus.ENABLED)));
        }
    }

    @Test
    void wiederhergestellteAnwendungUndManifestPruefen() throws Exception {
        Assumptions.assumeTrue(wiederhergestellteDatenPhase());

        for (String code : MANDANTEN) {
            wiederhergestelltenMandantenPruefen(code);
        }
    }

    private static boolean wiederhergestellteDatenPhase() {
        return "probe-ohne-oidc".equals(System.getProperty("archiv.restore.phase"));
    }

    private void wiederhergestelltenMandantenPruefen(String code) throws Exception {
        MandantCode mandant = new MandantCode(code);
        String schema = mandant.schema();
        String zielBucket = mandant.bucket(ZIEL_PRAEFIX);
        boolean externWiederhergestellt = wiederhergestellteDatenPhase();
        if (!externWiederhergestellt) {
            s3.createBucket(b -> b.bucket(zielBucket).objectLockEnabledForBucket(true));
            s3.putBucketVersioning(b -> b.bucket(zielBucket)
                    .versioningConfiguration(v -> v.status(BucketVersioningStatus.ENABLED)));

            Path inventar = restoreDatei("inventar", code);
            Path bucket = restoreDatei("bucket", code);
            List<String> inventarzeilen = Files.readAllLines(inventar, StandardCharsets.UTF_8);
            List<String> ohneManifest = inventarzeilen.stream()
                    .filter(zeile -> !zeile.contains("\"schluessel\":\"manifest/")).toList();
            assertThat(ohneManifest).hasSizeLessThan(inventarzeilen.size());
            Path inventarOhneManifest = Files.createTempFile("restore-ohne-manifest-", ".jsonl");
            try {
                Files.write(inventarOhneManifest, ohneManifest, StandardCharsets.UTF_8);
                int fehlendesManifestExit = ohneAnfrage(() -> sicherung.ausfuehren(List.of("wiederherstellen",
                        "--mandant", code, "--inventar", inventarOhneManifest.toString(), "--strom", bucket.toString(),
                        "--kappen"),
                        new PrintStream(new ByteArrayOutputStream()), new PrintStream(new ByteArrayOutputStream())));
                assertThat(fehlendesManifestExit).isEqualTo(4);
            } finally {
                Files.deleteIfExists(inventarOhneManifest);
            }

            var restoreAusgabe = new ByteArrayOutputStream();
            var restoreFehler = new ByteArrayOutputStream();
            int restoreExit = ohneAnfrage(() -> sicherung.ausfuehren(List.of("wiederherstellen", "--mandant", code,
                    "--inventar", inventar.toString(), "--strom", bucket.toString(), "--kappen"),
                    new PrintStream(restoreAusgabe), new PrintStream(restoreFehler)));
            assertThat(restoreExit).as(() -> restoreFehler.toString(StandardCharsets.UTF_8)
                    + restoreAusgabe.toString(StandardCharsets.UTF_8)).isZero();
            assertThat(restoreFehler.toString(StandardCharsets.UTF_8)).isEmpty();
        }

        HttpResponse<Void> health = HttpClient.newHttpClient().send(
                HttpRequest.newBuilder(readiness).GET().build(), HttpResponse.BodyHandlers.discarding());
        assertThat(health.statusCode()).isEqualTo(200);

        Properties erwartet = zustandLaden();
        String prefix = code + ".";
        assertThat(wissenZaehlen(schema)).containsExactly(
                Long.parseLong(erwartet.getProperty(prefix + "wissen.seiten")),
                Long.parseLong(erwartet.getProperty(prefix + "wissen.versionen")),
                Long.parseLong(erwartet.getProperty(prefix + "wissen.quellen")));
        restoreNeueDatenPruefen(schema);
        auftraegePruefen(code, erwartet);
        assertThat(dokumenteZaehlen(schema)).isEqualTo(
                Long.parseLong(erwartet.getProperty(prefix + "dokument.anzahl")));
        probeNeuesDokumentPruefen(code, erwartet, "zuwachs", "EINGANGSKORB", Ablageort.EINGANG);
        if (code.equals("urinet")) {
            probeNeuesDokumentPruefen(code, erwartet, "archivieren", "ARCHIVIERT", Ablageort.ARCHIV);
        }
        UUID id = UUID.fromString(erwartet.getProperty(prefix + "dokument.id"));
        String fremderMandant = MANDANTEN.stream().filter(anderer -> !anderer.equals(code)).findFirst().orElseThrow();
        UUID fremdeId = UUID.fromString(erwartet.getProperty(fremderMandant + ".dokument.id"));
        assertThat(fremdeId).isNotEqualTo(id);
        for (String datei : List.of("original", "pdfa")) {
            String fremderSchluessel = erwartet.getProperty(fremderMandant + ".dokument." + datei + ".schluessel");
            var fremdeObjekte = s3.listObjectVersions(r -> r.bucket(zielBucket).prefix(fremderSchluessel));
            assertThat(fremdeObjekte.versions()).as("Fremde %s-Versionen in %s", datei, zielBucket).isEmpty();
            assertThat(fremdeObjekte.deleteMarkers()).as("Fremde %s-Löschmarken in %s", datei, zielBucket).isEmpty();
        }

        try (Connection connection = datenquelle.getConnection()) {
            try (PreparedStatement p = connection.prepareStatement(
                    "select 1 from " + schema + ".dokument where id = ?")) {
                p.setObject(1, fremdeId);
                try (ResultSet r = p.executeQuery()) {
                    assertThat(r.next()).isFalse();
                }
            }
            try (PreparedStatement p = connection.prepareStatement("select d.sha256_pdfa, d.s3_pdfa, "
                    + "d.s3_version_pdfa, f.sha256, f.s3_schluessel, f.s3_version "
                    + "from " + schema + ".dokument d join " + schema + ".dokument_datei f on f.dokument_id = d.id "
                    + "where d.id = ?")) {
                p.setObject(1, id);
                try (ResultSet r = p.executeQuery()) {
                    assertThat(r.next()).isTrue();
                    assertThat(r.getString(1)).isEqualTo(erwartet.getProperty(prefix + "dokument.pdfa.sha256"));
                    assertThat(r.getString(2)).isEqualTo(erwartet.getProperty(prefix + "dokument.pdfa.schluessel"));
                    assertThat(r.getString(4)).isEqualTo(erwartet.getProperty(prefix + "dokument.original.sha256"));
                    assertThat(r.getString(5)).isEqualTo(erwartet.getProperty(prefix + "dokument.original.schluessel"));
                    pruefeDatei(code, r.getString(2), r.getString(3),
                            erwartet.getProperty(prefix + "dokument.pdfa.inhalt"));
                    pruefeDatei(code, r.getString(5), r.getString(6),
                            erwartet.getProperty(prefix + "dokument.original.inhalt"));
                }
            }
            // manifest ist nur Einfügen: Die Zeile behält die Versions-ID der Quelle, geprüft wird über die Hashes.
            try (PreparedStatement p = connection.prepareStatement(
                    "select sha256, s3_version from " + schema + ".manifest where datum = ?")) {
                p.setObject(1, MANIFEST_DATUM);
                try (ResultSet r = p.executeQuery()) {
                    assertThat(r.next()).isTrue();
                    assertThat(r.getString(1)).isEqualTo(Pruefsumme.von(manifestErzeugen(
                            schluesselLesen(erwartet, code), code, null).inhalt()));
                    assertThat(r.getString(2)).isEqualTo(erwartet.getProperty(prefix + "manifest.version"));
                }
            }
        }

        var zielAblage = new S3Ablage(s3, S3Ablage.presigner(s3, true), einstellungen, Clock.systemUTC());
        var manifestImZiel = zielAblage.lesenManifest(mandant, MANIFEST_DATUM,
                ManifestTeil.JSON).orElseThrow();
        assertThat(manifestImZiel.datei().versionId()).isNotEqualTo(erwartet.getProperty(prefix + "manifest.version"));
        assertThat(manifestImZiel.inhalt())
                .isEqualTo(manifestErzeugen(schluesselLesen(erwartet, code), code, null).inhalt());

        var schluessel = schluesselLesen(erwartet, code);
        var pruefer = new ManifestPruefen(zielAblage, new JacksonJsonLeser(), manifestSchluessel(schluessel),
                new SynthetischerZeitstempel(), festgehalteneManifeste, Duration.ofHours(24));
        var kommando = new ManifestKommando(pruefer, register, datenquelleInstanz);
        var ausgabe = new ByteArrayOutputStream();
        var fehler = new ByteArrayOutputStream();
        int exit = ohneAnfrage(() -> kommando.ausfuehren(List.of("pruefen", MANIFEST_DATUM.toString(), "--mandant",
                mandant.wert()),
                new PrintStream(ausgabe), new PrintStream(fehler)));
        assertThat(fehler.toString(StandardCharsets.UTF_8)).isEmpty();
        assertThat(ausgabe.toString(StandardCharsets.UTF_8)).contains("gegen die Datenbank")
                .contains("Ergebnis: gültig").doesNotContain("nicht festgehalten");
        assertThat(exit).isZero();

        // Negativprobe: Eine weitere, veränderte Fassung des Manifests im Ziel-Bucket muss die Prüfung scheitern lassen.
        byte[] veraendert = Arrays.copyOf(manifestImZiel.inhalt(), manifestImZiel.inhalt().length + 1);
        veraendert[veraendert.length - 1] = ' ';
        s3.putObject(r -> r.bucket(zielBucket).key(MANIFEST), RequestBody.fromBytes(veraendert));
        var negativAusgabe = new ByteArrayOutputStream();
        int negativExit = ohneAnfrage(() -> kommando.ausfuehren(List.of("pruefen", MANIFEST_DATUM.toString(), "--mandant",
                mandant.wert()), new PrintStream(negativAusgabe), new PrintStream(new ByteArrayOutputStream())));
        assertThat(negativExit).isNotZero();
        assertThat(negativAusgabe.toString(StandardCharsets.UTF_8)).doesNotContain("Ergebnis: gültig");
    }

    private void probeNeuesDokumentPruefen(String code, Properties erwartet, String aktion, String status,
                                            Ablageort ort) throws Exception {
        UUID id = UUID.fromString(erwartet.getProperty(code + "." + aktion));
        String schema = new MandantCode(code).schema();
        try (Connection c = datenquelle.getConnection();
             PreparedStatement p = c.prepareStatement("select d.status, f.s3_schluessel, f.s3_version from "
                     + schema + ".dokument d join " + schema + ".dokument_datei f on f.dokument_id = d.id "
                     + "where d.id = ? and f.rolle = 'ORIGINAL'")) {
            p.setObject(1, id);
            try (ResultSet r = p.executeQuery()) {
                assertThat(r.next()).isTrue();
                assertThat(r.getString(1)).isEqualTo(status);
                assertThat(r.getString(2)).isEqualTo(
                        DateiSchluessel.original(VerarbeitungTestHilfe.JAHR, id, 1, "pdf").pfad(ort));
                String merkmal = aktion.equals("zuwachs") ? "zuwachs-" + code : aktion;
                pruefeDatei(code, r.getString(2), r.getString(3),
                        Base64.getEncoder().encodeToString(testOriginal(merkmal)));
                assertThat(r.next()).isFalse();
            }
        }
    }

    private void auftraegeVorbereiten(String code, Properties zustand) throws Exception {
        try (Connection connection = datenquelle.getConnection();
             PreparedStatement p = connection.prepareStatement(
                     "insert into public.auftrag (mandant, typ, status) values (?, 'RESTORE_PROBE', ?) returning id")) {
            for (String status : List.of("OFFEN", "FEHLER")) {
                p.setString(1, code);
                p.setString(2, status);
                try (ResultSet r = p.executeQuery()) {
                    assertThat(r.next()).isTrue();
                    zustand.setProperty(code + ".auftrag." + status, Long.toString(r.getLong(1)));
                }
            }
        }
        AtomicInteger sendungen = new AtomicInteger();
        auftragAlarmSpeicher.melden(new MandantCode(code), buendel -> sendungen.incrementAndGet());
        assertThat(sendungen.get()).isEqualTo(1);
    }

    private void auftraegePruefen(String code, Properties erwartet) throws Exception {
        try (Connection connection = datenquelle.getConnection()) {
            try (PreparedStatement p = connection.prepareStatement("""
                    select has_table_privilege(current_user, 'public.auftrag_alarm', 'SELECT')
                       and has_table_privilege(current_user, 'public.auftrag_alarm', 'UPDATE')
                       and has_table_privilege(current_user, 'public.auftrag_alarm', 'DELETE')
                       and not has_table_privilege(current_user, 'public.auftrag_alarm', 'INSERT')
                       and has_table_privilege(current_user, 'public.auftrag_alarm_takt', 'SELECT')
                       and has_table_privilege(current_user, 'public.auftrag_alarm_takt', 'INSERT')
                       and has_table_privilege(current_user, 'public.auftrag_alarm_takt', 'UPDATE')
                       and not has_table_privilege(current_user, 'public.auftrag_alarm_takt', 'DELETE')
                       and pg_get_userbyid((select relowner from pg_class
                                            where oid = 'public.auftrag_alarm'::regclass)) = 'archiv_owner'
                    """); ResultSet r = p.executeQuery()) {
                assertThat(r.next()).isTrue();
                assertThat(r.getBoolean(1)).isTrue();
            }
            try (PreparedStatement p = connection.prepareStatement(
                    "select status from public.auftrag where id = ? and mandant = ?")) {
                for (String status : List.of("OFFEN", "FEHLER")) {
                    p.setLong(1, Long.parseLong(erwartet.getProperty(code + ".auftrag." + status)));
                    p.setString(2, code);
                    try (ResultSet r = p.executeQuery()) {
                        assertThat(r.next()).isTrue();
                        assertThat(r.getString(1)).isEqualTo(status);
                        assertThat(r.next()).isFalse();
                    }
                }
            }
            try (PreparedStatement p = connection.prepareStatement(
                    "select gemeldet is not null from public.auftrag_alarm where auftrag_id = ?")) {
                p.setLong(1, Long.parseLong(erwartet.getProperty(code + ".auftrag.FEHLER")));
                try (ResultSet r = p.executeQuery()) {
                    if (Boolean.getBoolean("archiv.restore.altstand")) {
                        assertThat(r.next()).isFalse();
                    } else {
                        assertThat(r.next()).isTrue();
                        assertThat(r.getBoolean(1)).isTrue();
                        assertThat(r.next()).isFalse();
                    }
                }
            }
            try (PreparedStatement p = connection.prepareStatement(
                    "update public.auftrag_alarm_takt set zuletzt_gemeldet = clock_timestamp() - interval '2 hours' "
                            + "where mandant = ?")) {
                p.setString(1, code);
                p.executeUpdate();
            }
        }
        AtomicInteger sendungen = new AtomicInteger();
        auftragAlarmSpeicher.melden(new MandantCode(code), buendel -> sendungen.incrementAndGet());
        assertThat(sendungen.get()).isZero();
    }

    private static Path restoreDatei(String art, String mandant) {
        String endung = art.equals("inventar") ? ".jsonl" : ".bin";
        return Path.of(System.getProperty("archiv.restore.verzeichnis"), art + "-" + mandant + endung);
    }

    // Wie im Kommando-Betrieb ohne Request-Kontext; MandantKontext verlangt sonst eine Anmeldung.
    private static <T> T ohneAnfrage(Callable<T> arbeit) throws Exception {
        try (var thread = Executors.newSingleThreadExecutor()) {
            return thread.submit(arbeit).get();
        }
    }

    private String ablegen(String bucket, String key, byte[] bytes) {
        return s3.putObject(r -> r.bucket(bucket).key(key), RequestBody.fromBytes(bytes)).versionId();
    }

    private String ablegenGesperrt(String bucket, String key, byte[] bytes, Instant sperre) {
        return s3.putObject(r -> r.bucket(bucket).key(key).objectLockMode(ObjectLockMode.GOVERNANCE)
                        .objectLockRetainUntilDate(sperre),
                RequestBody.fromBytes(bytes)).versionId();
    }

    private static boolean quellstufeB() {
        return switch (System.getProperty("archiv.restore.quellstufe", "A")) {
            case "A" -> false;
            case "B" -> true;
            default -> throw new IllegalArgumentException("Ungültige Quellstufe der Restore-Übung.");
        };
    }

    private String ablegenManifestGesperrt(String bucket, String key, byte[] bytes, Instant sperre) {
        return s3.putObject(r -> r.bucket(bucket).key(key).objectLockMode(ObjectLockMode.COMPLIANCE)
                        .objectLockRetainUntilDate(sperre),
                RequestBody.fromBytes(bytes)).versionId();
    }

    private void dokumentAnlegen(String schema, UUID id, String pdfaKey, String pdfaVersion,
                                 String originalKey, String originalVersion, Instant archiviert, Instant sperre)
            throws Exception {
        try (Connection connection = datenquelle.getConnection()) {
            try (PreparedStatement p = connection.prepareStatement("insert into " + schema
                    + ".dokument (id, quelle, erstellt_von, status, s3_pdfa, s3_version_pdfa, sha256_pdfa, "
                    + "archiviert, sperre_bis) "
                    + "values (?, 'UPLOAD', 'restore-roundtrip-test', 'ARCHIVIERT', ?, ?, ?, ?, ?)")) {
                p.setObject(1, id);
                p.setString(2, pdfaKey);
                p.setString(3, pdfaVersion);
                p.setString(4, Pruefsumme.von(PDFA));
                p.setObject(5, archiviert == null ? null : archiviert.atOffset(ZoneOffset.UTC));
                p.setObject(6, sperre == null ? null : sperre.minusNanos(1).atZone(Sperrfrist.ZUERICH).toLocalDate());
                p.executeUpdate();
            }
            try (PreparedStatement p = connection.prepareStatement("insert into " + schema
                    + ".dokument_datei (dokument_id, nr, rolle, sha256, s3_schluessel, s3_version) "
                    + "values (?, 1, 'ORIGINAL', ?, ?, ?)")) {
                p.setObject(1, id);
                p.setString(2, Pruefsumme.von(ORIGINAL));
                p.setString(3, originalKey);
                p.setString(4, originalVersion);
                p.executeUpdate();
            }
        }
    }

    private void wissenAnlegen(String schema, UUID dokumentId) throws Exception {
        try (Connection connection = datenquelle.getConnection()) {
            for (int nr = 1; nr <= 2; nr++) {
                UUID seite = UUID.randomUUID();
                try (PreparedStatement p = connection.prepareStatement("insert into " + schema
                        + ".wissensseite (id, pfad, typ, titel, beschreibung, vertraulichkeit, inhalt, version, "
                        + "erzeugt_von, erzeugt_am, freigegeben_von, freigegeben_am, fuer_webseite, "
                        + "fuer_webseite_von, fuer_webseite_am) "
                        + "values (?, ?, 'Konzept', 'Synthetische Probe', 'Probe', 'NORMAL', 'Testinhalt', ?, "
                        + "'human:probe', '2030-01-01T00:00:00Z', 'human:probe', '2030-01-01T00:00:00Z', ?, ?, ?)")) {
                    p.setObject(1, seite);
                    p.setString(2, "restore/" + seite);
                    p.setInt(3, nr);
                    boolean fuerWebseite = nr == 1;
                    p.setBoolean(4, fuerWebseite);
                    p.setString(5, fuerWebseite ? "human:restore-roundtrip" : null);
                    p.setObject(6, fuerWebseite
                            ? OffsetDateTime.parse("2030-01-02T03:04:05Z") : null);
                    p.executeUpdate();
                }
                for (int version = 1; version <= nr; version++) {
                    try (PreparedStatement p = connection.prepareStatement("insert into " + schema
                            + ".wissensseite_version (seite_id, version, daten, inhalt, erzeugt_von, "
                            + "freigegeben_von, zeit) values (?, ?, '{}', 'Testinhalt', 'human:probe', "
                            + "'human:probe', '2030-01-01T00:00:00Z')")) {
                        p.setObject(1, seite);
                        p.setInt(2, version);
                        p.executeUpdate();
                    }
                }
                try (PreparedStatement p = connection.prepareStatement("insert into " + schema
                        + ".wissensseite_quelle (seite_id, schluessel, dokument_id, seite_von) values (?, ?, ?, 1)")) {
                    p.setObject(1, seite);
                    p.setString(2, "q-" + nr);
                    p.setObject(3, dokumentId);
                    p.executeUpdate();
                }
                try (PreparedStatement p = connection.prepareStatement("insert into " + schema
                        + ".wissensseite_dokument (seite_id, dokument_id) values (?, ?)")) {
                    p.setObject(1, seite);
                    p.setObject(2, dokumentId);
                    p.executeUpdate();
                }
            }
        }
    }

    private void restoreNeueDatenAnlegen(String schema) throws Exception {
        try (Connection connection = datenquelle.getConnection()) {
            try (PreparedStatement p = connection.prepareStatement("insert into " + schema
                    + ".oeffentliche_frage (frage, quellen, tokens, zeit) "
                    + "values (?, cast(? as jsonb), ?, ?)")) {
                p.setString(1, "Synthetische Restore-Frage");
                p.setString(2, "[]");
                p.setInt(3, 7);
                p.setObject(4, OffsetDateTime.parse("2030-01-03T04:05:06Z"));
                p.executeUpdate();
            }
            try (PreparedStatement p = connection.prepareStatement("insert into " + schema
                    + ".benutzer_einladung (benutzer, versendet_am, gueltig_bis) values (?, ?, ?)")) {
                p.setString(1, "restore-roundtrip-benutzer");
                p.setObject(2, OffsetDateTime.parse("2030-01-01T00:00:00Z"));
                p.setObject(3, OffsetDateTime.parse("2030-01-08T00:00:00Z"));
                p.executeUpdate();
            }
        }
    }

    private void restoreNeueDatenPruefen(String schema) throws Exception {
        try (Connection connection = datenquelle.getConnection();
             PreparedStatement p = connection.prepareStatement("select fuer_webseite, fuer_webseite_von, "
                     + "fuer_webseite_am from " + schema + ".wissensseite order by fuer_webseite desc");
             ResultSet r = p.executeQuery()) {
            assertThat(r.next()).isTrue();
            assertThat(r.getBoolean(1)).isTrue();
            assertThat(r.getString(2)).isEqualTo("human:restore-roundtrip");
            assertThat(r.getTimestamp(3).toInstant()).isEqualTo(Instant.parse("2030-01-02T03:04:05Z"));
            assertThat(r.next()).isTrue();
            assertThat(r.getBoolean(1)).isFalse();
            assertThat(r.getString(2)).isNull();
            assertThat(r.getTimestamp(3)).isNull();
            assertThat(r.next()).isFalse();
        }
        try (Connection connection = datenquelle.getConnection();
             PreparedStatement p = connection.prepareStatement("select frage, quellen::text, tokens, zeit from "
                     + schema + ".oeffentliche_frage");
             ResultSet r = p.executeQuery()) {
            assertThat(r.next()).isTrue();
            assertThat(r.getString(1)).isEqualTo("Synthetische Restore-Frage");
            assertThat(r.getString(2)).isEqualTo("[]");
            assertThat(r.getInt(3)).isEqualTo(7);
            assertThat(r.getTimestamp(4).toInstant()).isEqualTo(Instant.parse("2030-01-03T04:05:06Z"));
            assertThat(r.next()).isFalse();
        }
        try (Connection connection = datenquelle.getConnection();
             PreparedStatement p = connection.prepareStatement("select benutzer, versendet_am, gueltig_bis from "
                     + schema + ".benutzer_einladung");
             ResultSet r = p.executeQuery()) {
            assertThat(r.next()).isTrue();
            assertThat(r.getString(1)).isEqualTo("restore-roundtrip-benutzer");
            assertThat(r.getTimestamp(2).toInstant()).isEqualTo(Instant.parse("2030-01-01T00:00:00Z"));
            assertThat(r.getTimestamp(3).toInstant()).isEqualTo(Instant.parse("2030-01-08T00:00:00Z"));
            assertThat(r.next()).isFalse();
        }
    }

    private long[] wissenZaehlen(String schema) throws Exception {
        try (Connection connection = datenquelle.getConnection();
             PreparedStatement p = connection.prepareStatement("select (select count(*) from " + schema
                     + ".wissensseite), (select count(*) from " + schema + ".wissensseite_version), "
                     + "(select count(*) from " + schema + ".wissensseite_quelle)");
             ResultSet r = p.executeQuery()) {
            assertThat(r.next()).isTrue();
            return new long[] {r.getLong(1), r.getLong(2), r.getLong(3)};
        }
    }

    private long dokumenteZaehlen(String schema) throws Exception {
        try (Connection connection = datenquelle.getConnection();
             PreparedStatement p = connection.prepareStatement("select count(*) from " + schema + ".dokument");
             ResultSet r = p.executeQuery()) {
            assertThat(r.next()).isTrue();
            return r.getLong(1);
        }
    }

    /** Hält das synthetische Manifest wie {@code JdbcManifestDaten.festhalten} fest (Zeilen nur Einfügen). */
    private void manifestFesthalten(String schema, ManifestTestdaten manifest, Map<String, String> versionen)
            throws Exception {
        OffsetDateTime bis = ManifestFenster.bis(MANIFEST_DATUM).atOffset(ZoneOffset.UTC);
        String sig = ManifestTeil.SIG.pfad(MANIFEST_DATUM);
        String tsr = ManifestTeil.tsr("haupt").pfad(MANIFEST_DATUM);
        String kette = ManifestTeil.kette("haupt").pfad(MANIFEST_DATUM);
        String crl = ManifestTeil.crl("haupt").pfad(MANIFEST_DATUM);
        try (Connection connection = datenquelle.getConnection()) {
            try (PreparedStatement p = connection.prepareStatement("insert into " + schema + ".manifest (datum, von, "
                    + "bis, sha256, vorher_sha256, anzahl, protokolle, s3_schluessel, s3_version, sig_sha256, "
                    + "sig_s3_version, sperre_bis) values (?, null, ?, ?, null, 0, cast(? as jsonb), ?, ?, ?, ?, null)")) {
                p.setObject(1, MANIFEST_DATUM);
                p.setObject(2, bis);
                p.setString(3, Pruefsumme.von(manifest.inhalt()));
                p.setString(4, new ObjectMapper().writeValueAsString(manifest.protokolle()));
                p.setString(5, MANIFEST);
                p.setString(6, versionen.get(MANIFEST));
                p.setString(7, Pruefsumme.von(manifest.teile().get(sig)));
                p.setString(8, versionen.get(sig));
                p.executeUpdate();
            }
            String pruefdaten = "[{\"art\":\"kette\",\"sha256\":\"" + Pruefsumme.von(manifest.teile().get(kette))
                    + "\",\"s3_version\":\"" + versionen.get(kette) + "\"},{\"art\":\"crl\",\"sha256\":\""
                    + Pruefsumme.von(manifest.teile().get(crl)) + "\",\"s3_version\":\"" + versionen.get(crl) + "\"}]";
            try (PreparedStatement p = connection.prepareStatement("insert into " + schema + ".manifest_zeitstempel "
                    + "(datum, dienst, gen_time, tsr_sha256, s3_schluessel, s3_version, pruefdaten) "
                    + "values (?, 'haupt', ?, ?, ?, ?, cast(? as jsonb))")) {
                p.setObject(1, MANIFEST_DATUM);
                p.setObject(2, manifest.stempelZeit().atOffset(ZoneOffset.UTC));
                p.setString(3, Pruefsumme.von(manifest.teile().get(tsr)));
                p.setString(4, tsr);
                p.setString(5, versionen.get(tsr));
                p.setString(6, pruefdaten);
                p.executeUpdate();
            }
        }
    }

    private void pruefeDatei(String code, String key, String version, String erwarteterInhalt) throws Exception {
        try (var objekt = s3.getObject(r -> r.bucket(new MandantCode(code).bucket(ZIEL_PRAEFIX))
                .key(key).versionId(version))) {
            byte[] erhalten = objekt.readAllBytes();
            byte[] erwartet = Base64.getDecoder().decode(erwarteterInhalt);
            assertThat(Pruefsumme.von(erhalten)).isEqualTo(Pruefsumme.von(erwartet));
            assertThat(erhalten).containsExactly(erwartet);
        }
    }

    private static ManifestTestdaten manifestErzeugen(KeyPair schluessel, String code, TsaTestPki testPki)
            throws Exception {
        var protokolle = new TreeMap<String, ProtokollHash>();
        protokolle.put(ProtokollHash.ZUGRIFF_PROTOKOLL, ProtokollHash.aus(new byte[0]));
        protokolle.put(ProtokollHash.DOKUMENT_VERSION, ProtokollHash.aus(new byte[0]));
        byte[] inhalt = new ManifestInhalt(code, MANIFEST_DATUM, null, ManifestFenster.bis(MANIFEST_DATUM),
                null, null, List.of(), protokolle, List.of()).kanonisch();
        byte[] signatur = ManifestSignatur.signieren(schluessel.getPrivate(), inhalt);
        byte[] imprint = ManifestSignatur.imprint(inhalt, signatur);
        Instant stempelZeit = ManifestFenster.bis(MANIFEST_DATUM).plus(Duration.ofMinutes(20));
        byte[] tsr;
        byte[] kette;
        byte[] crl;
        if (testPki == null) {
            tsr = ByteBuffer.allocate(40).put(imprint).putLong(stempelZeit.getEpochSecond()).array();
            kette = "kette haupt".getBytes(StandardCharsets.UTF_8);
            crl = "crl haupt".getBytes(StandardCharsets.UTF_8);
        } else {
            TimeStampRequestGenerator generator = new TimeStampRequestGenerator();
            generator.setCertReq(true);
            tsr = testPki.tsr(generator.generate(TSPAlgorithms.SHA256, imprint).getEncoded(), "1.2.3.4");
            stempelZeit = new TimeStampResponse(tsr).getTimeStampToken().getTimeStampInfo().getGenTime().toInstant();
            kette = (TsaTestPki.pem(testPki.tsa) + testPki.caPem()).getBytes(StandardCharsets.US_ASCII);
            crl = testPki.crl(false);
        }
        Map<String, byte[]> teile = Map.of(
                MANIFEST, inhalt,
                ManifestTeil.SIG.pfad(MANIFEST_DATUM), signatur,
                ManifestTeil.tsr("haupt").pfad(MANIFEST_DATUM), tsr,
                ManifestTeil.kette("haupt").pfad(MANIFEST_DATUM), kette,
                ManifestTeil.crl("haupt").pfad(MANIFEST_DATUM), crl);
        return new ManifestTestdaten(inhalt, teile, protokolle, stempelZeit);
    }

    private record ManifestTestdaten(byte[] inhalt, Map<String, byte[]> teile, Map<String, ProtokollHash> protokolle,
                                     Instant stempelZeit) {
    }

    private void zustandSpeichern(Properties zustand) throws Exception {
        Path datei = Path.of(System.getProperty("archiv.restore.state"));
        Files.createDirectories(datei.getParent());
        try (var ausgabe = Files.newOutputStream(datei)) {
            zustand.store(ausgabe, "Synthetische Restore-Testdaten");
        }
    }

    private Properties zustandLaden() throws Exception {
        Properties zustand = new Properties();
        try (var eingabe = Files.newInputStream(Path.of(System.getProperty("archiv.restore.state")))) {
            zustand.load(eingabe);
        }
        return zustand;
    }

    private static KeyPair schluesselLesen(Properties zustand, String mandant) throws Exception {
        String prefix = mandant + ".";
        KeyFactory factory = KeyFactory.getInstance("Ed25519");
        PrivateKey privat = factory.generatePrivate(new PKCS8EncodedKeySpec(
                Base64.getDecoder().decode(zustand.getProperty(prefix + "manifest.private"))));
        PublicKey oeffentlich = factory.generatePublic(new X509EncodedKeySpec(
                Base64.getDecoder().decode(zustand.getProperty(prefix + "manifest.public"))));
        return new KeyPair(oeffentlich, privat);
    }

    private static ManifestSchluessel manifestSchluessel(KeyPair paar) {
        return new ManifestSchluessel() {
            @Override
            public PrivateKey privat() {
                return paar.getPrivate();
            }

            @Override
            public PublicKey oeffentlich() {
                return paar.getPublic();
            }
        };
    }

    public static class ExternesRestoreProfil implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            boolean probe = "P".equals(System.getProperty("archiv.restore.stufe"));
            Map<String, String> konfiguration = new HashMap<>(Map.ofEntries(
                    Map.entry("archiv.rolle", "api"),
                    Map.entry("archiv.stufe", probe ? "P" : "A"),
                    Map.entry("archiv.ablage.bucket-praefix",
                            System.getProperty("archiv.restore.bucket-praefix", QUELL_PRAEFIX)),
                    Map.entry("archiv.ablage.manifest-sperrmodus", probe ? "COMPLIANCE" : "GOVERNANCE"),
                    Map.entry("archiv.ablage.max-sperrfrist", probe ? "P1D" : "P36500D"),
                    Map.entry("archiv.ablage.manifest-max-sperrfrist", "P1D"),
                    Map.entry("quarkus.datasource.devservices.enabled", "false"),
                    Map.entry("quarkus.compose.devservices.enabled", "false"),
                    // ohne Compose Dev Services: Zugang aus den Secret-Dateien des Skripts (smallrye.config.source.file)
                    Map.entry("quarkus.s3.aws.credentials.static-provider.access-key-id", "${s3_app_zugang_id}"),
                    Map.entry("quarkus.s3.aws.credentials.static-provider.secret-access-key",
                            "${s3_app_zugang_geheimnis}"),
                    Map.entry("quarkus.keycloak.devservices.enabled", "false"),
                    Map.entry("quarkus.oidc.tenant-enabled", "false"),
                    Map.entry("quarkus.oidc.health.enabled", "false"),
                    Map.entry("quarkus.mailer.mock", "true")));
            String oeffentlicherSchluessel = System.getProperty("archiv.restore.manifest.public-file");
            if (oeffentlicherSchluessel != null && !oeffentlicherSchluessel.isBlank()) {
                konfiguration.put("archiv.manifest.oeffentlicher-schluessel-datei", oeffentlicherSchluessel);
            }
            return konfiguration;
        }
    }

    private static final class SynthetischerZeitstempel implements ZeitstempelPort {
        @Override
        public List<String> dienste() {
            return List.of("haupt");
        }

        @Override
        public Stempel stempeln(String dienst, byte[] hash) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Stempel pruefen(String dienst, byte[] token, byte[] hash) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Pruefdaten pruefdaten(String dienst, Stempel stempel) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Instant pruefenAbgelegt(String dienst, byte[] token, byte[] hash, String kette,
                                       Pruefdaten pruefdaten) {
            if (!dienst.equals("haupt") || !kette.equals("kette haupt")
                    || pruefdaten.art() != Pruefdaten.Art.CRL
                    || !Arrays.equals(Arrays.copyOf(token, 32), hash)) {
                throw new IllegalStateException("Synthetischer Zeitstempel ist ungültig");
            }
            return Instant.ofEpochSecond(ByteBuffer.wrap(token, 32, 8).getLong());
        }
    }
}
