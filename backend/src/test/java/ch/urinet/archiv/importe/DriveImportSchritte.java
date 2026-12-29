package ch.urinet.archiv.importe;

import ch.urinet.archiv.ablage.TestAblage;
import ch.urinet.archiv.dokument.Testdateien;
import ch.urinet.archiv.dokument.Testdokumente;
import ch.urinet.archiv.driveimport.DriveImport;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherheit.application.ApiTokenVerwaltung;
import ch.urinet.archiv.sicherheit.domain.ApiToken;
import ch.urinet.archiv.verarbeitung.adapter.out.ocr.OcrTestdateien;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import io.agroal.api.AgroalDataSource;
import io.cucumber.datatable.DataTable;
import io.cucumber.java.After;
import io.cucumber.java.de.Angenommen;
import io.cucumber.java.de.Dann;
import io.cucumber.java.de.Wenn;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.ConfigProvider;
import org.junit.jupiter.api.function.Executable;

import java.io.IOException;
import java.io.OutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Pattern;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertAll;

/**
 * Schritte zum Drive-Import (Spec 01, Requirement 12; Aufgabe 4.8 und Spec 03, Requirement 4.1; Aufgabe 10.5).
 * Das Werkzeug aus {@code tools/drive_import} läuft in-process gegen das Archiv der Testinstanz; Ordner, Dateien und
 * Tokens sind synthetisch und werden aufgeräumt.
 */
public class DriveImportSchritte {

    private static final long UEBER_50_MB = 50L * 1024 * 1024 + 1;
    private static final long MAX_UPLOAD_BYTES = 50L * 1024 * 1024;
    private static final String TESTINHALT = "SYNTHETIC_PAYLOAD_MARKER";

    @Inject
    Instance<AgroalDataSource> datenbank;

    @Inject
    ApiTokenVerwaltung verwaltung;

    private Path verzeichnis;
    /** Pfad relativ zum Startordner → SHA-256 der Datei. */
    private final Map<String, String> pruefsummen = new LinkedHashMap<>();
    private final Set<String> erwarteteProbeHashes = new LinkedHashSet<>();
    private final Set<Path> vorschlagsdateien = new LinkedHashSet<>();
    private String mandant;
    private String token;
    private Path tokenDatei;
    private final List<String> tokenIds = new ArrayList<>();
    private final List<String> tokenTexte = new ArrayList<>();
    private final Set<UUID> importiert = new LinkedHashSet<>();
    private final AtomicInteger proxyUploads = new AtomicInteger();
    private final Deque<Instant> proxyKontingentUploads = new ArrayDeque<>();
    private final HttpClient proxyClient = HttpClient.newBuilder().build();
    private HttpServer importProbeProxy;
    private int proxyAbbruchBeiUpload;
    private int proxyUploadsJeStunde;
    private int proxyKontingentAbgelehnt;
    private boolean proxyAntwortVerloren;
    private boolean proxyAntwortVerlorenAusgeloest;
    private AtomicReference<Instant> proxyUhr;
    private String archivAdresse;
    private String ausgabe = "";
    private String fehlerausgabe = "";
    private int exitCode = -1;

    @After
    public void aufraeumen() {
        assertAll("Drive-Import zurücksetzen",
                () -> {
                    if (mandant != null && !importiert.isEmpty()) {
                        List<UUID> ids = List.copyOf(importiert);
                        Set<String> ordner = new LinkedHashSet<>(ids.stream().map(id -> "/" + id + "/").toList());
                        assertAll("Importe entfernen",
                                () -> ausfuehren("delete from public.auftrag where typ in ('VERARBEITEN', 'KI_VORSCHLAG') "
                                                + "and nutzlast->>'dokumentId' = any (string_to_array(?, ','))",
                                        String.join(",", ids.stream().map(UUID::toString).toList())),
                                () -> Testdokumente.loeschen(datenbank.get(), mandant, ids),
                                () -> TestAblage.loeschen(mandant, "eingang/", s -> ordner.stream().anyMatch(s::contains)),
                                () -> TestAblage.loeschen(mandant, "vorschau/",
                                        s -> ordner.stream().anyMatch(o -> s.startsWith("vorschau" + o))));
                    }
                },
                () -> assertAll("Tokens entfernen", tokenIds.stream().<Executable>map(id -> () ->
                        ausfuehren("delete from public.api_client where id = ?", id))),
                () -> {
                    if (verzeichnis != null) loeschen(verzeichnis);
                },
                () -> {
                    if (importProbeProxy != null) {
                        importProbeProxy.stop(0);
                    }
                });
    }

