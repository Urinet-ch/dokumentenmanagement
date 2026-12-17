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
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/** Unterbefehl «vorschlaege» gegen einen lokalen Mock des Archivs (Spec 09, Aufgabe 29.14, Teil Werkzeug). */
class VorschlaegeBefehlTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String LAUF_ID = "865335ab-8ea9-4c50-a1dd-ff7c2748e3ee";

    record Antwort(int status, String inhalt, String retryAfter) {
    }

    @TempDir
    Path tmp;

    private HttpServer server;
    private Path ordner;
    private Path tokenDatei;
    private Path protokoll;
    private final Deque<Antwort> antworten = new ArrayDeque<>();
    private final Deque<Antwort> abschlussAntworten = new ArrayDeque<>();
    private final List<String> uploads = new ArrayList<>();
    private final List<String> pruefsummenAnfragen = new ArrayList<>();
    private final List<String> abschluesse = new ArrayList<>();
    private final List<String> laeufe = new ArrayList<>();
    private final List<String> laufPfade = new ArrayList<>();
    private final List<Duration> gewartet = new ArrayList<>();
    private final StringWriter aus = new StringWriter();
    private final StringWriter fehler = new StringWriter();
    private int neu;
    private int dublette;
    private int abgelehnt;
    private List<String> vorhandeneSummen = List.of();
    private Antwort startAntwort;
    private boolean netzfehler;
    private boolean abschlussAntwortVerloren;
    private Path aendernNachVorpruefung;
    private CountDownLatch abschlussAngekommen;
    private CountDownLatch abschlussFreigeben;

    @BeforeEach
    void starten() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/api/v1", this::beantworten);
        server.start();
        ordner = Files.createDirectory(tmp.resolve("belege"));
        tokenDatei = tmp.resolve("token");
        Files.writeString(tokenDatei, TokenDateiTest.TOKEN);
        Files.setPosixFilePermissions(tokenDatei, PosixFilePermissions.fromString("rw-------"));
        protokoll = tmp.resolve("protokoll.log");
    }

    @AfterEach
    void stoppen() {
        server.stop(0);
    }

    private void beantworten(HttpExchange tausch) throws IOException {
        String pfad = tausch.getRequestURI().getPath();
        String inhalt = new String(tausch.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        if (pfad.equals("/api/v1/dokumente/pruefsummen")) {
            pruefsummenAnfragen.add(inhalt);
            JsonNode summen = JSON.readTree(inhalt).path("sha256");
            List<String> vorhanden = new ArrayList<>();
            summen.forEach(s -> {
                if (vorhandeneSummen.contains(s.asText())) {
                    vorhanden.add(s.asText());
                }
            });
            senden(tausch, new Antwort(200, "{\"vorhanden\":" + JSON.writeValueAsString(vorhanden) + "}", null));
        } else if (pfad.matches("/api/v1/quellen/[^/]+/laeufe")) {
            laeufe.add(inhalt);
            laufPfade.add(pfad);
            if (startAntwort != null) {
                senden(tausch, startAntwort);
                return;
            }
            neu = 0;
            dublette = 0;
            abgelehnt = 0;
            if (aendernNachVorpruefung != null) {
                Files.writeString(aendernNachVorpruefung, "geändert");
            }
            senden(tausch, new Antwort(201, "{\"id\":\"" + LAUF_ID + "\"}", null));
        } else if (pfad.endsWith("/abschliessen")) {
            abschluesse.add(inhalt);
            if (abschlussAntwortVerloren && abschluesse.size() == 1) {
                tausch.close();
                return;
            }
            if (abschlussAngekommen != null && abschluesse.size() == 1) {
                abschlussAngekommen.countDown();
                try {
                    if (!abschlussFreigeben.await(15, TimeUnit.SECONDS)) {
                        throw new IOException("Abschluss wurde nicht freigegeben");
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IOException(e);
                }
            }
            if (!abschlussAntworten.isEmpty()) {
                senden(tausch, abschlussAntworten.poll());
                return;
            }
            JsonNode koerper = JSON.readTree(inhalt);
            JsonNode zaehler = koerper.path("zaehler");
            if (!zaehler.isObject()) {
                int uebersprungen = koerper.path("uebersprungen").asInt();
                zaehler = JSON.createObjectNode().put("gefunden", neu + dublette + abgelehnt + uebersprungen)
                        .put("neu", neu).put("dublettePruefsumme", dublette).put("dubletteFachlich", 0)
                        .put("uebersprungen", uebersprungen).put("fehler", abgelehnt);
            }
            senden(tausch, new Antwort(200, "{\"id\":\"" + LAUF_ID + "\",\"zaehler\":" + zaehler + "}", null));
        } else {
            uploads.add(inhalt);
            if (netzfehler) {
                tausch.close();
                return;
            }
            Antwort antwort = antworten.isEmpty() ? ergebnis("NEU") : antworten.poll();
            if (antwort.inhalt().contains("\"status\":\"NEU\"")) {
                neu++;
            } else if (antwort.inhalt().contains("\"status\":\"DUBLETTE\"")) {
                dublette++;
            } else if (antwort.status() == 422 || antwort.inhalt().contains("\"status\":\"ABGELEHNT\"")) {
                abgelehnt++;
            }
            senden(tausch, antwort);
        }
    }

    private static void senden(HttpExchange tausch, Antwort antwort) throws IOException {
        tausch.getResponseHeaders().add("Content-Type", "application/json");
        if (antwort.retryAfter() != null) {
            tausch.getResponseHeaders().add("Retry-After", antwort.retryAfter());
        }
        byte[] bytes = antwort.inhalt().getBytes(StandardCharsets.UTF_8);
        tausch.sendResponseHeaders(antwort.status(), bytes.length);
        tausch.getResponseBody().write(bytes);
        tausch.close();
    }

    private static Antwort ergebnis(String status) {
        return new Antwort(202, "[{\"datei\":\"x\",\"status\":\"" + status
                + "\",\"vorschlag\":\"ANGENOMMEN\"}]", null);
    }

    private static Antwort fehlerAntwort(int status, String code) {
        return new Antwort(status, "{\"status\":" + status + ",\"fehlercode\":\"" + code
                + "\",\"detail\":\"Fehler\"}", null);
    }

    private int lauf(String... zusatz) {
        List<String> args = new ArrayList<>(List.of("vorschlaege", "--archiv",
                "http://127.0.0.1:" + server.getAddress().getPort(), "--token-datei", tokenDatei.toString(),
                "--protokoll", protokoll.toString()));
        args.addAll(List.of(zusatz));
        args.add(ordner.toString());
        return DriveImport.ausfuehren(new PrintWriter(aus), new PrintWriter(fehler), Map.of(), gewartet::add,
                args.toArray(String[]::new));
    }

    private Path original(String name, String inhalt) throws IOException {
        return Files.writeString(ordner.resolve(name), inhalt);
    }

    private void vorschlag(String name, String format, String sha256) throws IOException {
        Files.writeString(ordner.resolve(name + VorschlagDatei.ENDUNG), "{\"format\":\"" + format + "\",\"sha256\":\""
                + sha256 + "\",\"modell\":\"test-modell\",\"felder\":{\"art\":{\"wert\":\"LIEFERANTENBELEG\","
                + "\"sicherheit\":0.95},\"tags\":{\"wert\":[\"geheimer-wert\"]}}}");
    }

    private void paar(String name, String inhalt) throws IOException {
        Path datei = original(name, inhalt);
        vorschlag(name, VorschlagDatei.FORMAT, ArchivClient.sha256(datei));
    }

    private List<String> inhalte() throws IOException {
        try (Stream<Path> s = Files.list(ordner)) {
            return s.map(p -> p.getFileName() + "=" + readUnchecked(p)).sorted().toList();
        }
    }

    private static String readUnchecked(Path p) {
        try {
            return Files.readString(p);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    void ladetNurOriginaleMitGueltigemVorschlagHochUndZaehltDenRest() throws IOException {
        paar("a-beleg.pdf", "%PDF-a");
        paar("b-beleg.pdf", "%PDF-b");
        original("c-ohne.pdf", "%PDF-c");
        Files.writeString(ordner.resolve("d-waise.pdf" + VorschlagDatei.ENDUNG), "{}");
        Path e = original("e-falsche-summe.pdf", "%PDF-e");
        vorschlag("e-falsche-summe.pdf", VorschlagDatei.FORMAT, "0".repeat(64));
        original("f-format.pdf", "%PDF-f");
        vorschlag("f-format.pdf", "urinet-vorschlag-v2", ArchivClient.sha256(ordner.resolve("f-format.pdf")));
        original("g-gross.pdf", "%PDF-g");
        Files.writeString(ordner.resolve("g-gross.pdf" + VorschlagDatei.ENDUNG), " ".repeat(65 * 1024));
        antworten.add(ergebnis("NEU"));
        antworten.add(ergebnis("DUBLETTE"));
        List<String> vorher = inhalte();

        int code = lauf();

        assertThat(code).isEqualTo(DriveImport.ABGELEHNT);
        assertThat(uploads).hasSize(2);
        for (String upload : uploads) {
            assertThat(upload).contains("name=\"vorschlag\"", "Content-Type: application/json",
                    "urinet-vorschlag-v1");
            assertThat(upload.split("name=\"dateien\"", -1)).hasSize(2);
            assertThat(upload).doesNotContain("c-ohne", "d-waise", "e-falsche", "f-format", "g-gross");
        }
        assertThat(aus.toString()).contains("Gefunden: 7", "UEBERTRAGEN: 1", "SCHON_VORHANDEN: 1",
                "OHNE_VORSCHLAG: 1", "VERWAIST: 1", "VORSCHLAG_UNGUELTIG: 3", "(geht auf)");
        assertThat(aus.toString()).doesNotContain("Zähler des Archivs weichen");
        assertThat(inhalte()).isEqualTo(vorher);
        assertThat(e).exists();
    }

    @Test
    void trockenlaufLaedtNichtHochUndMeldetZaehlerAlsTrockenlauf() throws IOException {
        paar("a.pdf", "%PDF-a");
        paar("b.pdf", "%PDF-b");
        original("c.pdf", "%PDF-c");
        vorhandeneSummen = List.of(ArchivClient.sha256(ordner.resolve("b.pdf")));

        int code = lauf("--trockenlauf");

        assertThat(code).isEqualTo(DriveImport.OK);
        assertThat(uploads).isEmpty();
        assertThat(laeufe).singleElement().asString().contains("TROCKEN");
        assertThat(abschluesse).singleElement().asString().contains("\"gefunden\":0".replace("0", "3"),
                "\"neu\":1", "\"dublettePruefsumme\":1", "\"uebersprungen\":1", "\"fehler\":0");
        assertThat(aus.toString()).contains("WUERDE_UEBERTRAGEN: 1", "SCHON_VORHANDEN: 1", "OHNE_VORSCHLAG: 1");
    }

    @Test
    void fehlendeStandardquelleErklaertDasVorgehenOhneUpload() throws IOException {
        paar("a.pdf", "%PDF-a");
        startAntwort = fehlerAntwort(404, "NICHT_GEFUNDEN");

        assertThat(lauf()).isEqualTo(DriveImport.ABGELEHNT);

        assertThat(fehler.toString()).contains("Quelle «drive»", "HTTP 404", "Quellenregister anlegen", "--quelle");
        assertThat(laufPfade).containsExactly("/api/v1/quellen/drive/laeufe");
        assertThat(uploads).isEmpty();
        assertThat(abschluesse).isEmpty();
    }

    @Test
    void fehlendeAngegebeneQuelleWirdAuchImTrockenlaufGemeldet() {
        startAntwort = fehlerAntwort(404, "NICHT_GEFUNDEN");

        assertThat(lauf("--trockenlauf", "--quelle", "andere-quelle")).isEqualTo(DriveImport.ABGELEHNT);

        assertThat(fehler.toString()).contains("Quelle «andere-quelle»", "Quellenregister anlegen", "--quelle");
        assertThat(laufPfade).containsExactly("/api/v1/quellen/andere-quelle/laeufe");
        assertThat(uploads).isEmpty();
        assertThat(abschluesse).isEmpty();
    }

    @Test
    void andererFehlerBeimLaufstartWirdNichtAlsFehlendeQuelleGemeldet() {
        startAntwort = fehlerAntwort(403, "NICHT_BERECHTIGT");

        assertThat(lauf()).isEqualTo(DriveImport.ABGELEHNT);

        assertThat(fehler.toString()).contains("403", "NICHT_BERECHTIGT").doesNotContain("Quellenregister anlegen");
        assertThat(uploads).isEmpty();
    }

    @Test
    void ausgabenNennenWederDateinamenNochWerteDasProtokollOrdnetNummernZu() throws IOException {
        paar("geheim-name.pdf", "%PDF-a");
        original("auch-geheim.pdf", "%PDF-b");
        antworten.add(fehlerAntwort(422, "VORSCHLAG_UNGUELTIG"));

        int code = lauf();

        assertThat(code).isEqualTo(DriveImport.ABGELEHNT);
        String ausgaben = aus.toString() + fehler;
        assertThat(ausgaben).doesNotContain("geheim", "LIEFERANTENBELEG", "test-modell")
                .doesNotContain(TokenDateiTest.TOKEN.substring(16));
        assertThat(ausgaben).contains("0001 OHNE_VORSCHLAG", "0002 ABGELEHNT VORSCHLAG_UNGUELTIG");
        List<String> zeilen = Files.readAllLines(protokoll).stream().filter(z -> !z.startsWith("#")).toList();
        assertThat(zeilen).containsExactly("0001\tOHNE_VORSCHLAG\t-\tauch-geheim.pdf",
                "0002\tABGELEHNT\tVORSCHLAG_UNGUELTIG\tgeheim-name.pdf");
        assertThat(Files.getPosixFilePermissions(protokoll)).isEqualTo(PosixFilePermissions.fromString("rw-------"));
    }

    @Test
    void protokollMitWeitenRechtenWirdEingeschraenktUndFortgeschrieben() throws IOException {
        Files.writeString(protokoll, "# Lauf alt\n");
        Files.setPosixFilePermissions(protokoll, PosixFilePermissions.fromString("rw-r--r--"));
        original("a.pdf", "%PDF-a");

        lauf();

        assertThat(Files.getPosixFilePermissions(protokoll)).isEqualTo(PosixFilePermissions.fromString("rw-------"));
        assertThat(Files.readString(protokoll)).startsWith("# Lauf alt\n").contains("OHNE_VORSCHLAG");
    }

    @Test
    void wiederholungNachAbbruchUebertraegtNichtDoppelt() throws IOException {
        paar("a.pdf", "%PDF-a");
        paar("b.pdf", "%PDF-b");
        paar("c.pdf", "%PDF-c");
        antworten.add(ergebnis("NEU"));
        for (int i = 0; i < ArchivClient.MAX_VERSUCHE; i++) {
            antworten.add(new Antwort(503, "{\"status\":503,\"fehlercode\":\"NICHT_VERFUEGBAR\"}", "1"));
        }

        int erster = lauf();

        assertThat(erster).isEqualTo(DriveImport.ABGEBROCHEN);
        assertThat(aus.toString()).contains("0001 UEBERTRAGEN", "0002 ABGEBROCHEN HTTP_503",
                "0003 ABGEBROCHEN HTTP_503");
        assertThat(uploads).hasSize(1 + ArchivClient.MAX_VERSUCHE);
        assertThat(gewartet).hasSize(ArchivClient.MAX_VERSUCHE - 1).allMatch(d -> d.equals(Duration.ofSeconds(1)));
        assertThat(abschluesse).singleElement().asString().contains("\"abgebrochen\":true");

        aus.getBuffer().setLength(0);
        vorhandeneSummen = List.of(ArchivClient.sha256(ordner.resolve("a.pdf")));
        int zweiter = lauf();

        assertThat(zweiter).isEqualTo(DriveImport.OK);
        assertThat(aus.toString()).contains("0001 SCHON_VORHANDEN", "0002 UEBERTRAGEN", "0003 UEBERTRAGEN");
        assertThat(Files.readAllLines(protokoll).stream().filter(z -> z.startsWith("#"))).hasSize(2);
    }

    @Test
    void tooManyRequestsBrichtSofortAb() throws IOException {
        paar("a.pdf", "%PDF-a");
        antworten.add(new Antwort(429, "{\"status\":429,\"fehlercode\":\"ZU_VIELE_ANFRAGEN\"}", "7"));

        int code = lauf();

        assertThat(code).isEqualTo(DriveImport.KONTINGENT_ERREICHT);
        assertThat(gewartet).isEmpty();
        assertThat(uploads).hasSize(1);
        assertThat(aus.toString()).contains("0001 ABGEBROCHEN HTTP_429");
        assertThat(fehler.toString()).contains("7 Sekunden");
        assertThat(abschluesse).singleElement().asString().contains("\"abgebrochen\":true", "\"uebersprungen\":1");
    }

    @Test
    void abgelehnterVorschlagBeendetDenLaufNichtUndZaehlerGehenAuf() throws IOException {
        paar("a.pdf", "%PDF-a");
        paar("b.pdf", "%PDF-b");
        antworten.add(fehlerAntwort(422, "VORSCHLAG_UNGUELTIG"));
        antworten.add(ergebnis("NEU"));

        int code = lauf();

        assertThat(code).isEqualTo(DriveImport.ABGELEHNT);
        assertThat(uploads).hasSize(2);
        assertThat(aus.toString()).contains("0001 ABGELEHNT VORSCHLAG_UNGUELTIG", "0002 UEBERTRAGEN",
                "Serverzähler: gefunden 2, neu 1, Dublette nach Prüfsumme 0, übersprungen 0, Fehler 1",
                "Kontrolle: 2 = 1 + 0 + 0 + 1 (geht auf)");
        assertThat(fehler.toString()).doesNotContain("weichen");
    }

    @Test
    void abgelehnteEinzeldateienBeendenDenLaufNicht() throws IOException {
        paar("a.pdf", "%PDF-a");
        paar("b.gif", "synthetisch-b");
        paar("c.txt", "synthetisch-c");
        paar("d.pdf", "%PDF-d");
        antworten.add(ergebnis("NEU"));
        for (int status : List.of(413, 415)) {
            String code = status == 413 ? "DATEI_ZU_GROSS" : "DATEITYP_UNBEKANNT";
            antworten.add(new Antwort(status, "{\"ergebnisse\":[{\"status\":\"ABGELEHNT\","
                    + "\"fehler\":{\"fehlercode\":\"" + code + "\"}}]}", null));
        }
        antworten.add(ergebnis("NEU"));

        assertThat(lauf()).isEqualTo(DriveImport.ABGELEHNT);
        assertThat(uploads).hasSize(4);
        assertThat(aus.toString()).contains("0002 ABGELEHNT DATEI_ZU_GROSS",
                "0003 ABGELEHNT DATEITYP_UNBEKANNT", "0004 UEBERTRAGEN",
                "Serverzähler: gefunden 4, neu 2, Dublette nach Prüfsumme 0, übersprungen 0, Fehler 2");
        assertThat(fehler.toString()).doesNotContain("weichen");
    }

    @Test
    void ungueltigeTokenDateiBrichtVorDemZugriffAb() throws IOException {
        Files.setPosixFilePermissions(tokenDatei, PosixFilePermissions.fromString("rw-r--r--"));
        paar("a.pdf", "%PDF-a");

        int code = lauf();

        assertThat(code).isEqualTo(DriveImport.UNGUELTIG);
        assertThat(uploads).isEmpty();
        assertThat(laeufe).isEmpty();
        assertThat(protokoll).doesNotExist();
        assertThat(fehler.toString()).contains("zu weite Rechte").doesNotContain(TokenDateiTest.TOKEN.substring(16));
    }

    @Test
    void tokenAbgelehntBrichtDenLaufAbUndLaesstAllesStehen() throws IOException {
        paar("a.pdf", "%PDF-a");
        paar("b.pdf", "%PDF-b");
        antworten.add(fehlerAntwort(401, "NICHT_ANGEMELDET"));
        List<String> vorher = inhalte();

        int code = lauf();

        assertThat(code).isEqualTo(DriveImport.ABGEBROCHEN);
        assertThat(uploads).hasSize(1);
        assertThat(aus.toString()).contains("0001 ABGEBROCHEN HTTP_401", "0002 ABGEBROCHEN");
        assertThat(inhalte()).isEqualTo(vorher);
    }

    @Test
    void protokollImOrdnerWirdNichtAlsOriginalGezaehlt() throws IOException {
        protokoll = ordner.resolve("lauf.log");
        paar("a.pdf", "%PDF-a");

        int code = lauf();

        assertThat(code).isEqualTo(DriveImport.OK);
        assertThat(aus.toString()).contains("Gefunden: 1");
    }

    @Test
    void mehrAlsZehnBelegeWerdenUeberMehrereLaeufeUebertragen() throws IOException {
        for (int i = 0; i < 15; i++) {
            paar("%02d.pdf".formatted(i), "%PDF-" + i);
        }
        for (int i = 0; i < 10; i++) {
            antworten.add(ergebnis("NEU"));
        }
        antworten.add(new Antwort(429, "{}", "3600"));

        assertThat(lauf()).isEqualTo(DriveImport.KONTINGENT_ERREICHT);
        assertThat(uploads).hasSize(11);
        assertThat(fehler.toString()).contains("3600 Sekunden");
        assertThat(abschluesse.getFirst()).contains("\"uebersprungen\":5");
        vorhandeneSummen = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            vorhandeneSummen.add(ArchivClient.sha256(ordner.resolve("%02d.pdf".formatted(i))));
        }
        aus.getBuffer().setLength(0);
        fehler.getBuffer().setLength(0);
        assertThat(lauf()).isEqualTo(DriveImport.OK);
        assertThat(uploads).hasSize(16);
        assertThat(aus.toString()).contains("SCHON_VORHANDEN: 10", "UEBERTRAGEN: 5",
                "Serverzähler: gefunden 15, neu 5, Dublette nach Prüfsumme 0, übersprungen 10");
    }

    @Test
    void hauptoptionenVorUnterbefehlWerdenAbgelehnt() throws IOException {
        paar("a.pdf", "%PDF-a");
        for (String[] option : List.of(new String[]{"--trockenlauf"}, new String[]{"--quelle", "andere"},
                new String[]{"--archiv", "https://example.invalid"}, new String[]{"--token-datei", "test"})) {
            List<String> args = new ArrayList<>(List.of(option));
            args.addAll(List.of("vorschlaege", ordner.toString()));
            assertThat(DriveImport.ausfuehren(new PrintWriter(aus), new PrintWriter(fehler), Map.of(),
                    gewartet::add, args.toArray(String[]::new))).isEqualTo(DriveImport.UNGUELTIG);
        }
        assertThat(laeufe).isEmpty();
        assertThat(uploads).isEmpty();
    }

    @Test
    void hauptordnerVorUnterbefehlWirdAbgelehnt() {
        int code = DriveImport.ausfuehren(new PrintWriter(aus), new PrintWriter(fehler), Map.of(),
                gewartet::add, tmp.toString(), "vorschlaege", ordner.toString());
        assertThat(code).isEqualTo(DriveImport.UNGUELTIG);
        assertThat(fehler.toString()).contains("nach «vorschlaege»");
        assertThat(laeufe).isEmpty();
        assertThat(uploads).isEmpty();
    }

    @Test
    void unpassendeArgumenteWerdenOhneDateinamenGemeldet() {
        int code = DriveImport.ausfuehren(new PrintWriter(aus), new PrintWriter(fehler), Map.of(),
                gewartet::add, "vorschlaege", "geheim1.pdf", "geheim2.pdf");
        assertThat(code).isEqualTo(DriveImport.UNGUELTIG);
        assertThat(aus.toString() + fehler).doesNotContain("geheim");
    }

    @Test
    void fehlendeAnnahmeBestaetigungBrichtNachErstemNeuenDokumentAb() throws IOException {
        paar("a.pdf", "%PDF-a");
        paar("b.pdf", "%PDF-b");
        antworten.add(new Antwort(202, "[{\"status\":\"NEU\"}]", null));
        assertThat(lauf()).isEqualTo(DriveImport.VORSCHLAG_NICHT_BESTAETIGT);
        assertThat(uploads).hasSize(1);
        assertThat(abschluesse).singleElement().asString().contains("\"abgebrochen\":true", "\"uebersprungen\":1");
        assertThat(fehler.toString()).contains("nicht bestätigt", "29.12");
    }

    @Test
    void fehlendeAnnahmeWirdAuchBeiFehlgeschlagenemAbschlussGemeldet() throws IOException {
        paar("a.pdf", "%PDF-a");
        antworten.add(new Antwort(202, "[{\"status\":\"NEU\"}]", null));
        for (int i = 0; i < ArchivClient.MAX_VERSUCHE; i++) {
            abschlussAntworten.add(fehlerAntwort(503, "NICHT_VERFUEGBAR"));
        }
        assertThat(lauf()).isEqualTo(DriveImport.ABGEBROCHEN);
        assertThat(fehler.toString()).contains("Annahme des Vorschlags nicht bestätigt", LAUF_ID);
    }

    @Test
    void abschlussWirdWiederholtUndBeiFehlerMitLaufIdGemeldet() throws IOException {
        paar("a.pdf", "%PDF-a");
        antworten.add(fehlerAntwort(401, "NICHT_ANGEMELDET"));
        for (int i = 0; i < ArchivClient.MAX_VERSUCHE; i++) {
            abschlussAntworten.add(fehlerAntwort(503, "NICHT_VERFUEGBAR"));
        }
        assertThat(lauf()).isEqualTo(DriveImport.ABGEBROCHEN);
        assertThat(abschluesse).hasSize(ArchivClient.MAX_VERSUCHE);
        assertThat(fehler.toString()).contains(LAUF_ID, "abschliessen");
    }

    @Test
    void abschlussNachVoruebergehendemFehlerGelingt() throws IOException {
        paar("a.pdf", "%PDF-a");
        abschlussAntworten.add(fehlerAntwort(503, "NICHT_VERFUEGBAR"));
        assertThat(lauf()).isEqualTo(DriveImport.OK);
        assertThat(abschluesse).hasSize(2);
    }

    @Test
    void statusKonfliktNachWiederholungMeldetFehlendenZaehlerabgleich() throws IOException {
        paar("a.pdf", "%PDF-a");
        abschlussAntworten.add(fehlerAntwort(503, "NICHT_VERFUEGBAR"));
        abschlussAntworten.add(fehlerAntwort(409, "STATUS_KONFLIKT"));
        assertThat(lauf()).isEqualTo(DriveImport.ABGELEHNT);
        assertThat(abschluesse).hasSize(2);
        assertThat(fehler.toString()).contains("bereits abgeschlossen", "Zählerabgleich")
                .doesNotContain("konnte nicht abgeschlossen");
    }

    @Test
    void verloreneAbschlussantwortUndStatusKonfliktMeldenFehlendenZaehlerabgleich() throws IOException {
        paar("a.pdf", "%PDF-a");
        abschlussAntwortVerloren = true;
        abschlussAntworten.add(fehlerAntwort(409, "STATUS_KONFLIKT"));
        assertThat(lauf()).isEqualTo(DriveImport.ABGELEHNT);
        assertThat(abschluesse).hasSize(2);
        assertThat(fehler.toString()).contains("bereits abgeschlossen", "Zählerabgleich");
    }

    @Test
    void statusKonfliktBeimErstenAbschlussBleibtEinFehler() throws IOException {
        paar("a.pdf", "%PDF-a");
        abschlussAntworten.add(fehlerAntwort(409, "STATUS_KONFLIKT"));
        assertThat(lauf()).isEqualTo(DriveImport.ABGEBROCHEN);
        assertThat(abschluesse).hasSize(1);
        assertThat(fehler.toString()).contains("konnte nicht abgeschlossen").doesNotContain("bereits abgeschlossen");
    }

    @Test
    void beendenWaehrendAbschlussLaesstWiederholungZu() throws Exception {
        paar("a.pdf", "%PDF-a");
        abschlussAngekommen = new CountDownLatch(1);
        abschlussFreigeben = new CountDownLatch(1);
        abschlussAntworten.add(fehlerAntwort(503, "NICHT_VERFUEGBAR"));
        Process prozess = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-cp", System.getProperty("java.class.path"), DriveImport.class.getName(),
                "vorschlaege", "--archiv", "http://127.0.0.1:" + server.getAddress().getPort(),
                "--token-datei", tokenDatei.toString(), "--protokoll", protokoll.toString(), ordner.toString())
                .redirectErrorStream(true).redirectOutput(tmp.resolve("prozess.log").toFile()).start();
        try {
            assertThat(abschlussAngekommen.await(15, TimeUnit.SECONDS)).isTrue();
            prozess.destroy();
            abschlussFreigeben.countDown();
            assertThat(prozess.waitFor(20, TimeUnit.SECONDS)).isTrue();
            assertThat(abschluesse).hasSize(2);
            assertThat(Files.readString(tmp.resolve("prozess.log")))
                    .doesNotContain("konnte nicht abgeschlossen");
        } finally {
            abschlussFreigeben.countDown();
            if (prozess.isAlive()) {
                prozess.destroyForcibly();
                prozess.waitFor();
            }
        }
    }

    @Test
    void anleitungEnthaeltAufgehendeTrockenlaufzaehler() throws IOException {
        Path readme = Path.of("README.md");
        if (!Files.isRegularFile(Path.of("pom.xml")) || !Files.isDirectory(Path.of("src/main/java/ch/urinet/archiv/driveimport"))) {
            readme = Path.of("../tools/drive_import/README.md");
        }
        String text = Files.readString(readme);
        String marker = "`{\"zaehler\":";
        int start = text.indexOf(marker);
        assertThat(start).isNotNegative();
        int ende = text.indexOf('`', start + 1);
        JsonNode zaehler = JSON.readTree(text.substring(start + 1, ende)).path("zaehler");
        assertThat(zaehler.path("gefunden").asInt(-1)).isEqualTo(
                zaehler.path("neu").asInt(-1) + zaehler.path("dublettePruefsumme").asInt(-1)
                        + zaehler.path("uebersprungen").asInt(-1) + zaehler.path("fehler").asInt(-1));
        assertThat(zaehler.path("dubletteFachlich").asInt(-1)).isZero();
    }

    @Test
    void fremdeProtokolldateiUndTokenBleibenUnveraendert() throws IOException {
        paar("a.pdf", "%PDF-a");
        for (Path datei : List.of(tokenDatei, ordner.resolve("a.pdf"))) {
            protokoll = datei;
            String vorher = Files.readString(datei);
            var rechte = Files.getPosixFilePermissions(datei);
            assertThat(lauf()).isEqualTo(DriveImport.UNGUELTIG);
            assertThat(Files.readString(datei)).isEqualTo(vorher);
            assertThat(Files.getPosixFilePermissions(datei)).isEqualTo(rechte);
        }
        assertThat(laeufe).isEmpty();
    }

    @Test
    void symlinksWerdenNichtVerfolgtUndOriginalnameWirdKorrektProtokolliert() throws IOException {
        Path ziel = Files.writeString(tmp.resolve("ziel"), "inhalt");
        Files.createSymbolicLink(ordner.resolve("a.pdf"), ziel);
        vorschlag("a.pdf", VorschlagDatei.FORMAT, ArchivClient.sha256(ziel));
        paar("b.pdf", "%PDF-b");
        Files.delete(ordner.resolve("b.pdf" + VorschlagDatei.ENDUNG));
        Files.createSymbolicLink(ordner.resolve("b.pdf" + VorschlagDatei.ENDUNG), ziel);
        assertThat(lauf()).isEqualTo(DriveImport.OK);
        assertThat(uploads).isEmpty();
        assertThat(Files.readString(protokoll)).contains("NICHT_REGULAER\ta.pdf", "NICHT_REGULAER\tb.pdf");
    }

    @Test
    void geaendertesOriginalWirdVorUploadErneutGeprueft() throws IOException {
        paar("a.pdf", "%PDF-a");
        aendernNachVorpruefung = ordner.resolve("a.pdf");
        assertThat(lauf()).isEqualTo(DriveImport.ABGELEHNT);
        assertThat(uploads).isEmpty();
        assertThat(aus.toString()).contains("VORSCHLAG_UNGUELTIG");
    }

    @Test
    void netzfehlerBeendetDenLaufUndSchliesstIhnAb() throws IOException {
        paar("a.pdf", "%PDF-a");
        netzfehler = true;
        assertThat(lauf()).isEqualTo(DriveImport.ABGEBROCHEN);
        assertThat(aus.toString()).contains("ABGEBROCHEN NETZFEHLER");
        assertThat(abschluesse).singleElement().asString().contains("\"abgebrochen\":true", "\"uebersprungen\":1");
    }

    @Test
    void standardprotokollLiegtImKonfigurationsordner() throws IOException {
        paar("a.pdf", "%PDF-a");
        String home = System.getProperty("user.home");
        try {
            System.setProperty("user.home", tmp.toString());
            int code = DriveImport.ausfuehren(new PrintWriter(aus), new PrintWriter(fehler), Map.of(), gewartet::add,
                    "vorschlaege", "--archiv", "http://127.0.0.1:" + server.getAddress().getPort(),
                    "--token-datei", tokenDatei.toString(), ordner.toString());
            assertThat(code).isEqualTo(DriveImport.OK);
            Path standard = tmp.resolve(".config/urinet-archiv/vorschlaege.protokoll");
            assertThat(standard).exists();
            assertThat(Files.getPosixFilePermissions(standard))
                    .isEqualTo(PosixFilePermissions.fromString("rw-------"));
        } finally {
            System.setProperty("user.home", home);
        }
    }

    @Test
    void unterbrechungSchliesstDenQuelllaufAb() throws IOException {
        paar("a.pdf", "%PDF-a");
        antworten.add(fehlerAntwort(503, "NICHT_VERFUEGBAR"));
        try {
            int code = DriveImport.ausfuehren(new PrintWriter(aus), new PrintWriter(fehler), Map.of(),
                    dauer -> { throw new InterruptedException(); },
                    "vorschlaege", "--archiv", "http://127.0.0.1:" + server.getAddress().getPort(),
                    "--token-datei", tokenDatei.toString(), "--protokoll", protokoll.toString(), ordner.toString());
            assertThat(code).isEqualTo(DriveImport.ABGEBROCHEN);
            assertThat(abschluesse).singleElement().asString()
                    .contains("\"abgebrochen\":true", "\"uebersprungen\":1");
            assertThat(Thread.currentThread().isInterrupted()).isTrue();
        } finally {
            Thread.interrupted();
        }
    }

    @Test
    void anfrageFehlerBrichtAbUndZaehltAlsUebersprungen() throws IOException {
        paar("a.pdf", "%PDF-a");
        antworten.add(fehlerAntwort(409, "KONFLIKT"));
        assertThat(lauf()).isEqualTo(DriveImport.ABGEBROCHEN);
        assertThat(abschluesse).singleElement().asString()
                .contains("\"abgebrochen\":true", "\"uebersprungen\":1");
        assertThat(fehler.toString()).doesNotContain("Zähler des Archivs weichen");
    }

    @Test
    void fehlendeWartezeitWirdNichtErfunden() throws IOException {
        paar("a.pdf", "%PDF-a");
        antworten.add(new Antwort(429, "{}", null));
        assertThat(lauf()).isEqualTo(DriveImport.KONTINGENT_ERREICHT);
        assertThat(fehler.toString()).contains("keine Wartezeit angegeben");
    }

    @Test
    void nichtLesbarerOrdnerWirdAlsOrdnerfehlerGemeldet() throws IOException {
        var rechte = Files.getPosixFilePermissions(ordner);
        try {
            Files.setPosixFilePermissions(ordner, PosixFilePermissions.fromString("---------"));
            assertThat(lauf()).isEqualTo(DriveImport.UNGUELTIG);
            assertThat(fehler.toString()).contains("Ordner").doesNotContain("Protokolldatei");
            assertThat(laeufe).isEmpty();
        } finally {
            Files.setPosixFilePermissions(ordner, rechte);
        }
    }
}
