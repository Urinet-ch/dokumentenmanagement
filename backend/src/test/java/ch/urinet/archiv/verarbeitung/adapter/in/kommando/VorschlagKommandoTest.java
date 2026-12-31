package ch.urinet.archiv.verarbeitung.adapter.in.kommando;

import ch.urinet.archiv.ki.KiWireMock;
import ch.urinet.archiv.ki.adapter.out.vorschlag.VorschlagsdateiJsonAdapter;
import ch.urinet.archiv.ki.application.MetadatenExtraktion;
import ch.urinet.archiv.ki.domain.QrDaten;
import ch.urinet.archiv.mandant.application.MandantKontext;
import ch.urinet.archiv.mandant.application.MandantProvisionierung;
import ch.urinet.archiv.mandant.application.MandantRegister;
import ch.urinet.archiv.mandant.domain.Mandant;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.verarbeitung.application.LokaleVorschlagAuswertung;
import ch.urinet.archiv.verarbeitung.application.OcrPort;
import ch.urinet.archiv.verarbeitung.domain.OcrEingabe;
import ch.urinet.archiv.verarbeitung.domain.OcrErgebnis;
import ch.urinet.archiv.verarbeitung.domain.PdfaFehlt;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.github.tomakehurst.wiremock.client.WireMock;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.client.j2se.MatrixToImageWriter;
import com.google.zxing.qrcode.QRCodeWriter;
import io.quarkus.runtime.LaunchMode;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Req 17.8–17.10 (Auswertung, Aufgabe 29.14): Das Kommando wertet einen Ordner mit synthetischen Originalen gegen das
 * Sprachmodell aus WireMock aus. Der Mandant hat keine KI-Freigabe; die Auswertung läuft trotzdem und setzt sie nicht.
 */
@QuarkusTest
class VorschlagKommandoTest {

    private static final MandantCode MANDANT = new MandantCode("ki-nachtrag");
    private static final String PFAD = "/v1/chat/completions";
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final byte[] PDF = "%PDF-1.7\nsynthetisch\n%%EOF\n".getBytes(StandardCharsets.US_ASCII);

    @Inject
    MandantProvisionierung provisionierung;
    @Inject
    MandantRegister register;
    @Inject
    MandantKontext kontext;
    @Inject
    MetadatenExtraktion extraktion;
    @Inject
    ModellPortPruefungAttrappe modellPortPruefung;

    @ConfigProperty(name = "archiv.vorschlag.datenbestand", defaultValue = "unbekannt")
    String datenbestand;

    @TempDir
    Path ordner;
    @TempDir
    Path arbeit;

    private WireMock modell;

    @BeforeEach
    void vorbereiten() {
        modellPortPruefung.zuruecksetzen(true);
        if (register.aktive().stream().map(Mandant::code).noneMatch(MANDANT::equals)) {
            provisionierung.anlegen(MANDANT.wert(), null, null);
        }
        modell = KiWireMock.client();
        modell.resetRequests();
    }

    @AfterEach
    void aufraeumen() {
        KiWireMock.zuruecksetzen();
    }

    @Test
    void schreibtVorschlagsdateiOhneKiFreigabeMitRechten600UndUeberspringtSieBeimZweitenLauf() throws Exception {
        modell.register(post(urlPathEqualTo(PFAD)).willReturn(okJson(antwort(vorschlag("KI_PROBE")))));
        Path original = Files.write(ordner.resolve("beleg-a.pdf"), PDF);

        Lauf erster = lauf(kommando("http://127.0.0.1:1234/v1"));

        assertThat(erster.exit()).isZero();
        assertThat(erster.aus()).contains("Nr. 1: geschrieben").doesNotContain("beleg-a").doesNotContain("KI_PROBE");
        Path datei = ordner.resolve("beleg-a.pdf.vorschlag.json");
        assertThat(Files.getPosixFilePermissions(datei)).isEqualTo(PosixFilePermissions.fromString("rw-------"));
        JsonNode inhalt = JSON.readTree(Files.readAllBytes(datei));
        assertThat(inhalt.path("format").asText()).isEqualTo("urinet-vorschlag-v1");
        assertThat(inhalt.path("sha256").asText()).isEqualTo(sha256(original));
        assertThat(inhalt.path("modell").asText()).isEqualTo("synthetisches-modell");
        assertThat(inhalt.path("felder").path("art").path("wert").asText()).isEqualTo("KI_PROBE");
        assertThat(inhalt.path("felder").has("steuerVorschlaege")).isFalse();
        assertThat(Files.readAllBytes(original)).isEqualTo(PDF);
        assertThat(modell.find(postRequestedFor(urlPathEqualTo(PFAD)))).hasSize(1);
        assertThat(keineTemporaerenDateien()).isTrue();

        Lauf zweiter = lauf(kommando("http://127.0.0.1:1234/v1"));

        assertThat(zweiter.exit()).isZero();
        assertThat(zweiter.aus()).contains("Nr. 1: übersprungen");
        assertThat(modell.find(postRequestedFor(urlPathEqualTo(PFAD)))).hasSize(1);
    }

