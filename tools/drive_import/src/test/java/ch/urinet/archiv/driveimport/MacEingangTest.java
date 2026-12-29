package ch.urinet.archiv.driveimport;

import com.github.tomakehurst.wiremock.WireMockServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.io.UncheckedIOException;
import java.net.URI;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.FileTime;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.containing;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

@Timeout(value = 30, unit = TimeUnit.SECONDS)
class MacEingangTest {

    private static final String AUTH = String.join("", "ua", "_", "123456789012", "_", "A".repeat(43));
    private static final Instant START = Instant.parse("2026-11-29T12:00:00Z");

    @TempDir
    Path temporaer;

    private WireMockServer archiv;
    private Path wurzel;
    private Path tokenDatei;
    private StringWriter aus;
    private StringWriter fehler;

    @BeforeEach
    void starten() throws IOException {
        archiv = new WireMockServer(0);
        archiv.start();
        wurzel = temporaer.resolve("UriNet-Archiv-Eingang");
        Files.createDirectories(wurzel.resolve("Rechnungen"));
        tokenDatei = temporaer.resolve("token");
        Files.writeString(tokenDatei, AUTH, StandardCharsets.UTF_8);
        Files.setPosixFilePermissions(tokenDatei, PosixFilePermissions.fromString("rw-------"));
        aus = new StringWriter();
        fehler = new StringWriter();
    }

    @AfterEach
    void stoppen() {
        archiv.stop();
    }

    private MacEingang dienst(long stabilitaet, Map<String, String> quellen) throws TokenDatei.Ungueltig {
        return dienst(wurzel, stabilitaet, quellen);
    }

    private MacEingang dienst(Path basis, long stabilitaet, Map<String, String> quellen)
            throws TokenDatei.Ungueltig {
        ArchivClient client = new ArchivClient(URI.create(archiv.baseUrl()), TokenDatei.lesen(tokenDatei), dauer -> { });
        return new MacEingang(basis, new MacEingang.Einstellungen(quellen, stabilitaet), client,
                Clock.fixed(START, ZoneId.of("Europe/Zurich")), dauer -> { },
                new PrintWriter(aus, true), new PrintWriter(fehler, true));
    }

    private MacEingang dienst(Path basis, long stabilitaet, Map<String, String> quellen,
                              MacEingang.DateiKopierer kopierer) throws TokenDatei.Ungueltig {
        ArchivClient client = new ArchivClient(URI.create(archiv.baseUrl()), TokenDatei.lesen(tokenDatei), dauer -> { });
        return new MacEingang(basis, new MacEingang.Einstellungen(quellen, stabilitaet), client,
                Clock.fixed(START, ZoneId.of("Europe/Zurich")), dauer -> { },
                new PrintWriter(aus, true), new PrintWriter(fehler, true), kopierer);
    }

    private Path datei(String ordner, String name) throws IOException {
        Path datei = wurzel.resolve(ordner).resolve(name);
        Files.writeString(datei, "%PDF-1.4\nsynthetisch\n%%EOF\n", StandardCharsets.UTF_8);
        return datei;
    }

    private void antwort(int status, String inhalt) {
        archiv.stubFor(post(urlPathEqualTo("/api/v1/dokumente"))
                .willReturn(aResponse().withStatus(status)
                        .withHeader("Content-Type", status >= 400 ? "application/problem+json" : "application/json")
                        .withBody(inhalt)));
    }

    private void zugangAntwort(int status) {
        archiv.stubFor(post(urlPathEqualTo("/api/v1/dokumente/pruefsummen"))
                .willReturn(aResponse().withStatus(status).withHeader("Content-Type", "application/json")
                        .withBody("{\"vorhanden\":[]}")));
    }

