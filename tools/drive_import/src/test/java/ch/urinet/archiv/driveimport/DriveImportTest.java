package ch.urinet.archiv.driveimport;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

/** Lauf gegen einen Stub des Archivs: Wiederholung bei 503, Abbruch bei 401, Ablehnungen, Bilanz (Req 12.7). */
class DriveImportTest {

    @TempDir
    Path tmp;

    private HttpServer server;
    private final Deque<Antwort> antworten = new ArrayDeque<>();
    private final List<String> anfragen = new ArrayList<>();
    private final List<String> quellenanfragen = new ArrayList<>();
    private final Set<String> vorhandenePruefsummen = new HashSet<>();
    private final Map<String, String> pruefsummenNachDateiname = new java.util.HashMap<>();
    private final List<Duration> gewartet = new ArrayList<>();
    private final StringWriter aus = new StringWriter();
    private final StringWriter fehler = new StringWriter();
    private Path tokenDatei;
    private int neu;
    private int dublette;
    private int abgelehnt;
    private boolean quelllaufOffen;
    private int pruefsummenAnfragen;
    private int pruefsummenFehlerBei = -1;
    private int pruefsummenFehlerStatus;
    private Path dateiNachErsterPruefsummenabfrage;
    private String neuerDateiinhalt;
    private int quelllaufStartFehlerStatus;
    private CountDownLatch uploadEmpfangen;
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String LAUF_ID = "865335ab-8ea9-4c50-a1dd-ff7c2748e3ee";

    record Antwort(int status, String typ, String inhalt, String retryAfter) {
    }

    @Test
    void versionAnzeigen() {
        int code = DriveImport.ausfuehren(new PrintWriter(aus, true), new PrintWriter(fehler, true),
                Map.of(), "--version");

        assertThat(code).isZero();
        assertThat(aus.toString().strip()).isEqualTo("drive-import 1.0.0");
        assertThat(fehler.toString()).isEmpty();
    }