    @Angenommen("im Ordner «{word}» liegt ein synthetischer Bestand mit 300 Dateien")
    public void synthetischerImportBestand(String ordner) throws IOException {
        verzeichnis = Files.createTempDirectory("drive-import-probe-");
        Path wurzel = verzeichnis.resolve(ordner);
        byte[] duplikat = Testdateien.pdf();
        for (int i = 0; i < 288; i++) {
            String name = i == 1
                    ? "Belege/Beleg-" + "x".repeat(160) + "-äöü-ß.pdf"
                    : "Belege/Bestand-" + "%03d".formatted(i) + ".pdf";
            byte[] inhalt = i == 0 ? duplikat : Testdateien.pdf();
            synthetischeDatei(wurzel, name, inhalt, true);
        }
        synthetischeDatei(wurzel, "Sonderfaelle/text.pdf", OcrTestdateien.textPdf(TESTINHALT), true);
        synthetischeDatei(wurzel, "Sonderfaelle/scan-ohne-textebene.pdf",
                OcrTestdateien.bildPdf(List.of(OcrTestdateien.seite(0, "Synthetische Scanprobe"))), true);
        synthetischeDatei(wurzel, "Sonderfaelle/mehrseitig.pdf",
                OcrTestdateien.bildPdf(List.of(OcrTestdateien.seite(0, "Seite eins"),
                        OcrTestdateien.seite(0, "Seite zwei"))), true);
        synthetischeDatei(wurzel, "Sonderfaelle/passwortgeschuetzt.pdf",
                OcrTestdateien.verschluesseltesPdf(), true);
        for (int i = 0; i < 3; i++) {
            synthetischeDatei(wurzel, "Belege/Duplikat-" + i + ".pdf", duplikat, false);
        }
        synthetischeDatei(wurzel, "Grenze/50-MiB.pdf", Testdateien.pdf(MAX_UPLOAD_BYTES), true);
        synthetischeDatei(wurzel, "Grenze/50-MiB-plus-eins.pdf", Testdateien.pdf(UEBER_50_MB), false);
        synthetischeDatei(wurzel, "Sonderfaelle/leer.pdf", Testdateien.erzeugen("leer"), false);
        synthetischeDatei(wurzel, "Sonderfaelle/beschaedigt.pdf", Testdateien.abgeschnitten(), false);
        synthetischeDatei(wurzel, "Sonderfaelle/nicht-unterstuetzt.docx", zip(), false);
        try (var dateien = Files.walk(wurzel)) {
            assertThat(dateien.filter(Files::isRegularFile).count()).isEqualTo(300);
        }
    }

    private void synthetischeDatei(Path wurzel, String relativerPfad, byte[] inhalt, boolean erwartet)
            throws IOException {
        Path datei = wurzel.resolve(relativerPfad);
        Files.createDirectories(datei.getParent());
        Files.write(datei, inhalt);
        String hash = sha256(inhalt);
        pruefsummen.put(relativerPfad, hash);
        if (erwartet) {
            erwarteteProbeHashes.add(hash);
        }
    }

    @Angenommen("ein Ordner «{word}» mit diesen synthetischen Dateien:")
    public void ordner(String name, DataTable tabelle) throws IOException {
        verzeichnis = Files.createTempDirectory("drive-import-");
        Path wurzel = verzeichnis.resolve(name);
        for (Map<String, String> zeile : tabelle.asMaps()) {
            Path datei = wurzel.resolve(zeile.get("pfad"));
            Files.createDirectories(datei.getParent());
            byte[] inhalt = inhalt(zeile.get("typ"));
            Files.write(datei, inhalt);
            pruefsummen.put(zeile.get("pfad"), sha256(inhalt));
        }
    }

    @Angenommen("ausserhalb des Ordners liegen diese synthetischen Dateien:")
    public void ausserhalb(DataTable tabelle) throws IOException {
        for (Map<String, String> zeile : tabelle.asMaps()) {
            Path datei = verzeichnis.resolve("ausserhalb").resolve(zeile.get("pfad"));
            Files.createDirectories(datei.getParent());
            byte[] inhalt = inhalt(zeile.get("typ"));
            Files.write(datei, inhalt);
            pruefsummen.put("ausserhalb/" + zeile.get("pfad"), sha256(inhalt));
        }
    }

    @Angenommen("im Ordner «{word}» liegen diese symbolischen Links nach ausserhalb:")
    public void links(String name, DataTable tabelle) throws IOException {
        for (Map<String, String> zeile : tabelle.asMaps()) {
            Path link = verzeichnis.resolve(name).resolve(zeile.get("link"));
            Files.createDirectories(link.getParent());
            Files.createSymbolicLink(link, verzeichnis.resolve("ausserhalb").resolve(zeile.get("ziel")));
        }
    }

    @Angenommen("ein Token vom Scope «{word}» für «{word}» liegt in einer Datei mit Rechten {int}")
    public void tokenDatei(String scope, String mandantCode, int rechte) throws IOException {
        mandant = mandantCode;
        token = verwaltung.erstellen(mandantCode, "Probe Drive-Import " + scope, scope).token().text();
        tokenIds.add(ApiToken.lesen(token).orElseThrow().id());
        tokenTexte.add(token);
        tokenDatei = verzeichnis.resolve("token-" + tokenIds.size());
        Files.writeString(tokenDatei, token + "\n");
        Files.setPosixFilePermissions(tokenDatei, PosixFilePermissions.fromString(rechte == 600 ? "rw-------"
                : rechte == 644 ? "rw-r--r--" : "rwxrwxrwx"));
    }

    @Angenommen("der Drive-Import hat den Ordner «{}» schon einmal ins Archiv geladen")
    public void schonGeladen(String ordner) throws SQLException {
        laden(ordner);
        assertThat(exitCode).as(ausgabe + fehlerausgabe).isIn(DriveImport.OK, DriveImport.ABGELEHNT);
    }

    @Wenn("der Drive-Import den Ordner «{}» ins Archiv lädt")
    public void laden(String ordner) throws SQLException {
        ladenMitVorbelegung(ordner, null, null, null);
    }

    @Wenn("der Drive-Import den Altbestand «{}» mit Klassifikation «{word}» und Wert «{word}» lädt")
    public void altbestandLaden(String ordner, String klassifikation, String wert) throws SQLException {
        List<String> argumente = importArgumente();
        argumente.add("--altbestand");
        argumente.addAll(List.of("--klassifikation", klassifikation + "=" + wert));
        argumente.add(verzeichnis.resolve(ordner).toString());
        starten(argumente.toArray(String[]::new));
    }

