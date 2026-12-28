package ch.urinet.archiv.driveimport;

import com.github.tomakehurst.wiremock.WireMockServer;
import io.cucumber.java.After;
import io.cucumber.java.Before;
import io.cucumber.java.de.Angenommen;
import io.cucumber.java.de.Dann;
import io.cucumber.java.de.Wenn;
import org.junit.jupiter.api.function.Executable;

import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.stream.Stream;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertAll;

public class MacEingangSchritte {

    private static final String AUTH = String.join("", "ua", "_", "123456789012", "_", "A".repeat(43));
    private static final String PDF = "%PDF-1.4\nsynthetische Datei\n%%EOF\n";
    private static final Instant START = Instant.parse("2026-11-29T12:00:00Z");

    private Path temporaer;
    private Path wurzel;
    private Path konfiguration;
    private Path launchAgent;
    private Path protokolle;
    private Path tokenDatei;
    private Path jar;
    private Path original;
    private WireMockServer archiv;
    private MacEingang dienst;
    private final StringWriter ausgabe = new StringWriter();
    private final StringWriter fehler = new StringWriter();

    @Before("@infra-mac-eingang-testsetup")
    public void vorbereiten() throws IOException {
        temporaer = Files.createTempDirectory("mac-eingang-szenario-");
        wurzel = temporaer.resolve("UriNet-Archiv-Eingang");
        Files.createDirectories(wurzel);
        konfiguration = temporaer.resolve("config/eingang.properties");
        launchAgent = temporaer.resolve("Library/LaunchAgents").resolve(MacEingang.LAUNCH_AGENT + ".plist");
        protokolle = temporaer.resolve("Library/Logs");
        tokenDatei = temporaer.resolve("token");
        jar = temporaer.resolve("drive-import.jar");
        Files.writeString(tokenDatei, AUTH, StandardCharsets.UTF_8);
        Files.setPosixFilePermissions(tokenDatei, PosixFilePermissions.fromString("rw-------"));
        Files.writeString(jar, "synthetisches JAR");
        archiv = new WireMockServer(options().dynamicPort().bindAddress("localhost"));
        archiv.start();
    }

    @After("@infra-mac-eingang-testaufraeumen")
    public void aufraeumen() {
        assertAll("Mac-Eingang zurücksetzen",
                () -> { if (archiv != null) archiv.stop(); },
                () -> {
                    if (temporaer != null) {
                        try (Stream<Path> pfade = Files.walk(temporaer)) {
                            assertAll("Dateien entfernen", pfade.sorted(Comparator.reverseOrder())
                                    .<Executable>map(pfad -> () -> Files.delete(pfad)));
                        }
                    }
                });
    }

    @Wenn("der Mac-Eingang eingerichtet wird")
    public void macEingangEinrichten() throws IOException {
        Path java = Path.of(System.getProperty("java.home"), "bin", "java").toRealPath();
        MacEingang.einrichten(wurzel, konfiguration, launchAgent, protokolle, java, jar, tokenDatei,
                archiv.baseUrl());
    }

    @Dann("startet der LaunchAgent beim Anmelden und bleibt aktiv")
    public void launchAgentStartet() throws IOException {
        String plist = Files.readString(launchAgent);
        assertThat(plist).contains("<key>RunAtLoad</key>", "<key>KeepAlive</key>", tokenDatei.toString())
                .doesNotContain(AUTH);
    }

    @Dann("meldet der Mac-Eingang den Status «{word}»")
    public void status(String erwartet) {
        MacEingang.status(wurzel, konfiguration, launchAgent, new PrintWriter(ausgabe, true));
        assertThat(ausgabe.toString()).contains("Mac-Eingang: " + erwartet);
    }

    @Angenommen("der Unterordner «{word}» ist der Quelle «{word}» zugeordnet")
    public void quelleZugeordnet(String ordner, String quelle) throws IOException, TokenDatei.Ungueltig {
        Files.createDirectories(wurzel.resolve(ordner));
        Files.createDirectories(konfiguration.getParent());
        Files.writeString(konfiguration, "stabilitaet-sekunden=1\n" + ordner + "=" + quelle + "\n");
        Path java = Path.of(System.getProperty("java.home"), "bin", "java").toRealPath();
        MacEingang.einrichten(wurzel, konfiguration, launchAgent, protokolle, java, jar, tokenDatei,
                archiv.baseUrl());
        MacEingang.Einstellungen einstellungen = MacEingang.einstellungenLesen(konfiguration);
        ArchivClient client = new ArchivClient(URI.create(archiv.baseUrl()), TokenDatei.lesen(tokenDatei), dauer -> { });
        dienst = new MacEingang(wurzel, einstellungen, client,
                Clock.fixed(START, ZoneId.of("Europe/Zurich")), dauer -> { },
                new PrintWriter(ausgabe, true), new PrintWriter(fehler, true));
    }

