package ch.urinet.archiv.mandant.adapter.in.kommando;

import ch.urinet.archiv.benutzer.adapter.out.stub.IdentitaetsDienstStub;
import ch.urinet.archiv.benutzer.application.IdentitaetsDienst;
import ch.urinet.archiv.konfiguration.domain.Konfiguration;
import ch.urinet.archiv.mandant.application.KonfigurationSeed;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.agroal.api.AgroalDataSource;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.model.BucketVersioningStatus;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.stream.StreamSupport;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

@QuarkusTest
class MandantPruefenKommandoTest {
    @Inject AgroalDataSource db;
    @Inject S3Client s3;
    @Inject ObjectMapper json;
    @Inject KonfigurationSeed seed;

    @Test
    void vollstaendigUndUnvollstaendigOhneSchreibzugriffe() throws Exception {
        MandantCode voll = new MandantCode("test-bereit-voll");
        MandantCode leer = new MandantCode("test-bereit-leer");
        String praefix = "urinet-archiv-";
        var vorlage = seed.lesen(new MandantCode("steuer-privat"));
        ObjectNode inhalt = json.valueToTree(vorlage);
        try (var datei = getClass().getClassLoader().getResourceAsStream("seed/vorlagen/steuer-privat.json")) {
            ((ObjectNode) inhalt.path("steuer")).set("kategorien", json.readTree(datei).path("steuer").path("kategorien"));
        }
        Konfiguration erwarteterSeed = json.treeToValue(inhalt, Konfiguration.class);
        try (var verbindung = db.getConnection(); var sql = verbindung.createStatement()) {
            try (var probe = sql.executeQuery("select to_regnamespace('" + voll.schema()
                    + "') is null and to_regnamespace('" + leer.schema() + "') is null")) {
                assertThat(probe.next()).isTrue();
                assertThat(probe.getBoolean(1)).isTrue();
            }
            sql.execute("create schema " + voll.schema());
            sql.execute("create schema " + leer.schema());
            try {
                sql.execute("create table " + voll.schema() + ".dokument (id integer)");
                sql.execute("create table " + voll.schema() + ".konfiguration_version"
                        + " (version integer, quelle text, inhalt jsonb)");
                try (var insert = verbindung.prepareStatement("insert into " + voll.schema()
                        + ".konfiguration_version values (1, 'SEED', cast(? as jsonb))")) {
                    insert.setString(1, json.writeValueAsString(inhalt));
                    insert.executeUpdate();
                }
                try (var insert = verbindung.prepareStatement("insert into public.mandant"
                        + " (code, name, schema_name, bucket, aktiv) values (?, ?, ?, ?, ?)")) {
                    for (MandantCode code : List.of(voll, leer)) {
                        insert.setString(1, code.wert());
                        insert.setString(2, "Test");
                        insert.setString(3, code.schema());
                        insert.setString(4, code.bucket(praefix));
                        insert.setBoolean(5, code.equals(voll));
                        insert.executeUpdate();
                    }
                }
                s3.createBucket(b -> b.bucket(voll.bucket(praefix)).objectLockEnabledForBucket(true));
                try {
                    s3.putBucketVersioning(b -> b.bucket(voll.bucket(praefix))
                            .versioningConfiguration(v -> v.status(BucketVersioningStatus.ENABLED)));
                    String policy = """
                            {"Version":"2012-10-17","Statement":[{"Sid":"KeinBypassGovernance","Effect":"Deny",\
                            "Principal":"*","Action":"s3:BypassGovernanceRetention","Resource":"arn:aws:s3:::%s/*"}]}
                            """.formatted(voll.bucket(praefix));
                    s3.putBucketPolicy(b -> b.bucket(voll.bucket(praefix)).policy(policy));
                    IdentitaetsDienstStub identitaet = new IdentitaetsDienstStub();
                    identitaet.testBenutzerSetzen(voll.wert(), new IdentitaetsDienst.Benutzer(
                            "test", "test", "test@example.invalid", "", "", true,
                            Set.of(Rolle.INHABER), Set.of(), false, false));
                    var kennzahlen = new SimpleMeterRegistry();
                    Gauge.builder("mail_versand_konfiguriert", () -> 1).register(kennzahlen);
                    Gauge.builder("mail_versand_anmeldung_ok", () -> 1).register(kennzahlen);
                    var kommando = new MandantPruefenKommando(db, s3, praefix, json, c -> erwarteterSeed,
                            c -> true, identitaet, Optional.of("gesetzt"), Optional.of("gesetzt"),
                            true, kennzahlen, () -> voll.wert());
                    var aus = new ByteArrayOutputStream();
                    var fehler = new ByteArrayOutputStream();
                    assertThat(kommando.ausfuehren(List.of("pruefen", voll.wert(), "--json"),
                            new PrintStream(aus), new PrintStream(fehler))).as(aus.toString(StandardCharsets.UTF_8))
                            .isZero();
                    var bericht = json.readTree(aus.toString(StandardCharsets.UTF_8));
                    assertThat(bericht.path("pruefpunkte")).isNotEmpty();
                    assertThat(bericht.path("nichtPruefbar").asInt()).isEqualTo(9);
                    assertThat(status(bericht, "Private Scan-Zuordnung")).isEqualTo("NICHT_PRUEFBAR");
                    assertThat(status(bericht, "Jahreswechseltest")).isEqualTo("NICHT_PRUEFBAR");
                    assertThat(status(bericht, "Bucket-Versionierung")).isEqualTo("OK");
                    assertThat(status(bericht, "Bucket-Object-Lock")).isEqualTo("OK");
                    assertThat(status(bericht, "Bucket-Policy")).isEqualTo("OK");
                    assertThat(status(bericht, "Bucket-Inhalt")).isEqualTo("OK");
                    assertThat(status(bericht, "Mailanmeldung")).isEqualTo("NICHT_PRUEFBAR");
                    assertThat(status(bericht, "Alarmempfänger")).isEqualTo("OK");
                    assertThat(bericht.toString()).contains("Versionen und Löschmarker: 0 (leer).");
                    assertThat(fehler.toString(StandardCharsets.UTF_8)).isEmpty();
                    String seedVorher = json.writeValueAsString(inhalt);
                    ObjectNode falscherSeed = inhalt.deepCopy();
                    falscherSeed.putArray("arten");
                    try (var update = verbindung.prepareStatement("update " + voll.schema()
                            + ".konfiguration_version set inhalt = cast(? as jsonb) where quelle = 'SEED'")) {
                        update.setString(1, json.writeValueAsString(falscherSeed));
                        update.executeUpdate();
                    }
                    var seedAusgabe = new ByteArrayOutputStream();
                    assertThat(kommando.ausfuehren(List.of("pruefen", voll.wert(), "--json"),
                            new PrintStream(seedAusgabe), new PrintStream(fehler))).isEqualTo(1);
                    assertThat(status(json.readTree(seedAusgabe.toString(StandardCharsets.UTF_8)), "Seed"))
                            .isEqualTo("FEHLT");
                    try (var update = verbindung.prepareStatement("update " + voll.schema()
                            + ".konfiguration_version set inhalt = cast(? as jsonb) where quelle = 'SEED'")) {
                        update.setString(1, seedVorher);
                        update.executeUpdate();
                    }
                    ObjectNode seedVor234 = inhalt.deepCopy();
                    seedVor234.path("arten").forEach(art -> ((ObjectNode) art).remove("qrReferenzMuster"));
                    ((ObjectNode) seedVor234.path("kiTexte")).remove("kiFreigegeben");
                    ObjectNode seedMitMuster = inhalt.deepCopy();
                    ((ObjectNode) seedMitMuster.path("arten").get(0)).put("qrReferenzMuster", "^TEST$");
                    ((ObjectNode) seedMitMuster.path("kiTexte")).put("kiFreigegeben", true);
                    Konfiguration erwarteterMitMuster = json.treeToValue(seedMitMuster, Konfiguration.class);
                    var kommandoMitMuster = new MandantPruefenKommando(db, s3, praefix, json,
                            c -> erwarteterMitMuster, c -> true, identitaet, Optional.of("gesetzt"),
                            Optional.of("gesetzt"), true, kennzahlen, () -> voll.wert());
                    ObjectNode seedMitNull = seedVor234.deepCopy();
                    ((ObjectNode) seedMitNull.path("arten").get(0)).putNull("qrReferenzMuster");
                    ((ObjectNode) seedMitNull.path("kiTexte")).putNull("kiFreigegeben");
                    ObjectNode pflichtfeldFehlt = inhalt.deepCopy();
                    ((ObjectNode) pflichtfeldFehlt.path("arten").get(0)).remove("code");
                    ObjectNode pflichtfeldNull = inhalt.deepCopy();
                    ((ObjectNode) pflichtfeldNull.path("arten").get(0)).putNull("code");
                    ObjectNode wertGeaendert = inhalt.deepCopy();
                    ((ObjectNode) wertGeaendert.path("arten").get(0)).put("code", "ANDERS");
                    ObjectNode anderesNullFeld = inhalt.deepCopy();
                    ((ObjectNode) anderesNullFeld.path("arten").get(0)).putNull("anderesFeld");
                    try (var update = verbindung.prepareStatement("update " + voll.schema()
                            + ".konfiguration_version set inhalt = cast(? as jsonb) where quelle = 'SEED'")) {
                        for (var testSeed : List.of(seedVor234, seedMitNull, seedMitMuster,
                                pflichtfeldFehlt, pflichtfeldNull, wertGeaendert, anderesNullFeld)) {
                            update.setString(1, json.writeValueAsString(testSeed));
                            update.executeUpdate();
                            for (var pruefer : List.of(kommando, kommandoMitMuster)) {
                                var altAusgabe = new ByteArrayOutputStream();
                                pruefer.ausfuehren(List.of("pruefen", voll.wert(), "--json"),
                                        new PrintStream(altAusgabe), new PrintStream(fehler));
                                assertThat(status(json.readTree(altAusgabe.toString(StandardCharsets.UTF_8)), "Seed"))
                                        .isEqualTo(List.of(seedVor234, seedMitNull, seedMitMuster).contains(testSeed)
                                                ? "OK" : "FEHLT");
                            }
                        }
                    }
                    try (var update = verbindung.prepareStatement("update " + voll.schema()
                            + ".konfiguration_version set inhalt = cast(? as jsonb) where quelle = 'SEED'")) {
                        update.setString(1, seedVorher);
                        update.executeUpdate();
                    }
                    s3.putObject(b -> b.bucket(voll.bucket(praefix)).key("synthetic"), RequestBody.fromString("test"));
                    var inhaltAusgabe = new ByteArrayOutputStream();
                    assertThat(kommando.ausfuehren(List.of("pruefen", voll.wert(), "--json"),
                            new PrintStream(inhaltAusgabe), new PrintStream(fehler))).isEqualTo(1);
                    assertThat(status(json.readTree(inhaltAusgabe.toString(StandardCharsets.UTF_8)), "Bucket-Inhalt"))
                            .isEqualTo("FEHLT");
                    for (var seite : s3.listObjectVersionsPaginator(b -> b.bucket(voll.bucket(praefix)))) {
                        seite.versions().forEach(v -> s3.deleteObject(b -> b.bucket(voll.bucket(praefix))
                                .key(v.key()).versionId(v.versionId())));
                        seite.deleteMarkers().forEach(v -> s3.deleteObject(b -> b.bucket(voll.bucket(praefix))
                                .key(v.key()).versionId(v.versionId())));
                    }
                    s3.deleteBucketPolicy(b -> b.bucket(voll.bucket(praefix)));
                    var policyAusgabe = new ByteArrayOutputStream();
                    assertThat(kommando.ausfuehren(List.of("pruefen", voll.wert(), "--json"),
                            new PrintStream(policyAusgabe), new PrintStream(fehler))).isEqualTo(1);
                    assertThat(status(json.readTree(policyAusgabe.toString(StandardCharsets.UTF_8)), "Bucket-Policy"))
                            .isEqualTo("FEHLT");
                    s3.putBucketPolicy(b -> b.bucket(voll.bucket(praefix)).policy(policy));
                    String policyMitCondition = """
                            {"Version":"2012-10-17","Statement":[{"Sid":"KeinBypassGovernance","Effect":"Deny",\
                            "Principal":"*","Action":"s3:BypassGovernanceRetention","Resource":"arn:aws:s3:::%s/*",\
                            "Condition":{"Bool":{"aws:SecureTransport":"true"}}}]}
                            """.formatted(voll.bucket(praefix));
                    s3.putBucketPolicy(b -> b.bucket(voll.bucket(praefix)).policy(policyMitCondition));
                    var conditionAusgabe = new ByteArrayOutputStream();
                    assertThat(kommando.ausfuehren(List.of("pruefen", voll.wert(), "--json"),
                            new PrintStream(conditionAusgabe), new PrintStream(fehler))).isEqualTo(1);
                    assertThat(status(json.readTree(conditionAusgabe.toString(StandardCharsets.UTF_8)), "Bucket-Policy"))
                            .isEqualTo("FEHLT");
                    String policyMitPrincipal = """
                            {"Version":"2012-10-17","Statement":[{"Sid":"KeinBypassGovernance","Effect":"Deny",\
                            "Principal":{"AWS":"arn:aws:iam::123456789012:root"},\
                            "Action":"s3:BypassGovernanceRetention","Resource":"arn:aws:s3:::%s/*"}]}
                            """.formatted(voll.bucket(praefix));
                    s3.putBucketPolicy(b -> b.bucket(voll.bucket(praefix)).policy(policyMitPrincipal));
                    var principalAusgabe = new ByteArrayOutputStream();
                    assertThat(kommando.ausfuehren(List.of("pruefen", voll.wert(), "--json"),
                            new PrintStream(principalAusgabe), new PrintStream(fehler))).isEqualTo(1);
                    assertThat(status(json.readTree(principalAusgabe.toString(StandardCharsets.UTF_8)), "Bucket-Policy"))
                            .isEqualTo("FEHLT");
                    s3.putBucketPolicy(b -> b.bucket(voll.bucket(praefix)).policy(policy));
                    identitaet.aktivieren(voll.wert(), "test", false);
                    var rollenAusgabe = new ByteArrayOutputStream();
                    assertThat(kommando.ausfuehren(List.of("pruefen", voll.wert(), "--json"),
                            new PrintStream(rollenAusgabe), new PrintStream(fehler))).isEqualTo(1);
                    assertThat(status(json.readTree(rollenAusgabe.toString(StandardCharsets.UTF_8)), "Inhaber"))
                            .isEqualTo("FEHLT");
                    identitaet.aktivieren(voll.wert(), "test", true);
                    var fehlenderEmpfaenger = new MandantPruefenKommando(db, s3, praefix, json, c -> erwarteterSeed,
                            c -> true, identitaet, Optional.of("gesetzt"), Optional.of("gesetzt"),
                            true, kennzahlen, () -> voll.wert(), c -> Optional.of(" "));
                    var empfaengerAusgabe = new ByteArrayOutputStream();
                    assertThat(fehlenderEmpfaenger.ausfuehren(List.of("pruefen", voll.wert(), "--json"),
                            new PrintStream(empfaengerAusgabe), new PrintStream(fehler))).isEqualTo(1);
                    assertThat(status(json.readTree(empfaengerAusgabe.toString(StandardCharsets.UTF_8)),
                            "Alarmempfänger")).isEqualTo("FEHLT");
                    var mehrereMandanten = new MandantPruefenKommando(db, s3, praefix, json, c -> erwarteterSeed,
                            c -> true, identitaet, Optional.of("gesetzt"), Optional.of("gesetzt"),
                            true, kennzahlen, () -> "anderer-mandant \n" + voll.wert() + "\tweiterer-mandant");
                    var mehrereAusgabe = new ByteArrayOutputStream();
                    assertThat(mehrereMandanten.ausfuehren(List.of("pruefen", voll.wert(), "--json"),
                            new PrintStream(mehrereAusgabe), new PrintStream(fehler))).isZero();
                    assertThat(status(json.readTree(mehrereAusgabe.toString(StandardCharsets.UTF_8)), "Sicherung"))
                            .isEqualTo("OK");
                    var unvollstaendigeMailpruefung = new MandantPruefenKommando(db, s3, praefix, json,
                            c -> erwarteterSeed, c -> true, identitaet, Optional.of("gesetzt"), Optional.of("gesetzt"),
                            false, new SimpleMeterRegistry(), () -> voll.wert());
                    var mailAusgabe = new ByteArrayOutputStream();
                    assertThat(unvollstaendigeMailpruefung.ausfuehren(List.of("pruefen", voll.wert()),
                            new PrintStream(mailAusgabe), new PrintStream(fehler))).isZero();
                    assertThat(mailAusgabe.toString(StandardCharsets.UTF_8))
                            .contains("NICHT_PRUEFBAR: Mailversand", "NICHT_PRUEFBAR: Mailanmeldung")
                            .doesNotContain("FEHLT:")
                            .endsWith("10 Punkte nicht prüfbar\n");
                    var leeresMailSecret = new SimpleMeterRegistry();
                    Gauge.builder("mail_versand_konfiguriert", () -> 0).register(leeresMailSecret);
                    var ohneMailSecret = new MandantPruefenKommando(db, s3, praefix, json, c -> erwarteterSeed,
                            c -> true, identitaet, Optional.of("gesetzt"), Optional.of("gesetzt"),
                            true, leeresMailSecret, () -> voll.wert());
                    var leeresMailSecretAusgabe = new ByteArrayOutputStream();
                    assertThat(ohneMailSecret.ausfuehren(List.of("pruefen", voll.wert()),
                            new PrintStream(leeresMailSecretAusgabe), new PrintStream(fehler))).isZero();
                    assertThat(leeresMailSecretAusgabe.toString(StandardCharsets.UTF_8))
                            .contains("NICHT_PRUEFBAR: Mailversand – Mailversand im Kommando-Prozess nicht konfiguriert.",
                                    "NICHT_PRUEFBAR: Mailanmeldung", "10 Punkte nicht prüfbar")
                            .doesNotContain("FEHLT: Mailversand");
                    var nichtGesichert = new MandantPruefenKommando(db, s3, praefix, json, c -> erwarteterSeed,
                            c -> true, identitaet, Optional.of("gesetzt"), Optional.of("gesetzt"),
                            true, kennzahlen, () -> "anderer-mandant");
                    var sicherungsausgabe = new ByteArrayOutputStream();
                    assertThat(nichtGesichert.ausfuehren(List.of("pruefen", voll.wert()),
                            new PrintStream(sicherungsausgabe), new PrintStream(fehler))).isEqualTo(1);
                    assertThat(sicherungsausgabe.toString(StandardCharsets.UTF_8)).contains("FEHLT: Sicherung");
                    assertThat(kommando.ausfuehren(List.of("pruefen", leer.wert()),
                            new PrintStream(new ByteArrayOutputStream()), new PrintStream(fehler))).isEqualTo(1);
                    var fehlendesJson = new ByteArrayOutputStream();
                    assertThat(kommando.ausfuehren(List.of("pruefen", leer.wert(), "--json"),
                            new PrintStream(fehlendesJson), new PrintStream(fehler))).isEqualTo(1);
                    assertThat(status(json.readTree(fehlendesJson.toString(StandardCharsets.UTF_8)), "Mandant"))
                            .isEqualTo("FEHLT");
                    s3.createBucket(b -> b.bucket(leer.bucket(praefix)));
                    try {
                        var ohneObjectLock = new ByteArrayOutputStream();
                        assertThat(kommando.ausfuehren(List.of("pruefen", leer.wert(), "--json"),
                                new PrintStream(ohneObjectLock), new PrintStream(fehler))).isEqualTo(1);
                        assertThat(status(json.readTree(ohneObjectLock.toString(StandardCharsets.UTF_8)),
                                "Bucket-Object-Lock")).isEqualTo("FEHLT");
                    } finally {
                        s3.deleteBucket(b -> b.bucket(leer.bucket(praefix)));
                    }
                    var unpruefbar = new MandantPruefenKommando(db, s3, praefix, json, c -> erwarteterSeed,
                            c -> false, identitaet, Optional.empty(), Optional.empty(),
                            false, new SimpleMeterRegistry(), () -> null);
                    var meldung = new ByteArrayOutputStream();
                    assertThat(unpruefbar.ausfuehren(List.of("pruefen", voll.wert()),
                            new PrintStream(meldung), new PrintStream(fehler))).isEqualTo(1);
                    assertThat(meldung.toString(StandardCharsets.UTF_8))
                            .contains("NICHT_PRUEFBAR: Sicherung", "NICHT_PRUEFBAR: Inhaber",
                                    "NICHT_PRUEFBAR: Mailversand", "NICHT_PRUEFBAR: Mailanmeldung",
                                    "FEHLT: Belegdatum");
                    var zahnarztkosten = StreamSupport.stream(
                            inhalt.path("steuer").path("kategorien").spliterator(), false)
                            .filter(k -> "ZAHNARZTKOSTEN".equals(k.path("code").asText()))
                            .findFirst().orElseThrow();
                    ((ObjectNode) zahnarztkosten).put("status", "AKTIV");
                    try (var insert = verbindung.prepareStatement("insert into " + voll.schema()
                            + ".konfiguration_version values (2, 'APP', cast(? as jsonb))")) {
                        insert.setString(1, json.writeValueAsString(inhalt));
                        insert.executeUpdate();
                    }
                    var schutz = new ByteArrayOutputStream();
                    assertThat(kommando.ausfuehren(List.of("pruefen", voll.wert()),
                            new PrintStream(schutz), new PrintStream(fehler))).isEqualTo(1);
                    assertThat(schutz.toString(StandardCharsets.UTF_8)).contains("FEHLT: Schutzkategorien");
                    try (var pruefung = sql.executeQuery("select count(*) from " + voll.schema()
                            + ".konfiguration_version")) {
                        assertThat(pruefung.next()).isTrue();
                        assertThat(pruefung.getInt(1)).isEqualTo(2);
                    }
                    assertThat(s3.listObjectsV2(b -> b.bucket(voll.bucket(praefix))).keyCount()).isZero();
                } finally {
                    for (var seite : s3.listObjectVersionsPaginator(b -> b.bucket(voll.bucket(praefix)))) {
                        seite.versions().forEach(v -> s3.deleteObject(b -> b.bucket(voll.bucket(praefix))
                                .key(v.key()).versionId(v.versionId())));
                        seite.deleteMarkers().forEach(v -> s3.deleteObject(b -> b.bucket(voll.bucket(praefix))
                                .key(v.key()).versionId(v.versionId())));
                    }
                    s3.deleteBucket(b -> b.bucket(voll.bucket(praefix)));
                }
            } finally {
                try (var entfernen = verbindung.prepareStatement(
                        "delete from public.mandant where code in (?, ?)")) {
                    entfernen.setString(1, voll.wert());
                    entfernen.setString(2, leer.wert());
                    entfernen.executeUpdate();
                }
                sql.execute("drop schema " + voll.schema() + " cascade");
                sql.execute("drop schema " + leer.schema() + " cascade");
            }
        }
    }