    @Wenn("der Drive-Import den Ordner «{}» ins Archiv lädt und dabei Art «{word}» sowie Klassifikation «{word}» "
            + "mit Wert «{word}» vorbelegt")
    public void ladenMitKlassifikation(String ordner, String art, String klassifikation, String wert)
            throws SQLException {
        ladenMitVorbelegung(ordner, art, klassifikation, wert);
    }

    @Wenn("der Drive-Import den Ordner «{}» im Trockenlauf durchgeht")
    public void trockenlauf(String ordner) throws SQLException {
        assertThat(tokenDatei).as("Der Trockenlauf benötigt ein Import-Token").isNotNull();
        List<String> argumente = importArgumente();
        argumente.add("--trockenlauf");
        argumente.add(verzeichnis.resolve(ordner).toString());
        starten(argumente.toArray(String[]::new));
    }

    @Wenn("der Drive-Import den Ordner «{}» über einen lokalen Test-Proxy nach {int} Uploads abbricht")
    public void importMitAbbruch(String ordner, int erfolgreicheUploads) throws IOException, SQLException {
        testProxyStarten(erfolgreicheUploads);
        laden(ordner);
    }

    @Wenn("der Drive-Import den Ordner «{}» nach dem Abbruch wieder aufnimmt")
    public void importWiederaufnehmen(String ordner) throws SQLException {
        assertThat(importProbeProxy).as("Der lokale Fehler-Proxy wurde nicht gestartet").isNotNull();
        laden(ordner);
    }

    @Wenn("der Drive-Import den Ordner «{}» bei einem Testkontingent von {int} Uploads pro Stunde importiert "
            + "und die erste erfolgreiche Antwort verloren geht")
    public void importMitStundenkontingentUndAntwortverlust(String ordner, int uploadsJeStunde)
            throws IOException, SQLException {
        testKontingentProxyStarten(uploadsJeStunde);
        laden(ordner);
    }

    @Angenommen("die Originale im Ordner «{}» haben gültige Vorschlagsdateien")
    public void vorschlagsdateien(String name) throws IOException {
        Path ordner = verzeichnis.resolve(name);
        try (var dateien = Files.list(ordner)) {
            for (Path original : dateien.filter(Files::isRegularFile).toList()) {
                String sha256 = sha256(Files.readAllBytes(original));
                Path vorschlag = original.resolveSibling(original.getFileName() + ".vorschlag.json");
                Files.writeString(vorschlag, "{\"format\":\"urinet-vorschlag-v1\",\"sha256\":\"" + sha256
                        + "\",\"modell\":\"synthetisch\",\"felder\":{}}");
                vorschlagsdateien.add(vorschlag);
            }
        }
        assertThat(vorschlagsdateien).isNotEmpty();
    }

    @Wenn("der Vorschlagsimport den Ordner «{}» im Trockenlauf durchgeht")
    public void vorschlagsTrockenlauf(String name) throws SQLException {
        assertThat(tokenDatei).as("Der Trockenlauf benötigt ein Import-Token").isNotNull();
        List<String> argumente = new ArrayList<>(List.of("vorschlaege"));
        argumente.addAll(importArgumente());
        argumente.addAll(List.of("--quelle", "drive", "--trockenlauf", verzeichnis.resolve(name).toString()));
        starten(argumente.toArray(String[]::new));
    }

    @Dann("endet der Drive-Import mit Exit-Code {int}")
    public void exitCode(int erwartet) {
        assertThat(exitCode).as(ausgabe + fehlerausgabe).isEqualTo(erwartet);
    }

    @Dann("meldet der Drive-Import «{}»")
    public void meldet(String text) {
        assertThat(fehlerausgabe).contains(text);
    }

    @Dann("enthält die Ausgabe des Drive-Imports das Token nicht")
    public void ohneToken() {
        for (String text : tokenTexte) {
            assertThat(ausgabe + fehlerausgabe).doesNotContain(ApiToken.lesen(text).orElseThrow().geheimnis());
        }
    }

    @Dann("hat das Archiv im Mandanten «{word}» diese Dateien mit Quelle «{word}» vom Import-Token angelegt:")
    public void angelegt(String mandantCode, String quelle, DataTable tabelle) throws SQLException {
        for (Map<String, String> zeile : tabelle.asMaps()) {
            List<Map<String, String>> dokumente = abfragen("select d.quelle, d.hinweis, d.erstellt_von, d.dateiname, d.titel from "
                    + schema(mandantCode) + ".dokument d join " + schema(mandantCode) + ".dokument_datei f on "
                    + "f.dokument_id = d.id where f.sha256 = ? and f.rolle = 'ORIGINAL'",
                    pruefsumme(zeile.get("pfad")));
            assertThat(dokumente).as(zeile.get("pfad")).singleElement().satisfies(d -> {
                assertThat(d).containsEntry("quelle", quelle).containsEntry("hinweis", zeile.get("hinweis"))
                        .containsEntry("erstellt_von", "token:" + tokenIds.getLast());
                if (zeile.containsKey("dateiname")) {
                    // Req 12.9: nur der Name ohne Ordner; der Titel bleibt leer
                    assertThat(d).containsEntry("dateiname", zeile.get("dateiname")).containsEntry("titel", null);
                }
            });
        }
    }