    @BeforeEach
    void starten() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/api/v1", this::beantworten);
        server.start();
        tokenDatei = tmp.resolve("token");
        Files.writeString(tokenDatei, TokenDateiTest.TOKEN);
        Files.setPosixFilePermissions(tokenDatei, PosixFilePermissions.fromString("rw-------"));
    }

    @AfterEach
    void stoppen() {
        server.stop(0);
    }

    private void beantworten(HttpExchange tausch) throws IOException {
        byte[] koerper = tausch.getRequestBody().readAllBytes();
        String pfad = tausch.getRequestURI().getPath();
        String inhalt = new String(koerper, StandardCharsets.UTF_8);
        if (pfad.equals("/api/v1/dokumente/pruefsummen")) {
            quellenanfragen.add(pfad + "|" + inhalt);
            int nummer = ++pruefsummenAnfragen;
            if (nummer == pruefsummenFehlerBei) {
                antwort(tausch, pruefsummenFehlerStatus,
                        "{\"status\":" + pruefsummenFehlerStatus + ",\"fehlercode\":\"ARCHIV_NICHT_BEREIT\","
                                + "\"detail\":\"Synthetische Prüfsummenabfrage fehlgeschlagen\"}",
                        "application/problem+json");
                return;
            }
            JsonNode hashes = JSON.readTree(inhalt).path("sha256");
            List<String> vorhanden = new ArrayList<>();
            hashes.forEach(hash -> {
                if (vorhandenePruefsummen.contains(hash.asText())) {
                    vorhanden.add(hash.asText());
                }
            });
            antwort(tausch, 200, "{\"vorhanden\":" + JSON.writeValueAsString(vorhanden) + "}",
                    "application/json");
            if (nummer == 1 && dateiNachErsterPruefsummenabfrage != null) {
                Files.writeString(dateiNachErsterPruefsummenabfrage, neuerDateiinhalt);
            }
        } else if (pfad.matches("/api/v1/quellen/[^/]+/laeufe")) {
            quellenanfragen.add(pfad + "|" + inhalt);
            if (!pfad.equals("/api/v1/quellen/drive/laeufe")) {
                antwort(tausch, 404, "{\"status\":404,\"fehlercode\":\"NICHT_GEFUNDEN\","
                        + "\"detail\":\"Quelle nicht gefunden\"}", "application/problem+json");
                return;
            }
            if (quelllaufOffen) {
                antwort(tausch, 409, "{\"status\":409,\"fehlercode\":\"QUELLE_LAEUFT\"}",
                        "application/problem+json");
                return;
            }
            if (quelllaufStartFehlerStatus != 0) {
                antwort(tausch, quelllaufStartFehlerStatus,
                        "{\"status\":" + quelllaufStartFehlerStatus + ",\"fehlercode\":\"NICHT_ANGEMELDET\"}",
                        "application/problem+json");
                return;
            }
            quelllaufOffen = true;
            antwort(tausch, 201, "{\"id\":\"" + LAUF_ID + "\"}", "application/json");
        } else if (pfad.endsWith("/abschliessen")) {
            quellenanfragen.add(pfad + "|" + inhalt);
            quelllaufOffen = false;
            JsonNode koerperJson = JSON.readTree(inhalt);
            JsonNode zaehler = koerperJson.path("zaehler");
            if (!zaehler.isObject()) {
                int uebersprungen = koerperJson.path("uebersprungen").asInt();
                zaehler = JSON.createObjectNode()
                        .put("gefunden", neu + dublette + abgelehnt + uebersprungen)
                        .put("neu", neu)
                        .put("dublettePruefsumme", dublette)
                        .put("dubletteFachlich", 0)
                        .put("uebersprungen", uebersprungen)
                        .put("fehler", abgelehnt);
            }
            antwort(tausch, 200, "{\"id\":\"" + LAUF_ID + "\",\"zaehler\":" + zaehler
                    + "}", "application/json");
        } else {
            if (uploadEmpfangen != null) {
                uploadEmpfangen.countDown();
            }
            anfragen.add(tausch.getRequestHeaders().getFirst("Authorization") + "|"
                    + tausch.getRequestHeaders().getFirst("Content-Length") + "|" + koerper.length + "|" + inhalt);
            Antwort antwort = antworten.isEmpty() ? neu() : antworten.poll();
            if (antwort.status() == 202 && (antwort.inhalt().contains("\"status\":\"NEU\"")
                    || antwort.inhalt().contains("\"status\":\"DUBLETTE\""))) {
                String name = dateiname(inhalt);
                String sha256 = pruefsummenNachDateiname.get(name);
                if (sha256 != null) {
                    vorhandenePruefsummen.add(sha256);
                }
            }
            if (antwort.inhalt().contains("\"status\":\"NEU\"")) {
                neu++;
            } else if (antwort.inhalt().contains("\"status\":\"DUBLETTE\"")) {
                dublette++;
            } else if (antwort.inhalt().contains("\"status\":\"ABGELEHNT\"")) {
                abgelehnt++;
            }
            antwort(tausch, antwort.status(), antwort.inhalt(), antwort.typ(), antwort.retryAfter());
        }
    }

    private static void antwort(HttpExchange tausch, int status, String inhalt, String typ) throws IOException {
        antwort(tausch, status, inhalt, typ, null);
    }

    private static void antwort(HttpExchange tausch, int status, String inhalt, String typ, String retryAfter)
            throws IOException {
        tausch.getResponseHeaders().add("Content-Type", typ);
        if (retryAfter != null) {
            tausch.getResponseHeaders().add("Retry-After", retryAfter);
        }
        byte[] bytes = inhalt.getBytes(StandardCharsets.UTF_8);
        tausch.sendResponseHeaders(status, bytes.length);
        tausch.getResponseBody().write(bytes);
        tausch.close();
    }

    private static Antwort neu() {
        return new Antwort(202, "application/json", "[{\"datei\":\"x\",\"status\":\"NEU\",\"id\":\"1\"}]", null);
    }

    private int lauf(String... zusatz) {
        return lauf(gewartet::add, zusatz);
    }

    private int lauf(DriveImport.Warten warte, String... zusatz) {
        return lauf(warte, new DriveImport.ShutdownHooks() {
            @Override
            public void hinzufuegen(Thread hook) {
                Runtime.getRuntime().addShutdownHook(hook);
            }

            @Override
            public void entfernen(Thread hook) {
                Runtime.getRuntime().removeShutdownHook(hook);
            }
        }, zusatz);
    }

    private int lauf(DriveImport.Warten warte, DriveImport.ShutdownHooks hooks, String... zusatz) {
        List<String> args = new ArrayList<>(List.of("--archiv", "http://127.0.0.1:" + server.getAddress().getPort(),
                "--token-datei", tokenDatei.toString()));
        args.addAll(List.of(zusatz));
        args.add(tmp.resolve("UriNet").toString());
        return DriveImport.ausfuehren(new PrintWriter(aus), new PrintWriter(fehler), Map.of(), warte, hooks,
                args.toArray(String[]::new));
    }

    private void datei(String pfad, String inhalt) throws IOException {
        Path ziel = tmp.resolve("UriNet").resolve(pfad);
        Files.createDirectories(ziel.getParent());
        Files.writeString(ziel, inhalt);
        pruefsummenNachDateiname.put(ziel.getFileName().toString(), ArchivClient.sha256(ziel));
    }

    private static String dateiname(String anfrage) {
        String kennung = "filename=\"";
        int anfang = anfrage.indexOf(kennung);
        if (anfang < 0) {
            return "";
        }
        anfang += kennung.length();
        int ende = anfrage.indexOf('"', anfang);
        return ende < 0 ? "" : anfrage.substring(anfang, ende);
    }

    @Test
    void fehlerhafteOptionenAndererBefehleNutzenDieGesetzteFehlerausgabe() {
        for (String[] args : List.of(new String[]{"--unbekannt"}, new String[]{"eingang", "--unbekannt"},
                new String[]{"eingang", "--unbekannt", "vorschlaege"})) {
            aus.getBuffer().setLength(0);
            fehler.getBuffer().setLength(0);
            assertThat(DriveImport.ausfuehren(new PrintWriter(aus), new PrintWriter(fehler), Map.of(), args))
                    .isEqualTo(DriveImport.UNGUELTIG);
            assertThat(fehler.toString()).contains("--unbekannt").doesNotContain("Exception", "at picocli");
            assertThat(aus.toString()).doesNotContain("Exception");
        }
        assertThat(anfragen).isEmpty();
        assertThat(quellenanfragen).isEmpty();
    }

    @Test
    void ordnetEinZaehltUndSendetMitHinweisUndContentLength() throws IOException {
        datei("Kunden/FC Muster/Rechnungen/a.pdf", "%PDF-a");
        datei("Kunden/FC Muster/Rechnungen/b.pdf", "%PDF-b");
        datei("Kunden/FC Muster/Offerten/c.pdf", "%PDF-c");
        datei("Ablage/notiz.gdoc", "{}");
        datei("Ablage/brief.docx", "x");
        datei("Ablage/post.eml", "x");
        datei("Ablage/paket.zip", "x");
        datei("Ablage/.DS_Store", "x");
        antworten.add(new Antwort(415, "application/problem+json", "{\"status\":415,\"fehlercode\":"
                + "\"DATEITYP_UNBEKANNT\",\"detail\":\"Dateityp nicht unterstützt\",\"ergebnisse\":[{\"datei\":"
                + "\"c.pdf\",\"status\":\"ABGELEHNT\",\"fehler\":{\"status\":415,\"fehlercode\":"
                + "\"DATEITYP_UNBEKANNT\",\"detail\":\"Dateityp nicht unterstützt\"}}]}", null));

        antworten.add(new Antwort(202, "application/json",
                "[{\"datei\":\"a.pdf\",\"status\":\"NEU\",\"id\":\"1\"}]", null));
        antworten.add(new Antwort(202, "application/json",
                "[{\"datei\":\"b.pdf\",\"status\":\"DUBLETTE\",\"meldung\":\"bereits vorhanden\"}]", null));
        int code = lauf();

        assertThat(code).isEqualTo(DriveImport.ABGELEHNT);
        assertThat(anfragen).hasSize(3);
        for (String anfrage : anfragen) {
            String[] teile = anfrage.split("\\|", 4);
            assertThat(teile[0]).isEqualTo("Bearer " + TokenDateiTest.TOKEN);
            assertThat(teile[1]).isEqualTo(teile[2]);
        }
        assertThat(anfragen.get(0)).contains("name=\"hinweis\"",
                "Drive-Import; Ordner: UriNet/Kunden/FC Muster/Offerten; Partner: FC Muster; Art: OFFERTE",
                "filename=\"c.pdf\"", "%PDF-c");
        String bericht = aus.toString();
        assertThat(bericht).contains("Bitte als PDF exportieren (1):\n  UriNet/Ablage/notiz.gdoc",
                "UriNet/Ablage/brief.docx – " + Einordnung.GRUND_OFFICE,
                "UriNet/Ablage/post.eml – " + Einordnung.GRUND_EMAIL,
                "UriNet/Ablage/paket.zip – " + Einordnung.GRUND_ARCHIV,
                "UriNet/Ablage/.DS_Store – " + Einordnung.GRUND_SYSTEM,
                "UriNet/Kunden/FC Muster/Offerten/c.pdf – Dateityp nicht unterstützt (415 DATEITYP_UNBEKANNT)",
                "Kontrolle: 8 = 1 + 1 + 5 + 1 (geht auf)");
        assertThat(bericht + fehler).doesNotContain(TokenDateiTest.TOKEN.substring(16));
    }

    @Test
    void sendetArtUndKlassifikationenAlsUnbestaetigteVorbelegung() throws IOException {
        datei("a.pdf", "%PDF-a");

        assertThat(lauf("--art", "PROJEKTDOKUMENT", "--klassifikation", "fachgebiet=bau"))
                .isEqualTo(DriveImport.OK);

        assertThat(anfragen).singleElement().asString()
                .contains("name=\"art\"", "PROJEKTDOKUMENT", "name=\"klassifikationen\"",
                        "{\"fachgebiet\":[\"bau\"]}", "name=\"dateien\"");
    }

    @Test
    void altbestandLeitetDokumentartJahrUndAusgabeAusPfadAb() throws IOException {
        datei("Bulletin/2026/1.pdf", "%PDF-a");
        datei("Bulletin/2026/3.pdf", "%PDF-b");

        assertThat(lauf("--altbestand", "--klassifikation", "fachgebiet=bau")).isEqualTo(DriveImport.OK);

        assertThat(anfragen).hasSize(2);
        assertThat(anfragen.get(0)).contains("name=\"art\"", "BULLETIN",
                "Reihe: BULLETIN; Jahr: 2026; Ausgabe: 1", "{\"fachgebiet\":[\"bau\"]}");
        assertThat(anfragen.get(1)).contains("Reihe: BULLETIN; Jahr: 2026; Ausgabe: 3");
        assertThat(aus.toString()).contains("Altbestand nach Reihe und Jahr (Dateien im Quellordner):",
                "BULLETIN / 2026: 2 Dateien; Ausgabe-Nr. erkannt: [1, 3]; nicht erkannt: 0",
                "Lücken: nicht geprüft; massgeblich ist der serverseitige Lückenbericht.");
    }

    @Test
    void altbestandsberichtZaehltDoppelteAusgabenummern() throws IOException {
        datei("Bulletin/2026/3.pdf", "%PDF-a");
        datei("Bulletin/2026/Ausgabe-3.pdf", "%PDF-b");

        assertThat(lauf("--altbestand", "--klassifikation", "fachgebiet=bau")).isEqualTo(DriveImport.OK);

        assertThat(aus.toString()).contains(
                "BULLETIN / 2026: 2 Dateien; Ausgabe-Nr. erkannt: [3]; nicht erkannt: 0; Dubletten: 1");
    }

    @Test
    void altbestandsberichtZaehltAuchDateienNachTokenabbruch() throws IOException {
        datei("Bulletin/2026/1.pdf", "%PDF-a");
        datei("Bulletin/2026/3.pdf", "%PDF-b");
        datei("Bulletin/2026/5.pdf", "%PDF-c");
        antworten.add(neu());
        antworten.add(new Antwort(401, "application/problem+json",
                "{\"status\":401,\"fehlercode\":\"NICHT_ANGEMELDET\"}", null));

        assertThat(lauf("--altbestand", "--klassifikation", "fachgebiet=bau")).isEqualTo(DriveImport.ABGEBROCHEN);

        assertThat(anfragen).hasSize(2);
        assertThat(aus.toString()).contains(
                "BULLETIN / 2026: 3 Dateien; Ausgabe-Nr. erkannt: [1, 3, 5]; nicht erkannt: 0",
                "Kontrolle: 3 = 1 + 0 + 1 + 1 (geht auf)");
    }

    @Test
    void altbestandTrockenlaufErkenntDateienOhneKlassifikationZuLesen() throws IOException {
        datei("Merkblatt/2025/12-2025.pdf", "%PDF-a");

        assertThat(lauf("--altbestand", "--trockenlauf")).isEqualTo(DriveImport.OK);

        assertThat(anfragen).isEmpty();
        assertThat(aus.toString()).contains("Reihe: MERKBLATT; Jahr: 2025; Ausgabe: 12",
                "MERKBLATT / 2025: 1 Dateien; Ausgabe-Nr. erkannt: [12]; nicht erkannt: 0");
    }

    @Test
    void altbestandLaedtUnbekannteReihenUndMehrdeutigeJahreNicht() throws IOException {
        datei("Unbekannt/2026/1.pdf", "%PDF-a");
        datei("Bulletin/2025/2026/2.pdf", "%PDF-b");

        assertThat(lauf("--altbestand", "--klassifikation", "fachgebiet=bau")).isEqualTo(DriveImport.OK);

        assertThat(anfragen).isEmpty();
        assertThat(aus.toString()).contains("Reihe nicht erkannt", "Jahr mehrdeutig",
                "Kontrolle: 2 = 0 + 0 + 2 + 0 (geht auf)");
    }

    @Test
    void klassifikationenOhneArtWerdenAbgelehntOhneAnfrage() throws IOException {
        datei("a.pdf", "%PDF-a");

        assertThat(lauf("--klassifikation", "fachgebiet=bau")).isEqualTo(DriveImport.UNGUELTIG);

        assertThat(anfragen).isEmpty();
        assertThat(fehler.toString()).contains("--art und --klassifikation");
    }

    @Test
    void wiederholt503NachRetryAfterUndBrichtBei401Ab() throws IOException {
        datei("a.pdf", "%PDF-a");
        datei("b.pdf", "%PDF-b");
        datei("c.pdf", "%PDF-c");
        antworten.add(new Antwort(503, "application/problem+json",
                "{\"status\":503,\"fehlercode\":\"SPEICHER_NICHT_ERREICHBAR\"}", "30"));
        antworten.add(neu());
        antworten.add(new Antwort(401, "application/problem+json",
                "{\"status\":401,\"fehlercode\":\"NICHT_ANGEMELDET\"}", null));

        int code = lauf();

        assertThat(code).isEqualTo(DriveImport.ABGEBROCHEN);
        assertThat(gewartet).containsExactly(Duration.ofSeconds(30));
        assertThat(anfragen).hasSize(3);
        assertThat(aus.toString()).contains("UriNet/c.pdf – Lauf abgebrochen: Archiv lehnt das Token ab (401",
                "Kontrolle: 3 = 1 + 0 + 1 + 1 (geht auf)");
    }

    @Test
    void gibtNachZuVielen503AufUndZaehltAlsAbgelehnt() throws IOException {
        datei("a.pdf", "%PDF-a");
        for (int i = 0; i < ArchivClient.MAX_VERSUCHE; i++) {
            antworten.add(new Antwort(503, "application/problem+json",
                    "{\"status\":503,\"fehlercode\":\"UEBERLASTET\",\"detail\":\"Archiv ausgelastet\"}", "1"));
        }

        assertThat(lauf()).isEqualTo(DriveImport.ABGELEHNT);
        assertThat(gewartet).hasSize(ArchivClient.MAX_VERSUCHE - 1);
        assertThat(aus.toString()).contains("UriNet/a.pdf – Archiv ausgelastet (503 UEBERLASTET), bitte später");
    }

    @Test
    void wartetBeiUploadKontingentUndSetztImportFort() throws IOException {
        datei("a.pdf", "%PDF-a");
        antworten.add(new Antwort(429, "application/problem+json",
                "{\"status\":429,\"fehlercode\":\"ZU_VIELE_ANFRAGEN\"}", "7"));
        antworten.add(neu());

        assertThat(lauf()).isEqualTo(DriveImport.OK);

        assertThat(gewartet).containsExactly(Duration.ofSeconds(7));
        assertThat(anfragen).hasSize(2);
        assertThat(aus.toString()).contains("übertragen:       UriNet/a.pdf");
        assertThat(fehler.toString()).contains("Upload-Kontingent erreicht", "Wartezeit abgelaufen")
                .doesNotContain("a.pdf");
    }

    @Test
    void unterbrechungWaehrenKontingentwartensSchliesstLaufUndErlaubtNeustart() throws IOException {
        datei("a.pdf", "%PDF-a");
        antworten.add(new Antwort(429, "application/problem+json",
                "{\"status\":429,\"fehlercode\":\"ZU_VIELE_ANFRAGEN\"}", "30"));

        assertThat(lauf(dauer -> {
            throw new InterruptedException("synthetische Unterbrechung");
        })).isEqualTo(DriveImport.ABGEBROCHEN);

        assertThat(quelllaufOffen).isFalse();
        assertThat(aus.toString()).contains("Quelllauf: " + LAUF_ID);
        assertThat(quellenanfragen.stream().anyMatch(anfrage ->
                anfrage.contains("/abschliessen|") && anfrage.contains("\"abgebrochen\":true"))).isTrue();

        Thread.interrupted();
        assertThat(lauf()).as("%s%s", aus, fehler).isEqualTo(DriveImport.OK);

        assertThat(quelllaufOffen).isFalse();
        assertThat(quellenanfragen.stream()
                .filter(anfrage -> anfrage.startsWith("/api/v1/quellen/drive/laeufe|")).count()).isEqualTo(2);
        assertThat(quellenanfragen).noneMatch(anfrage -> anfrage.contains("QUELLE_LAEUFT"));
        assertThat(anfragen).hasSize(2);
    }

    @Test
    void stopptBeiRetryAfterUeberObergrenzeOhneDateiAbzulehnen() throws IOException {
        datei("a.pdf", "%PDF-a");
        antworten.add(new Antwort(429, "application/problem+json",
                "{\"status\":429,\"fehlercode\":\"ZU_VIELE_ANFRAGEN\"}", "3600"));

        assertThat(lauf("--max-wartezeit", "PT1M")).isEqualTo(DriveImport.KONTINGENT_ERREICHT);

        assertThat(gewartet).isEmpty();
        assertThat(Files.exists(tmp.resolve("UriNet/a.pdf"))).isTrue();
        assertThat(aus.toString()).contains("übersprungen:").doesNotContain("abgelehnt:");
        assertThat(fehler.toString()).contains("überschreitet die eingestellte Obergrenze",
                "Quelldateien bleiben erhalten");
    }

    @Test
    void trockenlaufBrauchtTokenUndUebertraegtNichts() throws IOException {
        datei("Buchhaltung 2026/a.pdf", "%PDF-a");
        datei("x.gsheet", "{}");
        tokenDatei = tmp.resolve("fehlt");

        assertThat(lauf("--trockenlauf")).isEqualTo(DriveImport.UNGUELTIG);
        assertThat(anfragen).isEmpty();
        assertThat(quellenanfragen).isEmpty();
        assertThat(aus.toString()).isEmpty();
        assertThat(fehler.toString()).contains("Token-Datei", "nicht gefunden");
    }

    @Test
    void trockenlaufFragtPruefsummenAbUndSchliesstZaehlerAufServerAb() throws IOException {
        datei("a.pdf", "%PDF-same");
        datei("b.pdf", "%PDF-same");
        datei("c.pdf", "%PDF-existing");
        vorhandenePruefsummen.add(ArchivClient.sha256(tmp.resolve("UriNet/c.pdf")));

        assertThat(lauf("--trockenlauf")).isEqualTo(DriveImport.OK);

        assertThat(anfragen).isEmpty();
        assertThat(quellenanfragen).hasSize(3);
        assertThat(quellenanfragen.get(0)).contains("\"sha256\"");
        assertThat(quellenanfragen.get(1)).contains("\"art\":\"TROCKEN\"");
        assertThat(quellenanfragen.get(2)).contains("\"gefunden\":3", "\"neu\":1",
                "\"dublettePruefsumme\":2", "\"uebersprungen\":0", "\"fehler\":0");
        assertThat(aus.toString()).contains("schon vorhanden:  UriNet/b.pdf",
                "schon vorhanden:  UriNet/c.pdf", "Kontrolle: 3 = 1 + 2 + 0 + 0 (geht auf)",
                "Serverzähler: gefunden 3, neu 1, Dublette nach Prüfsumme 2, übersprungen 0, Fehler 0");
    }

    @Test
    void vorabBekanntePruefsummenZaehlenAlsSchonVorhandenUndWerdenImQuelllaufUebersprungen()
            throws IOException {
        datei("a.pdf", "%PDF-existing");
        vorhandenePruefsummen.add(ArchivClient.sha256(tmp.resolve("UriNet/a.pdf")));

        assertThat(lauf()).isEqualTo(DriveImport.OK);

        assertThat(anfragen).isEmpty();
        assertThat(aus.toString()).contains("schon vorhanden:  UriNet/a.pdf",
                "Schon vorhanden: 1", "Übersprungen:    0",
                "Vor dem Upload erkannte Prüfsummen zählen hier als «schon vorhanden»",
                "Archiv-Quelllauf",
                "Serverzähler: gefunden 1, neu 0, Dublette nach Prüfsumme 0, übersprungen 1, Fehler 0");
        assertThat(quellenanfragen.getLast()).contains("\"uebersprungen\":1");
    }

    @Test
    void pruefsummenabfrageBrichtBei401Und403VorDemErstenUploadAb() throws IOException {
        datei("a.pdf", "%PDF-a");
        for (int status : List.of(401, 403)) {
            anfragen.clear();
            quellenanfragen.clear();
            aus.getBuffer().setLength(0);
            fehler.getBuffer().setLength(0);
            pruefsummenAnfragen = 0;
            pruefsummenFehlerBei = 1;
            pruefsummenFehlerStatus = status;

            assertThat(lauf()).isEqualTo(DriveImport.ABGEBROCHEN);

            assertThat(anfragen).isEmpty();
            assertThat(quellenanfragen).hasSize(1);
            assertThat(fehler.toString()).contains(Integer.toString(status));
        }
    }

    @Test
    void voruebergehenderFehlerBeiNeuerPruefsummeLehntNurDieseDateiAb() throws IOException {
        datei("a.pdf", "%PDF-before");
        datei("b.pdf", "%PDF-b");
        dateiNachErsterPruefsummenabfrage = tmp.resolve("UriNet/a.pdf");
        neuerDateiinhalt = "%PDF-changed";
        pruefsummenFehlerBei = 2;
        pruefsummenFehlerStatus = 503;

        assertThat(lauf()).isEqualTo(DriveImport.ABGELEHNT);

        assertThat(anfragen).hasSize(1);
        assertThat(anfragen.getFirst()).contains("filename=\"b.pdf\"");
        assertThat(aus.toString()).contains("UriNet/a.pdf – Synthetische Prüfsummenabfrage fehlgeschlagen (503",
                "übertragen:       UriNet/b.pdf", "Kontrolle: 2 = 1 + 0 + 0 + 1 (geht auf)")
                .doesNotContain("UriNet/b.pdf – Lauf abgebrochen");
        assertThat(pruefsummenAnfragen).isEqualTo(2);
    }

    @Test
    void geaenderteDateiWirdMitNeuerPruefsummeHochgeladen() throws IOException {
        datei("a.pdf", "%PDF-before");
        dateiNachErsterPruefsummenabfrage = tmp.resolve("UriNet/a.pdf");
        neuerDateiinhalt = "%PDF-changed";

        assertThat(lauf()).isEqualTo(DriveImport.OK);

        String neuePruefsumme = ArchivClient.sha256(tmp.resolve("UriNet/a.pdf"));
        List<String> pruefsummenabfragen = quellenanfragen.stream()
                .filter(anfrage -> anfrage.startsWith("/api/v1/dokumente/pruefsummen|"))
                .toList();
        assertThat(pruefsummenabfragen).hasSize(2);
        assertThat(pruefsummenabfragen.getLast()).contains(neuePruefsumme);
        assertThat(anfragen).hasSize(1);
        assertThat(anfragen.getFirst()).contains("%PDF-changed").doesNotContain("%PDF-before");
    }

    @Test
    void zugangsabbruchBeimQuelllaufstartBeendetOhneUploadOderZaehler() throws IOException {
        datei("a.pdf", "%PDF-a");
        for (int status : List.of(401, 403)) {
            anfragen.clear();
            quellenanfragen.clear();
            aus.getBuffer().setLength(0);
            fehler.getBuffer().setLength(0);
            pruefsummenAnfragen = 0;
            quelllaufStartFehlerStatus = status;

            assertThat(lauf()).isEqualTo(DriveImport.ABGEBROCHEN);

            assertThat(anfragen).isEmpty();
            assertThat(quellenanfragen).hasSize(2);
            assertThat(quellenanfragen.getLast()).contains("/quellen/drive/laeufe|");
            assertThat(aus.toString()).doesNotContain("Gefunden:");
            assertThat(fehler.toString()).contains(
                    Integer.toString(status), "Quelllauf konnte nicht gestartet werden",
                    "keine Dateien wurden verarbeitet");
        }
    }

    @Test
    void echterLaufOrdnetUploadZuUndMeldetUebersprungeneDateien() throws IOException {
        datei("a.pdf", "%PDF-a");
        datei("x.gsheet", "{}");

        assertThat(lauf()).isEqualTo(DriveImport.OK);

        assertThat(anfragen).hasSize(1);
        assertThat(anfragen.getFirst()).contains("name=\"quelllauf\"", LAUF_ID);
        assertThat(quellenanfragen).hasSize(3);
        assertThat(quellenanfragen.get(1)).contains("\"art\":\"ECHT\"");
        assertThat(quellenanfragen.get(2)).contains("\"uebersprungen\":1");
    }

    @Test
    void setztAbgebrochenenImportOhneDoppelteUploadsFortUndBeachtetVerworfeneDateien() throws IOException {
        datei("a.pdf", "%PDF-a");
        datei("b.pdf", "%PDF-b");
        String hashA = pruefsummenNachDateiname.get("a.pdf");
        antworten.add(new Antwort(202, "application/json",
                "[{\"datei\":\"a.pdf\",\"status\":\"NEU\",\"id\":\"1\"}]", null));
        antworten.add(new Antwort(429, "application/problem+json",
                "{\"status\":429,\"fehlercode\":\"ZU_VIELE_ANFRAGEN\"}", "3600"));

        assertThat(lauf("--max-wartezeit", "PT1M")).isEqualTo(DriveImport.KONTINGENT_ERREICHT);
        assertThat(anfragen).hasSize(2);
        assertThat(vorhandenePruefsummen).contains(hashA);

        aus.getBuffer().setLength(0);
        antworten.add(new Antwort(202, "application/json",
                "[{\"datei\":\"b.pdf\",\"status\":\"NEU\",\"id\":\"2\"}]", null));
        assertThat(lauf()).isEqualTo(DriveImport.OK);

        assertThat(anfragen).hasSize(3);
        assertThat(anfragen.stream().filter(anfrage -> anfrage.contains("filename=\"a.pdf\""))).hasSize(1);
        assertThat(anfragen.stream().filter(anfrage -> anfrage.contains("filename=\"b.pdf\""))).hasSize(2);
        assertThat(aus.toString()).contains("schon vorhanden:  UriNet/a.pdf",
                "Serverzähler: gefunden 3, neu 2, Dublette nach Prüfsumme 0, übersprungen 1, Fehler 0");

        vorhandenePruefsummen.remove(hashA);
        aus.getBuffer().setLength(0);
        antworten.add(new Antwort(202, "application/json",
                "[{\"datei\":\"a.pdf\",\"status\":\"NEU\",\"id\":\"3\"}]", null));
        assertThat(lauf()).isEqualTo(DriveImport.OK);

        assertThat(anfragen).hasSize(4);
        assertThat(anfragen.stream().filter(anfrage -> anfrage.contains("filename=\"a.pdf\""))).hasSize(2);
    }

    @Test
    void signalImEigenenProzessSchliesstLaufAlsAbgebrochenAb() throws Exception {
        datei("a.pdf", "%PDF-a");
        antworten.add(new Antwort(429, "application/problem+json",
                "{\"status\":429,\"fehlercode\":\"ZU_VIELE_ANFRAGEN\"}", "60"));
        uploadEmpfangen = new CountDownLatch(1);
        String java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        String classpath = System.getProperty("surefire.test.class.path", System.getProperty("java.class.path"));
        Process prozess = new ProcessBuilder(java, "-cp", classpath, DriveImport.class.getName(),
                "--archiv", "http://127.0.0.1:" + server.getAddress().getPort(),
                "--token-datei", tokenDatei.toString(), "--quelle", "drive",
                "--max-wartezeit", "PT1M", tmp.resolve("UriNet").toString()).start();
        try {
            assertThat(uploadEmpfangen.await(10, TimeUnit.SECONDS)).isTrue();
            prozess.destroy();
            assertThat(prozess.waitFor(10, TimeUnit.SECONDS)).isTrue();
            assertThat(prozess.exitValue()).isEqualTo(143);
        } finally {
            if (prozess.isAlive()) {
                prozess.destroyForcibly();
                prozess.waitFor(10, TimeUnit.SECONDS);
            }
        }
        String abschluss = quellenanfragen.getLast();
        assertThat(abschluss).contains("/abschliessen", "\"abgebrochen\":true");
    }

    @Test
    void quellenlaufStartfehlerWirdAngezeigtUndKeinUploadGesendet() throws IOException {
        datei("a.pdf", "%PDF-a");
        // A bad source code is rejected by the source registry; the client validates only the code's shape.

        assertThat(lauf("--quelle", "unbekannt")).isEqualTo(DriveImport.ABGELEHNT);

        assertThat(anfragen).isEmpty();
        assertThat(fehler.toString()).contains("Quelle nicht gefunden (404 NICHT_GEFUNDEN)");
    }

    @Test
    void unlesbareDateiGiltSofortAlsNichtLesbarOhneAnfrageUndOhneWiederholung() throws IOException {
        datei("a.pdf", "%PDF-a");
        datei("gesperrt.pdf", "%PDF-b");
        Path gesperrt = tmp.resolve("UriNet/gesperrt.pdf");
        Files.setPosixFilePermissions(gesperrt, PosixFilePermissions.fromString("---------"));
        assumeFalse(Files.isReadable(gesperrt), "läuft als root, Leserechte greifen nicht");

        assertThat(lauf()).isEqualTo(DriveImport.ABGELEHNT);
        assertThat(anfragen).hasSize(1);
        assertThat(gewartet).isEmpty();
        assertThat(aus.toString()).contains("UriNet/gesperrt.pdf – " + ArchivClient.NICHT_LESBAR,
                "Kontrolle: 2 = 1 + 0 + 0 + 1 (geht auf)").doesNotContain("nicht erreichbar");
    }

    @Test
    void trockenlaufZaehltUnlesbarenOrdnerInDerKontrolle() throws IOException {
        datei("a.pdf", "%PDF-a");
        datei("zu/b.pdf", "%PDF-b");
        Path zu = tmp.resolve("UriNet/zu");
        Files.setPosixFilePermissions(zu, PosixFilePermissions.fromString("---------"));
        try {
            assumeFalse(Files.isReadable(zu), "läuft als root, Leserechte greifen nicht");
            assertThat(lauf("--trockenlauf")).isEqualTo(DriveImport.ABGELEHNT);
            assertThat(aus.toString()).contains("Abgelehnt:       1", "Kontrolle: 2 = 1 + 0 + 0 + 1 (geht auf)");
        } finally {
            Files.setPosixFilePermissions(zu, PosixFilePermissions.fromString("rwx------"));
        }
    }

    @Test
    void versteckterStartordnerZaehltNichtAlsVersteckt() throws IOException {
        Path wurzel = tmp.resolve(".drive");
        Files.createDirectories(wurzel.resolve(".tmp.drivedownload"));
        Files.writeString(wurzel.resolve("a.pdf"), "%PDF-a");
        Files.writeString(wurzel.resolve(".tmp.drivedownload/teil.pdf"), "%PDF-t");

        assertThat(DriveImport.ausfuehren(new PrintWriter(aus), new PrintWriter(fehler), Map.of(), gewartet::add,
                "--trockenlauf", "--archiv", "http://127.0.0.1:" + server.getAddress().getPort(),
                "--token-datei", tokenDatei.toString(), wurzel.toString())).isEqualTo(DriveImport.OK);
        assertThat(aus.toString()).contains("würde übertragen: .drive/a.pdf",
                "übersprungen:     .drive/.tmp.drivedownload/teil.pdf – " + Einordnung.GRUND_VERSTECKTER_ORDNER,
                "Kontrolle: 2 = 1 + 0 + 1 + 0 (geht auf)");
    }

    @Test
    void dateinameMitSteuerzeichenGehtNieAlsAnfrageRaus() throws Exception {
        datei("a.pdf", "%PDF-a");
        ArchivClient client = new ArchivClient(java.net.URI.create("http://127.0.0.1:"
                + server.getAddress().getPort()), TokenDateiTest.TOKEN, gewartet::add);

        ArchivClient.Ergebnis ergebnis = client.senden(tmp.resolve("UriNet/a.pdf"), "a\r\nX-Kopf: b.pdf", "h");

        assertThat(ergebnis.status()).isEqualTo(ArchivClient.Status.ABGELEHNT);
        assertThat(ergebnis.grund()).contains("Steuerzeichen");
        assertThat(anfragen).isEmpty();
    }

    @Test
    void verweigertHttpAusserhalbVonLocalhostUndLockereTokenDatei() throws IOException {
        datei("a.pdf", "%PDF-a");
        assertThat(DriveImport.ausfuehren(new PrintWriter(aus), new PrintWriter(fehler), Map.of(),
                "--archiv", "http://archiv.example", tmp.resolve("UriNet").toString()))
                .isEqualTo(DriveImport.UNGUELTIG);
        Files.setPosixFilePermissions(tokenDatei, PosixFilePermissions.fromString("rw-r--r--"));
        assertThat(lauf()).isEqualTo(DriveImport.UNGUELTIG);
        assertThat(anfragen).isEmpty();
        assertThat(fehler.toString()).contains("chmod 600");
    }
}
