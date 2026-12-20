package ch.urinet.archiv.konfiguration.adapter.out.schema;

import ch.urinet.archiv.dokumentart.application.ZusatzSchemaPruefer;
import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.konfiguration.application.KonfigurationVersionsRepository;
import ch.urinet.archiv.konfiguration.application.DateinamenErkennung;
import ch.urinet.archiv.konfiguration.application.KonfigurationsdateiCodec;
import ch.urinet.archiv.konfiguration.domain.KonfigurationQuelle;
import ch.urinet.archiv.konfiguration.domain.KonfigurationsVersion;
import ch.urinet.archiv.konfiguration.domain.SteuerAnwendungsbereich;
import ch.urinet.archiv.konfiguration.domain.SteuerMandantenart;
import ch.urinet.archiv.konfiguration.domain.SteuerVertraulichkeit;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.time.LocalDate;
import java.time.Duration;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JsonKonfigurationsdateiCodecTest {

    @Test
    void liestKommentareEntferntUndSetztDokumentierteDefaults() {
        KonfigurationsdateiCodec codec = codec();
        KonfigurationsdateiCodec.Datei datei = codec.lesen("""
                {
                  "format": 1, "basisVersion": 4, "_hinweis": "ignorieren",
                  "einstellungen": {
                    "geschaeftsjahrEnde": "12-31",
                    "kennungen": { "uid": null, "ibans": [] }
                  },
                  "kiTexte": { "rolle": "", "feldregeln": "", "kiFreigegeben": false },
                  "klassifikationen": [], "regeln": [],
                  "arten": [{
                    "code": "RECHNUNG", "name": "Rechnung", "gruppen": ["finanz"],
                    "pflichtfelder": ["titel", "datum"], "vertraulichkeit": "NORMAL",
                    "aufbewahrung": { "jahre": 10, "ab": "GESCHAEFTSJAHR" },
                    "gesetzlichePflicht": false, "selbstAusgestellt": true,
                    "zusatzSchema": { "type": "object", "properties": {}, "additionalProperties": false }
                  }]
                }
                """);

        assertThat(datei.basisVersion()).isEqualTo(4);
        assertThat(datei.inhalt().arten()).singleElement().satisfies(art -> {
            assertThat(art.aktiv()).isTrue();
            assertThat(art.kiVorschlag()).isTrue();
            assertThat(art.kiFelder()).isEmpty();
        });
        assertThat(codec.schreiben(datei.inhalt())).doesNotContain("_hinweis");
    }

    @Test
    void zuordnungenHeissenInDerDateiCode() throws Exception {
        KonfigurationsdateiCodec codec = codec();
        KonfigurationsdateiCodec.Datei datei = codec.lesen("""
                {
                  "format": 1, "basisVersion": 4,
                  "einstellungen": { "geschaeftsjahrEnde": "12-31", "kennungen": { "uid": null, "ibans": [] } },
                  "kiTexte": { "rolle": "", "feldregeln": "", "kiFreigegeben": false },
                  "klassifikationen": [], "regeln": [],
                  "arten": [{
                    "code": "BULLETIN", "name": "Bulletin", "gruppen": ["frei"], "pflichtfelder": ["titel"],
                    "vertraulichkeit": "NORMAL", "aufbewahrung": { "jahre": null }, "gesetzlichePflicht": false,
                    "zusatzSchema": { "type": "object" },
                    "klassifikationen": [{ "code": "fachgebiet", "pflicht": true, "standardWert": "bad" }]
                  }]
                }
                """);

        assertThat(datei.inhalt().arten().getFirst().klassifikationen()).singleElement()
                .satisfies(zuordnung -> assertThat(zuordnung.klassifikation()).isEqualTo("fachgebiet"));
        var zuordnung = new ObjectMapper().readTree(codec.schreiben(datei.inhalt()))
                .path("arten").get(0).path("klassifikationen").get(0);
        assertThat(zuordnung.path("code").asText()).isEqualTo("fachgebiet");
        assertThat(zuordnung.has("klassifikation")).isFalse();
    }

    @Test
    void erweiterteEinstellungenBleibenBeimRundlaufErhalten() {
        KonfigurationsdateiCodec codec = codec();
        KonfigurationsdateiCodec.Datei datei = codec.lesen("""
                {
                  "format": 1, "basisVersion": 4,
                  "einstellungen": {
                    "geschaeftsjahrEnde": "12-31", "kennungen": { "uid": null, "ibans": [] },
                    "branding": { "name": "Archiv", "primaerfarbe": "#eeb111" },
                    "chat": { "aufbewahrungMonate": 6 },
                    "webseitenChat": { "aufbewahrungTage": 30 },
                    "wissen": { "budgetTokens": 10000, "lintBudgetTokens": 10000,
                      "monatsbudgetTokens": 100000, "lintZeitplan": { "wochentag": "SUNDAY", "stunde": 4 } }
                  },
                  "kiTexte": { "rolle": "", "feldregeln": "", "kiFreigegeben": false },
                  "klassifikationen": [], "regeln": [], "arten": []
                }
                """);

        assertThat(codec.lesen(codec.schreiben(datei.inhalt())).inhalt().einstellungen())
                .isEqualTo(datei.inhalt().einstellungen());
    }

    @Test
    void dateinamenRegelnBleibenBeimRundlaufErhalten() {
        KonfigurationsdateiCodec codec = codec();
        KonfigurationsdateiCodec.Datei datei = codec.lesen("""
                {
                  "format": 1, "basisVersion": 4,
                  "einstellungen": { "geschaeftsjahrEnde": "12-31", "kennungen": { "uid": null, "ibans": [] } },
                  "kiTexte": { "rolle": "", "feldregeln": "", "kiFreigegeben": false },
                  "klassifikationen": [], "regeln": [],
                  "arten": [{
                    "code": "RECHNUNG", "name": "Rechnung", "gruppen": ["finanz"],
                    "pflichtfelder": ["titel", "datum"], "vertraulichkeit": "NORMAL",
                    "aufbewahrung": { "jahre": 10, "ab": "GESCHAEFTSJAHR" },
                    "gesetzlichePflicht": false, "selbstAusgestellt": true,
                    "zusatzSchema": { "type": "object", "properties": {}, "additionalProperties": false }
                  }],
                  "dateinamenRegeln": [{
                    "nr": 1, "muster": "^(?<nr>\\\\d{4}-\\\\d{3})_(?<partner>.+)\\\\.pdf$",
                    "art": "RECHNUNG", "felder": { "belegnummer": "nr", "partner": "partner" }
                  }]
                }
                """);

        assertThat(codec.lesen(codec.schreiben(datei.inhalt())).inhalt().dateinamenRegeln())
                .containsExactlyElementsOf(datei.inhalt().dateinamenRegeln());
    }

    @Test
    void qrReferenzMusterBleibtBeimDateiRundlaufErhalten() throws Exception {
        KonfigurationsdateiCodec codec = codec();
        KonfigurationsdateiCodec.Datei datei = codec.lesen("""
                {
                  "format": 1,
                  "einstellungen": { "geschaeftsjahrEnde": "12-31", "kennungen": { "uid": null, "ibans": [] } },
                  "kiTexte": { "rolle": "", "feldregeln": "", "kiFreigegeben": false },
                  "klassifikationen": [], "regeln": [],
                  "arten": [{
                    "code": "RECHNUNG", "name": "Rechnung", "gruppen": ["finanz"],
                    "vertraulichkeit": "NORMAL", "aufbewahrung": { "jahre": null },
                    "gesetzlichePflicht": false, "selbstAusgestellt": true,
                    "qrReferenzMuster": "^0{19}(?<jahr>20\\\\d{2})(?<nr>\\\\d{3})$",
                    "zusatzSchema": { "type": "object" }
                  }]
                }
                """);

        assertThat(codec.lesen(codec.schreiben(datei.inhalt())).inhalt().arten().getFirst().qrReferenzMuster())
                .isEqualTo("^0{19}(?<jahr>20\\d{2})(?<nr>\\d{3})$");
        assertThat(new ObjectMapper().readTree(codec.schreiben(datei.inhalt())).path("arten").get(0)
                .path("qrReferenzMuster").asText()).isEqualTo("^0{19}(?<jahr>20\\d{2})(?<nr>\\d{3})$");
    }

    @Test
    void urinetSeedErkenntGeneratorDateinamen() throws Exception {
        try (var stream = getClass().getClassLoader().getResourceAsStream("seed/urinet/konfiguration.json")) {
            assertThat(stream).isNotNull();
            var konfiguration = codec().lesen(new String(stream.readAllBytes(), StandardCharsets.UTF_8)).inhalt();
            var erkennung = new DateinamenErkennung(() -> konfiguration, Duration.ofMillis(100));

            var rechnung = erkennung.erkennen("UriNet_Rechnung_2026-123_Probe_AG.pdf").orElseThrow();
            assertThat(rechnung.art()).isEqualTo("AUSGANGSRECHNUNG");
            assertThat(rechnung.felder()).containsEntry("belegnummer", "2026-123")
                    .containsEntry("partner", "Probe AG");
            var offerte = erkennung.erkennen("UriNet_Offerte_O-2026-123_Probe_AG.pdf").orElseThrow();
            assertThat(offerte.art()).isEqualTo("OFFERTE");
            assertThat(offerte.felder()).containsEntry("belegnummer", "O-2026-123");
            var lohn = erkennung.erkennen("UriNet_Lohnabrechnung_2026-03_Probe_Person.pdf").orElseThrow();
            assertThat(lohn.art()).isEqualTo("LOHNABRECHNUNG");
            assertThat(lohn.felder()).containsEntry("periode", "2026-03")
                    .containsEntry("person", "Probe Person");
            assertThat(erkennung.erkennen("<generator-praefix>2026-123_Probe.pdf")).isEmpty();
        }
    }

    @Test
    void privaterStartkatalogIstEinGueltigesSeedFragment() throws Exception {
        ObjectMapper json = new ObjectMapper();
        try (var seed = getClass().getClassLoader().getResourceAsStream("seed/vhf-gsk/konfiguration.json");
             var vorlage = getClass().getClassLoader().getResourceAsStream("seed/vorlagen/steuer-privat.json")) {
            assertThat(seed).isNotNull();
            assertThat(vorlage).isNotNull();
            ObjectNode datei = (ObjectNode) json.readTree(seed);
            datei.set("steuer", json.readTree(vorlage).path("steuer"));
            var konfiguration = codec().seedLesen(datei.toString()).inhalt();
            assertThat(konfiguration.pruefen()).isEmpty();
            var steuer = konfiguration.steuer();
            assertThat(steuer.mandantenart()).isEqualTo(SteuerMandantenart.PRIVAT);
            assertThat(steuer.funktionAktiv()).isFalse();
            assertThat(steuer.kategorien()).extracting(k -> k.name()).containsExactly(
                    "Lohnausweis", "Bankauszug Saldo per 31.12.", "Bankzinsertrag", "Wertschriften",
                    "Säule 3a", "Versicherungsprämien", "Krankheitskosten", "Zahnarztkosten",
                    "Berufsauslagen", "Weiterbildung", "Spenden", "Liegenschaft und Unterhalt",
                    "Schuldzinsen", "Kinderbetreuung");
            assertThat(steuer.kategorien()).allSatisfy(k -> {
                assertThat(k.bereich()).isEqualTo(SteuerAnwendungsbereich.PRIVAT);
                assertThat(k.mindestVertraulichkeit()).isNotNull();
            });
            assertThat(steuer.kategorien()).filteredOn(k -> k.code().equals("KRANKHEITSKOSTEN")
                    || k.code().equals("ZAHNARZTKOSTEN")).hasSize(2).allSatisfy(k -> {
                        assertThat(k.besondersSchuetzenswert()).isTrue();
                        assertThat(k.gesperrt()).isTrue();
                        assertThat(k.mindestVertraulichkeit()).isEqualTo(SteuerVertraulichkeit.PERSONAL);
                    });
            assertThat(codec().lesen(codec().schreiben(konfiguration)).inhalt().steuer()).isEqualTo(steuer);
        }
    }

    @Test
    void weistDateienUeberEinMiBAb() {
        KonfigurationsdateiCodec codec = codec();

        assertThatThrownBy(() -> codec.lesen(" ".repeat(JsonKonfigurationsdateiCodec.MAX_BYTES + 1)))
                .isInstanceOf(FachFehler.class)
                .extracting(fehler -> ((FachFehler) fehler).code())
                .isEqualTo(Fehlercode.DATEI_ZU_GROSS);
    }

    @Test
    void archivIstKeineKonfigurationsdatei() throws Exception {
        var bytes = new ByteArrayOutputStream();
        try (var zip = new ZipOutputStream(bytes, StandardCharsets.UTF_8)) {
            zip.putNextEntry(new ZipEntry("konfiguration.json"));
            zip.write("{}".getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
        }

        assertThatThrownBy(() -> codec().lesen(bytes.toString(StandardCharsets.UTF_8)))
                .isInstanceOf(FachFehler.class)
                .extracting(fehler -> ((FachFehler) fehler).code())
                .isEqualTo(Fehlercode.KONFIGURATION_UNGUELTIG);
    }

    @Test
    void vorpruefungErkenntRiskanteWerteAuchBeiAnderenFehlern() {
        KonfigurationsdateiCodec codec = codec();
        var roh = codec.vorpruefen("""
                {"basisVersion": 4, "unbekannt": true,
                 "einstellungen": {"chat": {"aufbewahrungMonate": 0.1}}}
                """);

        assertThat(roh.basisVersion()).isEqualTo(4);
        assertThat(roh.einstellungen().chat().aufbewahrungMonate()).isZero();
        assertThat(codec.vorpruefen("").basisVersion()).isNull();
        assertThat(codec.vorpruefen("{").basisVersion()).isNull();
        assertThat(codec.vorpruefen("{\"basisVersion\":1,\"basisVersion\":2}").basisVersion()).isNull();
    }

    private static KonfigurationsdateiCodec codec() {
        ZusatzSchemaPruefer pruefer = new ZusatzSchemaPruefer() {
            @Override
            public Set<String> schemaPruefen(String schemaJson) {
                return Set.of();
            }

            @Override
            public Map<String, String> feldTypen(String schemaJson) {
                return Map.of();
            }

            @Override
            public Set<String> seedSchemaPruefen(String schemaJson) {
                return Set.of();
            }

            @Override
            public void wertePruefen(String schemaJson, String werteJson) {
            }

            @Override
            public List<Verletzung> konfigurationPruefen(String schemaJson, String dateiJson) {
                return List.of();
            }

            @Override
            public Map<String, Object> werteLesen(String werteJson) {
                return Map.of();
            }

            @Override
            public boolean reservierteFelderGueltig(String schemaJson) {
                return true;
            }

            @Override
            public boolean seedReservierteFelderGueltig(String schemaJson) {
                return true;
            }

            @Override
            public boolean datumsfeldGueltig(String schemaJson, String feld) {
                return true;
            }

            @Override
            public LocalDate datumswert(String werteJson, String feld) {
                throw new UnsupportedOperationException();
            }
        };
        KonfigurationVersionsRepository versionen = new KonfigurationVersionsRepository() {
            @Override
            public void sperren() {
            }

            @Override
            public Optional<KonfigurationsVersion> aktuell() {
                return Optional.empty();
            }

            @Override
            public Optional<KonfigurationsVersion> version(int nummer) {
                return Optional.empty();
            }

            @Override
            public List<KonfigurationsVersion> alle() {
                return List.of();
            }

            @Override
            public List<KonfigurationVersionsRepository.SteuerkategorieHistorie> steuerkategorienHistorisch() {
                return List.of();
            }

            @Override
            public KonfigurationsVersion anlegen(int nummer, String wer, String grund, KonfigurationQuelle quelle,
                                                  ch.urinet.archiv.konfiguration.domain.Konfiguration inhalt) {
                throw new UnsupportedOperationException();
            }

            @Override
            public String kanonisch(String json) {
                return json;
            }
        };
        return new JsonKonfigurationsdateiCodec(new ObjectMapper(), pruefer, versionen);
    }
}