    @Dann("nennt der Bericht des Drive-Imports diese Dateien:")
    public void berichtNennt(DataTable tabelle) {
        List<String> zeilen = ausgabe.lines().toList();
        for (Map<String, String> erwartet : tabelle.asMaps()) {
            Pattern muster = Pattern.compile("^" + Pattern.quote(erwartet.get("ergebnis") + ":") + "\\s+"
                    + Pattern.quote(erwartet.get("pfad")) + "(\\s.*)?$");
            String grund = erwartet.get("grund") == null ? "" : erwartet.get("grund");
            List<String> passend = zeilen.stream().filter(z -> muster.matcher(z).matches()).toList();
            assertThat(passend).as(erwartet.get("pfad") + "\n" + ausgabe).hasSize(1);
            assertThat(passend.getFirst()).contains(grund);
        }
    }

    @Dann("steht unter «{}» im Bericht des Drive-Imports genau:")
    public void abschnitt(String titel, DataTable tabelle) {
        List<String> eintraege = abschnitt(titel);
        List<Map<String, String>> erwartet = tabelle.asMaps();
        assertThat(eintraege).as(ausgabe).hasSize(erwartet.size());
        for (Map<String, String> zeile : erwartet) {
            String grund = zeile.get("grund");
            assertThat(eintraege).as(ausgabe).anySatisfy(e -> {
                assertThat(e).startsWith(zeile.get("eintrag"));
                if (grund == null) {
                    assertThat(e).isEqualTo(zeile.get("eintrag"));
                } else {
                    assertThat(e).startsWith(zeile.get("eintrag") + " – " + grund);
                }
            });
        }
    }

    @Dann("geht der Schlussbericht auf: {int} gefunden = {int} übertragen + {int} schon vorhanden + {int} "
            + "übersprungen + {int} abgelehnt")
    public void bilanz(int gefunden, int uebertragen, int vorhanden, int uebersprungen, int abgelehnt) {
        assertThat(gefunden).isEqualTo(uebertragen + vorhanden + uebersprungen + abgelehnt);
        assertThat(ausgabe).contains("Gefunden:        " + gefunden, "Übertragen:      " + uebertragen,
                "Schon vorhanden: " + vorhanden, "Übersprungen:    " + uebersprungen, "Abgelehnt:       " + abgelehnt,
                "Kontrolle: " + gefunden + " = " + uebertragen + " + " + vorhanden + " + " + uebersprungen + " + "
                        + abgelehnt + " (geht auf)");
    }

    @Dann("geht der Bericht des Trockenlaufs auf: {int} gefunden = {int} würde übertragen + "
            + "{int} Dublette nach Prüfsumme + {int} übersprungen + {int} Fehler")
    public void bilanzTrockenlauf(int gefunden, int wuerde, int dublette, int uebersprungen, int fehler) {
        assertThat(gefunden).isEqualTo(wuerde + dublette + uebersprungen + fehler);
        assertThat(ausgabe).contains("Schlussbericht (Trockenlauf: nichts übertragen)",
                "Kontrolle: " + gefunden + " = " + wuerde + " + " + dublette + " + " + uebersprungen + " + " + fehler
                        + " (geht auf)");
    }

    @Dann("stimmt Laufbericht und Quelllaufzähler überein")
    public void laufberichtUndQuelllaufZaehlvergleich() {
        quelllaufZaehlvergleichPruefen(ausgabe);
    }

    static void quelllaufZaehlvergleichPruefen(String ausgabe) {
        var bericht = Pattern.compile("(?m)^Gefunden:\\s+(\\d+)\\R"
                + "(?:Übertragen|Würde übertragen):\\s+(\\d+)\\R"
                + "Schon vorhanden:\\s+(\\d+)\\R"
                + "Übersprungen:\\s+(\\d+)\\R"
                + "Abgelehnt:\\s+(\\d+)\\R"
                + "Kontrolle: \\d+ = \\d+ \\+ \\d+ \\+ \\d+ \\+ \\d+ \\(geht auf\\)$").matcher(ausgabe);
        var server = Pattern.compile("(?m)^Serverzähler: gefunden (\\d+), neu (\\d+), "
                + "Dublette nach Prüfsumme (\\d+), übersprungen (\\d+), Fehler (\\d+)$").matcher(ausgabe);
        assertThat(bericht.find()).as(ausgabe).isTrue();
        assertThat(server.find()).as(ausgabe).isTrue();
        assertThat(Integer.parseInt(server.group(1))).isEqualTo(Integer.parseInt(bericht.group(1)));
        assertThat(Integer.parseInt(server.group(2))).isEqualTo(Integer.parseInt(bericht.group(2)));
        if (ausgabe.contains("Schlussbericht (Trockenlauf: nichts übertragen)")) {
            assertThat(Integer.parseInt(server.group(3))).isEqualTo(Integer.parseInt(bericht.group(3)));
            assertThat(Integer.parseInt(server.group(4))).isEqualTo(Integer.parseInt(bericht.group(4)));
        } else {
            assertThat(Integer.parseInt(server.group(3)) + Integer.parseInt(server.group(4)))
                    .isEqualTo(Integer.parseInt(bericht.group(3)) + Integer.parseInt(bericht.group(4)));
        }
        assertThat(Integer.parseInt(server.group(5))).isEqualTo(Integer.parseInt(bericht.group(5)));
    }