    @Test
    void schreibtNeuWennDasOriginalSichGeaendertHat() throws Exception {
        modell.register(post(urlPathEqualTo(PFAD)).willReturn(okJson(antwort(vorschlag("KI_PROBE")))));
        Path original = Files.write(ordner.resolve("beleg-b.pdf"), PDF);
        lauf(kommando("http://127.0.0.1:1234/v1"));
        Files.write(original, "%PDF-1.7\nanders\n%%EOF\n".getBytes(StandardCharsets.US_ASCII));

        Lauf lauf = lauf(kommando("http://127.0.0.1:1234/v1"));

        assertThat(lauf.aus()).contains("Nr. 1: geschrieben");
        JsonNode inhalt = JSON.readTree(Files.readAllBytes(ordner.resolve("beleg-b.pdf.vorschlag.json")));
        assertThat(inhalt.path("sha256").asText()).isEqualTo(sha256(original));
    }

    @Test
    void fehlendeUndNullSicherheitBleibenAufDemAuswertungswegLeer() throws Exception {
        ObjectNode vorschlag = (ObjectNode) JSON.readTree(vorschlag("KI_PROBE"));
        ObjectNode sicherheit = (ObjectNode) vorschlag.path("sicherheit");
        sicherheit.putNull("titel");
        sicherheit.putNull("datum");
        modell.register(post(urlPathEqualTo(PFAD)).willReturn(okJson(antwort(vorschlag.toString()))));
        Files.write(ordner.resolve("beleg.pdf"), PDF);

        Lauf lauf = lauf(kommando("http://127.0.0.1:1234/v1"));

        assertThat(lauf.exit()).isZero();
        var roh = new VorschlagsdateiJsonAdapter().lesen(
                Files.readAllBytes(ordner.resolve("beleg.pdf.vorschlag.json"))).rohvorschlag();
        assertThat(roh.titel()).isEqualTo("Synthetischer Beleg");
        assertThat(roh.datum()).isEqualTo("2026-03-10");
        assertThat(roh.sicherheit()).doesNotContainKeys(
                ch.urinet.archiv.ki.domain.Feld.TITEL, ch.urinet.archiv.ki.domain.Feld.DATUM);
    }

    @Test
    void antwortAusserhalbDesSchemasErgibtKeineDateiUndExit1MitEinerNachfrage() throws Exception {
        Files.write(ordner.resolve("beleg-c.pdf"), PDF);

        Lauf lauf = lauf(kommando("http://127.0.0.1:1234/v1"));

        assertThat(lauf.exit()).isEqualTo(1);
        assertThat(lauf.aus()).contains("Nr. 1: ohne Ergebnis").doesNotContain("beleg-c");
        assertThat(ordner.resolve("beleg-c.pdf.vorschlag.json")).doesNotExist();
        assertThat(modell.find(postRequestedFor(urlPathEqualTo(PFAD)))).hasSize(2);
        assertThat(keineTemporaerenDateien()).isTrue();
    }

