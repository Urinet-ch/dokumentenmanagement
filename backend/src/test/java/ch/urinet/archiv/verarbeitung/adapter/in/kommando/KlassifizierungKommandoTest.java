package ch.urinet.archiv.verarbeitung.adapter.in.kommando;

import ch.urinet.archiv.ki.KiWireMock;
import ch.urinet.archiv.ki.application.MetadatenExtraktion;
import ch.urinet.archiv.ki.application.VorschlagsdateiPort;
import ch.urinet.archiv.ki.domain.ErfassungPrompt;
import ch.urinet.archiv.ki.domain.QrDaten;
import ch.urinet.archiv.ki.domain.Vorschlagsdatei;
import ch.urinet.archiv.mandant.application.MandantKontext;
import ch.urinet.archiv.mandant.application.MandantProvisionierung;
import ch.urinet.archiv.mandant.application.MandantRegister;
import ch.urinet.archiv.mandant.domain.Mandant;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.verarbeitung.application.LokaleVorschlagAuswertung;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.stubbing.Scenario;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.ConfigProvider;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.lang.management.ManagementFactory;
import java.math.BigDecimal;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import javax.imageio.ImageIO;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.put;
import static com.github.tomakehurst.wiremock.client.WireMock.putRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.delete;
import static com.github.tomakehurst.wiremock.client.WireMock.deleteRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathMatching;
import static org.assertj.core.api.Assertions.assertThat;

@QuarkusTest
class KlassifizierungKommandoTest {

    private static final MandantCode MANDANT = new MandantCode("ki-nachtrag");
    private static final ObjectMapper JSON = new ObjectMapper().findAndRegisterModules();
    private static final String TOKEN = "test-lokale-klassifizierung";
    private static final String PRODUKTIVES_TOKEN =
            "ua_" + "abcdefghijk1" + "_" + String.valueOf((char) 65).repeat(43);
    private static final String MODELL_PFAD = "/v1/chat/completions";
    private static final String DATEN = "/api/v1/klassifizierung";
    private static final byte[] PNG = png();

    @Inject
    MandantProvisionierung provisionierung;
    @Inject
    MandantRegister register;
    @Inject
    MandantKontext kontext;
    @Inject
    MetadatenExtraktion extraktion;
    @Inject
    LokaleVorschlagAuswertung vorschlagAuswertung;
    @Inject
    VorschlagsdateiPort vorschlagsdateiPort;

    @TempDir
    Path tmp;

    private WireMockServer archiv;
    private Path tokenDatei;

    @BeforeEach
    void vorbereiten() throws Exception {
        if (register.aktive().stream().map(Mandant::code).noneMatch(MANDANT::equals)) {
            provisionierung.anlegen(MANDANT.wert(), null, null);
        }
        archiv = new WireMockServer(0);
        archiv.start();
        tokenDatei = Files.createFile(tmp.resolve("token"),
                PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")));
        Files.writeString(tokenDatei, TOKEN);
        KiWireMock.client().resetRequests();
        KiWireMock.client().register(get(urlPathEqualTo("/v1/models")).willReturn(okJson("{\"data\":[]}")));
    }

    @AfterEach
    void aufraeumen() {
        if (archiv != null) {
            archiv.stop();
        }
        KiWireMock.zuruecksetzen();
    }

    @Test
    void holtLokalenVorschlagAbUndSchreibtIhnMitArchivVersionenZurueck() throws Exception {
        UUID sperre = UUID.randomUUID();
        archiv.stubFor(post(urlPathEqualTo(DATEN + "/abholen"))
                .willReturn(okJson(JSON.writeValueAsString(List.of(eingabe(sperre, true, 1))))));
        archiv.stubFor(get(urlPathEqualTo(DATEN + "/" + sperre + "/seiten/1"))
                .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "image/png").withBody(PNG)));
        archiv.stubFor(put(urlPathEqualTo(DATEN + "/" + sperre + "/vorschlag"))
                .willReturn(aResponse().withStatus(202)));
        modellAntwort("KI_PROBE");
        Path arbeit = tmp.resolve("arbeit-erfolg");

        Ausgabe ausgabe = lauf(archivBasis(), arbeit, false);