    @Dann("fehlt im Quelllauf nur der am Proxy abgewiesene Upload")
    public void quelllaufVorErreichenDesArchivs() {
        var bericht = Pattern.compile("(?m)^Gefunden:\\s+(\\d+)\\RÜbertragen:\\s+(\\d+)\\R"
                + "Schon vorhanden:\\s+(\\d+)\\RÜbersprungen:\\s+(\\d+)\\RAbgelehnt:\\s+(\\d+)\\R")
                .matcher(ausgabe);
        var server = Pattern.compile("(?m)^Serverzähler: gefunden (\\d+), neu (\\d+), "
                + "Dublette nach Prüfsumme (\\d+), übersprungen (\\d+), Fehler (\\d+)$").matcher(ausgabe);
        assertThat(bericht.find()).as(ausgabe).isTrue();
        assertThat(server.find()).as(ausgabe).isTrue();
        assertThat(Integer.parseInt(bericht.group(1))).isEqualTo(300);
        assertThat(Integer.parseInt(bericht.group(2))).isEqualTo(150);
        assertThat(Integer.parseInt(bericht.group(3))).isZero();
        assertThat(Integer.parseInt(bericht.group(4))).isEqualTo(149);
        assertThat(Integer.parseInt(bericht.group(5))).isEqualTo(1);
        assertThat(Integer.parseInt(server.group(1))).isEqualTo(299);
        assertThat(Integer.parseInt(server.group(2))).isEqualTo(Integer.parseInt(bericht.group(2)));
        assertThat(Integer.parseInt(server.group(3)) + Integer.parseInt(server.group(4)))
                .isEqualTo(Integer.parseInt(bericht.group(3)) + Integer.parseInt(bericht.group(4)));
        assertThat(Integer.parseInt(server.group(5))).isZero();
    }

    @Dann("zählt der Quelllauf die verlorene Antwort als erneute Duplikat-Anfrage")
    public void quelllaufZaehltVerloreneAntwortAlsDublette() {
        var bericht = Pattern.compile("(?m)^Gefunden:\\s+(\\d+)\\R").matcher(ausgabe);
        var server = Pattern.compile("(?m)^Serverzähler: gefunden (\\d+), neu (\\d+), "
                + "Dublette nach Prüfsumme (\\d+), übersprungen (\\d+), Fehler (\\d+)$").matcher(ausgabe);
        assertThat(bericht.find()).as(ausgabe).isTrue();
        assertThat(server.find()).as(ausgabe).isTrue();
        assertThat(Integer.parseInt(bericht.group(1))).isEqualTo(300);
        assertThat(Integer.parseInt(server.group(1))).isEqualTo(301);
        assertThat(Integer.parseInt(server.group(2))).isEqualTo(293);
        assertThat(Integer.parseInt(server.group(3))).isEqualTo(1);
        assertThat(Integer.parseInt(server.group(4))).isEqualTo(4);
        assertThat(Integer.parseInt(server.group(5))).isEqualTo(3);
    }

    @Dann("sind alle erwarteten Dateien genau einmal gespeichert und keine Dateiinhalte ausgegeben")
    public void probeVollstaendigUndOhneDubletten() throws SQLException {
        assertThat(erwarteteProbeHashes).hasSize(293);
        assertThat(importiert).hasSize(293);
        Set<String> importierteHashes = new LinkedHashSet<>();
        for (UUID id : importiert) {
            List<Map<String, String>> original = abfragen("select sha256 from " + schema(mandant)
                    + ".dokument_datei where dokument_id = ?::uuid and rolle = 'ORIGINAL'", id.toString());
            assertThat(original).as("Importiertes Dokument ohne genau ein Original: " + id).hasSize(1);
            importierteHashes.add(original.getFirst().get("sha256"));
        }
        assertThat(importierteHashes).containsExactlyInAnyOrderElementsOf(erwarteteProbeHashes);
        for (String hash : erwarteteProbeHashes) {
            assertThat(anzahlOriginale(hash)).as("Erwarteter synthetischer Hash fehlt").isEqualTo(1);
        }
        for (String hash : new LinkedHashSet<>(pruefsummen.values())) {
            assertThat(anzahlOriginale(hash)).as("Doppelte Originaldatei im Archiv").isLessThanOrEqualTo(1);
        }
        assertThat(ausgabe + fehlerausgabe).doesNotContain(TESTINHALT)
                .doesNotContain(Long.toString(MAX_UPLOAD_BYTES))
                .doesNotContain(Long.toString(UEBER_50_MB));
    }

    @Dann("meldet das Werkzeug die Kontingentwartezeit ohne Dateinamen und fährt fort")
    public void kontingentWartezeitOhneDateinamen() {
        assertThat(proxyKontingentAbgelehnt).isPositive();
        assertThat(proxyAntwortVerlorenAusgeloest).isTrue();
        assertThat(proxyUhr).isNotNull();
        assertThat(proxyUhr.get()).isAfter(Instant.parse("2026-01-01T00:00:00Z"));
        assertThat(fehlerausgabe).contains("Upload-Kontingent erreicht", "Wartezeit abgelaufen")
                .doesNotContain("Bestand-", "Belege/");
    }

    @Dann("zeigt der Bericht die Upload-Grenze verständlich und ohne Dateiwerte")
    public void uploadGrenzeImBericht() {
        assertThat(ausgabe).contains("übertragen:       UriNet/Grenze/50-MiB.pdf",
                "UriNet/Grenze/50-MiB-plus-eins.pdf", "413 DATEI_ZU_GROSS");
        assertThat(ausgabe + fehlerausgabe).doesNotContain(TESTINHALT)
                .doesNotContain(Long.toString(MAX_UPLOAD_BYTES))
                .doesNotContain(Long.toString(UEBER_50_MB));
    }

