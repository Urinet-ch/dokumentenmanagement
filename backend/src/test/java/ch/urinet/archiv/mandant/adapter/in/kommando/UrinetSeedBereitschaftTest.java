package ch.urinet.archiv.mandant.adapter.in.kommando;

import ch.urinet.archiv.benutzer.adapter.out.stub.IdentitaetsDienstStub;
import ch.urinet.archiv.mandant.application.KonfigurationSeed;
import ch.urinet.archiv.mandant.application.MandantProvisionierung;
import ch.urinet.archiv.mandant.domain.MandantCode;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.agroal.api.AgroalDataSource;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import software.amazon.awssdk.services.s3.S3Client;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.StreamSupport;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("start-2")
@QuarkusTest
@TestProfile(UrinetSeedBereitschaftTest.Isoliert.class)
class UrinetSeedBereitschaftTest {

    @Inject AgroalDataSource db;
    @Inject S3Client s3;
    @Inject ObjectMapper json;
    @Inject KonfigurationSeed seed;
    @Inject MandantProvisionierung provisionierung;
    @ConfigProperty(name = "archiv.ablage.bucket-praefix")
    String bucketPraefix;

    @Test
    void frischeAnlageLiefertSeedUndKiFreigabeOk() throws Exception {
        MandantCode code = new MandantCode("urinet");
        try {
            try (Connection verbindung = db.getConnection();
                 var abfrage = verbindung.prepareStatement(
                         "select to_regnamespace(?) is null and not exists "
                                 + "(select 1 from public.mandant where code = ?)")) {
                abfrage.setString(1, code.schema());
                abfrage.setString(2, code.wert());
                try (var ergebnis = abfrage.executeQuery()) {
                    assertThat(ergebnis.next()).isTrue();
                    assertThat(ergebnis.getBoolean(1)).isTrue();
                }
            }

            provisionierung.anlegen(code.wert(), code.wert(), null);

            var kommando = new MandantPruefenKommando(db, s3, bucketPraefix, json, seed,
                    mandant -> true, new IdentitaetsDienstStub(), Optional.empty(), Optional.empty(),
                    false, new SimpleMeterRegistry(), () -> null, mandant -> Optional.of("test"));
            var ausgabe = new ByteArrayOutputStream();
            var fehler = new ByteArrayOutputStream();
            assertThat(kommando.ausfuehren(List.of("pruefen", code.wert(), "--json"),
                    new PrintStream(ausgabe), new PrintStream(fehler)))
                    .as(ausgabe.toString(StandardCharsets.UTF_8)).isZero();
            assertThat(fehler.toString(StandardCharsets.UTF_8)).isEmpty();
            JsonNode bericht = json.readTree(ausgabe.toByteArray());
            assertThat(bericht.path("nichtPruefbar").asInt()).isPositive();
            assertThat(status(bericht, "Seed")).isEqualTo("OK");
            assertThat(status(bericht, "KI-Freigabe")).isEqualTo("OK");

            JsonNode erwarteterSeed = json.valueToTree(seed.lesen(code));
            try (Connection verbindung = db.getConnection();
                 var abfrage = verbindung.prepareStatement("select inhalt::text from " + code.schema()
                         + ".konfiguration_version where quelle = 'SEED' order by version limit 1");
                 var ergebnis = abfrage.executeQuery()) {
                assertThat(ergebnis.next()).isTrue();
                JsonNode gespeicherterSeed = json.readTree(ergebnis.getString(1));
                List<String> abweichendeFelder = List.of(
                                "arten", "klassifikationen", "regeln", "kiTexte", "dateinamenRegeln", "steuer")
                        .stream()
                        .filter(feld -> !ohneKiFreigabe(erwarteterSeed.path(feld))
                                .equals(ohneKiFreigabe(gespeicherterSeed.path(feld))))
                        .toList();
                assertThat(abweichendeFelder).as("Abweichende Seed-Felder").isEmpty();
                // Gate 0: die Freigabe kommt aus ki_texte, nicht aus dem Seed.
                assertThat(gespeicherterSeed.path("kiTexte").path("kiFreigegeben").asBoolean()).isTrue();
            }
        } finally {
            try (Connection verbindung = db.getConnection();
                 var sql = verbindung.createStatement();
                 var entfernen = verbindung.prepareStatement("delete from public.mandant where code = ?")) {
                sql.execute("drop schema if exists " + code.schema() + " cascade");
                entfernen.setString(1, code.wert());
                entfernen.executeUpdate();
            }
            String bucket = code.bucket(bucketPraefix);
            if (s3.listBuckets().buckets().stream().anyMatch(gefunden -> bucket.equals(gefunden.name()))) {
                s3.deleteBucket(b -> b.bucket(bucket));
            }
        }
    }

    private static JsonNode ohneKiFreigabe(JsonNode knoten) {
        return knoten.isObject() ? ((ObjectNode) knoten.deepCopy()).without("kiFreigegeben") : knoten;
    }

    private static String status(JsonNode bericht, String name) {
        return StreamSupport.stream(bericht.path("pruefpunkte").spliterator(), false)
                .filter(p -> name.equals(p.path("name").asText()))
                .map(p -> p.path("status").asText())
                .findFirst().orElseThrow();
    }

    public static class Isoliert implements QuarkusTestProfile {
        private static final String SUFFIX = UUID.randomUUID().toString().replace("-", "").substring(0, 8);

        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of(
                    "quarkus.datasource.devservices.db-name", "archiv_mandant_pruefen_" + SUFFIX,
                    "archiv.ablage.bucket-praefix", "urinet-test-" + SUFFIX + "-");
        }
    }
}