    @Test
    void ausserhalbVonLokalOderMitFremderAdresseWirdNichtsAusgewertet() throws Exception {
        Files.write(ordner.resolve("beleg-d.pdf"), PDF);

        Lauf fremd = lauf(kommando("https://modell.example/v1"));
        assertThat(fremd.exit()).isEqualTo(1);
        assertThat(fremd.aus()).contains("nichts ausgewertet");

        VorschlagKommando kommando = kommando("http://127.0.0.1:1234/v1");
        ByteArrayOutputStream aus = new ByteArrayOutputStream();
        int exit = ausserhalbDerAnfrage(() -> kommando.ausfuehren(
                new VorschlagKommando.Aufruf(MANDANT, ordner, "synthetisches-modell"),
                List.of("dev"), new PrintStream(aus), new PrintStream(aus)));
        assertThat(exit).isEqualTo(1);
        assertThat(modell.find(postRequestedFor(urlPathEqualTo(PFAD)))).isEmpty();
        try (Stream<Path> dateien = Files.list(ordner)) {
            assertThat(dateien.map(p -> p.getFileName().toString())).containsExactly("beleg-d.pdf");
        }
    }

    @Test
    void erkenntNurLokaleAdressenUndProfile() {
        assertThat(VorschlagKommando.adresseLokal("http://127.0.0.1:1234")).isFalse();
        assertThat(VorschlagKommando.adresseLokal("http://127.0.0.1:1234/")).isFalse();
        assertThat(VorschlagKommando.adresseLokal("http://127.0.0.1:1234/andere")).isFalse();
        assertThat(VorschlagKommando.adresseLokal("http://127.0.0.1:1234/v1/x")).isFalse();
        assertThat(VorschlagKommando.adresseLokal("http://127.0.0.1:1234/v%31")).isFalse();
        assertThat(VorschlagKommando.adresseLokal("http://localhost:1234/v1")).isFalse();
        assertThat(VorschlagKommando.adresseLokal("http://127.0.0.1:1234/v1")).isTrue();
        assertThat(VorschlagKommando.adresseLokal("https://api.infomaniak.com/1/v1")).isFalse();
        assertThat(VorschlagKommando.adresseLokal("http://modell.example:1234/v1")).isFalse();
        assertThat(VorschlagKommando.adresseLokal("http://localhost.example/v1")).isFalse();
        assertThat(VorschlagKommando.adresseLokal("http://127.0.0.1/v1")).isFalse();
        assertThat(VorschlagKommando.adresseLokal("http://user@localhost/v1")).isFalse();
        assertThat(VorschlagKommando.adresseLokal(null)).isFalse();
        assertThat(VorschlagKommando.profilErlaubt(List.of("lokal"))).isTrue();
        assertThat(VorschlagKommando.profilErlaubt(List.of("lokal", "prod"))).isFalse();
        assertThat(VorschlagKommando.profilErlaubt(List.of("dev"))).isFalse();
        assertThat(VorschlagKommando.lesen(List.of("auswerten", "urinet", "/tmp/x",
                "--modell", "modell"))).isPresent();
        assertThat(VorschlagKommando.lesen(List.of("auswerten", "urinet", "/tmp/x"))).isEmpty();
        assertThat(VorschlagKommando.lesen(List.of("auswerten", "urinet"))).isEmpty();
        assertThat(VorschlagKommando.lesen(List.of("pruefen", "urinet", "/tmp/x"))).isEmpty();
    }

    @Test
    void begrenztDenModellnamenAufErlaubteAsciiZeichenUndLaenge() {
        assertThat(VorschlagKommando.modellErlaubt("mistralai/Mistral-Small_4.1"))
                .isTrue();
        assertThat(VorschlagKommando.modellErlaubt("name:7b")).isTrue();
        assertThat(VorschlagKommando.modellErlaubt("name@q4_k_m")).isTrue();
        assertThat(VorschlagKommando.modellErlaubt("m".repeat(100))).isTrue();
        assertThat(VorschlagKommando.modellErlaubt("m".repeat(101))).isFalse();
        assertThat(VorschlagKommando.modellErlaubt(":name")).isFalse();
        assertThat(VorschlagKommando.modellErlaubt("name?bad")).isFalse();
        assertThat(VorschlagKommando.modellErlaubt("modell mit leerzeichen")).isFalse();
        assertThat(VorschlagKommando.modellErlaubt("modell-ä")).isFalse();
        assertThat(VorschlagKommando.modellErlaubt(null)).isFalse();

        assertThat(VorschlagKommando.lesen(List.of("auswerten", "urinet", "/tmp/x",
                "--modell", "modell mit leerzeichen"))).isEmpty();
    }

    @Test
    void meldetUngueltigeModellnamenEindeutig() {
        ByteArrayOutputStream fehler = new ByteArrayOutputStream();
        int exit = kommando("http://127.0.0.1:1234/v1").ausfuehren(
                List.of("auswerten", "urinet", "/tmp/x", "--modell", "modell mit leerzeichen"),
                new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8),
                new PrintStream(fehler, true, StandardCharsets.UTF_8));