    @Dann("hat der Vorschlags-Trockenlauf nichts hochgeladen und alle Quelldateien bleiben erhalten")
    public void vorschlagsTrockenlaufUnveraendert() throws IOException {
        assertThat(exitCode).as(ausgabe + fehlerausgabe).isZero();
        assertThat(importiert).isEmpty();
        assertThat(ausgabe).doesNotContain("beleg.pdf").doesNotContain("synthetisch");
        for (Path vorschlag : vorschlagsdateien) {
            assertThat(Files.exists(vorschlag)).isTrue();
            assertThat(Files.exists(vorschlag.resolveSibling(
                    vorschlag.getFileName().toString().replace(".vorschlag.json", "")))).isTrue();
        }
    }

    @Dann("ist im Mandanten «{word}» keine Datei des Ordners gespeichert")
    public void nichtsGespeichert(String mandantCode) throws SQLException {
        gespeichert(mandantCode, Set.of());
    }

    @Dann("hat das Archiv im Mandanten «{word}» nur diese Dateien des Ordners gespeichert:")
    public void nurGespeichert(String mandantCode, DataTable tabelle) throws SQLException {
        gespeichert(mandantCode, Set.copyOf(tabelle.asMaps().stream().map(z -> z.get("pfad")).toList()));
    }

    @Dann("hat das Archiv im Mandanten «{word}» je Datei des Ordners genau ein Dokument")
    public void jeDateiEinDokument(String mandantCode) throws SQLException {
        for (Map.Entry<String, String> datei : pruefsummen.entrySet()) {
            assertThat(abfragen("select dokument_id from " + schema(mandantCode) + ".dokument_datei where sha256 = ? "
                    + "and rolle = 'ORIGINAL'", datei.getValue())).as(datei.getKey()).hasSize(1);
        }
        assertThat(importiert).hasSize(pruefsummen.size());
    }

    @Dann("steht jedes importierte Dokument im Status «{word}» als «{word}», unbestätigt und nicht archiviert")
    public void imEingangskorbAblauf(String status, String vertraulichkeit) throws SQLException {
        assertThat(importiert).isNotEmpty();
        for (UUID id : importiert) {
            Map<String, String> zeile = abfragen("select status, vertraulichkeit, bestaetigt, archiviert, sperre_bis, "
                    + "quelle from " + schema(mandant) + ".dokument where id = ?::uuid", id.toString()).getFirst();
            assertThat(zeile).containsEntry("status", status).containsEntry("vertraulichkeit", vertraulichkeit)
                    .containsEntry("bestaetigt", null).containsEntry("archiviert", null)
                    .containsEntry("sperre_bis", null).containsEntry("quelle", "DRIVE");
        }
    }

    @Dann("hat jedes importierte Dokument die Klassifikation «{word}» mit dem Wert «{word}»")
    public void klassifikation(String code, String wert) throws SQLException {
        assertThat(importiert).isNotEmpty();
        for (UUID id : importiert) {
            assertThat(abfragen("select wert from " + schema(mandant)
                    + ".dokument_klassifikation where dokument_id = ?::uuid and klassifikation = ?",
                    id.toString(), code)).as(id.toString()).containsExactly(Map.of("wert", wert));
        }
    }

    @Dann("hat jedes importierte Dokument «{word}» als Art vorbelegt")
    public void artVorbelegung(String art) throws SQLException {
        assertThat(importiert).isNotEmpty();
        for (UUID id : importiert) {
            assertThat(abfragen("select art from " + schema(mandant)
                    + ".dokument where id = ?::uuid", id.toString()))
                    .as(id.toString()).containsExactly(Map.of("art", art));
        }
    }

    @Dann("enthält der Altbestandsbericht «{}»")
    public void altbestandBericht(String text) {
        assertThat(ausgabe).contains(text);
    }

    @Dann("ist für jedes importierte Dokument genau ein Auftrag «{word}» eingereiht")
    public void auftrag(String typ) throws SQLException {
        assertThat(importiert).isNotEmpty();
        for (UUID id : importiert) {
            assertThat(abfragen("select status from public.auftrag where typ = ? and mandant = ? "
                    + "and nutzlast->>'dokumentId' = ?", typ, mandant, id.toString())).as(id.toString())
                    .singleElement().satisfies(a -> assertThat(a).containsEntry("status", "OFFEN"));
        }
    }

    @Dann("liegt jede importierte Datei unter «eingang\\/» und keine unter «archiv\\/» im Bucket von «{word}»")
    public void nurImEingang(String mandantCode) throws SQLException {
        assertThat(importiert).isNotEmpty();
        List<String> archiv = TestAblage.versionen(mandantCode, "archiv/");
        for (UUID id : importiert) {
            for (Map<String, String> datei : abfragen("select s3_schluessel from " + schema(mandantCode)
                    + ".dokument_datei where dokument_id = ?::uuid", id.toString())) {
                assertThat(datei.get("s3_schluessel")).startsWith("eingang/").contains("/" + id + "/");
            }
            assertThat(archiv).noneMatch(schluessel -> schluessel.contains(id.toString()));
        }
    }

    private void starten(String... args) throws SQLException {
        StringWriter aus = new StringWriter();
        StringWriter fehler = new StringWriter();
        DriveImport.Warten warten = proxyUhr == null
                ? dauer -> Thread.sleep(dauer.toMillis())
                : dauer -> proxyUhr.updateAndGet(jetzt -> jetzt.plus(dauer));
        exitCode = DriveImport.ausfuehren(new PrintWriter(aus), new PrintWriter(fehler), Map.of(), warten, args);
        ausgabe = aus.toString();
        fehlerausgabe = fehler.toString();
        for (String id : tokenIds) {
            for (Map<String, String> zeile : abfragen("select id::text as id from " + schema(mandant)
                    + ".dokument where erstellt_von = ?", "token:" + id)) {
                importiert.add(UUID.fromString(zeile.get("id")));
            }
        }
    }

