package ch.urinet.archiv.verarbeitung.adapter.in.kommando;

import ch.urinet.archiv.ki.KiWireMock;
import ch.urinet.archiv.ki.application.MetadatenExtraktion;
import ch.urinet.archiv.ki.domain.ErfassungPrompt;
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
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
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
import static org.assertj.core.api.Assertions.assertThat;

@QuarkusTest
class KlassifizierungKommandoTest {

    private static final MandantCode MANDANT = new MandantCode("ki-nachtrag");
    private static final ObjectMapper JSON = new ObjectMapper().findAndRegisterModules();
    private static final String TOKEN = "ua_" + "abcdefghijk1" + "_" + String.valueOf((char) 65).repeat(43);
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
                .willReturn(okJson(JSON.writeValueAsString(List.of(eingabe(sperre, false, 0))))));
        archiv.stubFor(put(urlPathEqualTo(DATEN + "/" + sperre + "/vorschlag"))
                .willReturn(aResponse().withStatus(202)));
        modellAntwort("KI_PROBE");

        Ausgabe ausgabe = lauf(archivBasis(), tmp.resolve("arbeit"), false);

        assertThat(ausgabe.code()).isZero();
        assertThat(ausgabe.aus()).doesNotContain("synthetischer Belegtext", "KI_PROBE", "datei.pdf");
        archiv.verify(1, postRequestedFor(urlPathEqualTo(DATEN + "/abholen"))
                .withHeader("Authorization", equalTo("Bearer " + TOKEN)));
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
                        .contains("\"json_schema\"", "synthetischer Belegtext"));
        assertThat(archiv.findAll(deleteRequestedFor(urlPathEqualTo(DATEN + "/" + sperre)))).isEmpty();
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
                .willReturn(okJson(JSON.writeValueAsString(List.of(eingabe(version, false, 0))))));
        archiv.stubFor(put(urlPathEqualTo(DATEN + "/" + version + "/vorschlag"))
                .willReturn(problem(409, "VERSION_ABWEICHEND")));
        archiv.stubFor(delete(urlEqualTo(DATEN + "/" + version)).willReturn(aResponse().withStatus(204)));

        Ausgabe zweiter = lauf(archivBasis(), tmp.resolve("arbeit-2"), false);

        assertThat(zweiter.code()).isEqualTo(1);
        assertThat(zweiter.fehler()).contains("VERSION_ABWEICHEND");
        archiv.verify(1, deleteRequestedFor(urlEqualTo(DATEN + "/" + version)));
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
        assertThat(ausgabe.fehler()).contains("Lokales Modell nicht erreichbar")
                .doesNotContain("synthetischer Belegtext", "datei.pdf", "KI_PROBE");
        archiv.verify(1, getRequestedFor(urlPathEqualTo(DATEN + "/" + sperre + "/seiten/1")));
        archiv.verify(1, deleteRequestedFor(urlEqualTo(DATEN + "/" + sperre)));
        try (Stream<Path> dateien = Files.list(arbeit)) {
            assertThat(dateien).isEmpty();
        }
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
        assertThat(archiv.getAllServeEvents()).noneMatch(ereignis ->
                "PUT".equals(ereignis.getRequest().getMethod().getName()));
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
        assertThat(KlassifizierungKommando.modellAdresseLokal("http://localhost:1234/v1")).isTrue();
        assertThat(KlassifizierungKommando.modellAdresseLokal("http://127.0.0.1:1234/v1")).isTrue();
        assertThat(KlassifizierungKommando.modellAdresseLokal("https://modell.example/v1")).isFalse();
        assertThat(KlassifizierungKommando.archivAdresse("https://archiv.example")).isNotNull();
        assertThat(KlassifizierungKommando.archivAdresse("http://remote.example")).isNull();
        assertThat(KlassifizierungKommando.archivAdresse("https://user@archiv.example")).isNull();
        assertThat(KlassifizierungKommando.lesen(List.of("lokal", MANDANT.wert(), "--archiv",
                "https://archiv.example", "--einmal"))).isPresent();
        assertThat(KlassifizierungKommando.lesen(List.of("lokal", MANDANT.wert(), "--archiv",
                "https://archiv.example", "--token", TOKEN))).isEmpty();
    }

    private Ausgabe lauf(String basis, Path arbeit, boolean trockenlauf) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ByteArrayOutputStream err = new ByteArrayOutputStream();
        KlassifizierungKommando kommando = new KlassifizierungKommando(extraktion, vorschlagAuswertung, kontext,
                "http://localhost:1234/v1", Duration.ofMinutes(2), arbeit, JSON);
        List<String> argumente = new java.util.ArrayList<>(List.of("lokal", MANDANT.wert(), "--archiv", basis,
                "--token-datei", tokenDatei.toString(), "--einmal"));
        if (trockenlauf) {
            argumente.add("--trockenlauf");
        }
        int code = ausserhalbDerAnfrage(() -> kommando.ausfuehren(
                KlassifizierungKommando.lesen(argumente).orElseThrow(), List.of("lokal"),
                new PrintStream(out, true, StandardCharsets.UTF_8),
                new PrintStream(err, true, StandardCharsets.UTF_8)));
        return new Ausgabe(code, out.toString(StandardCharsets.UTF_8), err.toString(StandardCharsets.UTF_8));
    }

    private static int ausserhalbDerAnfrage(java.util.concurrent.Callable<Integer> arbeit) {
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
        ObjectNode dto = JSON.createObjectNode();
        dto.put("sperre", sperre.toString());
        dto.put("dokumentId", UUID.randomUUID().toString());
        dto.put("dokumentVersion", 4);
        dto.put("laeuftAb", "2026-12-26T22:00:00Z");
        dto.put("sha256", "a".repeat(64));
        dto.put("volltext", "synthetischer Belegtext");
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

    private void modellAntwort(String art) throws Exception {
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
        ObjectNode antwort = JSON.createObjectNode();
        antwort.put("id", "synthetic");
        antwort.put("object", "chat.completion");
        antwort.put("created", 1);
        antwort.put("model", "synthetisches-modell");
        ObjectNode wahl = antwort.putArray("choices").addObject();
        wahl.putObject("message").put("role", "assistant").put("content", JSON.writeValueAsString(vorschlag));
        wahl.put("finish_reason", "stop");
        antwort.putObject("usage").put("prompt_tokens", 1).put("completion_tokens", 1).put("total_tokens", 2);
        KiWireMock.client().register(post(urlPathEqualTo(MODELL_PFAD)).willReturn(okJson(JSON.writeValueAsString(antwort))));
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
