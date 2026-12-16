package ch.urinet.archiv.mandant;

import ch.urinet.archiv.konfiguration.domain.SteuerAnwendungsbereich;
import ch.urinet.archiv.konfiguration.domain.SteuerKategorieStatus;
import ch.urinet.archiv.konfiguration.domain.SteuerMandantenart;
import ch.urinet.archiv.konfiguration.domain.SteuerkategorieEinstellung;
import ch.urinet.archiv.mandant.adapter.in.kommando.MandantPruefenKommando;
import ch.urinet.archiv.mandant.application.KonfigurationSeed;
import ch.urinet.archiv.mandant.application.MandantProvisionierung;
import ch.urinet.archiv.mandant.domain.MandantCode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.agroal.api.AgroalDataSource;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.stream.StreamSupport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.groups.Tuple.tuple;

@QuarkusTest
class PrivaterMandantSeedTest {
    @Inject KonfigurationSeed seed;
    @Inject MandantProvisionierung provisionierung;
    @Inject MandantPruefenKommando mandantPruefen;
    @Inject Instance<AgroalDataSource> datenbank;
    @Inject ObjectMapper json;

    @Test
    void privaterSeedWirdAlsVersionEingespielt() throws Exception {
        var code = new MandantCode("fabian-aschwanden");
        var gelesen = seed.lesen(code);
        assertThat(gelesen.pruefen()).isEmpty();
        assertThat(gelesen.einstellungen().geschaeftsjahrEnde()).isEqualTo("12-31");
        assertThat(gelesen.steuer().mandantenart()).isEqualTo(SteuerMandantenart.PRIVAT);
        assertThat(gelesen.steuer().funktionVerfuegbar()).isTrue();
        assertThat(gelesen.steuer().kategorien())
                .allSatisfy(kategorie -> assertThat(kategorie.bereich()).isEqualTo(SteuerAnwendungsbereich.PRIVAT));
        assertThat(gelesen.steuer().kategorien())
                .filteredOn(kategorie -> kategorie.code().equals("KRANKHEITSKOSTEN")
                        || kategorie.code().equals("ZAHNARZTKOSTEN"))
                .extracting(SteuerkategorieEinstellung::code, SteuerkategorieEinstellung::status)
                .containsExactlyInAnyOrder(
                        tuple("KRANKHEITSKOSTEN", SteuerKategorieStatus.GESPERRT_SCHUTZ_33_3),
                        tuple("ZAHNARZTKOSTEN", SteuerKategorieStatus.GESPERRT_SCHUTZ_33_3));
        assertThat(gelesen.kiTexte().kiFreigegeben()).isFalse();

        try (var vorlage = getClass().getClassLoader().getResourceAsStream("seed/vorlagen/steuer-privat.json");
             var datei = getClass().getClassLoader().getResourceAsStream("seed/fabian-aschwanden/konfiguration.json")) {
            assertThat(vorlage).isNotNull();
            assertThat(datei).isNotNull();
            var erwartet = (ObjectNode) json.readTree(vorlage).path("steuer");
            erwartet.put("funktionAktiv", true);
            assertThat(json.readTree(datei).path("steuer")).isEqualTo(erwartet);
        }

        try (var verbindung = datenbank.get().getConnection();
             var pruefen = verbindung.prepareStatement("select to_regnamespace(?) is null and "
                     + "not exists (select 1 from public.mandant where code = ?)")) {
            pruefen.setString(1, code.schema());
            pruefen.setString(2, code.wert());
            try (var ergebnis = pruefen.executeQuery()) {
                assertThat(ergebnis.next()).isTrue();
                assertThat(ergebnis.getBoolean(1)).as("Testmandant darf noch nicht existieren").isTrue();
            }
        }
        try {
            var mandant = provisionierung.anlegen(code.wert(), "fabianAschwanden", null);
            assertThat(mandant.geschaeftsjahresende().wert()).isEqualTo("12-31");
            try (var verbindung = datenbank.get().getConnection();
                 var befehl = verbindung.createStatement();
                 var ergebnis = befehl.executeQuery("select inhalt::text from " + code.schema()
                         + ".konfiguration_version where quelle = 'SEED'")) {
                assertThat(ergebnis.next()).isTrue();
                var gespeichert = json.readTree(ergebnis.getString(1));
                assertThat(gespeichert.path("steuer")).isEqualTo(json.valueToTree(gelesen.steuer()));
                assertThat(gespeichert.path("kiTexte").path("kiFreigegeben")).isEqualTo(json.getNodeFactory().booleanNode(false));
                assertThat(gespeichert.path("arten").findValuesAsText("code"))
                        .contains("LOHNAUSWEIS", "BANKAUSZUG", "GESUNDHEIT", "VERTRAG");
                assertThat(ergebnis.next()).isFalse();
            }
            var ausgabe = new ByteArrayOutputStream();
            var fehler = new ByteArrayOutputStream();
            mandantPruefen.ausfuehren(List.of("pruefen", code.wert(), "--json"),
                    new PrintStream(ausgabe), new PrintStream(fehler));
            var bericht = json.readTree(ausgabe.toByteArray());
            assertThat(fehler.toString(StandardCharsets.UTF_8)).isEmpty();
            assertThat(status(bericht, "Seed")).isEqualTo("OK");
            assertThat(status(bericht, "KI-Freigabe")).isEqualTo("OK");
        } finally {
            try (var verbindung = datenbank.get().getConnection();
                 var befehl = verbindung.createStatement();
                 var loeschen = verbindung.prepareStatement("delete from public.mandant where code = ?")) {
                befehl.execute("drop schema if exists " + code.schema() + " cascade");
                loeschen.setString(1, code.wert());
                loeschen.executeUpdate();
            }
        }
    }

    private static String status(com.fasterxml.jackson.databind.JsonNode bericht, String name) {
        return StreamSupport.stream(bericht.path("pruefpunkte").spliterator(), false)
                .filter(p -> name.equals(p.path("name").asText()))
                .map(p -> p.path("status").asText())
                .findFirst().orElseThrow();
    }
}