    private void testProxyStarten(int erfolgreicheUploads) throws IOException {
        proxyAbbruchBeiUpload = erfolgreicheUploads == 0 ? -1 : erfolgreicheUploads + 1;
        proxyUploads.set(0);
        proxyUploadsJeStunde = 0;
        proxyKontingentAbgelehnt = 0;
        proxyAntwortVerloren = false;
        proxyAntwortVerlorenAusgeloest = false;
        proxyKontingentUploads.clear();
        proxyUhr = null;
        int zielPort = ConfigProvider.getConfig().getValue("quarkus.http.test-port", Integer.class);
        importProbeProxy = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        importProbeProxy.createContext("/", tausch -> testProxyAnfrage(tausch, zielPort));
        importProbeProxy.start();
        archivAdresse = "http://127.0.0.1:" + importProbeProxy.getAddress().getPort();
    }

    private void testKontingentProxyStarten(int uploadsJeStunde) throws IOException {
        if (uploadsJeStunde < 1) {
            throw new IllegalArgumentException("Das synthetische Testkontingent muss positiv sein.");
        }
        testProxyStarten(0);
        proxyUploadsJeStunde = uploadsJeStunde;
        proxyAntwortVerloren = true;
        proxyUhr = new AtomicReference<>(Instant.parse("2026-01-01T00:00:00Z"));
    }

    private void testProxyAnfrage(HttpExchange tausch, int zielPort) throws IOException {
        String pfad = tausch.getRequestURI().getRawPath();
        boolean upload = pfad.equals("/api/v1/dokumente");
        int anfrage = upload ? proxyUploads.incrementAndGet() : 0;
        if (upload && anfrage == proxyAbbruchBeiUpload) {
            tausch.getRequestBody().transferTo(OutputStream.nullOutputStream());
            antwort(tausch, 401, "{\"status\":401,\"fehlercode\":\"NICHT_ANGEMELDET\","
                    + "\"detail\":\"Bitte erneut anmelden.\"}", "application/problem+json");
            return;
        }
        if (upload && kontingentErreicht(tausch)) {
            return;
        }

        byte[] koerper = tausch.getRequestBody().readAllBytes();
        URI ziel = URI.create("http://127.0.0.1:" + zielPort + tausch.getRequestURI());
        HttpRequest.Builder anfrageBuilder = HttpRequest.newBuilder(ziel)
                .timeout(java.time.Duration.ofMinutes(10))
                .POST(HttpRequest.BodyPublishers.ofByteArray(koerper));
        for (String kopf : List.of("Authorization", "Accept", "Content-Type")) {
            String wert = tausch.getRequestHeaders().getFirst(kopf);
            if (wert != null) {
                anfrageBuilder.header(kopf, wert);
            }
        }
        try {
            HttpResponse<byte[]> ergebnis = proxyClient.send(anfrageBuilder.build(),
                    HttpResponse.BodyHandlers.ofByteArray());
            if (upload && proxyAntwortVerloren && !proxyAntwortVerlorenAusgeloest
                    && ergebnis.statusCode() >= 200 && ergebnis.statusCode() < 300) {
                proxyAntwortVerlorenAusgeloest = true;
                tausch.close();
                return;
            }
            String inhaltstyp = ergebnis.headers().firstValue("Content-Type").orElse("application/json");
            antwort(tausch, ergebnis.statusCode(), ergebnis.body(), inhaltstyp,
                    ergebnis.headers().firstValue("Retry-After").orElse(null));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Der lokale Import-Test-Proxy wurde unterbrochen.", e);
        }
    }

    private boolean kontingentErreicht(HttpExchange tausch) throws IOException {
        if (proxyUploadsJeStunde == 0) {
            return false;
        }
        Instant jetzt = proxyUhr.get();
        synchronized (proxyKontingentUploads) {
            while (!proxyKontingentUploads.isEmpty()
                    && !proxyKontingentUploads.getFirst().plus(Duration.ofHours(1)).isAfter(jetzt)) {
                proxyKontingentUploads.removeFirst();
            }
            if (proxyKontingentUploads.size() < proxyUploadsJeStunde) {
                proxyKontingentUploads.addLast(jetzt);
                return false;
            }
            long sekunden = Duration.between(jetzt,
                    proxyKontingentUploads.getFirst().plus(Duration.ofHours(1))).getSeconds();
            if (Duration.between(jetzt, proxyKontingentUploads.getFirst().plus(Duration.ofHours(1))).getNano() > 0) {
                sekunden++;
            }
            tausch.getRequestBody().transferTo(OutputStream.nullOutputStream());
            proxyKontingentAbgelehnt++;
            antwort(tausch, 429, "{\"status\":429,\"fehlercode\":\"ZU_VIELE_ANFRAGEN\"}"
                            .getBytes(StandardCharsets.UTF_8),
                    "application/problem+json", Long.toString(Math.max(1, sekunden)));
            return true;
        }
    }

    private static void antwort(HttpExchange tausch, int status, String inhalt, String inhaltstyp)
            throws IOException {
        antwort(tausch, status, inhalt.getBytes(StandardCharsets.UTF_8), inhaltstyp, null);
    }