        assertThat(ausgabe.code()).isZero();
        assertThat(ausgabe.aus()).doesNotContain("synthetischer Belegtext", "KI_PROBE", "datei.pdf");
        archiv.verify(1, postRequestedFor(urlPathEqualTo(DATEN + "/abholen"))
                .withHeader("Authorization", equalTo("Bearer " + TOKEN))
                .withHeader("X-Archiv-Erwarteter-Mandant", equalTo(MANDANT.wert())));
        archiv.verify(1, putRequestedFor(urlPathEqualTo(DATEN + "/" + sperre + "/vorschlag"))
                .withHeader("Authorization", equalTo("Bearer " + TOKEN)));
        JsonNode body = JSON.readTree(archiv.getAllServeEvents().stream()
                .filter(ereignis -> "PUT".equals(ereignis.getRequest().getMethod().getName()))
                .findFirst().orElseThrow().getRequest().getBodyAsString());
        assertThat(body.path("promptVersion").asText()).isEqualTo(ErfassungPrompt.VERSION);
        assertThat(body.path("schemaVersion").asText()).isEqualTo(Vorschlagsdatei.FORMAT);
        assertThat(body.path("konfigurationVersion").asInt()).isEqualTo(7);
        assertThat(body.path("vorschlag").path("format").asText()).isEqualTo(Vorschlagsdatei.FORMAT);
        assertThat(body.path("vorschlag").path("sha256").asText()).isEqualTo("a".repeat(64));
        assertThat(body.path("vorschlag").path("felder").path("art").path("wert").asText()).isEqualTo("KI_PROBE");
        assertThat(KiWireMock.client().find(postRequestedFor(urlPathEqualTo(MODELL_PFAD))))
                .singleElement().satisfies(anfrage -> assertThat(anfrage.getBodyAsString())
                        .contains("\"json_schema\"", "image_url"));
        assertArbeitsverzeichnisPrivatUndLeer(arbeit);
        var lokaleAntwort = ausserhalbDerAnfrage(() -> kontext.mit(MANDANT,
                () -> extraktion.rohvorschlag(new MetadatenExtraktion.Eingabe(
                UUID.randomUUID(), MANDANT, "synthetischer Belegtext datei.pdf", Optional.empty(), Optional.empty(),
                LocalDate.now(ZoneId.of("Europe/Zurich")), Optional.empty()))));
        assertThat(lokaleAntwort.status()).isEqualTo(MetadatenExtraktion.LokaleAntwort.Status.GUELTIG);
        Path dateiAus29_14 = tmp.resolve("datei.pdf" + LokaleVorschlagAuswertung.ENDUNG);
        Files.write(dateiAus29_14, vorschlagAuswertung.vorschlagsdatei("a".repeat(64), lokaleAntwort.modell(),
                lokaleAntwort.roh()));
        var rohAusDatei = vorschlagsdateiPort.lesen(Files.readAllBytes(dateiAus29_14)).rohvorschlag();
        var rohAusRueckschreiben = vorschlagsdateiPort.lesen(JSON.writeValueAsBytes(body.path("vorschlag")))
                .rohvorschlag();
        assertThat(rohAusRueckschreiben).isEqualTo(rohAusDatei);
        assertThat(archiv.findAll(deleteRequestedFor(urlPathEqualTo(DATEN + "/" + sperre)))).isEmpty();
    }

    @Test
    void textwegErreichtDasModellOhneBilddaten() throws Exception {
        UUID sperre = UUID.randomUUID();
        archiv.stubFor(post(urlPathEqualTo(DATEN + "/abholen"))
                .willReturn(okJson(JSON.writeValueAsString(List.of(eingabe(sperre, false, 0))))));
        archiv.stubFor(put(urlPathEqualTo(DATEN + "/" + sperre + "/vorschlag"))
                .willReturn(aResponse().withStatus(202)));
        modellAntwort("KI_PROBE");

        Ausgabe ausgabe = lauf(archivBasis(), tmp.resolve("arbeit-text"), false);

        assertThat(ausgabe.code()).isZero();
        assertThat(KiWireMock.client().find(postRequestedFor(urlPathEqualTo(MODELL_PFAD))))
                .singleElement().satisfies(anfrage -> {
                    assertThat(anfrage.getBodyAsString()).contains("synthetischer Belegtext datei.pdf");
                    assertThat(anfrage.getBodyAsString()).doesNotContain("image_url");
                });
        archiv.verify(1, putRequestedFor(urlPathEqualTo(DATEN + "/" + sperre + "/vorschlag")));
        archiv.verify(0, getRequestedFor(urlPathMatching(DATEN + "/.*/seiten/.*")));
    }

    @Test
    void ungueltigerModellnameWirdNichtZurueckgeschriebenUndSperreWirdFreigegeben() throws Exception {
        UUID sperre = UUID.randomUUID();
        archiv.stubFor(post(urlPathEqualTo(DATEN + "/abholen"))
                .willReturn(okJson(JSON.writeValueAsString(List.of(eingabe(sperre, false, 0))))));
        archiv.stubFor(delete(urlEqualTo(DATEN + "/" + sperre)).willReturn(aResponse().withStatus(204)));
        MetadatenExtraktion metadatenMitUngueltigemModell = new MetadatenExtraktion(
                null, null, null, null, null, null, null, null, null, Duration.ofMinutes(1), BigDecimal.ZERO) {
            @Override
            public LokaleAntwort rohvorschlag(Eingabe eingabe) {
                return new LokaleAntwort(LokaleAntwort.Status.GUELTIG, null, "name?bad");
            }
        };

        Ausgabe ausgabe = lauf(new KlassifizierungKommando.Aufruf(MANDANT, URI.create(archivBasis()),
                        tokenDatei, true, false), modellBasis(), false, tmp.resolve("arbeit-modellname"),
                new ModellPortPruefungAttrappe(), metadatenMitUngueltigemModell);

        assertThat(ausgabe.code()).isEqualTo(1);
        assertThat(ausgabe.fehler()).contains("unzulässigen Modellnamen", "nicht zurückgeschrieben")
                .doesNotContain("name?bad");
        archiv.verify(1, deleteRequestedFor(urlEqualTo(DATEN + "/" + sperre)));
        archiv.verify(0, putRequestedFor(urlPathEqualTo(DATEN + "/" + sperre + "/vorschlag")));
        assertThat(KiWireMock.client().find(postRequestedFor(urlPathEqualTo(MODELL_PFAD)))).isEmpty();
    }

    @Test
    void ohneErgebnisGibtNurDieseSperreFreiUndFaehrtMitDemNaechstenDokumentFort() throws Exception {
        UUID ohneErgebnis = UUID.randomUUID();
        UUID weiter = UUID.randomUUID();
        archiv.stubFor(post(urlPathEqualTo(DATEN + "/abholen"))
                .willReturn(okJson(JSON.writeValueAsString(List.of(
                        eingabe(ohneErgebnis, false, 0), eingabe(weiter, false, 0))))));
        archiv.stubFor(delete(urlPathEqualTo(DATEN + "/" + ohneErgebnis))
                .willReturn(aResponse().withStatus(204)));
        archiv.stubFor(put(urlPathEqualTo(DATEN + "/" + weiter + "/vorschlag"))
                .willReturn(aResponse().withStatus(202)));
        modellAntwort("KI_PROBE");
        String szenario = "Klassifizierung ohne Ergebnis";
        KiWireMock.client().register(post(urlPathEqualTo(MODELL_PFAD)).inScenario(szenario)
                .whenScenarioStateIs(Scenario.STARTED).willSetStateTo("Nachfrage")
                .atPriority(1).willReturn(okJson(modellAntwortJson("kein JSON"))));
        KiWireMock.client().register(post(urlPathEqualTo(MODELL_PFAD)).inScenario(szenario)
                .whenScenarioStateIs("Nachfrage").willSetStateTo("Ohne Ergebnis")
                .atPriority(1).willReturn(okJson(modellAntwortJson("kein JSON"))));

        Ausgabe ausgabe = lauf(archivBasis(), tmp.resolve("arbeit-ohne-ergebnis"), false);

        assertThat(ausgabe.code()).isZero();
        archiv.verify(1, deleteRequestedFor(urlEqualTo(DATEN + "/" + ohneErgebnis + "?ohneErgebnis=true")));
        archiv.verify(1, putRequestedFor(urlPathEqualTo(DATEN + "/" + weiter + "/vorschlag")));
        assertThat(KiWireMock.client().find(postRequestedFor(urlPathEqualTo(MODELL_PFAD)))).hasSize(3);
    }

    @Test
    void abgelaufeneSperreGibtAlleUebrigenSperrenFrei() throws Exception {
        UUID abgelaufen = UUID.randomUUID();
        UUID weiter = UUID.randomUUID();
        archiv.stubFor(post(urlPathEqualTo(DATEN + "/abholen"))
                .willReturn(okJson(JSON.writeValueAsString(List.of(
                        eingabe(abgelaufen, false, 0, "2020-01-01T00:00:00Z"),
                        eingabe(weiter, false, 0))))));
        Ausgabe ausgabe = lauf(archivBasis(), tmp.resolve("arbeit-frist-je-dokument"), false);

        assertThat(ausgabe.code()).isZero();
        archiv.verify(1, deleteRequestedFor(urlEqualTo(DATEN + "/" + abgelaufen)));
        archiv.verify(1, deleteRequestedFor(urlEqualTo(DATEN + "/" + weiter)));
        assertThat(KiWireMock.client().find(postRequestedFor(urlPathEqualTo(MODELL_PFAD)))).isEmpty();
    }

    @Test
    void zuKurzeRestfristGibtUebrigeSperrenFreiOhneSieZuVerarbeiten() throws Exception {
        UUID verarbeitet = UUID.randomUUID();
        UUID zuWenigZeit = UUID.randomUUID();
        UUID uebrig = UUID.randomUUID();
        archiv.stubFor(post(urlPathEqualTo(DATEN + "/abholen"))
                .willReturn(okJson(JSON.writeValueAsString(List.of(
                        eingabe(verarbeitet, false, 0),
                        eingabe(zuWenigZeit, false, 0, Instant.now().plus(Duration.ofMinutes(3)).toString()),
                        eingabe(uebrig, false, 0))))));
        archiv.stubFor(delete(urlEqualTo(DATEN + "/" + zuWenigZeit)).willReturn(aResponse().withStatus(204)));
        archiv.stubFor(delete(urlEqualTo(DATEN + "/" + uebrig)).willReturn(aResponse().withStatus(204)));
        archiv.stubFor(put(urlPathEqualTo(DATEN + "/" + verarbeitet + "/vorschlag"))
                .willReturn(aResponse().withStatus(202)));
        modellAntwort("KI_PROBE");

        Ausgabe ausgabe = lauf(archivBasis(), tmp.resolve("arbeit-zu-kurze-restfrist"), false);

        assertThat(ausgabe.code()).isZero();
        archiv.verify(1, deleteRequestedFor(urlEqualTo(DATEN + "/" + zuWenigZeit)));
        archiv.verify(1, deleteRequestedFor(urlEqualTo(DATEN + "/" + uebrig)));
        archiv.verify(1, putRequestedFor(urlPathEqualTo(DATEN + "/" + verarbeitet + "/vorschlag")));
        assertThat(KiWireMock.client().find(postRequestedFor(urlPathEqualTo(MODELL_PFAD)))).hasSize(1);
    }

    @Test
    void ungueltigeSperreEinesDokumentsBeendetDieAbholungNicht() throws Exception {
        UUID abgelaufen = UUID.randomUUID();
        UUID weiter = UUID.randomUUID();
        archiv.stubFor(post(urlPathEqualTo(DATEN + "/abholen"))
                .willReturn(okJson(JSON.writeValueAsString(List.of(
                        eingabe(abgelaufen, false, 0), eingabe(weiter, false, 0))))));
        archiv.stubFor(put(urlPathEqualTo(DATEN + "/" + abgelaufen + "/vorschlag"))
                .willReturn(problem(409, "SPERRE_UNGUELTIG")));
        archiv.stubFor(put(urlPathEqualTo(DATEN + "/" + weiter + "/vorschlag"))
                .willReturn(aResponse().withStatus(202)));
        modellAntwort("KI_PROBE");

        Ausgabe ausgabe = lauf(archivBasis(), tmp.resolve("arbeit-sperre-ungueltig"), false);

        assertThat(ausgabe.code()).isZero();
        archiv.verify(1, putRequestedFor(urlPathEqualTo(DATEN + "/" + abgelaufen + "/vorschlag")));
        archiv.verify(1, putRequestedFor(urlPathEqualTo(DATEN + "/" + weiter + "/vorschlag")));
        archiv.verify(0, deleteRequestedFor(urlPathEqualTo(DATEN + "/" + abgelaufen)));
    }

    @Test
    void zeitueberschreitungEinesDokumentsBlockiertDieWeiterenNicht() throws Exception {
        UUID zeitueberschritten = UUID.randomUUID();
        UUID weiter = UUID.randomUUID();
        archiv.stubFor(post(urlPathEqualTo(DATEN + "/abholen"))
                .willReturn(okJson(JSON.writeValueAsString(List.of(
                        eingabe(zeitueberschritten, false, 0), eingabe(weiter, false, 0))))));
        archiv.stubFor(delete(urlPathEqualTo(DATEN + "/" + zeitueberschritten))
                .willReturn(problem(404, "NICHT_GEFUNDEN")));
        archiv.stubFor(put(urlPathEqualTo(DATEN + "/" + weiter + "/vorschlag"))
                .willReturn(aResponse().withStatus(202)));
        String antwort = modellAntwort("KI_PROBE");
        String szenario = "Modell ohne Antwort";
        KiWireMock.client().register(post(urlPathEqualTo(MODELL_PFAD)).inScenario(szenario)
                .whenScenarioStateIs(Scenario.STARTED).willSetStateTo("Antwortet")
                .atPriority(1).willReturn(aResponse().withStatus(503)));
        KiWireMock.client().register(post(urlPathEqualTo(MODELL_PFAD)).inScenario(szenario)
                .whenScenarioStateIs("Antwortet").atPriority(1).willReturn(okJson(antwort)));

        Ausgabe ausgabe = lauf(archivBasis(), tmp.resolve("arbeit-zeitueberschreitung"), false);

        assertThat(ausgabe.code()).isEqualTo(1);
        archiv.verify(1, deleteRequestedFor(urlEqualTo(DATEN + "/" + zeitueberschritten)));
        archiv.verify(1, putRequestedFor(urlPathEqualTo(DATEN + "/" + weiter + "/vorschlag")));
        assertThat(KiWireMock.client().find(postRequestedFor(urlPathEqualTo(MODELL_PFAD)))).hasSize(2);
    }

    @Test
    void fehlerAufSpaetererSeiteGibtSperreFreiUndVerhindertAndereDokumenteNicht() throws Exception {
        UUID erstesDokument = UUID.randomUUID();
        UUID zweitesDokument = UUID.randomUUID();
        archiv.stubFor(post(urlPathEqualTo(DATEN + "/abholen"))
                .willReturn(okJson(JSON.writeValueAsString(List.of(
                        eingabe(erstesDokument, false, 0), eingabe(zweitesDokument, true, 2))))));
        archiv.stubFor(get(urlPathEqualTo(DATEN + "/" + zweitesDokument + "/seiten/1"))
                .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "image/png").withBody(PNG)));
        archiv.stubFor(get(urlPathEqualTo(DATEN + "/" + zweitesDokument + "/seiten/2"))
                .willReturn(problem(503, "ARCHIV_NICHT_ERREICHBAR")));
        archiv.stubFor(delete(urlPathEqualTo(DATEN + "/" + zweitesDokument))
                .willReturn(aResponse().withStatus(204)));
        archiv.stubFor(put(urlPathEqualTo(DATEN + "/" + erstesDokument + "/vorschlag"))
                .willReturn(aResponse().withStatus(202)));
        modellAntwort("KI_PROBE");

        Ausgabe ausgabe = lauf(archivBasis(), tmp.resolve("arbeit-seitenfehler"), false);

        assertThat(ausgabe.code()).isEqualTo(1);
        archiv.verify(1, getRequestedFor(urlPathEqualTo(DATEN + "/" + zweitesDokument + "/seiten/1")));
        archiv.verify(1, getRequestedFor(urlPathEqualTo(DATEN + "/" + zweitesDokument + "/seiten/2")));
        archiv.verify(1, putRequestedFor(urlPathEqualTo(DATEN + "/" + erstesDokument + "/vorschlag")));
        archiv.verify(0, putRequestedFor(urlPathEqualTo(DATEN + "/" + zweitesDokument + "/vorschlag")));
        archiv.verify(1, deleteRequestedFor(urlEqualTo(DATEN + "/" + zweitesDokument)));
        assertThat(KiWireMock.client().find(postRequestedFor(urlPathEqualTo(MODELL_PFAD)))).hasSize(1);
        assertArbeitsverzeichnisPrivatUndLeer(tmp.resolve("arbeit-seitenfehler"));
    }

    @Test
    void seitenLadenBegrenztAbrufeUndHaengtBeiLangenDokumentenDieLetzteSeiteAn() throws Exception {
        UUID sperre = UUID.randomUUID();
        ObjectNode dto = eingabe(sperre, true, 5);
        dto.put("letzteSeiteAnhaengen", true);
        archiv.stubFor(post(urlPathEqualTo(DATEN + "/abholen"))
                .willReturn(okJson(JSON.writeValueAsString(List.of(dto)))));
        for (int nummer = 1; nummer <= 3; nummer++) {
            archiv.stubFor(get(urlPathEqualTo(DATEN + "/" + sperre + "/seiten/" + nummer))
                    .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "image/png").withBody(PNG)));
        }
        archiv.stubFor(get(urlPathEqualTo(DATEN + "/" + sperre + "/seiten/letzte"))
                .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "image/png").withBody(PNG)));
        archiv.stubFor(put(urlPathEqualTo(DATEN + "/" + sperre + "/vorschlag"))
                .willReturn(aResponse().withStatus(202)));
        modellAntwort("KI_PROBE");

        var aufruf = new KlassifizierungKommando.Aufruf(MANDANT,
                KlassifizierungKommando.archivAdresse(archivBasis()), tokenDatei, true, false);
        Ausgabe ausgabe = lauf(aufruf, modellBasis(), false, tmp.resolve("arbeit-seitenlimit"),
                new ModellPortPruefungAttrappe(), extraktion, 3);

        assertThat(ausgabe.code()).isZero();
        for (int nummer = 1; nummer <= 3; nummer++) {
            archiv.verify(1, getRequestedFor(urlPathEqualTo(DATEN + "/" + sperre + "/seiten/" + nummer)));
        }
        archiv.verify(1, getRequestedFor(urlPathEqualTo(DATEN + "/" + sperre + "/seiten/letzte")));
        archiv.verify(0, getRequestedFor(urlPathMatching(DATEN + "/" + sperre + "/seiten/[45]")));
    }

    @Test
    void mandantenabweichungBrichtVorModellaufrufAb() {
        archiv.stubFor(post(urlPathEqualTo(DATEN + "/abholen"))
                .willReturn(problem(403, "NICHT_ERLAUBT")));

        Ausgabe ausgabe = lauf(archivBasis(), tmp.resolve("arbeit-mandant-abweichung"), false);

        assertThat(ausgabe.code()).isEqualTo(1);
        assertThat(ausgabe.fehler()).contains("Archivzugriff abgelehnt")
                .doesNotContain("synthetischer Belegtext", "datei.pdf");
        archiv.verify(1, postRequestedFor(urlPathEqualTo(DATEN + "/abholen"))
                .withHeader("X-Archiv-Erwarteter-Mandant", equalTo(MANDANT.wert())));
        assertThat(KiWireMock.client().find(postRequestedFor(urlPathEqualTo(MODELL_PFAD)))).isEmpty();
    }

    @Test
    void gueltigeQrDatenWerdenAnDasModellUebergeben() throws Exception {
        UUID sperre = UUID.randomUUID();
        ObjectNode dto = eingabe(sperre, false, 0);
        dto.set("qrDaten", qrDaten(true, "CH9300762011623852957"));
        archiv.stubFor(post(urlPathEqualTo(DATEN + "/abholen"))
                .willReturn(okJson(JSON.writeValueAsString(List.of(dto)))));
        archiv.stubFor(put(urlPathEqualTo(DATEN + "/" + sperre + "/vorschlag"))
                .willReturn(aResponse().withStatus(202)));
        modellAntwort("KI_PROBE");

        Ausgabe ausgabe = lauf(archivBasis(), tmp.resolve("arbeit-qr-gueltig"), false);

        assertThat(ausgabe.code()).isZero();
        assertThat(KiWireMock.client().find(postRequestedFor(urlPathEqualTo(MODELL_PFAD))))
                .singleElement().satisfies(anfrage ->
                        assertThat(anfrage.getBodyAsString()).contains(ErfassungPrompt.qr(Optional.of(new QrDaten(
                                "CH9300762011623852957", new BigDecimal("12.5"), "CHF", "NON",
                                "synthetische-referenz", "Testfirma AG")))));
    }

    @Test
    void ungueltigeQrDatenWerdenNichtAnDasModellUebergeben() throws Exception {
        UUID sperre = UUID.randomUUID();
        ObjectNode dto = eingabe(sperre, false, 0);
        dto.set("qrDaten", qrDaten(false, "CH9300762011623852957"));
        archiv.stubFor(post(urlPathEqualTo(DATEN + "/abholen"))
                .willReturn(okJson(JSON.writeValueAsString(List.of(dto)))));
        archiv.stubFor(put(urlPathEqualTo(DATEN + "/" + sperre + "/vorschlag"))
                .willReturn(aResponse().withStatus(202)));
        modellAntwort("KI_PROBE");

        Ausgabe ausgabe = lauf(archivBasis(), tmp.resolve("arbeit-qr-ungueltig"), false);

        assertThat(ausgabe.code()).isZero();
        assertThat(KiWireMock.client().find(postRequestedFor(urlPathEqualTo(MODELL_PFAD))))
                .singleElement().satisfies(anfrage ->
                        assertThat(anfrage.getBodyAsString()).doesNotContain("CH9300762011623852957"));
    }

    @Test
    void gibtSperrenNachDokumentkonfliktUndVersionskonfliktFrei() throws Exception {
        UUID geaendert = UUID.randomUUID();
        archiv.stubFor(post(urlPathEqualTo(DATEN + "/abholen"))
                .willReturn(okJson(JSON.writeValueAsString(List.of(eingabe(geaendert, false, 0))))));
        archiv.stubFor(put(urlPathEqualTo(DATEN + "/" + geaendert + "/vorschlag"))
                .willReturn(problem(409, "DOKUMENT_GEAENDERT")));
        archiv.stubFor(delete(urlEqualTo(DATEN + "/" + geaendert)).willReturn(aResponse().withStatus(204)));
        modellAntwort("KI_PROBE");

        Ausgabe erster = lauf(archivBasis(), tmp.resolve("arbeit-1"), false);

        assertThat(erster.code()).isZero();
        archiv.verify(1, deleteRequestedFor(urlEqualTo(DATEN + "/" + geaendert)));

        UUID version = UUID.randomUUID();
        archiv.resetAll();
        archiv.stubFor(post(urlPathEqualTo(DATEN + "/abholen"))
                .willReturn(okJson(JSON.writeValueAsString(List.of(eingabe(version, true, 1))))));
        archiv.stubFor(get(urlPathEqualTo(DATEN + "/" + version + "/seiten/1"))
                .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "image/png").withBody(PNG)));
        archiv.stubFor(put(urlPathEqualTo(DATEN + "/" + version + "/vorschlag"))
                .willReturn(problem(409, "VERSION_ABWEICHEND")));
        archiv.stubFor(delete(urlEqualTo(DATEN + "/" + version)).willReturn(aResponse().withStatus(204)));
        Path arbeit = tmp.resolve("arbeit-abbruch");
        modellAntwort("KI_PROBE");

        Ausgabe zweiter = lauf(archivBasis(), arbeit, false);

        assertThat(zweiter.code()).isEqualTo(1);
        assertThat(zweiter.fehler()).contains("VERSION_ABWEICHEND");
        archiv.verify(1, deleteRequestedFor(urlEqualTo(DATEN + "/" + version)));
        assertArbeitsverzeichnisPrivatUndLeer(arbeit);
    }

    @Test
    void gibtSperrenBeiNichtErreichbaremLokalenModellFreiUndEntferntSeitenbilder() throws Exception {
        UUID sperre = UUID.randomUUID();
        archiv.stubFor(post(urlPathEqualTo(DATEN + "/abholen"))
                .willReturn(okJson(JSON.writeValueAsString(List.of(eingabe(sperre, true, 1))))));
        archiv.stubFor(get(urlPathEqualTo(DATEN + "/" + sperre + "/seiten/1"))
                .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "image/png").withBody(PNG)));
        archiv.stubFor(delete(urlEqualTo(DATEN + "/" + sperre)).willReturn(aResponse().withStatus(204)));
        KiWireMock.client().register(post(urlPathEqualTo(MODELL_PFAD))
                .willReturn(aResponse().withStatus(503)));
        Path arbeit = tmp.resolve("arbeit");

        Ausgabe ausgabe = lauf(archivBasis(), arbeit, false);

        assertThat(ausgabe.code()).isEqualTo(1);
        assertThat(ausgabe.fehler()).contains("Lokales Modell ohne Antwort")
                .doesNotContain("synthetischer Belegtext", "datei.pdf", "KI_PROBE");
        archiv.verify(1, getRequestedFor(urlPathEqualTo(DATEN + "/" + sperre + "/seiten/1")));
        archiv.verify(1, deleteRequestedFor(urlEqualTo(DATEN + "/" + sperre)));
        assertArbeitsverzeichnisPrivatUndLeer(arbeit);
    }

    @Test
    void trockenlaufRuftKeinModellAufUndGibtJedeSperreFrei() throws Exception {
        UUID sperre = UUID.randomUUID();
        archiv.stubFor(post(urlPathEqualTo(DATEN + "/abholen"))
                .willReturn(okJson(JSON.writeValueAsString(List.of(eingabe(sperre, false, 0))))));
        archiv.stubFor(delete(urlEqualTo(DATEN + "/" + sperre)).willReturn(aResponse().withStatus(204)));

        Ausgabe ausgabe = lauf(archivBasis(), tmp.resolve("arbeit-trocken"), true);

        assertThat(ausgabe.code()).isZero();
        assertThat(ausgabe.aus()).contains("Trockenlauf").doesNotContain("synthetischer Belegtext");
        archiv.verify(1, deleteRequestedFor(urlEqualTo(DATEN + "/" + sperre)));
        assertThat(KiWireMock.client().find(postRequestedFor(urlPathEqualTo(MODELL_PFAD)))).isEmpty();
        assertThat(KiWireMock.client().find(getRequestedFor(urlPathEqualTo("/v1/models")))).isEmpty();
        assertThat(archiv.getAllServeEvents()).noneMatch(ereignis ->
                "PUT".equals(ereignis.getRequest().getMethod().getName()));
    }

    @Test
    void fehlendePortpruefungVerhindertJedenAufruf() {
        var pruefung = new ModellPortPruefungAttrappe(false);
        Ausgabe ausgabe = lauf(new KlassifizierungKommando.Aufruf(MANDANT, URI.create(archivBasis()),
                        tokenDatei, true, false), modellBasis(), false, tmp.resolve("arbeit-port-abgelehnt"), pruefung);

        assertThat(ausgabe.code()).isEqualTo(1);
        assertThat(ausgabe.fehler()).contains("Modellport gehört nicht")
                .doesNotContain("synthetischer Belegtext", "datei.pdf");
        assertThat(pruefung.pruefungen()).isEqualTo(1);
        assertThat(archiv.getAllServeEvents()).isEmpty();
        assertThat(KiWireMock.client().find(getRequestedFor(urlPathEqualTo("/v1/models")))).isEmpty();
        assertThat(KiWireMock.client().find(postRequestedFor(urlPathEqualTo(MODELL_PFAD)))).isEmpty();
    }

    @Test
    void modellportWirdVorJederEingabeErneutGeprueft() throws Exception {
        UUID erste = UUID.randomUUID();
        UUID zweite = UUID.randomUUID();
        archiv.stubFor(post(urlPathEqualTo(DATEN + "/abholen"))
                .willReturn(okJson(JSON.writeValueAsString(List.of(
                        eingabe(erste, false, 0), eingabe(zweite, false, 0))))));
        archiv.stubFor(put(urlPathEqualTo(DATEN + "/" + erste + "/vorschlag"))
                .willReturn(aResponse().withStatus(202)));
        archiv.stubFor(delete(urlEqualTo(DATEN + "/" + zweite)).willReturn(aResponse().withStatus(204)));
        modellAntwort("KI_PROBE");
        var pruefung = new ModellPortPruefungAttrappe(true, true, false);

        Ausgabe ausgabe = lauf(new KlassifizierungKommando.Aufruf(MANDANT, URI.create(archivBasis()),
                        tokenDatei, true, false), modellBasis(), false, tmp.resolve("arbeit-je-dokument"), pruefung);

        assertThat(ausgabe.code()).isEqualTo(1);
        assertThat(ausgabe.fehler()).contains("die aktuelle Abfrage wird abgebrochen",
                "alle Sperren freigegeben").doesNotContain("Dokument wird übersprungen");
        assertThat(pruefung.pruefungen()).isEqualTo(3);
        archiv.verify(1, putRequestedFor(urlPathEqualTo(DATEN + "/" + erste + "/vorschlag")));
        archiv.verify(1, deleteRequestedFor(urlEqualTo(DATEN + "/" + zweite)));
        assertThat(KiWireMock.client().find(postRequestedFor(urlPathEqualTo(MODELL_PFAD)))).hasSize(1);
    }

    @Test
    void archivNichtErreichbarErzeugtKeineInhaltsreicheAusgabe() {
        String basis = archivBasis();
        archiv.stop();

        Ausgabe ausgabe = lauf(basis, tmp.resolve("arbeit-nicht-erreichbar"), false);

        assertThat(ausgabe.code()).isEqualTo(1);
        assertThat(ausgabe.fehler()).contains("Archiv nicht erreichbar oder Antwort ungültig")
                .doesNotContain(TOKEN, "synthetischer Belegtext", "datei.pdf");
        assertThat(KiWireMock.client().find(postRequestedFor(urlPathEqualTo(MODELL_PFAD)))).isEmpty();
    }

    @Test
    void lehntNichtLokaleModelladressenUndUnsichereArchivAdressenAb() {
        assertThat(KlassifizierungKommando.modellAdresseLokal("http://127.0.0.1:1234/v1")).isTrue();
        assertThat(KlassifizierungKommando.modellAdresseLokal("http://127.0.0.1:1234")).isFalse();
        assertThat(KlassifizierungKommando.modellAdresseLokal("http://127.0.0.1:1234/")).isFalse();
        assertThat(KlassifizierungKommando.modellAdresseLokal("http://127.0.0.1:1234/andere")).isFalse();
        assertThat(KlassifizierungKommando.modellAdresseLokal("http://127.0.0.1:1234/v1/x")).isFalse();
        assertThat(KlassifizierungKommando.modellAdresseLokal("http://127.0.0.1:1234/v%31")).isFalse();
        assertThat(KlassifizierungKommando.modellAdresseLokal("http://localhost:1234/v1")).isFalse();
        assertThat(KlassifizierungKommando.modellAdresseLokal("http://modell.example:1234/v1")).isFalse();
        assertThat(KlassifizierungKommando.modellAdresseLokal("http://localhost.evil:1234")).isFalse();
        assertThat(KlassifizierungKommando.modellAdresseLokal("http://127.0.0.1@evil.example")).isFalse();
        assertThat(KlassifizierungKommando.modellAdresseLokal("http://[::1]:1234")).isFalse();
        assertThat(KlassifizierungKommando.modellAdresseLokal("http://127.0.0.1/v1")).isFalse();
        assertThat(KlassifizierungKommando.modellAdresseLokal("https://localhost")).isFalse();
        assertThat(KlassifizierungKommando.modellAdresseLokal("https://modell.example/v1")).isFalse();
        assertThat(KlassifizierungKommando.archivAdresse("https://archiv.example")).isNotNull();
        assertThat(KlassifizierungKommando.archivAdresse("http://127.0.0.1:1234")).isNotNull();
        assertThat(KlassifizierungKommando.archivAdresse("http://localhost:1234")).isNotNull();
        assertThat(KlassifizierungKommando.archivAdresse("http://remote.example")).isNull();
        assertThat(KlassifizierungKommando.archivAdresse("https://user@archiv.example")).isNull();
        assertThat(KlassifizierungKommando.archivAdresse("https://user:pass@archiv.example")).isNull();
        assertThat(KlassifizierungKommando.archivAdresse("ftp://archiv.example")).isNull();
        assertThat(KlassifizierungKommando.archivAdresse("https:///ohne-host")).isNull();
        assertThat(KlassifizierungKommando.lesen(List.of("lokal", MANDANT.wert(), "--archiv",
                "https://archiv.example", "--einmal"))).isPresent();
        assertThat(KlassifizierungKommando.lesen(List.of("lokal", MANDANT.wert(), "--archiv",
                "http://127.0.0.1:1234", "--einmal"))).isPresent();
        assertThat(KlassifizierungKommando.lesen(List.of("lokal", MANDANT.wert(), "--archiv",
                "http://remote.example", "--einmal"))).isEmpty();
        assertThat(KlassifizierungKommando.lesen(List.of("lokal", MANDANT.wert(), "--archiv",
                "https://user:pass@archiv.example", "--einmal"))).isEmpty();
        assertThat(KlassifizierungKommando.lesen(List.of("lokal", MANDANT.wert(), "--archiv",
                "https://archiv.example", "--token", TOKEN))).isEmpty();
    }

    @Test
    void profilWerkzeugNurImGepacktenJARZulaessig() {
        assertThat(KlassifizierungKommando.profilErlaubt(List.of("werkzeug"), io.quarkus.runtime.LaunchMode.NORMAL))
                .isTrue();
        assertThat(KlassifizierungKommando.profilErlaubt(List.of("werkzeug"), io.quarkus.runtime.LaunchMode.TEST))
                .isFalse();
        assertThat(KlassifizierungKommando.profilErlaubt(List.of("werkzeug", "prod"),
                io.quarkus.runtime.LaunchMode.NORMAL)).isFalse();
        assertThat(KlassifizierungKommando.profilErlaubt(List.of("lokal"), io.quarkus.runtime.LaunchMode.NORMAL))
                .isFalse();
        assertThat(KlassifizierungKommando.profilErlaubt(List.of("lokal"), io.quarkus.runtime.LaunchMode.TEST))
                .isTrue();
        assertThat(KlassifizierungKommando.profilErlaubt(List.of("dev"), io.quarkus.runtime.LaunchMode.TEST))
                .isFalse();
        assertThat(KlassifizierungKommando.profilErlaubt(List.of("test"), io.quarkus.runtime.LaunchMode.TEST))
                .isTrue();
        assertThat(KlassifizierungKommando.profilErlaubt(List.of("test"), io.quarkus.runtime.LaunchMode.DEVELOPMENT))
                .isFalse();
    }

    @Test
    void startoptionenLesenDieArgumenteDesLaufendenProzesses() {
        List<String> echteArgumente = ManagementFactory.getRuntimeMXBean().getInputArguments();

        assertThat(echteArgumente).isNotEmpty();
        assertThat(KlassifizierungKommando.laufendeJvmArgumente()).containsExactlyElementsOf(echteArgumente);
        assertThat(KlassifizierungKommando.fremdeJVMSteuerungAktiv())
                .isEqualTo(KlassifizierungKommando.fremdeJVMSteuerungAktiv(echteArgumente));
    }

    @Test
    void ausfuehrenPrueftDieEchtenJVMArgumenteDesProzesses() throws Exception {
        String classpath = System.getProperty("surefire.test.class.path", System.getProperty("java.class.path"));
        Process probe = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-agentlib:jdwp=transport=dt_socket,server=y,suspend=n,address=127.0.0.1:0",
                "-cp", classpath, KlassifizierungKommandoArgumenteProbe.class.getName())
                .redirectErrorStream(true).start();

        if (!probe.waitFor(10, TimeUnit.SECONDS)) {
            probe.destroyForcibly();
            throw new AssertionError("JVM-Argumente-Probe hat nicht beendet.");
        }
        String ausgabe = new String(probe.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertThat(probe.exitValue()).isZero();
        assertThat(ausgabe).contains("Lokale Klassifizierung ist mit externen JVM-Steueroptionen gesperrt.",
                "Exit: 1");
    }

    @Test
    void produktivesTokenUndExterneArchivadresseSindImDevOderTestModusGesperrt() {
        var local = new KlassifizierungKommando.Aufruf(MANDANT, URI.create("http://localhost:8080"),
                tokenDatei, true, false);
        var remote = new KlassifizierungKommando.Aufruf(MANDANT, URI.create("https://archiv.example.invalid"),
                tokenDatei, true, false);

        assertThat(KlassifizierungKommando.startErlaubt(local, TOKEN, List.of("lokal"),
                io.quarkus.runtime.LaunchMode.TEST)).isTrue();
        assertThat(KlassifizierungKommando.startErlaubt(local, TOKEN, List.of("test"),
                io.quarkus.runtime.LaunchMode.TEST)).isTrue();
        assertThat(KlassifizierungKommando.startErlaubt(local, PRODUKTIVES_TOKEN, List.of("test"),
                io.quarkus.runtime.LaunchMode.TEST)).isFalse();
        assertThat(KlassifizierungKommando.startErlaubt(local, PRODUKTIVES_TOKEN, List.of("lokal"),
                io.quarkus.runtime.LaunchMode.DEVELOPMENT)).isFalse();
        assertThat(KlassifizierungKommando.startErlaubt(remote, TOKEN, List.of("lokal"),
                io.quarkus.runtime.LaunchMode.TEST)).isFalse();
        assertThat(KlassifizierungKommando.startErlaubt(local, TOKEN, List.of("werkzeug"),
                io.quarkus.runtime.LaunchMode.NORMAL)).isFalse();
        assertThat(KlassifizierungKommando.startErlaubt(local, PRODUKTIVES_TOKEN, List.of("werkzeug"),
                io.quarkus.runtime.LaunchMode.NORMAL)).isTrue();
    }

    @Test
    void devModusMitProduktivemTokenLehntVorJederAbholungAb() throws Exception {
        Files.writeString(tokenDatei, PRODUKTIVES_TOKEN);
        archiv.stubFor(post(urlPathEqualTo(DATEN + "/abholen")).willReturn(okJson("[]")));
        var aufruf = new KlassifizierungKommando.Aufruf(MANDANT, URI.create(archivBasis()), tokenDatei, true, false);

        Ausgabe ausgabe = lauf(aufruf, modellBasis(), false, tmp.resolve("arbeit-produktiv-token"));

        assertThat(ausgabe.code()).isEqualTo(1);
        assertThat(ausgabe.fehler()).contains("Testkennung erlaubt").doesNotContain(PRODUKTIVES_TOKEN);
        assertThat(archiv.getAllServeEvents()).isEmpty();
        assertThat(KiWireMock.client().find(getRequestedFor(urlPathEqualTo("/v1/models")))).isEmpty();
    }

    @Test
    void fremdeModelladresseBrichtVorTokenzugriffUndAbholungAb() {
        var aufruf = new KlassifizierungKommando.Aufruf(MANDANT, URI.create(archivBasis()),
                tmp.resolve("fehlendes-token"), true, false);

        Ausgabe ausgabe = lauf(aufruf, "http://localhost.evil:1234/v1", false, tmp.resolve("arbeit-fremde-adresse"));

        assertThat(ausgabe.code()).isEqualTo(1);
        assertThat(ausgabe.fehler()).contains("Modelladresse muss")
                .doesNotContain("Token weder im Schlüsselbund");
        assertThat(archiv.getAllServeEvents()).isEmpty();
        assertThat(KiWireMock.client().find(getRequestedFor(urlPathEqualTo("/v1/models")))).isEmpty();
        assertThat(KiWireMock.client().find(postRequestedFor(urlPathEqualTo(MODELL_PFAD)))).isEmpty();
    }

    @Test
    void debuggerAgentVerhindertStartVorTokenzugriff() {
        var aufruf = new KlassifizierungKommando.Aufruf(MANDANT, URI.create(archivBasis()),
                tmp.resolve("fehlendes-token"), true, false);
        ByteArrayOutputStream err = new ByteArrayOutputStream();
        KlassifizierungKommando kommando = new KlassifizierungKommando(extraktion, vorschlagAuswertung, kontext,
                modellBasis(), Duration.ofSeconds(60), Duration.ofSeconds(45), 20, false, Duration.ofMinutes(2),
                tmp.resolve("arbeit-debugger"), JSON,
                new ModellPortPruefungAttrappe());

        int code = ausserhalbDerAnfrage(() -> kommando.ausfuehren(aufruf, List.of("lokal"),
                List.of("-agentlib:jdwp=transport=dt_socket,server=y"), System.out,
                new PrintStream(err, true, StandardCharsets.UTF_8)));

        assertThat(code).isEqualTo(1);
        assertThat(err.toString(StandardCharsets.UTF_8)).contains("JVM-Steueroptionen")
                .doesNotContain("Token weder im Schlüsselbund");
        assertThat(KlassifizierungKommando.fremdeJVMSteuerungAktiv(List.of("-Xrunjdwp:transport=dt_socket"))).isTrue();
        assertThat(KlassifizierungKommando.fremdeJVMSteuerungAktiv(
                List.of("-agentpath:/System/Library/libjdwp.dylib=transport=dt_socket"))).isTrue();
        assertThat(KlassifizierungKommando.fremdeJVMSteuerungAktiv(List.of("-javaagent:/tmp/agent.jar"))).isTrue();
        assertThat(KlassifizierungKommando.fremdeJVMSteuerungAktiv(List.of("-XX:OnError=echo test"))).isTrue();
        assertThat(KlassifizierungKommando.fremdeJVMSteuerungAktiv(
                List.of("-XX:OnOutOfMemoryError=echo test"))).isTrue();
        assertThat(KlassifizierungKommando.fremdeJVMSteuerungAktiv(
                List.of("-XX:+StartAttachListener"))).isTrue();
        assertThat(KlassifizierungKommando.fremdeJVMSteuerungAktiv(
                List.of("-XX:+EnableDynamicAgentLoading"))).isTrue();
        assertThat(KlassifizierungKommando.fremdeJVMSteuerungAktiv(
                List.of("-Dcom.sun.management.jmxremote.port=7777"))).isTrue();
        assertThat(KlassifizierungKommando.fremdeJVMSteuerungAktiv(
                List.of("-Djava.system.class.loader=Loader"))).isTrue();
        assertThat(KlassifizierungKommando.fremdeJVMSteuerungAktiv(List.of("-Xbootclasspath/a:classes")))
                .isTrue();
        assertThat(KlassifizierungKommando.fremdeJVMSteuerungAktiv(
                List.of("--patch-module=java.base=lib.jar"))).isTrue();
        assertThat(KlassifizierungKommando.fremdeJVMSteuerungAktiv(
                List.of("--upgrade-module-path", "modules"))).isTrue();
        assertThat(KlassifizierungKommando.fremdeJVMSteuerungAktiv(List.of("-Dbeispiel=wert"))).isFalse();
        assertThat(archiv.getAllServeEvents()).isEmpty();
    }

    @Test
    void devModusLehntNichtLokaleArchivadresseVorTokenzugriffAb() {
        var aufruf = new KlassifizierungKommando.Aufruf(MANDANT, URI.create("https://archiv.example.invalid"),
                tmp.resolve("fehlendes-token"), true, false);

        Ausgabe ausgabe = lauf(aufruf, modellBasis(), false, tmp.resolve("arbeit-archiv-adresse"));

        assertThat(ausgabe.code()).isEqualTo(1);
        assertThat(ausgabe.fehler()).contains("lokale Archivadresse")
                .doesNotContain("Token weder im Schlüsselbund");
        assertThat(archiv.getAllServeEvents()).isEmpty();
    }

    @Test
    void aktiverKiStubBrichtVorTokenzugriffUndAbholungAb() {
        var aufruf = new KlassifizierungKommando.Aufruf(MANDANT, URI.create(archivBasis()),
                tmp.resolve("fehlendes-token"), true, false);

        Ausgabe ausgabe = lauf(aufruf, modellBasis(), true, tmp.resolve("arbeit-stub"));

        assertThat(ausgabe.code()).isEqualTo(1);
        assertThat(ausgabe.fehler()).contains("aktivem KI-Stub")
                .doesNotContain("Token weder im Schlüsselbund");
        assertThat(archiv.getAllServeEvents()).isEmpty();
        assertThat(KiWireMock.client().find(getRequestedFor(urlPathEqualTo("/v1/models")))).isEmpty();
        assertThat(KiWireMock.client().find(postRequestedFor(urlPathEqualTo(MODELL_PFAD)))).isEmpty();
    }

    @Test
    void nichtBereitesLokalesModellVerhindertAbholung() throws Exception {
        archiv.stubFor(post(urlPathEqualTo(DATEN + "/abholen")).willReturn(okJson("[]")));
        KiWireMock.client().register(get(urlPathEqualTo("/v1/models"))
                .willReturn(aResponse().withStatus(503)));

        Ausgabe ausgabe = lauf(archivBasis(), tmp.resolve("arbeit-modell-nicht-bereit"), false);

        assertThat(ausgabe.code()).isEqualTo(1);
        assertThat(ausgabe.fehler()).contains("Lokales Modell nicht bereit")
                .doesNotContain("synthetischer Belegtext", "datei.pdf");
        archiv.verify(0, postRequestedFor(urlPathEqualTo(DATEN + "/abholen")));
        assertThat(KiWireMock.client().find(getRequestedFor(urlPathEqualTo("/v1/models")))).hasSize(1);
    }

    @Test
    void entferntBeimStartVerwaisteKlassifizierungsVerzeichnisse() throws Exception {
        Path arbeit = tmp.resolve("arbeit-aufräumen");
        Path verwaist = Files.createDirectories(arbeit.resolve("klassifizierung-alt").resolve("seiten"));
        Files.writeString(verwaist.resolve("seite-1.png"), "synthetisch");
        Path fremd = Files.createDirectories(arbeit.resolve("anderes-verzeichnis"));
        Files.writeString(fremd.resolve("behalten"), "synthetisch");
        Path symlinkZiel = Files.createDirectories(tmp.resolve("klassifizierung-ziel"));
        Files.writeString(symlinkZiel.resolve("behalten"), "synthetisch");
        Path symlink = Files.createSymbolicLink(arbeit.resolve("klassifizierung-link"), symlinkZiel);
        archiv.stubFor(post(urlPathEqualTo(DATEN + "/abholen")).willReturn(okJson("[]")));

        Ausgabe ausgabe = lauf(archivBasis(), arbeit, false);

        assertThat(ausgabe.code()).isZero();
        assertThat(arbeit.resolve("klassifizierung-alt")).doesNotExist();
        assertThat(fremd.resolve("behalten")).exists();
        assertThat(Files.isSymbolicLink(symlink)).isTrue();
        assertThat(symlinkZiel.resolve("behalten")).exists();
    }

    private Ausgabe lauf(String basis, Path arbeit, boolean trockenlauf) {
        var aufruf = new KlassifizierungKommando.Aufruf(MANDANT,
                KlassifizierungKommando.archivAdresse(basis), tokenDatei, true, trockenlauf);
        return lauf(aufruf, modellBasis(), false, arbeit);
    }

    private Ausgabe lauf(KlassifizierungKommando.Aufruf aufruf, String modellUrl, boolean kiStub, Path arbeit) {
        return lauf(aufruf, modellUrl, kiStub, arbeit, new ModellPortPruefungAttrappe());
    }

    private Ausgabe lauf(KlassifizierungKommando.Aufruf aufruf, String modellUrl, boolean kiStub, Path arbeit,
                         ModellPortPruefungAttrappe pruefung) {
        return lauf(aufruf, modellUrl, kiStub, arbeit, pruefung, extraktion);
    }

    private Ausgabe lauf(KlassifizierungKommando.Aufruf aufruf, String modellUrl, boolean kiStub, Path arbeit,
                         ModellPortPruefungAttrappe pruefung, MetadatenExtraktion metadaten) {
        return lauf(aufruf, modellUrl, kiStub, arbeit, pruefung, metadaten, 20);
    }

    private Ausgabe lauf(KlassifizierungKommando.Aufruf aufruf, String modellUrl, boolean kiStub, Path arbeit,
                         ModellPortPruefungAttrappe pruefung, MetadatenExtraktion metadaten, int renderSeitenMax) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ByteArrayOutputStream err = new ByteArrayOutputStream();
        KlassifizierungKommando kommando = new KlassifizierungKommando(metadaten, vorschlagAuswertung, kontext,
                modellUrl, Duration.ofSeconds(60), Duration.ofSeconds(45), renderSeitenMax, kiStub,
                Duration.ofMinutes(2), arbeit, JSON, pruefung);
        int code = ausserhalbDerAnfrage(() -> kommando.ausfuehren(
                aufruf, List.of("lokal"),
                new PrintStream(out, true, StandardCharsets.UTF_8),
                new PrintStream(err, true, StandardCharsets.UTF_8)));
        return new Ausgabe(code, out.toString(StandardCharsets.UTF_8), err.toString(StandardCharsets.UTF_8));
    }

    private String modellBasis() {
        return "http://127.0.0.1:" + ConfigProvider.getConfig().getValue("archiv.ki.wiremock-port", Integer.class)
                + "/v1";
    }

    private static void assertArbeitsverzeichnisPrivatUndLeer(Path arbeit) throws Exception {
        assertThat(Files.getPosixFilePermissions(arbeit))
                .isEqualTo(PosixFilePermissions.fromString("rwx------"));
        try (Stream<Path> dateien = Files.list(arbeit)) {
            assertThat(dateien.toList()).isEmpty();
        }
    }

    private static <T> T ausserhalbDerAnfrage(java.util.concurrent.Callable<T> arbeit) {
        java.util.concurrent.ExecutorService worker = java.util.concurrent.Executors.newSingleThreadExecutor();
        try {
            return worker.submit(arbeit).get();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        } finally {
            worker.shutdown();
        }
    }

    private String archivBasis() {
        return "http://localhost:" + archiv.port();
    }

    private static ObjectNode eingabe(UUID sperre, boolean bildweg, int seiten) {
        return eingabe(sperre, bildweg, seiten, "2099-12-26T22:00:00Z");
    }

    private static ObjectNode eingabe(UUID sperre, boolean bildweg, int seiten, String laeuftAb) {
        ObjectNode dto = JSON.createObjectNode();
        dto.put("sperre", sperre.toString());
        dto.put("dokumentId", UUID.randomUUID().toString());
        dto.put("dokumentVersion", 4);
        dto.put("laeuftAb", laeuftAb);
        dto.put("sha256", "a".repeat(64));
        dto.put("volltext", "synthetischer Belegtext datei.pdf");
        dto.putNull("qrDaten");
        dto.put("konfigurationVersion", 7);
        dto.put("promptVersion", ErfassungPrompt.VERSION);
        dto.put("schemaVersion", Vorschlagsdatei.FORMAT);
        dto.put("bildweg", bildweg);
        if (seiten > 0) {
            dto.put("seiten", seiten);
        } else {
            dto.putNull("seiten");
        }
        return dto;
    }

    private String modellAntwort(String art) throws Exception {
        ObjectNode vorschlag = JSON.createObjectNode();
        vorschlag.put("art", art);
        vorschlag.put("titel", "Synthetischer Beleg");
        vorschlag.put("datum", "2026-03-10");
        vorschlag.put("partnerName", "Muster AG");
        vorschlag.putNull("partnerUid");
        vorschlag.putNull("partnerEmail");
        vorschlag.put("vertraulichkeit", "NORMAL");
        vorschlag.putArray("tags").add("probe");
        ObjectNode sicherheit = vorschlag.putObject("sicherheit");
        for (String feld : List.of("art", "titel", "datum", "partnerName", "vertraulichkeit")) {
            sicherheit.put(feld, 0.95);
        }
        String antwortJson = modellAntwortJson(JSON.writeValueAsString(vorschlag));
        KiWireMock.client().register(post(urlPathEqualTo(MODELL_PFAD)).willReturn(okJson(antwortJson)));
        return antwortJson;
    }

    private static String modellAntwortJson(String inhalt) throws Exception {
        ObjectNode antwort = JSON.createObjectNode();
        antwort.put("id", "synthetic");
        antwort.put("object", "chat.completion");
        antwort.put("created", 1);
        antwort.put("model", "synthetisches-modell");
        ObjectNode wahl = antwort.putArray("choices").addObject();
        wahl.putObject("message").put("role", "assistant").put("content", inhalt);
        wahl.put("finish_reason", "stop");
        antwort.putObject("usage").put("prompt_tokens", 1).put("completion_tokens", 1).put("total_tokens", 2);
        return JSON.writeValueAsString(antwort);
    }

    private static ObjectNode qrDaten(boolean gueltig, String konto) {
        ObjectNode daten = JSON.createObjectNode();
        daten.putObject("qr").put("gueltig", gueltig).put("anzahl", 1);
        ObjectNode code = daten.putObject("qrCode");
        code.put("konto", konto);
        code.put("betrag", 12.5);
        code.put("waehrung", "CHF");
        code.put("referenztyp", "NON");
        code.put("referenz", "synthetische-referenz");
        code.put("zahlungsempfaenger", "Testfirma AG");
        return daten;
    }

    private static com.github.tomakehurst.wiremock.client.ResponseDefinitionBuilder problem(int status, String code) {
        return aResponse().withStatus(status).withHeader("Content-Type", "application/problem+json")
                .withBody("{\"fehlercode\":\"" + code + "\"}");
    }

    private static byte[] png() {
        try {
            BufferedImage bild = new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(bild, "png", out);
            return out.toByteArray();
        } catch (Exception e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    private record Ausgabe(int code, String aus, String fehler) {
    }
}
