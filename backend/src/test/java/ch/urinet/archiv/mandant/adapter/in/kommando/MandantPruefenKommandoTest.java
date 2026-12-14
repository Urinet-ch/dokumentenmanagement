package ch.urinet.archiv.mandant.adapter.in.kommando;

import ch.urinet.archiv.benutzer.adapter.out.stub.IdentitaetsDienstStub;
import ch.urinet.archiv.benutzer.application.IdentitaetsDienst;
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

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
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
                s3.createBucket(b -> b.bucket(voll.bucket(praefix)));
                try {
                    s3.putObject(b -> b.bucket(voll.bucket(praefix)).key("synthetic"), RequestBody.fromString("test"));
                    IdentitaetsDienstStub identitaet = new IdentitaetsDienstStub();
                    identitaet.testBenutzerSetzen(voll.wert(), new IdentitaetsDienst.Benutzer(
                            "test", "test", "test@example.invalid", "", "", true,
                            Set.of(Rolle.INHABER), Set.of(), false, false));
                    var kennzahlen = new SimpleMeterRegistry();
                    Gauge.builder("mail_versand_konfiguriert", () -> 1).register(kennzahlen);
                    Gauge.builder("mail_versand_anmeldung_ok", () -> 1).register(kennzahlen);
                    var kommando = new MandantPruefenKommando(db, s3, praefix, json, c -> vorlage,
                            c -> true, identitaet, Optional.of("gesetzt"), Optional.of("gesetzt"),
                            kennzahlen, () -> voll.wert());
                    var aus = new ByteArrayOutputStream();
                    var fehler = new ByteArrayOutputStream();
                    assertThat(kommando.ausfuehren(List.of("pruefen", voll.wert(), "--json"),
                            new PrintStream(aus), new PrintStream(fehler))).as(aus.toString(StandardCharsets.UTF_8))
                            .isZero();
                    assertThat(json.readTree(aus.toString(StandardCharsets.UTF_8)).path("pruefpunkte"))
                            .isNotEmpty();
                    assertThat(aus.toString(StandardCharsets.UTF_8)).contains("Versionen und Löschmarker: 1");
                    assertThat(kommando.ausfuehren(List.of("pruefen", leer.wert()),
                            new PrintStream(new ByteArrayOutputStream()), new PrintStream(fehler))).isEqualTo(1);
                    var unpruefbar = new MandantPruefenKommando(db, s3, praefix, json, c -> vorlage,
                            c -> false, identitaet, Optional.empty(), Optional.empty(),
                            new SimpleMeterRegistry(), () -> null);
                    var meldung = new ByteArrayOutputStream();
                    assertThat(unpruefbar.ausfuehren(List.of("pruefen", voll.wert()),
                            new PrintStream(meldung), new PrintStream(fehler))).isEqualTo(1);
                    assertThat(meldung.toString(StandardCharsets.UTF_8))
                            .contains("NICHT_PRUEFBAR: Sicherung", "NICHT_PRUEFBAR: Inhaber",
                                    "NICHT_PRUEFBAR: Mailanmeldung", "FEHLT: Belegdatum");
                    ((ObjectNode) inhalt.path("steuer").path("kategorien").get(6)).put("status", "AKTIV");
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
                    assertThat(s3.listObjectsV2(b -> b.bucket(voll.bucket(praefix))).keyCount()).isEqualTo(1);
                } finally {
                    s3.deleteObject(b -> b.bucket(voll.bucket(praefix)).key("synthetic"));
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
    }
}