    private static void antwort(HttpExchange tausch, int status, byte[] inhalt, String inhaltstyp, String retryAfter)
            throws IOException {
        tausch.getResponseHeaders().set("Content-Type", inhaltstyp);
        if (retryAfter != null) {
            tausch.getResponseHeaders().set("Retry-After", retryAfter);
        }
        tausch.sendResponseHeaders(status, inhalt.length);
        try (OutputStream aus = tausch.getResponseBody()) {
            aus.write(inhalt);
        }
    }

    private void ladenMitVorbelegung(String ordner, String art, String klassifikation, String wert)
            throws SQLException {
        List<String> argumente = importArgumente();
        if (art != null) {
            argumente.addAll(List.of("--art", art, "--klassifikation", klassifikation + "=" + wert));
        }
        argumente.add(verzeichnis.resolve(ordner).toString());
        starten(argumente.toArray(String[]::new));
    }

    private List<String> importArgumente() {
        String ziel = archivAdresse == null
                ? "http://localhost:" + ConfigProvider.getConfig().getValue("quarkus.http.test-port", Integer.class)
                : archivAdresse;
        return new ArrayList<>(List.of("--archiv", ziel, "--token-datei", tokenDatei.toString()));
    }

    private List<String> abschnitt(String titel) {
        List<String> eintraege = new ArrayList<>();
        boolean drin = false;
        for (String zeile : ausgabe.lines().toList()) {
            if (zeile.startsWith(titel + " (")) {
                drin = true;
            } else if (drin && zeile.startsWith("  ")) {
                eintraege.add(zeile.substring(2));
            } else if (drin) {
                break;
            }
        }
        assertThat(drin).as(ausgabe).isTrue();
        return eintraege;
    }

    private void gespeichert(String mandantCode, Set<String> erwartet) throws SQLException {
        for (Map.Entry<String, String> datei : pruefsummen.entrySet()) {
            assertThat(abfragen("select dokument_id from " + schema(mandantCode) + ".dokument_datei where sha256 = ?",
                    datei.getValue())).as(datei.getKey()).hasSize(erwartet.contains(datei.getKey()) ? 1 : 0);
        }
    }

    private String pruefsumme(String pfad) {
        assertThat(pruefsummen).containsKey(pfad);
        return pruefsummen.get(pfad);
    }

    private long anzahlOriginale(String sha256) throws SQLException {
        List<Map<String, String>> ergebnis = abfragen("select count(*) as anzahl from " + schema(mandant)
                + ".dokument_datei where rolle = 'ORIGINAL' and sha256 = ?", sha256);
        return Long.parseLong(ergebnis.getFirst().get("anzahl"));
    }

    private static byte[] inhalt(String typ) {
        return switch (typ) {
            case "pdf-zu-gross" -> Testdateien.pdf(UEBER_50_MB);
            case "gdoc", "gsheet" -> ("{\"url\":\"https://docs.example/" + UUID.randomUUID() + "\"}")
                    .getBytes(StandardCharsets.UTF_8);
            case "docx", "xlsx", "zip" -> zip();
            case "eml" -> ("From: probe@example.invalid\r\nSubject: Probe " + UUID.randomUUID() + "\r\n\r\nText\r\n")
                    .getBytes(StandardCharsets.UTF_8);
            default -> Testdateien.erzeugen(typ);
        };
    }

    /** Leeres ZIP (End-of-Central-Directory) mit Zufallskommentar; Office-Dateien sind ebenfalls ZIP. */
    private static byte[] zip() {
        byte[] kommentar = UUID.randomUUID().toString().getBytes(StandardCharsets.US_ASCII);
        byte[] zip = new byte[22 + kommentar.length];
        zip[0] = 'P';
        zip[1] = 'K';
        zip[2] = 5;
        zip[3] = 6;
        zip[20] = (byte) kommentar.length;
        System.arraycopy(kommentar, 0, zip, 22, kommentar.length);
        return zip;
    }

    private static String sha256(byte[] inhalt) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(inhalt));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String schema(String mandantCode) {
        return new MandantCode(mandantCode).schema();
    }

    private static void loeschen(Path pfad) throws IOException {
        Files.walkFileTree(pfad, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult visitFile(Path datei, BasicFileAttributes attribute) throws IOException {
                Files.delete(datei);
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult postVisitDirectory(Path ordner, IOException e) throws IOException {
                Files.delete(ordner);
                return FileVisitResult.CONTINUE;
            }
        });
    }

    private void ausfuehren(String sql, String... werte) throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement befehl = verbindung.prepareStatement(sql)) {
            for (int i = 0; i < werte.length; i++) {
                befehl.setString(i + 1, werte[i]);
            }
            befehl.executeUpdate();
        }
    }

    private List<Map<String, String>> abfragen(String sql, String... werte) throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement befehl = verbindung.prepareStatement(sql)) {
            for (int i = 0; i < werte.length; i++) {
                befehl.setString(i + 1, werte[i]);
            }
            List<Map<String, String>> zeilen = new ArrayList<>();
            try (ResultSet zeile = befehl.executeQuery()) {
                int spalten = zeile.getMetaData().getColumnCount();
                while (zeile.next()) {
                    Map<String, String> werteDerZeile = new LinkedHashMap<>();
                    for (int s = 1; s <= spalten; s++) {
                        werteDerZeile.put(zeile.getMetaData().getColumnLabel(s), zeile.getString(s));
                    }
                    zeilen.add(werteDerZeile);
                }
            }
            return zeilen;
        }
    }
}