        assertThat(exit).isEqualTo(2);
        assertThat(fehler.toString(StandardCharsets.UTF_8)).contains(VorschlagKommando.MODELLNAME_FEHLER);
        assertThat(modell.find(postRequestedFor(urlPathEqualTo(PFAD)))).isEmpty();
    }

    @Test
    void devModusLehntNichtSynthetischMarkiertenBestandVorPortUndDateizugriffAb() throws Exception {
        modell.register(post(urlPathEqualTo(PFAD)).willReturn(okJson(antwort(vorschlag("KI_PROBE")))));
        Path original = Files.write(ordner.resolve("beleg-e.pdf"), PDF);
        VorschlagKommando kommando = kommando("http://127.0.0.1:1234/v1", "unbekannt");
        ByteArrayOutputStream aus = new ByteArrayOutputStream();
        ByteArrayOutputStream fehler = new ByteArrayOutputStream();

        int exit = ausserhalbDerAnfrage(() -> kommando.ausfuehren(
                new VorschlagKommando.Aufruf(MANDANT, ordner, "synthetisches-modell"),
                List.of("lokal"), LaunchMode.DEVELOPMENT, List.of(),
                new PrintStream(aus, true, StandardCharsets.UTF_8),
                new PrintStream(fehler, true, StandardCharsets.UTF_8)));

        assertThat(exit).isEqualTo(1);
        assertThat(fehler.toString(StandardCharsets.UTF_8)).contains("synthetisch gekennzeichnet");
        assertThat(modellPortPruefung.pruefungen()).isZero();
        assertThat(modell.find(postRequestedFor(urlPathEqualTo(PFAD)))).isEmpty();
        assertThat(Files.readAllBytes(original)).isEqualTo(PDF);
        assertThat(ordner.resolve("beleg-e.pdf.vorschlag.json")).doesNotExist();
    }

    @Test
    void testModusLehntNichtMarkiertenBestandVorPortUndDateizugriffAb() throws Exception {
        Path original = Files.write(ordner.resolve("beleg-test.pdf"), PDF);
        VorschlagKommando kommando = kommando("http://127.0.0.1:1234/v1", "unbekannt");
        ByteArrayOutputStream fehler = new ByteArrayOutputStream();

        int exit = ausserhalbDerAnfrage(() -> kommando.ausfuehren(
                new VorschlagKommando.Aufruf(MANDANT, ordner, "synthetisches-modell"),
                List.of("test"), LaunchMode.TEST, List.of(),
                new PrintStream(new ByteArrayOutputStream()), new PrintStream(fehler)));

        assertThat(exit).isEqualTo(1);
        assertThat(fehler.toString(StandardCharsets.UTF_8)).contains("synthetisch gekennzeichnet");
        assertThat(modellPortPruefung.pruefungen()).isZero();
        assertThat(modell.find(postRequestedFor(urlPathEqualTo(PFAD)))).isEmpty();
        assertThat(Files.readAllBytes(original)).isEqualTo(PDF);
        assertThat(ordner.resolve("beleg-test.pdf.vorschlag.json")).doesNotExist();
    }

    @Test
    void testModusErlaubtSynthetischMarkiertenBestand() throws Exception {
        modell.register(post(urlPathEqualTo(PFAD)).willReturn(okJson(antwort(vorschlag("KI_PROBE")))));
        Files.write(ordner.resolve("beleg-synthetisch.pdf"), PDF);
        VorschlagKommando kommando = kommando("http://127.0.0.1:1234/v1", VorschlagKommando.SYNTHETISCH);

        Lauf lauf = lauf(kommando, List.of("test"), LaunchMode.TEST, List.of());

        assertThat(lauf.exit()).isZero();
        assertThat(lauf.aus()).contains("Nr. 1: geschrieben");
        assertThat(modellPortPruefung.pruefungen()).isPositive();
    }

    @Test
    void gepacktesWerkzeugDarfUnmarkiertenBestandAuswerten() throws Exception {
        modell.register(post(urlPathEqualTo(PFAD)).willReturn(okJson(antwort(vorschlag("KI_PROBE")))));
        Files.write(ordner.resolve("beleg-f.pdf"), PDF);
        VorschlagKommando kommando = kommando("http://127.0.0.1:1234/v1", "unbekannt");

        Lauf lauf = lauf(kommando, List.of("werkzeug"), LaunchMode.NORMAL, List.of());

        assertThat(lauf.exit()).isZero();
        assertThat(lauf.aus()).contains("Nr. 1: geschrieben");
        assertThat(modellPortPruefung.pruefungen()).isPositive();
    }

    @Test
    void jvmAgentAusBibliothekspfadSperrtAuswertungVorDerPortpruefung() throws Exception {
        Path original = Files.write(ordner.resolve("beleg-g.pdf"), PDF);
        VorschlagKommando kommando = kommando("http://127.0.0.1:1234/v1");
        ByteArrayOutputStream fehler = new ByteArrayOutputStream();

        int exit = ausserhalbDerAnfrage(() -> kommando.ausfuehren(
                new VorschlagKommando.Aufruf(MANDANT, ordner, "synthetisches-modell"),
                List.of("lokal"), LaunchMode.TEST,
                List.of("-agentpath:/System/Library/libjdwp.dylib=transport=dt_socket"),
                new PrintStream(new ByteArrayOutputStream()), new PrintStream(fehler)));

        assertThat(exit).isEqualTo(1);
        assertThat(fehler.toString(StandardCharsets.UTF_8)).contains("JVM-Steueroptionen");
        assertThat(modellPortPruefung.pruefungen()).isZero();
        assertThat(Files.readAllBytes(original)).isEqualTo(PDF);
    }

    @Test
    void fremderModellportBrichtVorDerAuswertungAb() throws Exception {
        modellPortPruefung.zuruecksetzen(false);
        Path original = Files.write(ordner.resolve("beleg-h.pdf"), PDF);
        VorschlagKommando kommando = kommando("http://127.0.0.1:1234/v1");

        Lauf lauf = lauf(kommando);

        assertThat(lauf.exit()).isEqualTo(1);
        assertThat(lauf.aus()).contains("Modellport gehört nicht zum eigenen Benutzerkonto");
        assertThat(modellPortPruefung.pruefungen()).isEqualTo(1);
        assertThat(modell.find(postRequestedFor(urlPathEqualTo(PFAD)))).isEmpty();
        assertThat(Files.readAllBytes(original)).isEqualTo(PDF);
        assertThat(ordner.resolve("beleg-h.pdf.vorschlag.json")).doesNotExist();
    }

    @Test
    void modellportWirdVorJederDateiGeprueftUndEinPortwechselStopptDenLauf() throws Exception {
        modell.register(post(urlPathEqualTo(PFAD)).willReturn(okJson(antwort(vorschlag("KI_PROBE")))));
        modellPortPruefung.zuruecksetzen(true, true, true, false);
        Path erstes = Files.write(ordner.resolve("a.pdf"), PDF);
        Path zweites = Files.write(ordner.resolve("b.pdf"), PDF);

        Lauf lauf = lauf(kommando("http://127.0.0.1:1234/v1"));

        assertThat(lauf.exit()).isEqualTo(1);
        assertThat(lauf.aus()).contains("Nr. 1: geschrieben", "Nr. 2: Fehler (kein Zugang)")
                .contains("Modellport gehört nicht zum eigenen Benutzerkonto");
        assertThat(modellPortPruefung.pruefungen()).isEqualTo(4);
        assertThat(modell.find(postRequestedFor(urlPathEqualTo(PFAD)))).hasSize(1);
        assertThat(Files.readAllBytes(erstes)).isEqualTo(PDF);
        assertThat(Files.readAllBytes(zweites)).isEqualTo(PDF);
        assertThat(ordner.resolve("a.pdf.vorschlag.json")).exists();
        assertThat(ordner.resolve("b.pdf.vorschlag.json")).doesNotExist();
    }

    @Test
    void oeffentlicherEinstiegPrueftDieEchtenJVMArgumenteUndLaesstUnkritischeDurch() throws Exception {
        String classpath = System.getProperty("surefire.test.class.path", System.getProperty("java.class.path"));
        String java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        Process probe = new ProcessBuilder(java,
                "-XX:+EnableDynamicAgentLoading", "-cp", classpath,
                VorschlagKommandoArgumenteProbe.class.getName()).redirectErrorStream(true).start();

        if (!probe.waitFor(10, TimeUnit.SECONDS)) {
            probe.destroyForcibly();
            throw new AssertionError("JVM-Argumente-Probe hat nicht beendet.");
        }
        String ausgabe = new String(probe.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertThat(probe.exitValue()).isZero();
        assertThat(ausgabe).contains("JVM-Steueroptionen", "Exit: 1");

        Process gegenprobe = new ProcessBuilder(java, "-Dbeispiel=wert", "-cp", classpath,
                VorschlagKommandoArgumenteProbe.class.getName()).redirectErrorStream(true).start();
        if (!gegenprobe.waitFor(10, TimeUnit.SECONDS)) {
            gegenprobe.destroyForcibly();
            throw new AssertionError("JVM-Argumente-Gegenprobe hat nicht beendet.");
        }
        String gegenprobeAusgabe = new String(gegenprobe.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertThat(gegenprobe.exitValue()).isZero();
        assertThat(gegenprobeAusgabe).contains("Dieses Kommando braucht das gepackte JAR", "Exit: 1")
                .doesNotContain("JVM-Steueroptionen");
    }

    @Test
    void pdfUndBildNutzenLayoutQrUndBildweg() throws Exception {
        modell.register(post(urlPathEqualTo(PFAD)).willReturn(okJson(antwort(vorschlag("KI_PROBE")))));
        Files.write(ordner.resolve("a.pdf"), PDF);
        Files.write(ordner.resolve("b.png"), new byte[]{(byte) 0x89, 'P', 'N', 'G', 13, 10, 26, 10});
        String spc = String.join("\n", "SPC", "0200", "1", "CH9300762011623852957", "S", "Muster AG", "Testweg",
                "1", "6000", "Luzern", "CH", "", "", "", "", "", "", "", "12.50", "CHF", "S",
                "Testfirma AG", "Testweg", "2", "6460", "Altdorf", "CH", "NON", "", "Probe", "EPD");
        assertThat(QrDaten.parse(spc)).hasValueSatisfying(qr -> assertThat(qr.gueltig()).isTrue());
        Path seite = arbeit.resolve("seite.png");
        MatrixToImageWriter.writeToPath(new QRCodeWriter().encode(spc, BarcodeFormat.QR_CODE, 600, 600),
                "png", seite);
        OcrPort ocr = new OcrPort() {
            @Override
            public <T> T verarbeiten(OcrEingabe eingabe, Verwertung<T> verwertung) throws InterruptedException {
                try {
                    return verwertung.verwerten(new OcrErgebnis(Optional.of(seite), Optional.empty(),
                            "Volltext", List.of(), false, false));
                } catch (java.io.IOException e) {
                    throw new java.io.UncheckedIOException(e);
                }
            }

            @Override
            public String layoutText(Path pdf, Duration zeitgrenze) {
                return "Synthetischer Layouttext";
            }

            @Override
            public <T> T seitenbilder(Path pdf, Render render, Seitenverwertung<T> verwertung)
                    throws InterruptedException {
                try {
                    return verwertung.verwerten(List.of(seite));
                } catch (java.io.IOException e) {
                    throw new java.io.UncheckedIOException(e);
                }
            }
        };
        var auswertung = new LokaleVorschlagAuswertung(ocr, extraktion, new VorschlagsdateiJsonAdapter(),
                3, Duration.ofSeconds(5), 10_000_000L);

        Lauf lauf = lauf(new VorschlagKommando(auswertung, register, kontext, "http://127.0.0.1:1234/v1",
                modellPortPruefung, datenbestand));

        assertThat(lauf.exit()).isZero();
        var anfragen = modell.find(postRequestedFor(urlPathEqualTo(PFAD)));
        assertThat(anfragen).hasSize(2);
        assertThat(anfragen.stream().map(a -> a.getBodyAsString()).filter(a -> a.contains("Synthetischer Layouttext")))
                .hasSize(1).allMatch(a -> a.contains("CH9300762011623852957"));
        assertThat(anfragen.stream().map(a -> a.getBodyAsString()).filter(a -> a.contains("data:image/jpeg;base64,")))
                .hasSize(1).allMatch(a -> a.contains("CH9300762011623852957"));
    }

    private VorschlagKommando kommando(String basisUrl) {
        return kommando(basisUrl, datenbestand);
    }

    private VorschlagKommando kommando(String basisUrl, String datenbestand) {
        OcrPort ocr = new OcrPort() {
            @Override
            public <T> T verarbeiten(OcrEingabe eingabe, Verwertung<T> verwertung) throws InterruptedException {
                try {
                    return verwertung.verwerten(new OcrErgebnis(Optional.empty(),
                            Optional.of(new PdfaFehlt(PdfaFehlt.Grund.PRUEFUNG)), "Synthetischer Belegtext",
                            List.of(), false, false));
                } catch (java.io.IOException e) {
                    throw new java.io.UncheckedIOException(e);
                }
            }

            @Override
            public String layoutText(Path pdf, Duration zeitgrenze) {
                return "";
            }

            @Override
            public <T> T seitenbilder(Path pdf, Render render, Seitenverwertung<T> verwertung) {
                throw new UnsupportedOperationException();
            }
        };
        LokaleVorschlagAuswertung auswertung = new LokaleVorschlagAuswertung(ocr, extraktion,
                new VorschlagsdateiJsonAdapter(), 3, Duration.ofSeconds(5), 10_000_000L);
        return new VorschlagKommando(auswertung, register, kontext, basisUrl, modellPortPruefung, datenbestand);
    }

    private Lauf lauf(VorschlagKommando kommando) {
        return lauf(kommando, List.of("lokal"), LaunchMode.current(), List.of());
    }

    private Lauf lauf(VorschlagKommando kommando, List<String> profile, LaunchMode modus,
                      List<String> jvmArgumente) {
        ByteArrayOutputStream aus = new ByteArrayOutputStream();
        ByteArrayOutputStream fehler = new ByteArrayOutputStream();
        int exit = ausserhalbDerAnfrage(() -> kommando.ausfuehren(
                new VorschlagKommando.Aufruf(MANDANT, ordner, "synthetisches-modell"),
                profile, modus, jvmArgumente, new PrintStream(aus, true, StandardCharsets.UTF_8),
                new PrintStream(fehler, true, StandardCharsets.UTF_8)));
        return new Lauf(exit, aus.toString(StandardCharsets.UTF_8) + fehler.toString(StandardCharsets.UTF_8));
    }

    /** Das Kommando läuft im echten Betrieb ohne Anfrage; der Test hat eine aktive Anfrage und brauchte einen Wechsel. */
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

    private boolean keineTemporaerenDateien() throws Exception {
        try (Stream<Path> dateien = Files.list(ordner); Stream<Path> arbeitsdateien = Files.list(arbeit)) {
            return dateien.allMatch(p -> p.getFileName().toString().endsWith(".pdf")
                    || p.getFileName().toString().endsWith(".vorschlag.json")) && arbeitsdateien.findAny().isEmpty();
        }
    }

    private static String sha256(Path datei) throws Exception {
        return java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256")
                .digest(Files.readAllBytes(datei)));
    }

    private static String vorschlag(String art) {
        ObjectNode v = JSON.createObjectNode();
        v.put("art", art);
        v.put("titel", "Synthetischer Beleg");
        v.put("datum", "2026-03-10");
        v.put("partnerName", "Muster AG");
        v.putNull("partnerUid");
        v.putNull("partnerEmail");
        v.put("vertraulichkeit", "NORMAL");
        v.putArray("tags").add("probe");
        ObjectNode s = v.putObject("sicherheit");
        for (String feld : List.of("art", "titel", "datum", "partnerName", "vertraulichkeit")) {
            s.put(feld, 0.95);
        }
        return v.toString();
    }

    private static String antwort(String inhalt) throws Exception {
        ObjectNode a = JSON.createObjectNode();
        a.put("id", "test-" + UUID.randomUUID());
        a.put("object", "chat.completion");
        a.put("created", 1773565200L);
        a.put("model", "google/gemma-4-31B-it");
        ObjectNode wahl = a.putArray("choices").addObject();
        wahl.put("index", 0);
        wahl.putObject("message").put("role", "assistant").put("content", inhalt);
        wahl.put("finish_reason", "stop");
        a.putObject("usage").put("prompt_tokens", 10).put("completion_tokens", 10).put("total_tokens", 20);
        return JSON.writeValueAsString(a);
    }

    private record Lauf(int exit, String aus) {
    }
}