    private void tokenSchreiben(String token) {
        try {
            Files.writeString(tokenDatei, token, StandardCharsets.UTF_8);
            Files.setPosixFilePermissions(tokenDatei, PosixFilePermissions.fromString("rw-------"));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private void tokenLoeschen() {
        try {
            Files.delete(tokenDatei);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static Clock uhr(AtomicReference<Instant> jetzt) {
        return new Clock() {
            @Override
            public ZoneId getZone() {
                return ZoneId.of("Europe/Zurich");
            }

            @Override
            public Clock withZone(ZoneId zone) {
                return this;
            }

            @Override
            public Instant instant() {
                return jetzt.get();
            }
        };
    }

    private Path hochgeladen(Path basis, String dateiname) {
        return basis.resolve("hochgeladen").resolve(YearMonth.now().toString()).resolve(dateiname);
    }

    private void scannen(MacEingang dienst, Path datei) throws IOException, InterruptedException {
        dienst.scannen(START);
        dienst.scannen(START.plusSeconds(60));
        assertThat(datei).doesNotExist();
    }

    private String feld(String anfrage, String name) {
        int kopf = anfrage.indexOf("name=\"" + name + "\"");
        assertThat(kopf).isGreaterThanOrEqualTo(0);
        int start = anfrage.indexOf("\r\n\r\n", kopf) + 4;
        int ende = anfrage.indexOf("\r\n", start);
        return anfrage.substring(start, ende);
    }

    private String body() {
        return archiv.getAllServeEvents().getFirst().getRequest().getBodyAsString();
    }

    @Test
    void verwendetDreissigSekundenAlsStandardstabilitaet() throws Exception {
        assertThat(MacEingang.einstellungenLesen(temporaer.resolve("fehlt.properties")).stabilitaetSekunden())
                .isEqualTo(30);
    }

    @Test
    void wartetAufStabileDateiUndSendetOrdnerhinweisQuelleUndDateinameGetrennt() throws Exception {
        Path datei = datei("Rechnungen", "Beleg-1.pdf");
        antwort(202, "[{\"datei\":\"Beleg-1.pdf\",\"status\":\"NEU\",\"id\":\"d-1\"}]");
        Path konfiguration = temporaer.resolve("eingang.properties");
        Files.writeString(konfiguration, "stabilitaet-sekunden=30\nRechnungen=rechnungen\n");
        MacEingang.Einstellungen einstellungen = MacEingang.einstellungenLesen(konfiguration);
        MacEingang dienst = new MacEingang(wurzel, einstellungen,
                new ArchivClient(URI.create(archiv.baseUrl()), TokenDatei.lesen(tokenDatei), dauer -> { }),
                Clock.fixed(START, ZoneId.of("Europe/Zurich")), dauer -> { },
                new PrintWriter(aus, true), new PrintWriter(fehler, true));

        dienst.scannen(START);
        dienst.scannen(START.plusSeconds(29));
        archiv.verify(0, postRequestedFor(urlPathEqualTo("/api/v1/dokumente")));
        assertThat(datei).exists();

        dienst.scannen(START.plusSeconds(30));

        Path uebernommen = wurzel.resolve("hochgeladen/2026-11/Beleg-1.pdf");
        assertThat(uebernommen).hasContent("%PDF-1.4\nsynthetisch\n%%EOF\n");
        assertThat(body()).contains("filename=\"Beleg-1.pdf\"");
        assertThat(feld(body(), "hinweis")).isEqualTo("Mac-Eingang; Ordner: Rechnungen");
        assertThat(feld(body(), "quelle")).isEqualTo("rechnungen");
        assertThat(archiv.getAllServeEvents().getFirst().getRequest().getHeader("Authorization"))
                .isEqualTo("Bearer " + AUTH);
        assertThat(aus.toString() + fehler).doesNotContain(AUTH);
    }

    @Test
    void verschiebtDubletteUndVerwendetStandardquelleFuerDateienImWurzelordner() throws Exception {
        Path datei = wurzel.resolve("Beleg.pdf");
        Files.writeString(datei, "%PDF-1.4\nsynthetisch\n%%EOF\n", StandardCharsets.UTF_8);
        antwort(202, "[{\"datei\":\"Beleg.pdf\",\"status\":\"DUBLETTE\",\"meldung\":\"bereits vorhanden\"}]");

        scannen(dienst(1, Map.of()), datei);

        assertThat(wurzel.resolve("hochgeladen/2026-11/Beleg.pdf")).exists();
        assertThat(feld(body(), "hinweis")).isEqualTo("Mac-Eingang");
        assertThat(feld(body(), "quelle")).isEqualTo(MacEingang.STANDARD_QUELLE);
    }

    @Test
    void verschiebtAbgelehnteDateiMitCodeUndMeldungNachFehler() throws Exception {
        Path datei = datei("Rechnungen", "Unbekannt.pdf");
        antwort(202, "[{\"datei\":\"Unbekannt.pdf\",\"status\":\"ABGELEHNT\",\"fehler\":"
                + "{\"status\":415,\"fehlercode\":\"DATEITYP_UNBEKANNT\","
                + "\"detail\":\"Dateityp nicht unterstützt\"}}]");

        scannen(dienst(1, Map.of()), datei);

        Path verschoben = wurzel.resolve("Rechnungen/fehler/Unbekannt.pdf");
        assertThat(verschoben).exists();
        assertThat(verschoben.resolveSibling("Unbekannt.pdf.grund.txt"))
                .hasContent("Dateityp nicht unterstützt (415 DATEITYP_UNBEKANNT)" + System.lineSeparator());
        assertThat(aus.toString() + fehler).doesNotContain(AUTH);
    }

    @Test
    void verschiebtDirekteVierhundertAntwortNachFehler() throws Exception {
        Path datei = datei("Rechnungen", "Ungueltig.pdf");
        antwort(422, "{\"status\":422,\"fehlercode\":\"PFLICHTFELD_FEHLT\","
                + "\"detail\":\"Pflichtfeld fehlt\"}");

        scannen(dienst(1, Map.of()), datei);

        Path verschoben = wurzel.resolve("Rechnungen/fehler/Ungueltig.pdf");
        assertThat(verschoben).exists();
        assertThat(verschoben.resolveSibling("Ungueltig.pdf.grund.txt"))
                .hasContent("Pflichtfeld fehlt (422 PFLICHTFELD_FEHLT)" + System.lineSeparator());
    }

    @Test
    void behandelt413OhneFehlercodeAlsAbgelehntStattErneutZuHochzuladen() throws Exception {
        Path datei = datei("Rechnungen", "ZuGross.pdf");
        antwort(413, "{\"status\":413,\"title\":\"Request Entity Too Large\"}");

        scannen(dienst(1, Map.of()), datei);

        Path abgelehnt = wurzel.resolve("Rechnungen/fehler/ZuGross.pdf");
        assertThat(abgelehnt).exists();
        assertThat(abgelehnt.resolveSibling("ZuGross.pdf.grund.txt"))
                .hasContent("Die Stelle vor dem Archiv hat den Upload wegen der Dateigrösse abgelehnt (HTTP 413)."
                        + System.lineSeparator());
        archiv.verify(1, postRequestedFor(urlPathEqualTo("/api/v1/dokumente")));
    }

    @Test
    void wiederholtVoruebergehendenServerfehlerWeiterhin() throws Exception {
        Path datei = datei("Rechnungen", "Spaeter.pdf");
        antwort(503, "{\"status\":503,\"fehlercode\":\"ARCHIV_NICHT_BEREIT\"}");

        MacEingang dienst = dienst(1, Map.of());
        dienst.scannen(START);
        dienst.scannen(START.plusSeconds(1));

        assertThat(datei).exists();
        assertThat(wurzel.resolve("Rechnungen/fehler/Spaeter.pdf")).doesNotExist();
        archiv.verify(ArchivClient.MAX_VERSUCHE, postRequestedFor(urlPathEqualTo("/api/v1/dokumente")));
    }

    @Test
    void prueftDiePruefsummeVorErneutemVerschieben() throws Exception {
        Path datei = datei("Rechnungen", "Angenommen.pdf");
        antwort(202, "[{\"datei\":\"Angenommen.pdf\",\"status\":\"NEU\"}]");
        AtomicInteger verschiebeVersuche = new AtomicInteger();
        AtomicInteger pruefsummenDerQuelldatei = new AtomicInteger();
        AtomicInteger pruefsummenDerArbeitskopie = new AtomicInteger();
        ArchivClient client = new ArchivClient(URI.create(archiv.baseUrl()),
                TokenDatei.lesen(tokenDatei), dauer -> { });
        MacEingang dienst = new MacEingang(wurzel, new MacEingang.Einstellungen(Map.of(), 1), client,
                Clock.fixed(START, ZoneId.of("Europe/Zurich")), dauer -> { },
                new PrintWriter(aus, true), new PrintWriter(fehler, true),
                (quelle, ziel) -> Files.copy(quelle, ziel, java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                        java.nio.file.LinkOption.NOFOLLOW_LINKS),
                (quelle, ziel) -> {
                    if (verschiebeVersuche.getAndIncrement() == 0) {
                        throw new IOException("synthetischer Verschiebefehler");
                    }
                    Files.move(quelle, ziel);
                },
                (notiz, grund) -> Files.writeString(notiz, grund),
                dateiZumPruefen -> {
                    if (dateiZumPruefen.equals(datei)) {
                        pruefsummenDerQuelldatei.incrementAndGet();
                    } else {
                        pruefsummenDerArbeitskopie.incrementAndGet();
                    }
                    return ArchivClient.sha256(dateiZumPruefen);
                },
                () -> client);

        dienst.scannen(START);
        dienst.scannen(START.plusSeconds(1));
        dienst.scannen(START.plusSeconds(2));
        dienst.scannen(START.plusSeconds(10));
        dienst.scannen(START.plusSeconds(11));

        assertThat(wurzel.resolve("hochgeladen/2026-11/Angenommen.pdf")).exists();
        assertThat(pruefsummenDerQuelldatei).hasValue(1);
        assertThat(pruefsummenDerArbeitskopie).hasValue(1);
        assertThat(verschiebeVersuche).hasValue(2);
        archiv.verify(1, postRequestedFor(urlPathEqualTo("/api/v1/dokumente")));
    }

    @Test
    void laedtGeaenderteFassungBeiGleicherGroesseUndAenderungszeitErneutHoch() throws Exception {
        record Fall(String name, int ersterStatus, String ersterGrund) {
        }
        for (Fall fall : List.of(
                new Fall("Angenommen.pdf", 202, "[{\"datei\":\"Angenommen.pdf\",\"status\":\"NEU\"}]"),
                new Fall("Abgelehnt.pdf", 422, "{\"status\":422,\"fehlercode\":\"PFLICHTFELD_FEHLT\","
                        + "\"detail\":\"Synthetischer Ablehnungsgrund\"}"))) {
            archiv.resetAll();
            Path basis = temporaer.resolve(fall.name());
            Path ordner = basis.resolve("Rechnungen");
            Files.createDirectories(ordner);
            Path datei = ordner.resolve(fall.name());
            String alteFassung = "%PDF-1.4\nsynthetisch alt\n%%EOF\n";
            String neueFassung = "%PDF-1.4\nsynthetisch neu\n%%EOF\n";
            Files.writeString(datei, alteFassung, StandardCharsets.UTF_8);
            FileTime aenderungszeit = Files.getLastModifiedTime(datei);
            archiv.stubFor(post(urlPathEqualTo("/api/v1/dokumente"))
                    .inScenario("geänderte-fassung")
                    .whenScenarioStateIs(com.github.tomakehurst.wiremock.stubbing.Scenario.STARTED)
                    .willSetStateTo("wiederholung")
                    .willReturn(aResponse().withStatus(fall.ersterStatus())
                            .withHeader("Content-Type", "application/problem+json").withBody(fall.ersterGrund())));
            archiv.stubFor(post(urlPathEqualTo("/api/v1/dokumente"))
                    .inScenario("geänderte-fassung")
                    .whenScenarioStateIs("wiederholung")
                    .willReturn(aResponse().withStatus(202).withHeader("Content-Type", "application/json")
                            .withBody("[{\"datei\":\"" + fall.name() + "\",\"status\":\"NEU\"}]")));
            AtomicInteger verschiebeVersuche = new AtomicInteger();
            AtomicInteger quellpruefungen = new AtomicInteger();
            ArchivClient client = new ArchivClient(URI.create(archiv.baseUrl()),
                    TokenDatei.lesen(tokenDatei), dauer -> { });
            MacEingang dienst = new MacEingang(basis, new MacEingang.Einstellungen(Map.of(), 1), client,
                    Clock.fixed(START, ZoneId.of("Europe/Zurich")), dauer -> { },
                    new PrintWriter(aus, true), new PrintWriter(fehler, true),
                    (quelle, ziel) -> Files.copy(quelle, ziel,
                            java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                            java.nio.file.LinkOption.NOFOLLOW_LINKS),
                    (quelle, ziel) -> {
                        if (verschiebeVersuche.getAndIncrement() == 0) {
                            throw new IOException("synthetischer Verschiebefehler");
                        }
                        Files.move(quelle, ziel);
                    },
                    (notiz, grund) -> Files.writeString(notiz, grund),
                    dateiZumPruefen -> {
                        if (dateiZumPruefen.equals(datei)) {
                            quellpruefungen.incrementAndGet();
                        }
                        return ArchivClient.sha256(dateiZumPruefen);
                    },
                    () -> client);

            dienst.scannen(START);
            dienst.scannen(START.plusSeconds(1));
            Files.writeString(datei, neueFassung, StandardCharsets.UTF_8);
            Files.setLastModifiedTime(datei, aenderungszeit);

            assertThat(Files.size(datei)).isEqualTo(alteFassung.length());
            assertThat(Files.getLastModifiedTime(datei)).isEqualTo(aenderungszeit);
            dienst.scannen(START.plusSeconds(11));

            assertThat(quellpruefungen).hasValue(1);
            assertThat(verschiebeVersuche).hasValue(2);
            assertThat(datei).doesNotExist();
            assertThat(basis.resolve("hochgeladen/2026-11").resolve(fall.name()))
                    .hasContent(neueFassung);
            List<String> anfragen = archiv.getAllServeEvents().stream()
                    .map(ereignis -> ereignis.getRequest().getBodyAsString()).toList();
            assertThat(anfragen).hasSize(2)
                    .anyMatch(inhalt -> inhalt.contains(alteFassung))
                    .anyMatch(inhalt -> inhalt.contains(neueFassung));
        }
    }

    @Test
    void meldetZielUndGrundWennNotizNachVerschiebenNichtGeschriebenWird() throws Exception {
        String dateiname = "Abgelehnt\u202E.pdf";
        String bereinigterDateiname = "Abgelehnt .pdf";
        Path datei = datei("Rechnungen", dateiname);
        antwort(422, "{\"status\":422,\"fehlercode\":\"PFLICHTFELD_FEHLT\","
                + "\"detail\":\"" + dateiname + ", " + bereinigterDateiname + ": Synthetischer Ablehnungsgrund\"}");
        ArchivClient client = new ArchivClient(URI.create(archiv.baseUrl()),
                TokenDatei.lesen(tokenDatei), dauer -> { });
        MacEingang dienst = new MacEingang(wurzel, new MacEingang.Einstellungen(Map.of(), 1), client,
                Clock.fixed(START, ZoneId.of("Europe/Zurich")), dauer -> { },
                new PrintWriter(aus, true), new PrintWriter(fehler, true),
                (quelle, ziel) -> Files.copy(quelle, ziel, java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                        java.nio.file.LinkOption.NOFOLLOW_LINKS),
                Files::move,
                (notiz, grund) -> { throw new IOException("synthetischer Notizfehler"); },
                () -> client);

        dienst.scannen(START);
        dienst.scannen(START.plusSeconds(1));

        Path ziel = wurzel.resolve("Rechnungen/fehler").resolve(dateiname);
        assertThat(datei).doesNotExist();
        assertThat(ziel).exists();
        assertThat(ziel.resolveSibling(dateiname + ".grund.txt")).doesNotExist();
        assertThat(fehler.toString()).contains("Synthetischer Ablehnungsgrund")
                .doesNotContain(ziel.toString(), dateiname, bereinigterDateiname, "synthetischer Notizfehler");
        archiv.verify(1, postRequestedFor(urlPathEqualTo("/api/v1/dokumente")));
    }

    @Test
    void versuchtNachJedemEndgueltigenErgebnisNurDasVerschiebenErneut() throws Exception {
        record Fall(String name, int status, String inhalt, boolean abgelehnt) { }
        List<Fall> faelle = List.of(
                new Fall("Angenommen.pdf", 202, "[{\"datei\":\"Angenommen.pdf\",\"status\":\"NEU\"}]", false),
                new Fall("Dublette.pdf", 202, "[{\"datei\":\"Dublette.pdf\",\"status\":\"DUBLETTE\"}]", false),
                new Fall("ZuGross.pdf", 413,
                        "{\"status\":413,\"fehlercode\":\"DATEI_ZU_GROSS\",\"detail\":\"Zu gross\"}", true),
                new Fall("FalscherTyp.pdf", 415,
                        "{\"status\":415,\"fehlercode\":\"DATEITYP_UNBEKANNT\",\"detail\":\"Falscher Typ\"}", true),
                new Fall("Ungueltig.pdf", 422,
                        "{\"status\":422,\"fehlercode\":\"PFLICHTFELD_FEHLT\",\"detail\":\"Ungueltig\"}", true));

        for (Fall fall : faelle) {
            archiv.resetAll();
            Path basis = temporaer.resolve("endgueltig-" + fall.name());
            Path ordner = basis.resolve("Rechnungen");
            Files.createDirectories(ordner);
            Path datei = ordner.resolve(fall.name());
            Files.writeString(datei, "%PDF-1.4\nsynthetisch\n%%EOF\n", StandardCharsets.UTF_8);
            antwort(fall.status(), fall.inhalt());
            AtomicInteger verschiebeVersuche = new AtomicInteger();
            MacEingang.DateiVerschieber verschieber = (quelle, ziel) -> {
                if (verschiebeVersuche.getAndIncrement() == 0) {
                    throw new IOException("synthetisch gescheitert");
                }
                Files.move(quelle, ziel);
            };
            ArchivClient client = new ArchivClient(URI.create(archiv.baseUrl()),
                    TokenDatei.lesen(tokenDatei), dauer -> { });
            MacEingang dienst = new MacEingang(basis, new MacEingang.Einstellungen(Map.of(), 1), client,
                    Clock.fixed(START, ZoneId.of("Europe/Zurich")), dauer -> { },
                    new PrintWriter(aus, true), new PrintWriter(fehler, true),
                    (quelle, ziel) -> Files.copy(quelle, ziel, java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                            java.nio.file.LinkOption.NOFOLLOW_LINKS),
                    verschieber, () -> client);

            dienst.scannen(START);
            dienst.scannen(START.plusSeconds(1));
            assertThat(datei).exists();
            archiv.verify(1, postRequestedFor(urlPathEqualTo("/api/v1/dokumente")));
            dienst.scannen(START.plusSeconds(10));
            archiv.verify(1, postRequestedFor(urlPathEqualTo("/api/v1/dokumente")));
            dienst.scannen(START.plusSeconds(11));

            assertThat(verschiebeVersuche).hasValue(2);
            archiv.verify(1, postRequestedFor(urlPathEqualTo("/api/v1/dokumente")));
            if (fall.abgelehnt()) {
                assertThat(basis.resolve("Rechnungen/fehler").resolve(fall.name())).exists();
                assertThat(basis.resolve("Rechnungen/fehler").resolve(fall.name() + ".grund.txt")).exists();
            } else {
                assertThat(basis.resolve("hochgeladen/2026-11").resolve(fall.name())).exists();
            }
        }
    }

    @Test
    void haeltBei401Und403AnUndLaesstAlleDateienUnveraendert() throws Exception {
        for (int status : List.of(401, 403)) {
            archiv.resetAll();
            Path erste = datei("Rechnungen", "A-Beleg.pdf");
            Path zweite = datei("Rechnungen", "B-Beleg.pdf");
            antwort(status, "");
            MacEingang dienst = dienst(1, Map.of());
            dienst.scannen(START);

            assertThatCode(() -> dienst.scannen(START.plusSeconds(60))).isInstanceOf(IOException.class);

            assertThat(erste).exists();
            assertThat(zweite).exists();
            assertThat(wurzel.resolve("Rechnungen/fehler")).doesNotExist();
            archiv.verify(1, postRequestedFor(urlPathEqualTo("/api/v1/dokumente")));
            assertThat(aus.toString() + fehler).doesNotContain(AUTH);
            StringWriter statusAusgabe = new StringWriter();
            MacEingang.status(wurzel, temporaer.resolve("config"), temporaer.resolve("agent"),
                    new PrintWriter(statusAusgabe, true));
            assertThat(statusAusgabe.toString()).contains("Mac-Eingang: angehalten", "HTTP " + status)
                    .doesNotContain(AUTH);
        }
    }

    @Test
    void verarbeitetWeitereDateienTrotzEinesLokalenDateifehlers() throws Exception {
        Path erste = datei("Rechnungen", "A-Fehler.pdf");
        Path zweite = datei("Rechnungen", "B-Funktioniert.pdf");
        antwort(202, "[{\"datei\":\"B-Funktioniert.pdf\",\"status\":\"NEU\"}]");
        MacEingang.DateiKopierer kopierer = (quelle, ziel) -> {
            if (quelle.getFileName().toString().equals("A-Fehler.pdf")) {
                throw new IOException("synthetischer Dateifehler");
            }
            Files.copy(quelle, ziel, java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                    java.nio.file.LinkOption.NOFOLLOW_LINKS);
        };
        MacEingang dienst = dienst(wurzel, 1, Map.of(), kopierer);

        dienst.scannen(START);
        dienst.scannen(START.plusSeconds(1));

        assertThat(erste).exists();
        assertThat(wurzel.resolve("hochgeladen/2026-11/B-Funktioniert.pdf")).exists();
        archiv.verify(1, postRequestedFor(urlPathEqualTo("/api/v1/dokumente")));
        assertThat(fehler.toString()).contains("Eine Datei konnte nicht verarbeitet werden")
                .doesNotContain("synthetischer Dateifehler", AUTH);
    }

    @Test
    void verschiebtNachUploadfehlerOhneErneutenUploadMitWachsendemAbstand() throws Exception {
        Path erste = datei("Rechnungen", "A-Blockiert.pdf");
        Path zweite = datei("Rechnungen", "B-Funktioniert.pdf");
        Path hochgeladen = wurzel.resolve("hochgeladen");
        Files.createDirectories(hochgeladen);
        Path blockierung = hochgeladen.resolve("2026-11");
        Files.writeString(blockierung, "synthetische Blockierung");
        antwort(202, "[{\"datei\":\"Beleg.pdf\",\"status\":\"NEU\"}]");
        MacEingang dienst = dienst(1, Map.of());

        dienst.scannen(START);
        dienst.scannen(START.plusSeconds(1));
        assertThat(erste).exists();
        assertThat(zweite).exists();
        archiv.verify(2, postRequestedFor(urlPathEqualTo("/api/v1/dokumente")));
        assertThat(fehler.toString()).contains("Archiv-Ergebnis ist endgültig", "wachsendem Abstand");

        dienst.scannen(START.plusSeconds(10));
        assertThat(erste).exists();
        assertThat(zweite).exists();
        archiv.verify(2, postRequestedFor(urlPathEqualTo("/api/v1/dokumente")));

        dienst.scannen(START.plusSeconds(11));
        dienst.scannen(START.plusSeconds(30));
        archiv.verify(2, postRequestedFor(urlPathEqualTo("/api/v1/dokumente")));
        dienst.scannen(START.plusSeconds(31));
        dienst.scannen(START.plusSeconds(70));
        assertThat(erste).exists();
        assertThat(zweite).exists();
        archiv.verify(2, postRequestedFor(urlPathEqualTo("/api/v1/dokumente")));

        Files.delete(blockierung);
        dienst.scannen(START.plusSeconds(71));

        assertThat(wurzel.resolve("hochgeladen/2026-11/A-Blockiert.pdf")).exists();
        assertThat(wurzel.resolve("hochgeladen/2026-11/B-Funktioniert.pdf")).exists();
        archiv.verify(2, postRequestedFor(urlPathEqualTo("/api/v1/dokumente")));
    }

    @Test
    void geaenderterInhaltNachAngenommenemUploadWirdNeuUebertragen() throws Exception {
        Path datei = datei("Rechnungen", "Aendernd.pdf");
        Path hochgeladen = wurzel.resolve("hochgeladen");
        Files.createDirectories(hochgeladen);
        Files.writeString(hochgeladen.resolve("2026-11"), "synthetische Blockierung");
        antwort(202, "[{\"datei\":\"Aendernd.pdf\",\"status\":\"NEU\"}]");
        MacEingang dienst = dienst(1, Map.of());

        dienst.scannen(START);
        dienst.scannen(START.plusSeconds(1));
        Files.writeString(datei, "%PDF-1.4\nneue synthetische Fassung\n%%EOF\n", StandardCharsets.UTF_8);
        dienst.scannen(START.plusSeconds(2));
        dienst.scannen(START.plusSeconds(3));

        assertThat(datei).exists();
        List<String> anfragen = archiv.getAllServeEvents().stream()
                .map(ereignis -> ereignis.getRequest().getBodyAsString()).toList();
        assertThat(anfragen).hasSize(2)
                .anyMatch(inhalt -> inhalt.contains("synthetisch")
                        && !inhalt.contains("neue synthetische Fassung"))
                .anyMatch(inhalt -> inhalt.contains("neue synthetische Fassung"));
    }

    @Test
    void loeschtAngehaltenenZustandNachErfolgreichemZugang() throws Exception {
        Path datei = datei("Rechnungen", "Zugang.pdf");
        antwort(401, "");
        MacEingang dienst = dienst(1, Map.of());
        dienst.scannen(START);
        assertThatCode(() -> dienst.scannen(START.plusSeconds(60))).isInstanceOf(IOException.class);

        archiv.resetAll();
        antwort(202, "[{\"datei\":\"Zugang.pdf\",\"status\":\"NEU\"}]");
        dienst.scannen(START.plusSeconds(120));

        assertThat(datei).doesNotExist();
        StringWriter statusAusgabe = new StringWriter();
        MacEingang.status(wurzel, temporaer.resolve("config"), temporaer.resolve("agent"),
                new PrintWriter(statusAusgabe, true));
        assertThat(statusAusgabe.toString()).doesNotContain("Mac-Eingang: angehalten", "HTTP 401");
    }

    @Test
    void entferntAngehaltenenZustandNachZugangstestAuchBeiLeeremEingang() throws Exception {
        Path statusordner = wurzel.resolve(".mac-eingang-status");
        Files.createDirectories(statusordner);
        Path zugangszustand = statusordner.resolve("angehalten");
        Files.writeString(zugangszustand, "401\n" + START.plusSeconds(60) + "\n", StandardCharsets.UTF_8);
        archiv.stubFor(post(urlPathEqualTo("/api/v1/dokumente/pruefsummen"))
                .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "application/json")
                        .withBody("{\"vorhanden\":[]}")));
        ArchivClient client = new ArchivClient(URI.create(archiv.baseUrl()),
                TokenDatei.lesen(tokenDatei), dauer -> { });
        MacEingang dienst = new MacEingang(wurzel, new MacEingang.Einstellungen(Map.of(), 1), client,
                Clock.fixed(START, ZoneId.of("Europe/Zurich")),
                dauer -> { throw new InterruptedException("synthetischer Testabschluss"); },
                new PrintWriter(aus, true), new PrintWriter(fehler, true));

        try {
            dienst.starten();
        } finally {
            Thread.interrupted();
        }

        assertThat(zugangszustand).doesNotExist();
        archiv.verify(1, postRequestedFor(urlPathEqualTo("/api/v1/dokumente/pruefsummen")));
        archiv.verify(0, postRequestedFor(urlPathEqualTo("/api/v1/dokumente")));
    }

    @Test
    void behaeltAngehaltenenZustandBeiBestaetigtemUnveraendertemTokenSolangeDateiWartet() throws Exception {
        Path datei = datei("Rechnungen", "Wartet.pdf");
        antwort(401, "");
        Path statusordner = wurzel.resolve(".mac-eingang-status");
        zugangAntwort(200);
        ArchivClient client = new ArchivClient(URI.create(archiv.baseUrl()),
                TokenDatei.lesen(tokenDatei), dauer -> { });
        MacEingang dienst = new MacEingang(wurzel, new MacEingang.Einstellungen(Map.of(), 1), client,
                Clock.fixed(START, ZoneId.of("Europe/Zurich")),
                dauer -> { throw new InterruptedException("synthetischer Testabschluss"); },
                new PrintWriter(aus, true), new PrintWriter(fehler, true),
                () -> new ArchivClient(URI.create(archiv.baseUrl()), TokenDatei.lesen(tokenDatei), dauer -> { }));

        dienst.scannen(START);
        assertThatCode(() -> dienst.scannen(START.plusSeconds(1))).isInstanceOf(IOException.class);
        Path zugangszustand = statusordner.resolve("angehalten");
        assertThat(zugangszustand).exists();

        try {
            dienst.starten();
        } finally {
            Thread.interrupted();
        }

        assertThat(zugangszustand).exists();
        assertThat(datei).exists();
        archiv.verify(1, postRequestedFor(urlPathEqualTo("/api/v1/dokumente")));
        archiv.verify(1, postRequestedFor(urlPathEqualTo("/api/v1/dokumente/pruefsummen"))
                .withHeader("Authorization", equalTo("Bearer " + AUTH)));
    }

    @Test
    void behaeltAngehaltenenZustandWennZugangstestWeiterhinFehlschlaegt() throws Exception {
        Path statusordner = wurzel.resolve(".mac-eingang-status");
        Files.createDirectories(statusordner);
        Path zugangszustand = statusordner.resolve("angehalten");
        Files.writeString(zugangszustand, "403\n" + START.plusSeconds(60) + "\n", StandardCharsets.UTF_8);
        archiv.stubFor(post(urlPathEqualTo("/api/v1/dokumente/pruefsummen"))
                .willReturn(aResponse().withStatus(403)));
        ArchivClient client = new ArchivClient(URI.create(archiv.baseUrl()),
                TokenDatei.lesen(tokenDatei), dauer -> { });
        MacEingang dienst = new MacEingang(wurzel, new MacEingang.Einstellungen(Map.of(), 1), client,
                Clock.fixed(START, ZoneId.of("Europe/Zurich")),
                dauer -> { throw new InterruptedException("synthetischer Testabschluss"); },
                new PrintWriter(aus, true), new PrintWriter(fehler, true));

        try {
            dienst.starten();
        } finally {
            Thread.interrupted();
        }

        assertThat(zugangszustand).exists();
        StringWriter statusAusgabe = new StringWriter();
        MacEingang.status(wurzel, temporaer.resolve("config"), temporaer.resolve("agent"),
                new PrintWriter(statusAusgabe, true));
        assertThat(statusAusgabe.toString()).contains("Mac-Eingang: angehalten (HTTP 403)");
        archiv.verify(1, postRequestedFor(urlPathEqualTo("/api/v1/dokumente/pruefsummen")));
        archiv.verify(0, postRequestedFor(urlPathEqualTo("/api/v1/dokumente")));
    }

    @Test
    void statusNenntNaechstenZugangsversuchUndSofortpruefungNachNeuladen() throws Exception {
        Path statusordner = wurzel.resolve(".mac-eingang-status");
        Files.createDirectories(statusordner);
        Files.writeString(statusordner.resolve("angehalten"),
                "401\n" + Instant.parse("2030-11-29T12:01:00Z") + "\n", StandardCharsets.UTF_8);
        StringWriter statusAusgabe = new StringWriter();

        MacEingang.status(wurzel, temporaer.resolve("config"), temporaer.resolve("agent"),
                new PrintWriter(statusAusgabe, true));

        assertThat(statusAusgabe.toString()).contains("Nächster Zugangsversuch: 29.11.2030 13:01:00 Uhr "
                + "(Europe/Zurich).", "Dienst neu laden prüft den Zugang sofort.");
    }

    @Test
    void statusNenntKeinenVergangenenZugangsversuchWennDerDienstGestopptIst() throws Exception {
        Path statusordner = wurzel.resolve(".mac-eingang-status");
        Files.createDirectories(statusordner);
        Files.writeString(statusordner.resolve("angehalten"),
                "403\n" + Instant.parse("2026-11-29T12:01:00Z") + "\n", StandardCharsets.UTF_8);
        StringWriter statusAusgabe = new StringWriter();

        MacEingang.status(wurzel, temporaer.resolve("config"), temporaer.resolve("agent"),
                new PrintWriter(statusAusgabe, true));

        assertThat(statusAusgabe.toString()).contains("Nächster Zugangsversuch: beim nächsten Prüfversuch.")
                .doesNotContain("29.11.2026 13:01:00");
    }

    @Test
    void raeumtBeimStartNurEigeneArbeitskopienImEigenenArbeitsordnerAuf() throws Exception {
        Path arbeitsordner = wurzel.resolve(".arbeitskopien");
        Files.createDirectories(arbeitsordner.resolve("unterordner"));
        Path eigeneKopie = arbeitsordner.resolve("mac-eingang-abgebrochen.upload");
        Path fremdeDatei = arbeitsordner.resolve("andere-datei.upload");
        Path anderesFormat = arbeitsordner.resolve("mac-eingang-abgebrochen.tmp");
        Path unterordnerKopie = arbeitsordner.resolve("unterordner/mac-eingang-andere.upload");
        Files.writeString(eigeneKopie, "synthetische Arbeitskopie");
        Files.writeString(fremdeDatei, "fremde Datei");
        Files.writeString(anderesFormat, "anderes Format");
        Files.writeString(unterordnerKopie, "verschachtelte Datei");
        ArchivClient client = new ArchivClient(URI.create(archiv.baseUrl()),
                TokenDatei.lesen(tokenDatei), dauer -> { });
        MacEingang dienst = new MacEingang(wurzel, new MacEingang.Einstellungen(Map.of(), 1), client,
                Clock.fixed(START, ZoneId.of("Europe/Zurich")),
                dauer -> { throw new InterruptedException("synthetischer Testabschluss"); },
                new PrintWriter(aus, true), new PrintWriter(fehler, true));

        try {
            dienst.starten();
        } finally {
            Thread.interrupted();
        }

        assertThat(eigeneKopie).doesNotExist();
        assertThat(fremdeDatei).hasContent("fremde Datei");
        assertThat(anderesFormat).hasContent("anderes Format");
        assertThat(unterordnerKopie).hasContent("verschachtelte Datei");
        archiv.verify(0, postRequestedFor(urlPathEqualTo("/api/v1/dokumente")));
    }

    @Test
    void symbolischerLinkImArbeitsordnerBleibtBeimAufraeumenUnberuehrt() throws Exception {
        Path arbeitsordner = wurzel.resolve(".arbeitskopien");
        Files.createDirectories(arbeitsordner);
        Path ziel = temporaer.resolve("linkziel");
        Path link = arbeitsordner.resolve("mac-eingang-link.upload");
        Files.writeString(ziel, "synthetisches Linkziel");
        Files.createSymbolicLink(link, ziel);
        ArchivClient client = new ArchivClient(URI.create(archiv.baseUrl()),
                TokenDatei.lesen(tokenDatei), dauer -> { });
        MacEingang dienst = new MacEingang(wurzel, new MacEingang.Einstellungen(Map.of(), 1), client,
                Clock.fixed(START, ZoneId.of("Europe/Zurich")),
                dauer -> { throw new InterruptedException("synthetischer Testabschluss"); },
                new PrintWriter(aus, true), new PrintWriter(fehler, true));

        try {
            dienst.starten();
        } finally {
            Thread.interrupted();
        }

        assertThat(Files.isSymbolicLink(link)).isTrue();
        assertThat(ziel).hasContent("synthetisches Linkziel");
        archiv.verify(0, postRequestedFor(urlPathEqualTo("/api/v1/dokumente")));
    }

    @Test
    void nichtLoeschbareArbeitskopieVerhindertDenDienststartNicht() throws Exception {
        Path arbeitsordner = wurzel.resolve(".arbeitskopien");
        Files.createDirectories(arbeitsordner);
        Path arbeitskopie = arbeitsordner.resolve("mac-eingang-geschuetzt.upload");
        Files.writeString(arbeitskopie, "synthetische Arbeitskopie");
        var berechtigungen = Files.getPosixFilePermissions(arbeitsordner);
        Files.setPosixFilePermissions(arbeitsordner, PosixFilePermissions.fromString("r-x------"));
        ArchivClient client = new ArchivClient(URI.create(archiv.baseUrl()),
                TokenDatei.lesen(tokenDatei), dauer -> { });
        MacEingang dienst = new MacEingang(wurzel, new MacEingang.Einstellungen(Map.of(), 1), client,
                Clock.fixed(START, ZoneId.of("Europe/Zurich")),
                dauer -> { throw new InterruptedException("synthetischer Testabschluss"); },
                new PrintWriter(aus, true), new PrintWriter(fehler, true));

        try {
            assertThatCode(dienst::starten).doesNotThrowAnyException();
        } finally {
            Thread.interrupted();
            Files.setPosixFilePermissions(arbeitsordner, berechtigungen);
        }

        assertThat(arbeitskopie).exists();
        assertThat(fehler.toString()).contains("Eine Arbeitskopie konnte nicht bereinigt werden")
                .contains("der Dienst läuft weiter");
    }

    @Test
    void macBefehlLaeuftBeiAbgelehntemTokenMitAutomatischerPruefungWeiter() throws Exception {
        String altesHome = System.getProperty("user.home");
        Path home = temporaer.resolve("home");
        Path konfiguration = home.resolve(".config/urinet-archiv/eingang.properties");
        Files.createDirectories(konfiguration.getParent());
        Files.writeString(konfiguration, "stabilitaet-sekunden=1\n");
        Path macWurzel = temporaer.resolve("Mac-Eingang");
        Files.createDirectories(macWurzel.resolve("Rechnungen"));
        Path datei = macWurzel.resolve("Rechnungen/Beleg.pdf");
        Files.writeString(datei, "%PDF-1.4\nsynthetisch\n%%EOF\n", StandardCharsets.UTF_8);
        String neuesToken = String.join("", "ua", "_", "987654321098", "_", "B".repeat(43));
        archiv.stubFor(post(urlPathEqualTo("/api/v1/dokumente"))
                .inScenario("zugang")
                .whenScenarioStateIs(com.github.tomakehurst.wiremock.stubbing.Scenario.STARTED)
                .willSetStateTo("gueltig")
                .willReturn(aResponse().withStatus(401)));
        archiv.stubFor(post(urlPathEqualTo("/api/v1/dokumente"))
                .inScenario("zugang")
                .whenScenarioStateIs("gueltig")
                .willReturn(aResponse().withStatus(202).withHeader("Content-Type", "application/json")
                        .withBody("[{\"datei\":\"Beleg.pdf\",\"status\":\"NEU\"}]")));
        zugangAntwort(200);
        AtomicInteger warten = new AtomicInteger();
        Path launchAgent = temporaer.resolve("agent.plist");
        Files.writeString(launchAgent, "synthetische plist");
        StringWriter statusWaehrendLauf = new StringWriter();
        try {
            System.setProperty("user.home", home.toString());

            int code = DriveImport.ausfuehren(new PrintWriter(aus, true), new PrintWriter(fehler, true),
                    Map.of(), dauer -> {
                        if (warten.getAndIncrement() == 0) {
                            Thread.sleep(1100);
                        } else if (warten.get() == 2) {
                            assertThat(dauer).isEqualTo(Duration.ofMinutes(1));
                            MacEingang.status(macWurzel, temporaer.resolve("config"), launchAgent,
                                    new PrintWriter(statusWaehrendLauf, true));
                            tokenSchreiben(neuesToken);
                        } else {
                            throw new InterruptedException("Begrenzung des Tests");
                        }
                    }, "eingang", "starten", "--ordner", macWurzel.toString(),
                    "--token-datei", tokenDatei.toString(), "--archiv", archiv.baseUrl());

            assertThat(code).as(aus.toString() + fehler.toString()).isZero();
            assertThat(datei).doesNotExist();
            assertThat(hochgeladen(macWurzel, "Beleg.pdf"))
                    .as(aus.toString() + fehler.toString()).exists();
            assertThat(macWurzel.resolve("Rechnungen/fehler")).doesNotExist();
            assertThat((aus.toString() + fehler).toLowerCase(java.util.Locale.ROOT))
                    .contains("token", "import", "nächster prüfversuch", "neu gelesen")
                    .doesNotContain(AUTH, neuesToken);
            assertThat(statusWaehrendLauf.toString())
                    .contains("Mac-Eingang: angehalten (HTTP 401)", "Token-Datei neu", "wartet er weiter",
                            "kein Neustart nötig");
            List<String> tokenHeader = archiv.getAllServeEvents().stream()
                    .map(event -> event.getRequest().getHeader("Authorization")).toList();
            assertThat(tokenHeader).containsExactlyInAnyOrder(
                    "Bearer " + AUTH, "Bearer " + neuesToken, "Bearer " + neuesToken);
            assertThat(archiv.getAllServeEvents()).anySatisfy(event -> {
                assertThat(event.getRequest().getHeader("Authorization")).isEqualTo("Bearer " + AUTH);
                assertThat(event.getResponse().getStatus()).isEqualTo(401);
            }).anySatisfy(event -> {
                assertThat(event.getRequest().getHeader("Authorization")).isEqualTo("Bearer " + neuesToken);
                assertThat(event.getResponse().getStatus()).isEqualTo(202);
            });
        } finally {
            if (altesHome == null) {
                System.clearProperty("user.home");
            } else {
                System.setProperty("user.home", altesHome);
            }
            Thread.interrupted();
        }
    }

    @Test
    void wartetBeiFehlenderOderLeererTokenDateiBisEinNeuesTokenVorliegt() throws Exception {
        String altesHome = System.getProperty("user.home");
        String neuesToken = String.join("", "ua", "_", "987654321098", "_", "C".repeat(43));
        try {
            for (int zugangsStatus : List.of(401, 403)) {
                for (boolean leer : List.of(false, true)) {
                    archiv.resetAll();
                    Files.writeString(tokenDatei, AUTH, StandardCharsets.UTF_8);
                    String suffix = zugangsStatus + (leer ? "-leer" : "-fehlt");
                    Path home = temporaer.resolve("home-" + suffix);
                    Path konfiguration = home.resolve(".config/urinet-archiv/eingang.properties");
                    Files.createDirectories(konfiguration.getParent());
                    Files.writeString(konfiguration, "stabilitaet-sekunden=1\n");
                    Path macWurzel = temporaer.resolve("Mac-Eingang-" + suffix);
                    Files.createDirectories(macWurzel.resolve("Rechnungen"));
                    Path datei = macWurzel.resolve("Rechnungen/Beleg.pdf");
                    Files.writeString(datei, "%PDF-1.4\nsynthetisch\n%%EOF\n", StandardCharsets.UTF_8);
                    archiv.stubFor(post(urlPathEqualTo("/api/v1/dokumente"))
                            .inScenario("zugang")
                            .whenScenarioStateIs(com.github.tomakehurst.wiremock.stubbing.Scenario.STARTED)
                            .willSetStateTo("gueltig")
                            .willReturn(aResponse().withStatus(zugangsStatus)));
                    archiv.stubFor(post(urlPathEqualTo("/api/v1/dokumente"))
                            .inScenario("zugang")
                            .whenScenarioStateIs("gueltig")
                            .willReturn(aResponse().withStatus(202).withHeader("Content-Type", "application/json")
                                    .withBody("[{\"datei\":\"Beleg.pdf\",\"status\":\"NEU\"}]")));
                    zugangAntwort(200);
                    AtomicInteger warten = new AtomicInteger();
                    StringWriter ausgabe = new StringWriter();
                    StringWriter fehlerausgabe = new StringWriter();
                    System.setProperty("user.home", home.toString());

                    int code = DriveImport.ausfuehren(new PrintWriter(ausgabe, true),
                            new PrintWriter(fehlerausgabe, true), Map.of(), dauer -> {
                                switch (warten.getAndIncrement()) {
                                    case 0 -> Thread.sleep(1100);
                                    case 1 -> {
                                        assertThat(dauer).isEqualTo(Duration.ofMinutes(1));
                                        if (leer) {
                                            tokenSchreiben("");
                                        } else {
                                            tokenLoeschen();
                                        }
                                    }
                                    case 2 -> {
                                        assertThat(dauer).isEqualTo(Duration.ofMinutes(2));
                                        tokenSchreiben(neuesToken);
                                    }
                                    default -> throw new InterruptedException("Begrenzung des Tests");
                                }
                            }, "eingang", "starten", "--ordner", macWurzel.toString(),
                            "--token-datei", tokenDatei.toString(), "--archiv", archiv.baseUrl());

                    assertThat(code).as(ausgabe.toString() + fehlerausgabe.toString()).isZero();
                    assertThat(datei).as(ausgabe.toString() + fehlerausgabe.toString() + " HTTP statuses="
                            + archiv.getAllServeEvents().stream().map(event -> event.getResponse().getStatus()).toList())
                            .doesNotExist();
                    assertThat(hochgeladen(macWurzel, "Beleg.pdf"))
                            .as(ausgabe.toString() + fehlerausgabe.toString() + archiv.getAllServeEvents()).exists();
                    assertThat(fehlerausgabe.toString()).contains("Token-Datei fehlt, ist leer oder ungültig");
                    assertThat(ausgabe.toString() + fehlerausgabe.toString()).doesNotContain(AUTH, neuesToken);
                    assertThat(archiv.getAllServeEvents()).anySatisfy(event -> {
                        assertThat(event.getRequest().getHeader("Authorization")).isEqualTo("Bearer " + AUTH);
                        assertThat(event.getResponse().getStatus()).isEqualTo(zugangsStatus);
                    }).anySatisfy(event -> {
                        assertThat(event.getRequest().getHeader("Authorization")).isEqualTo("Bearer " + neuesToken);
                        assertThat(event.getResponse().getStatus()).isEqualTo(202);
                    });
                    Thread.interrupted();
                }
            }
        } finally {
            if (altesHome == null) {
                System.clearProperty("user.home");
            } else {
                System.setProperty("user.home", altesHome);
            }
            Thread.interrupted();
        }
    }

    @Test
    void kontingentwartezeitLaesstMacDateiZurNeuenFassungNeuPruefen() throws Exception {
        Path datei = datei("Rechnungen", "Aendernd.pdf");
        archiv.stubFor(post(urlPathEqualTo("/api/v1/dokumente"))
                .inScenario("kontingent")
                .whenScenarioStateIs(com.github.tomakehurst.wiremock.stubbing.Scenario.STARTED)
                .willSetStateTo("freigegeben")
                .willReturn(aResponse().withStatus(429).withHeader("Retry-After", "1")));
        archiv.stubFor(post(urlPathEqualTo("/api/v1/dokumente"))
                .inScenario("kontingent")
                .whenScenarioStateIs("freigegeben")
                .willReturn(aResponse().withStatus(202).withHeader("Content-Type", "application/json")
                        .withBody("[{\"datei\":\"Aendernd.pdf\",\"status\":\"NEU\"}]")));
        MacEingang dienst = dienst(1, Map.of());

        dienst.scannen(START);
        dienst.scannen(START.plusSeconds(1));
        assertThat(datei).exists();
        archiv.verify(1, postRequestedFor(urlPathEqualTo("/api/v1/dokumente")));
        Files.writeString(datei, "%PDF-1.4\nneue Fassung\n%%EOF\n", StandardCharsets.UTF_8);
        dienst.scannen(START.plusSeconds(2));
        dienst.scannen(START.plusSeconds(3));

        assertThat(wurzel.resolve("hochgeladen/2026-11/Aendernd.pdf"))
                .hasContent("%PDF-1.4\nneue Fassung\n%%EOF\n");
        assertThat(archiv.getAllServeEvents()).hasSize(2);
        List<String> anfragekoerper = archiv.getAllServeEvents().stream()
                .map(ereignis -> ereignis.getRequest().getBodyAsString()).toList();
        assertThat(anfragekoerper).anySatisfy(koerper ->
                assertThat(koerper).contains("synthetisch").doesNotContain("neue Fassung"));
        assertThat(anfragekoerper).anySatisfy(koerper ->
                assertThat(koerper).contains("neue Fassung").doesNotContain("synthetisch"));
    }

    @Test
    void haeltMacDateiBisZumAblaufAuchEinerRetryAfterFristUeberEinerStundeZurueck() throws Exception {
        Path datei = datei("Rechnungen", "Spaeter.pdf");
        archiv.stubFor(post(urlPathEqualTo("/api/v1/dokumente"))
                .inScenario("kontingent")
                .whenScenarioStateIs(com.github.tomakehurst.wiremock.stubbing.Scenario.STARTED)
                .willSetStateTo("freigegeben")
                .willReturn(aResponse().withStatus(429).withHeader("Retry-After", "7200")));
        archiv.stubFor(post(urlPathEqualTo("/api/v1/dokumente"))
                .inScenario("kontingent")
                .whenScenarioStateIs("freigegeben")
                .willReturn(aResponse().withStatus(202).withHeader("Content-Type", "application/json")
                        .withBody("[{\"datei\":\"Spaeter.pdf\",\"status\":\"NEU\"}]")));
        MacEingang dienst = dienst(1, Map.of());

        dienst.scannen(START);
        dienst.scannen(START.plusSeconds(1));
        dienst.scannen(START.plusSeconds(3601));

        assertThat(datei).exists();
        archiv.verify(1, postRequestedFor(urlPathEqualTo("/api/v1/dokumente")));

        dienst.scannen(START.plusSeconds(7201));

        assertThat(wurzel.resolve("hochgeladen/2026-11/Spaeter.pdf")).exists();
        archiv.verify(2, postRequestedFor(urlPathEqualTo("/api/v1/dokumente")));
    }

    @Test
    void kontingentwartezeitLaesstGeloeschteMacDateiUnberuehrt() throws Exception {
        Path datei = datei("Rechnungen", "Entfernt.pdf");
        archiv.stubFor(post(urlPathEqualTo("/api/v1/dokumente"))
                .willReturn(aResponse().withStatus(429).withHeader("Retry-After", "1")));
        MacEingang dienst = dienst(1, Map.of());

        dienst.scannen(START);
        dienst.scannen(START.plusSeconds(1));
        Files.delete(datei);
        dienst.scannen(START.plusSeconds(2));
        dienst.scannen(START.plusSeconds(3));

        assertThat(datei).doesNotExist();
        assertThat(wurzel.resolve("hochgeladen/2026-11/Entfernt.pdf")).doesNotExist();
        assertThat(wurzel.resolve("Rechnungen/fehler/Entfernt.pdf")).doesNotExist();
        archiv.verify(1, postRequestedFor(urlPathEqualTo("/api/v1/dokumente")));
    }

    @Test
    void laesst429UndAlleServerfehlerImEingangsordner() throws Exception {
        for (int status : List.of(429, 500)) {
            archiv.resetAll();
            Path basis = temporaer.resolve("wiederholen-" + status);
            Path ordner = basis.resolve("Rechnungen");
            Files.createDirectories(ordner);
            Path datei = ordner.resolve("Wiederholen-" + status + ".pdf");
            Files.writeString(datei, "%PDF-1.4\nsynthetisch\n%%EOF\n", StandardCharsets.UTF_8);
            antwort(status, "{\"status\":" + status + ",\"fehlercode\":\"ARCHIV_NICHT_BEREIT\","
                    + "\"detail\":\"Bitte später erneut versuchen\"}");

            MacEingang dienst = dienst(basis, 1, Map.of());
            dienst.scannen(START);
            dienst.scannen(START.plusSeconds(1));

            assertThat(datei).exists();
            assertThat(basis.resolve("Rechnungen/fehler")).doesNotExist();
            int versucheJeLauf = status == 429 ? 1 : ArchivClient.MAX_VERSUCHE;
            archiv.verify(versucheJeLauf, postRequestedFor(urlPathEqualTo("/api/v1/dokumente")));
            StringWriter statusAusgabe = new StringWriter();
            MacEingang.status(basis, temporaer.resolve("config"), temporaer.resolve("agent"),
                    new PrintWriter(statusAusgabe, true));
            assertThat(statusAusgabe.toString()).contains("Vorübergehend fehlgeschlagen: 1 Datei(en)");
            dienst.scannen(START.plusSeconds(2));
            archiv.verify((status == 429 ? 1 : 2 * versucheJeLauf),
                    postRequestedFor(urlPathEqualTo("/api/v1/dokumente")));
            assertThat(datei).exists();
        }
        assertThat(aus.toString() + fehler).doesNotContain(AUTH);
    }

    @Test
    void versuchtUnbestaetigteAntwortenBeimNaechstenLaufErneut() throws Exception {
        record Antwort(int status, String inhalt) { }
        List<Antwort> antworten = List.of(
                new Antwort(202, ""),
                new Antwort(202, "[{\"status\":\"NEU\"}] ungültig"),
                new Antwort(200, "{kaputt"),
                new Antwort(200, "{\"ergebnisse\":[{\"status\":\"UNBEKANNT\"}]}"),
                new Antwort(422, "{}"),
                new Antwort(302, ""));
        for (int i = 0; i < antworten.size(); i++) {
            archiv.resetAll();
            Path basis = temporaer.resolve("ungueltige-antwort-" + i);
            Files.createDirectories(basis.resolve("Rechnungen"));
            Path datei = basis.resolve("Rechnungen/Beleg.pdf");
            Files.writeString(datei, "%PDF-1.4\nsynthetisch\n%%EOF\n", StandardCharsets.UTF_8);
            Antwort antwort = antworten.get(i);
            antwort(antwort.status(), antwort.inhalt());
            MacEingang dienst = dienst(basis, 1, Map.of());

            dienst.scannen(START);
            dienst.scannen(START.plusSeconds(1));

            assertThat(datei).exists();
            assertThat(basis.resolve("Rechnungen/fehler")).doesNotExist();
            assertThat(basis.resolve("hochgeladen")).doesNotExist();
            try (var kopien = Files.list(basis.resolve(".arbeitskopien"))) {
                assertThat(kopien.count()).isZero();
            }
            archiv.verify(ArchivClient.MAX_VERSUCHE, postRequestedFor(urlPathEqualTo("/api/v1/dokumente")));
            StringWriter statusAusgabe = new StringWriter();
            MacEingang.status(basis, temporaer.resolve("config"), temporaer.resolve("agent"),
                    new PrintWriter(statusAusgabe, true));
            assertThat(statusAusgabe.toString()).contains("Vorübergehend fehlgeschlagen: 1 Datei(en)", "erneut versucht");

            antwort(202, "[{\"datei\":\"Beleg.pdf\",\"status\":\"DUBLETTE\"}]");
            dienst.scannen(START.plusSeconds(2));

            archiv.verify(ArchivClient.MAX_VERSUCHE + 1, postRequestedFor(urlPathEqualTo("/api/v1/dokumente")));
            assertThat(datei).doesNotExist();
            assertThat(basis.resolve("hochgeladen/2026-11/Beleg.pdf")).exists();
            assertThat(basis.resolve("Rechnungen/fehler")).doesNotExist();
            statusAusgabe = new StringWriter();
            MacEingang.status(basis, temporaer.resolve("config"), temporaer.resolve("agent"),
                    new PrintWriter(statusAusgabe, true));
            assertThat(statusAusgabe.toString()).contains("Vorübergehend fehlgeschlagen: 0 Datei(en)");
        }
    }

    @Test
    void statusBehaeltAndereFehlgeschlageneDateienNachEinemErfolg() throws Exception {
        Path erste = datei("Rechnungen", "Erste.pdf");
        Path zweite = datei("Rechnungen", "Zweite.pdf");
        antwort(202, "");
        MacEingang dienst = dienst(1, Map.of());
        dienst.scannen(START);
        dienst.scannen(START.plusSeconds(1));

        archiv.stubFor(post(urlPathEqualTo("/api/v1/dokumente"))
                .withRequestBody(containing("filename=\"Erste.pdf\""))
                .willReturn(aResponse().withStatus(202).withBody("[{\"status\":\"NEU\"}]")));
        dienst.scannen(START.plusSeconds(2));

        assertThat(erste).doesNotExist();
        assertThat(zweite).exists();
        StringWriter statusAusgabe = new StringWriter();
        MacEingang.status(wurzel, temporaer.resolve("config"), temporaer.resolve("agent"),
                new PrintWriter(statusAusgabe, true));
        assertThat(statusAusgabe.toString()).contains("Vorübergehend fehlgeschlagen: 1 Datei(en)");
    }

    @Test
    void laesstDateiBeiNetzfehlerLiegenUndLoggtDasTokenNicht() throws Exception {
        Path datei = datei("Rechnungen", "Netzfehler.pdf");
        ArchivClient client = new ArchivClient(URI.create("http://127.0.0.1:1"), AUTH, dauer -> { });
        MacEingang dienst = new MacEingang(wurzel, new MacEingang.Einstellungen(Map.of(), 1), client,
                Clock.fixed(START, ZoneId.of("Europe/Zurich")), dauer -> { },
                new PrintWriter(aus, true), new PrintWriter(fehler, true));

        dienst.scannen(START);
        dienst.scannen(START.plusSeconds(1));

        assertThat(datei).exists();
        assertThat(wurzel.resolve("Rechnungen/fehler")).doesNotExist();
        StringWriter statusAusgabe = new StringWriter();
        MacEingang.status(wurzel, temporaer.resolve("config"), temporaer.resolve("agent"),
                new PrintWriter(statusAusgabe, true));
        assertThat(statusAusgabe.toString()).contains("Vorübergehend fehlgeschlagen: 1 Datei(en)");
        dienst.scannen(START.plusSeconds(2));
        assertThat(datei).exists();
        assertThat(aus.toString() + fehler).doesNotContain(AUTH);
    }

    @Test
    void setztStabilitaetNeuWennDateiWaechrendDerWartezeitWaechst() throws Exception {
        Path teil = datei("Rechnungen", "Download.pdf.crdownload");
        Path datei = datei("Rechnungen", "Aendernd.pdf");
        antwort(202, "[{\"datei\":\"Aendernd.pdf\",\"status\":\"NEU\",\"id\":\"d-2\"}]");
        MacEingang dienst = dienst(30, Map.of());

        dienst.scannen(START);
        dienst.scannen(START.plusSeconds(20));
        Files.writeString(datei, "wächst noch\n", StandardCharsets.UTF_8, StandardOpenOption.APPEND);
        dienst.scannen(START.plusSeconds(20));
        dienst.scannen(START.plusSeconds(49));
        archiv.verify(0, postRequestedFor(urlPathEqualTo("/api/v1/dokumente")));
        assertThat(datei).exists();
        dienst.scannen(START.plusSeconds(50));

        assertThat(wurzel.resolve("hochgeladen/2026-11/Aendernd.pdf")).exists();
        assertThat(teil).exists();
    }

    @Test
    void verwirftKopieWennOriginalWaehrenDesKopierensWaechstUndWartetErneut() throws Exception {
        Path datei = wurzel.resolve("Rechnungen/Wird-kopiert.pdf");
        Files.writeString(datei, "%PDF-1.4\n" + "x".repeat(256 * 1024), StandardCharsets.UTF_8);
        antwort(202, "[{\"datei\":\"Wird-kopiert.pdf\",\"status\":\"NEU\",\"id\":\"d-4\"}]");
        AtomicInteger kopien = new AtomicInteger();
        MacEingang.DateiKopierer kopierer = (quelle, ziel) -> {
            if (kopien.getAndIncrement() > 0) {
                Files.copy(quelle, ziel, java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                        java.nio.file.LinkOption.NOFOLLOW_LINKS);
                return;
            }
            try (var eingabe = Files.newInputStream(quelle);
                 var ausgabe = Files.newOutputStream(ziel, StandardOpenOption.TRUNCATE_EXISTING)) {
                byte[] puffer = new byte[1024];
                int gelesen = eingabe.read(puffer);
                ausgabe.write(puffer, 0, gelesen);
                Files.writeString(quelle, "\nwaehrend-der-kopie\n", StandardCharsets.UTF_8,
                        StandardOpenOption.APPEND);
                eingabe.transferTo(ausgabe);
            }
        };
        MacEingang dienst = dienst(wurzel, 30, Map.of(), kopierer);

        dienst.scannen(START);
        dienst.scannen(START.plusSeconds(30));

        assertThat(datei).exists();
        archiv.verify(0, postRequestedFor(urlPathEqualTo("/api/v1/dokumente")));
        try (var arbeitskopien = Files.list(wurzel.resolve(".arbeitskopien"))) {
            assertThat(arbeitskopien.count()).isZero();
        }

        dienst.scannen(START.plusSeconds(31));
        dienst.scannen(START.plusSeconds(61));

        assertThat(wurzel.resolve("hochgeladen/2026-11/Wird-kopiert.pdf")).exists();
        assertThat(body()).contains("waehrend-der-kopie");
        assertThat(kopien.get()).isEqualTo(2);
        archiv.verify(1, postRequestedFor(urlPathEqualTo("/api/v1/dokumente")));
    }

    @Test
    void prueftInhaltAuchWennGroesseUndAenderungszeitGleichBleiben() throws Exception {
        Path datei = datei("Rechnungen", "Gleiche-Metadaten.pdf");
        antwort(202, "[{\"datei\":\"Gleiche-Metadaten.pdf\",\"status\":\"NEU\"}]");
        AtomicInteger kopien = new AtomicInteger();
        MacEingang.DateiKopierer kopierer = (quelle, ziel) -> {
            Files.copy(quelle, ziel, java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                    java.nio.file.LinkOption.NOFOLLOW_LINKS);
            if (kopien.getAndIncrement() == 0) {
                var geaendert = Files.getLastModifiedTime(quelle);
                Files.writeString(quelle, "%PDF-1.4\nnew-content\n%%EOF\n", StandardCharsets.UTF_8);
                Files.setLastModifiedTime(quelle, geaendert);
            }
        };
        MacEingang dienst = dienst(wurzel, 30, Map.of(), kopierer);

        dienst.scannen(START);
        dienst.scannen(START.plusSeconds(30));

        assertThat(datei).exists();
        archiv.verify(0, postRequestedFor(urlPathEqualTo("/api/v1/dokumente")));
        dienst.scannen(START.plusSeconds(31));
        dienst.scannen(START.plusSeconds(61));

        assertThat(wurzel.resolve("hochgeladen/2026-11/Gleiche-Metadaten.pdf"))
                .hasContent("%PDF-1.4\nnew-content\n%%EOF\n");
        assertThat(body()).contains("new-content").doesNotContain("synthetisch");
        assertThat(kopien).hasValue(2);
        archiv.verify(1, postRequestedFor(urlPathEqualTo("/api/v1/dokumente")));
    }

    @Test
    void laesstDateiNachAenderungWaerendUploadLiegenUndPrueftDieNeueFassungErneut() throws Exception {
        Path datei = datei("Rechnungen", "Wird-geaendert.pdf");
        archiv.stubFor(post(urlPathEqualTo("/api/v1/dokumente"))
                .willReturn(aResponse().withStatus(202).withFixedDelay(500)
                        .withHeader("Content-Type", "application/json")
                        .withBody("[{\"datei\":\"Wird-geaendert.pdf\",\"status\":\"NEU\",\"id\":\"d-3\"}]")));
        MacEingang dienst = dienst(1, Map.of());
        dienst.scannen(START);
        CompletableFuture<Void> upload = CompletableFuture.runAsync(() -> {
            try {
                dienst.scannen(START.plusSeconds(1));
            } catch (IOException | InterruptedException e) {
                throw new RuntimeException(e);
            }
        });
        long frist = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (archiv.getAllServeEvents().isEmpty() && System.nanoTime() < frist) {
            Thread.sleep(10);
        }
        assertThat(archiv.getAllServeEvents()).hasSize(1);
        Files.writeString(datei, "%PDF-1.4\nneue Fassung\n%%EOF\n", StandardCharsets.UTF_8);
        upload.get(5, TimeUnit.SECONDS);

        assertThat(datei).exists();
        assertThat(wurzel.resolve("hochgeladen/2026-11/Wird-geaendert.pdf")).doesNotExist();
        assertThat(archiv.getAllServeEvents().getFirst().getRequest().getBodyAsString())
                .contains("synthetisch").doesNotContain("neue Fassung");

        dienst.scannen(START.plusSeconds(61));
        dienst.scannen(START.plusSeconds(62));

        assertThat(wurzel.resolve("hochgeladen/2026-11/Wird-geaendert.pdf"))
                .hasContent("%PDF-1.4\nneue Fassung\n%%EOF\n");
        archiv.verify(2, postRequestedFor(urlPathEqualTo("/api/v1/dokumente")));
    }

    @Test
    void schreibtLaunchAgentOhneTokenUndErzeugtKonfigurationNurEinmal() throws Exception {
        Path eingang = temporaer.resolve("eingerichtet");
        Path konfiguration = temporaer.resolve("config/eingang.properties");
        Path plist = temporaer.resolve("Library/LaunchAgents/ch.urinet.archiv-eingang.plist");
        Path logs = temporaer.resolve("Library/Logs");
        Path java = Path.of(System.getProperty("java.home"), "bin", "java");
        Path jar = temporaer.resolve("drive-import.jar");
        Files.writeString(jar, "synthetisch");

        MacEingang.einrichten(eingang, konfiguration, plist, logs, java, jar, tokenDatei,
                "https://archiv.example.invalid");

        String inhalt = Files.readString(plist);
        assertThat(inhalt).contains("<key>RunAtLoad</key>", "<true/>",
                "<key>KeepAlive</key>\n  <dict>\n    <key>SuccessfulExit</key>\n    <false/>\n  </dict>",
                "<key>ThrottleInterval</key>", "<integer>30</integer>", "eingang", "starten",
                tokenDatei.toString(), "StandardOutPath", "StandardErrorPath")
                .doesNotContain(AUTH);
        assertThat(Files.readString(konfiguration)).contains("stabilitaet-sekunden=30");

        Files.writeString(konfiguration, "Rechnungen=andere-quelle\n");
        MacEingang.einrichten(eingang, konfiguration, plist, logs, java, jar, tokenDatei,
                "https://archiv.example.invalid");
        assertThat(Files.readString(konfiguration)).contains("Rechnungen=andere-quelle\n");
    }

    @Test
    void statusUnterscheidetEingerichtetenUndLaufendenDienst() throws Exception {
        Path eingang = temporaer.resolve("status-eingang");
        Path konfiguration = temporaer.resolve("status-config/eingang.properties");
        Path launchAgent = temporaer.resolve("status-agent.plist");
        Files.createDirectories(eingang.resolve(".mac-eingang-status"));
        Files.writeString(launchAgent, "synthetische plist");
        Path laufstatus = eingang.resolve(".mac-eingang-status/laeuft");
        Files.createFile(laufstatus);

        StringWriter status = new StringWriter();
        MacEingang.status(eingang, konfiguration, launchAgent, new PrintWriter(status, true));
        assertThat(status.toString()).contains("Mac-Eingang: eingerichtet");

        try (FileChannel kanal = FileChannel.open(laufstatus, StandardOpenOption.READ, StandardOpenOption.WRITE);
             FileLock sperre = kanal.lock()) {
            status.getBuffer().setLength(0);
            MacEingang.status(eingang, konfiguration, launchAgent, new PrintWriter(status, true));
            assertThat(status.toString()).contains("Mac-Eingang: läuft");
        }
    }

    @Test
    void prueftAbgelehntenZugangAutomatischMitWachsendemAbstandErneut() throws Exception {
        Path datei = datei("Rechnungen", "Zugang.pdf");
        archiv.stubFor(post(urlPathEqualTo("/api/v1/dokumente"))
                .inScenario("zugang")
                .whenScenarioStateIs(com.github.tomakehurst.wiremock.stubbing.Scenario.STARTED)
                .willSetStateTo("gueltig")
                .willReturn(aResponse().withStatus(401)));
        archiv.stubFor(post(urlPathEqualTo("/api/v1/dokumente"))
                .inScenario("zugang")
                .whenScenarioStateIs("gueltig")
                .willReturn(aResponse().withStatus(202).withHeader("Content-Type", "application/json")
                        .withBody("[{\"datei\":\"Zugang.pdf\",\"status\":\"NEU\"}]")));
        zugangAntwort(200);
        AtomicReference<Instant> jetzt = new AtomicReference<>(START);
        Clock uhr = new Clock() {
            @Override
            public ZoneId getZone() {
                return ZoneId.of("Europe/Zurich");
            }

            @Override
            public Clock withZone(ZoneId zone) {
                return this;
            }

            @Override
            public Instant instant() {
                return jetzt.get();
            }
        };
        Path launchAgent = temporaer.resolve("agent.plist");
        Files.writeString(launchAgent, "synthetische plist");
        StringWriter statusWaehrendLauf = new StringWriter();
        AtomicInteger warten = new AtomicInteger();
        DriveImport.Warten warte = dauer -> {
            switch (warten.getAndIncrement()) {
                case 0 -> {
                    assertThat(dauer).isEqualTo(Duration.ofSeconds(5));
                    jetzt.set(START.plusSeconds(2));
                }
                case 1 -> {
                    assertThat(dauer).isEqualTo(Duration.ofMinutes(1));
                    MacEingang.status(wurzel, temporaer.resolve("config"), launchAgent,
                            new PrintWriter(statusWaehrendLauf, true));
                    jetzt.set(START.plusSeconds(63));
                }
                default -> throw new InterruptedException("synthetisches Ende");
            }
        };
        ArchivClient client = new ArchivClient(URI.create(archiv.baseUrl()), TokenDatei.lesen(tokenDatei), warte);
        MacEingang dienst = new MacEingang(wurzel, new MacEingang.Einstellungen(Map.of(), 1), client, uhr,
                warte, new PrintWriter(aus, true), new PrintWriter(fehler, true));

        try {
            dienst.starten();
        } finally {
            Thread.interrupted();
        }

        assertThat(datei).doesNotExist();
        assertThat(wurzel.resolve("hochgeladen/2026-11/Zugang.pdf")).exists();
        archiv.verify(2, postRequestedFor(urlPathEqualTo("/api/v1/dokumente")));
        assertThat(statusWaehrendLauf.toString())
                .contains("Mac-Eingang: läuft", "Mac-Eingang: angehalten (HTTP 401)");
        assertThat(fehler.toString()).contains("Nächster Prüfversuch in 1 Minute");
    }

    @Test
    void wartetBeiWeiterhinAbgelehntemZugangMitWachsendemAbstand() throws Exception {
        datei("Rechnungen", "Zugang.pdf");
        antwort(401, "");
        zugangAntwort(401);
        AtomicReference<Instant> jetzt = new AtomicReference<>(START);
        List<Duration> wartezeiten = new java.util.ArrayList<>();
        DriveImport.Warten warte = dauer -> {
            wartezeiten.add(dauer);
            jetzt.set(jetzt.get().plus(dauer));
            if (wartezeiten.size() == 9) {
                throw new InterruptedException("synthetisches Testende");
            }
        };
        ArchivClient client = new ArchivClient(URI.create(archiv.baseUrl()),
                TokenDatei.lesen(tokenDatei), warte);
        MacEingang dienst = new MacEingang(wurzel, new MacEingang.Einstellungen(Map.of(), 1), client,
                uhr(jetzt), warte, new PrintWriter(aus, true), new PrintWriter(fehler, true));

        try {
            org.junit.jupiter.api.Assertions.assertTimeoutPreemptively(Duration.ofSeconds(30), dienst::starten);
        } finally {
            Thread.interrupted();
        }

        assertThat(wartezeiten).containsExactly(Duration.ofSeconds(5), Duration.ofMinutes(1), Duration.ofMinutes(2),
                Duration.ofMinutes(4), Duration.ofMinutes(8), Duration.ofMinutes(16), Duration.ofMinutes(32),
                Duration.ofHours(1), Duration.ofHours(1));
        archiv.verify(1, postRequestedFor(urlPathEqualTo("/api/v1/dokumente")));
        archiv.verify(7, postRequestedFor(urlPathEqualTo("/api/v1/dokumente/pruefsummen")));
        assertThat(wurzel.resolve("Rechnungen/Zugang.pdf")).exists();
        assertThat(wurzel.resolve(".mac-eingang-status/angehalten")).exists();
    }

    @Test
    void erfolgreicherPruefsummenCheckSetzt403UploadAbstandNichtZurueck() throws Exception {
        datei("Rechnungen", "Zugang.pdf");
        antwort(403, "");
        zugangAntwort(200);
        AtomicReference<Instant> jetzt = new AtomicReference<>(START);
        List<Duration> wartezeiten = new java.util.ArrayList<>();
        DriveImport.Warten warte = dauer -> {
            wartezeiten.add(dauer);
            switch (wartezeiten.size()) {
                case 1 -> jetzt.set(START.plusSeconds(1));
                case 2 -> jetzt.set(START.plusSeconds(61));
                case 3 -> jetzt.set(START.plusSeconds(181));
                default -> throw new InterruptedException("synthetisches Testende");
            }
        };
        ArchivClient client = new ArchivClient(URI.create(archiv.baseUrl()),
                TokenDatei.lesen(tokenDatei), warte);
        MacEingang dienst = new MacEingang(wurzel, new MacEingang.Einstellungen(Map.of(), 1), client,
                uhr(jetzt), warte, new PrintWriter(aus, true), new PrintWriter(fehler, true));

        try {
            dienst.starten();
        } finally {
            Thread.interrupted();
        }

        assertThat(wartezeiten).containsExactly(Duration.ofSeconds(5), Duration.ofMinutes(1),
                Duration.ofMinutes(2), Duration.ofMinutes(4));
        archiv.verify(3, postRequestedFor(urlPathEqualTo("/api/v1/dokumente")));
        archiv.verify(2, postRequestedFor(urlPathEqualTo("/api/v1/dokumente/pruefsummen")));
        assertThat(wurzel.resolve("Rechnungen/Zugang.pdf")).exists();
    }

    @Test
    void angenommenerUploadSetzt403UploadAbstandZurueck() throws Exception {
        Path erste = datei("Rechnungen", "A-Zugang.pdf");
        Path zweite = datei("Rechnungen", "B-Zugang.pdf");
        archiv.stubFor(post(urlPathEqualTo("/api/v1/dokumente"))
                .inScenario("403-upload")
                .whenScenarioStateIs(com.github.tomakehurst.wiremock.stubbing.Scenario.STARTED)
                .willSetStateTo("zweiter-versuch")
                .willReturn(aResponse().withStatus(403)));
        archiv.stubFor(post(urlPathEqualTo("/api/v1/dokumente"))
                .inScenario("403-upload")
                .whenScenarioStateIs("zweiter-versuch")
                .willSetStateTo("angenommen")
                .willReturn(aResponse().withStatus(403)));
        archiv.stubFor(post(urlPathEqualTo("/api/v1/dokumente"))
                .inScenario("403-upload")
                .whenScenarioStateIs("angenommen")
                .willSetStateTo("zweite-datei")
                .willReturn(aResponse().withStatus(202).withHeader("Content-Type", "application/json")
                        .withBody("[{\"datei\":\"A-Zugang.pdf\",\"status\":\"NEU\"}]")));
        archiv.stubFor(post(urlPathEqualTo("/api/v1/dokumente"))
                .inScenario("403-upload")
                .whenScenarioStateIs("zweite-datei")
                .willReturn(aResponse().withStatus(403)));
        zugangAntwort(200);
        AtomicReference<Instant> jetzt = new AtomicReference<>(START);
        List<Duration> wartezeiten = new java.util.ArrayList<>();
        DriveImport.Warten warte = dauer -> {
            wartezeiten.add(dauer);
            switch (wartezeiten.size()) {
                case 1 -> jetzt.set(START.plusSeconds(1));
                case 2 -> jetzt.set(START.plusSeconds(61));
                case 3 -> jetzt.set(START.plusSeconds(181));
                default -> throw new InterruptedException("synthetisches Testende");
            }
        };
        ArchivClient client = new ArchivClient(URI.create(archiv.baseUrl()),
                TokenDatei.lesen(tokenDatei), warte);
        MacEingang dienst = new MacEingang(wurzel, new MacEingang.Einstellungen(Map.of(), 1), client,
                uhr(jetzt), warte, new PrintWriter(aus, true), new PrintWriter(fehler, true));

        try {
            dienst.starten();
        } finally {
            Thread.interrupted();
        }

        assertThat(wartezeiten).containsExactly(Duration.ofSeconds(5), Duration.ofMinutes(1),
                Duration.ofMinutes(2), Duration.ofMinutes(1));
        assertThat(erste).doesNotExist();
        assertThat(wurzel.resolve("hochgeladen/2026-11/A-Zugang.pdf")).exists();
        assertThat(zweite).exists();
        archiv.verify(4, postRequestedFor(urlPathEqualTo("/api/v1/dokumente")));
        archiv.verify(2, postRequestedFor(urlPathEqualTo("/api/v1/dokumente/pruefsummen")));
    }

    @Test
    void geaendertesTokenSetzt403UploadAbstandZurueck() throws Exception {
        datei("Rechnungen", "Zugang.pdf");
        String neuesToken = String.join("", "ua", "_", "987654321098", "_", "D".repeat(43));
        antwort(403, "");
        zugangAntwort(200);
        AtomicReference<Instant> jetzt = new AtomicReference<>(START);
        List<Duration> wartezeiten = new java.util.ArrayList<>();
        DriveImport.Warten warte = dauer -> {
            wartezeiten.add(dauer);
            switch (wartezeiten.size()) {
                case 1 -> jetzt.set(START.plusSeconds(1));
                case 2 -> jetzt.set(START.plusSeconds(61));
                case 3 -> {
                    tokenSchreiben(neuesToken);
                    jetzt.set(START.plusSeconds(181));
                }
                default -> throw new InterruptedException("synthetisches Testende");
            }
        };
        ArchivClient client = new ArchivClient(URI.create(archiv.baseUrl()),
                TokenDatei.lesen(tokenDatei), warte);
        MacEingang dienst = new MacEingang(wurzel, new MacEingang.Einstellungen(Map.of(), 1), client,
                uhr(jetzt), warte, new PrintWriter(aus, true), new PrintWriter(fehler, true),
                (quelle, ziel) -> Files.copy(quelle, ziel,
                        java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                        java.nio.file.LinkOption.NOFOLLOW_LINKS),
                Files::move, () -> new ArchivClient(URI.create(archiv.baseUrl()),
                        TokenDatei.lesen(tokenDatei), warte));

        try {
            dienst.starten();
        } finally {
            Thread.interrupted();
        }

        assertThat(wartezeiten).containsExactly(Duration.ofSeconds(5), Duration.ofMinutes(1),
                Duration.ofMinutes(2), Duration.ofMinutes(1));
        List<String> tokenHeader = archiv.getAllServeEvents().stream()
                .map(event -> event.getRequest().getHeader("Authorization")).toList();
        assertThat(tokenHeader).contains("Bearer " + AUTH, "Bearer " + neuesToken);
        assertThat(wurzel.resolve(".mac-eingang-status/angehalten")).exists();
    }

    @Test
    void nichtErreichbaresArchivImAngehaltenenZustandWirdNurKurzAbgewartet() throws Exception {
        datei("Rechnungen", "Zugang.pdf");
        antwort(403, "");
        archiv.stubFor(post(urlPathEqualTo("/api/v1/dokumente/pruefsummen"))
                .willReturn(aResponse().withStatus(503)));
        AtomicReference<Instant> jetzt = new AtomicReference<>(START);
        List<Duration> wartezeiten = new java.util.ArrayList<>();
        DriveImport.Warten warte = dauer -> {
            wartezeiten.add(dauer);
            switch (wartezeiten.size()) {
                case 1 -> jetzt.set(START.plusSeconds(1));
                case 2 -> jetzt.set(START.plusSeconds(61));
                case 3 -> jetzt.set(START.plusSeconds(121));
                default -> throw new InterruptedException("synthetisches Testende");
            }
        };
        ArchivClient client = new ArchivClient(URI.create(archiv.baseUrl()),
                TokenDatei.lesen(tokenDatei), warte);
        MacEingang dienst = new MacEingang(wurzel, new MacEingang.Einstellungen(Map.of(), 1), client,
                uhr(jetzt), warte, new PrintWriter(aus, true), new PrintWriter(fehler, true));

        try {
            dienst.starten();
        } finally {
            Thread.interrupted();
        }

        assertThat(wartezeiten).containsExactly(Duration.ofSeconds(5), Duration.ofMinutes(1),
                Duration.ofMinutes(1), Duration.ofMinutes(1));
        archiv.verify(1, postRequestedFor(urlPathEqualTo("/api/v1/dokumente")));
        archiv.verify(2, postRequestedFor(urlPathEqualTo("/api/v1/dokumente/pruefsummen")));
    }

    @Test
    void eingangUnterbefehlZeigtDieDreiAktionen() {
        StringWriter hilfe = new StringWriter();
        int code = DriveImport.ausfuehren(new PrintWriter(hilfe, true), new PrintWriter(new StringWriter()),
                Map.of(), dauer -> { }, "eingang", "--help");

        assertThat(code).isZero();
        assertThat(hilfe.toString()).contains("einrichten", "starten", "status");
    }
}