    @Angenommen("eine synthetische PDF-Datei «{}» liegt im Unterordner «{word}»")
    public void pdfLiegtImOrdner(String dateiname, String ordner) throws IOException {
        original = wurzel.resolve(ordner).resolve(dateiname);
        Files.writeString(original, PDF, StandardCharsets.UTF_8);
    }

    @Wenn("das Archiv den Upload als neu annimmt")
    public void neuAnnehmen() {
        archiv.stubFor(post(urlPathEqualTo(ArchivClient.PFAD))
                .willReturn(aResponse().withStatus(202).withHeader("Content-Type", "application/json")
                        .withBody("[{\"datei\":\"Beleg.pdf\",\"status\":\"NEU\",\"id\":\"synthetisch\"}]")));
    }

    @Wenn("das Archiv den Upload mit HTTP 422 ablehnt")
    public void uploadAblehnen() {
        archiv.stubFor(post(urlPathEqualTo(ArchivClient.PFAD))
                .willReturn(aResponse().withStatus(422).withHeader("Content-Type", "application/problem+json")
                        .withBody("{\"status\":422,\"fehlercode\":\"DATEITYP_UNBEKANNT\","
                                + "\"detail\":\"Synthetische Datei abgelehnt\"}")));
    }

    @Wenn("das Archiv mit HTTP 429 antwortet")
    public void zuVieleAnfragen() {
        archiv.stubFor(post(urlPathEqualTo(ArchivClient.PFAD))
                .willReturn(aResponse().withStatus(429).withHeader("Content-Type", "application/problem+json")
                        .withHeader("Retry-After", "7200")
                        .withBody("{\"status\":429,\"fehlercode\":\"ARCHIV_NICHT_BEREIT\","
                                + "\"detail\":\"Bitte später erneut versuchen\"}")));
    }

    @Wenn("der Mac-Eingang die stabile Datei überträgt")
    public void stabileDateiUebertragen() throws IOException, InterruptedException {
        dienst.scannen(START);
        dienst.scannen(START.plusSeconds(1));
    }

    @Dann("liegt die Datei unter «{}»")
    public void dateiLiegtUnter(String relativ) throws IOException {
        assertThat(wurzel.resolve(relativ)).hasContent(PDF);
    }

    @Dann("enthält der Upload den Hinweis «{}» und die Quelle «{word}»")
    public void uploadFelder(String hinweis, String quelle) {
        String anfrage = archiv.getAllServeEvents().getFirst().getRequest().getBodyAsString();
        assertThat(feld(anfrage, "hinweis")).isEqualTo(hinweis);
        assertThat(feld(anfrage, "quelle")).isEqualTo(quelle);
    }

    @Dann("wird der Dateiname nur als Multipart-Dateiname gesendet")
    public void dateinameNurAlsDateiteil() {
        String anfrage = archiv.getAllServeEvents().getFirst().getRequest().getBodyAsString();
        assertThat(anfrage).contains("name=\"dateien\"; filename=\"Beleg.pdf\"");
        assertThat(feld(anfrage, "hinweis")).doesNotContain("Beleg.pdf");
    }

    @Dann("enthält weder die Protokollausgabe noch der LaunchAgent das Token")
    public void ohneTokenInProtokollUndLaunchAgent() throws IOException {
        assertThat(ausgabe.toString() + fehler).doesNotContain(AUTH);
        assertThat(Files.readString(launchAgent)).doesNotContain(AUTH);
    }

    @Dann("steht der Ablehnungscode und die Meldung in der Grunddatei")
    public void grunddateiEnthaeltFehler() throws IOException {
        Path grund = original.resolveSibling("fehler").resolve(original.getFileName() + ".grund.txt");
        assertThat(grund).hasContent("Synthetische Datei abgelehnt (422 DATEITYP_UNBEKANNT)"
                + System.lineSeparator());
    }

    @Dann("bleibt die Originaldatei mit ihrem Inhalt im Eingangsordner")
    public void originalBleibtLiegen() throws IOException {
        assertThat(original).hasContent(PDF);
    }

    @Wenn("das Archiv wieder verfügbar ist")
    public void archivWiederVerfuegbar() {
        archiv.verify(1, postRequestedFor(urlPathEqualTo(ArchivClient.PFAD)));
        archiv.resetAll();
        neuAnnehmen();
    }

    @Wenn("der Mac-Eingang später erneut scannt")
    public void spaeterScannen() throws IOException, InterruptedException {
        dienst.scannen(START.plusSeconds(3601));
        assertThat(original).hasContent(PDF);
        archiv.verify(0, postRequestedFor(urlPathEqualTo(ArchivClient.PFAD)));
        dienst.scannen(START.plusSeconds(7201));
        archiv.verify(1, postRequestedFor(urlPathEqualTo(ArchivClient.PFAD)));
    }

    private static String feld(String anfrage, String name) {
        int kopf = anfrage.indexOf("name=\"" + name + "\"");
        assertThat(kopf).isGreaterThanOrEqualTo(0);
        int start = anfrage.indexOf("\r\n\r\n", kopf) + 4;
        int ende = anfrage.indexOf("\r\n", start);
        return anfrage.substring(start, ende);
    }
}