    @Test
    void ungueltigeAufrufeWerdenAbgewiesen() {
        assertThat(MandantPruefenKommando.lesen(List.of("pruefen", "probe", "--json"))).isPresent();
        assertThat(MandantPruefenKommando.lesen(List.of("pruefen", "UNGUELTIG"))).isEmpty();
        assertThat(MandantPruefenKommando.lesen(List.of("pruefen", "probe", "--json", "--json"))).isEmpty();
        var kommando = new MandantPruefenKommando(null, null, "", json, null, null, null,
                Optional.empty(), Optional.empty(), false, new SimpleMeterRegistry(), () -> null);
        for (var args : List.of(List.<String>of(), List.of("pruefen"), List.of("pruefen", ""),
                List.of("pruefen", "probe", "--unbekannt"), List.of("pruefen", "--json", "probe"))) {
            var aus = new ByteArrayOutputStream();
            var fehler = new ByteArrayOutputStream();
            assertThat(kommando.ausfuehren(args, new PrintStream(aus), new PrintStream(fehler)))
                    .as(args.toString()).isEqualTo(2);
            assertThat(aus.toString(StandardCharsets.UTF_8)).isEmpty();
            assertThat(fehler.toString(StandardCharsets.UTF_8)).contains(MandantPruefenKommando.AUFRUF);
        }
    }

    @Test
    void technischerFehlerLiefertExitDreiOhneTeilbericht() {
        var kommando = new MandantPruefenKommando(null, null, "", json, seed, null, null,
                Optional.empty(), Optional.empty(), false, new SimpleMeterRegistry(), () -> null);
        var aus = new ByteArrayOutputStream();
        var fehler = new ByteArrayOutputStream();
        assertThat(kommando.ausfuehren(List.of("pruefen", "steuer-privat", "--json"),
                new PrintStream(aus), new PrintStream(fehler))).isEqualTo(3);
        assertThat(aus.toString(StandardCharsets.UTF_8)).isEmpty();
        assertThat(fehler.toString(StandardCharsets.UTF_8)).contains("Mandantenprüfung fehlgeschlagen")
                .doesNotContain("NullPointerException");
    }

    private static String status(com.fasterxml.jackson.databind.JsonNode bericht, String name) {
        return StreamSupport.stream(bericht.path("pruefpunkte").spliterator(), false)
                .filter(p -> name.equals(p.path("name").asText()))
                .map(p -> p.path("status").asText())
                .findFirst().orElseThrow();
    }
}
