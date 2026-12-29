package ch.urinet.archiv.gemeinsam;

import ch.urinet.archiv.ablage.application.AblagePort;
import ch.urinet.archiv.ablage.domain.AbgelegteDatei;
import ch.urinet.archiv.ablage.domain.Ablageort;
import ch.urinet.archiv.ablage.domain.DateiSchluessel;
import ch.urinet.archiv.export.application.ExportJahrHandler;
import ch.urinet.archiv.ki.TestEmbeddingPort;
import ch.urinet.archiv.ki.chat.TestChatAgent;
import ch.urinet.archiv.ki.TestRerankerPort;
import ch.urinet.archiv.mandant.application.MandantProvisionierung;
import ch.urinet.archiv.mandant.application.MandantKontext;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.verarbeitung.adapter.out.ocr.OcrTestdateien;
import ch.urinet.archiv.verarbeitung.application.ArchivierenHandler;
import ch.urinet.archiv.verarbeitung.application.AuftragSchlange;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.agroal.api.AgroalDataSource;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.ConfigProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Echtes Backend für die Browser-Szenarien (frontend/e2e): startet das Archiv im Testmodus mit Dev Services
 * (PostgreSQL, Keycloak mit Test-Realm, MinIO) und dem Test-Handler für {@code VERARBEITEN}, legt die Mandanten
 * {@code urinet}, {@code vhf-gsk} und den privaten Mandanten {@code fabian-aschwanden} mit seinem Produktiv-Seed an
 * und schreibt {@code target/browser-backend.json} mit den Adressen von API und Keycloak. Danach wartet er, bis
 * {@code target/browser-backend.stop} erscheint (höchstens 60 Minuten).
 * <p>
 * Testhilfe für den Status (Aufgabe 4.10): Im Testmodus läuft kein Worker, hochgeladene Dokumente bleiben in
 * {@code NEU}. Während des Wartens führt er Anfragedateien {@code target/browser-backend-anfragen/<uuid>.json}
 * ({@code {"mandant": …, "dokument": …, "status": "EINGANGSKORB" | "FEHLER"}}) per SQL im Schema des Mandanten aus,
 * wie die Java-Szenarien diese Status herstellen, und quittiert jede mit {@code <uuid>.antwort.json}. Kein eigener
 * HTTP-Endpunkt; das Dokument bleibt ohne Vorschlag und, ausser mit dem optionalen Feld {@code titel} (nur
 * {@code EINGANGSKORB}), ohne Titel. Export- und Archivierungsanfragen führen den passenden Auftrag mit dem echten
 * Handler aus; andere Auftragstypen bleiben liegen.
 * <p>
 * Chat (Spec 02, Aufgabe 7.4b): Der Test schaltet den Chat auf den echten Agenten ({@code TestChatAgent.Verhalten.ECHT});
 * das Sprachmodell ist der WireMock von {@code KiWireMock}, dessen Adresse als {@code modell} in der Bereit-Datei steht.
 * Die Szenarien registrieren die gestreamten Antworten über die Admin-Schnittstelle des WireMock.
 * <p>
 * Hybridsuche (Spec 02, Aufgabe 6.6): Im Testmodus zeigen Embedding und Reranker sonst auf den WireMock von
 * {@code localhost:8089} (dort laufen auf einer Entwicklermaschine fremde WireMocks) oder verlangen das Token aus der
 * Secret-Datei. Der Test schaltet beide auf die Antwort der Dev-Stubs ({@code TestEmbeddingPort}, {@code
 * TestRerankerPort}): Die Suche im Modus {@code hybrid} fällt damit deterministisch auf den Volltext zurück
 * ({@code degradiert}), ohne einen Request an Port 8089 oder ins Internet.
 * <p>
 * Nur mit {@code -Darchiv.browser-backend=true}; in {@code mvn verify} läuft er nicht.
 */
@QuarkusTest
@EnabledIfSystemProperty(named = "archiv.browser-backend", matches = "true")
class BrowserBackendTest {

    private static final Path BEREIT = Path.of("target", "browser-backend.json");
    private static final Path STOPP = Path.of("target", "browser-backend.stop");
    private static final Path ANFRAGEN = Path.of("target", "browser-backend-anfragen");
    private static final Pattern ANFRAGE = Pattern.compile("[0-9a-f-]{36}\\.json");
    private static final Set<String> MANDANTEN = Set.of("urinet", "vhf-gsk", "fabian-aschwanden");
    private static final Set<String> ZIELSTATUS = Set.of("EINGANGSKORB", "FEHLER");
    private static final ZoneId ZUERICH = ZoneId.of("Europe/Zurich");

    @Inject
    MandantProvisionierung provisionierung;

    @Inject
    AgroalDataSource datenbank;

    @Inject
    AblagePort ablage;

    @Inject
    ObjectMapper json;

    @Inject
    TestEmbeddingPort embedding;

    @Inject
    TestRerankerPort reranker;

    @Inject
    TestChatAgent chat;

    @Inject
    AuftragSchlange auftraege;

    @Inject
    ExportJahrHandler export;

    @Inject
    ArchivierenHandler archivieren;

    @Inject
    MandantKontext mandanten;

    @Test
    void bereitstellen() throws Exception {
        if ("true".equals(System.getenv("CI"))) {
            String runnerTemp = System.getenv("RUNNER_TEMP");
            if (runnerTemp == null || runnerTemp.isBlank()) {
                throw new IllegalStateException("RUNNER_TEMP für Browser-Test fehlt");
            }
            browserTestSecretAnlegen(Path.of(runnerTemp));
        }
        embedding.setzen(TestEmbeddingPort.Ersatz.STUB);
        reranker.setzen(TestRerankerPort.Ersatz.STUB);
        chat.verhalten(TestChatAgent.Verhalten.ECHT, "");
        var config = ConfigProvider.getConfig();
        aufMinioWarten(URI.create(config.getValue("quarkus.s3.endpoint-override", String.class)),
                Duration.ofSeconds(60));
        for (String code : List.of("urinet", "vhf-gsk", "fabian-aschwanden")) {
            if (!imRegister(code)) {
                provisionierung.anlegen(code, null, null);
            }
        }
        String api = "http://localhost:" + config.getValue("quarkus.http.test-port", Integer.class);
        String keycloak = config.getValue("quarkus.oidc.auth-server-url", String.class);
        Files.deleteIfExists(STOPP);
        String modell = "http://localhost:" + config.getValue("archiv.ki.wiremock-port", Integer.class);
        Files.writeString(BEREIT, "{\"api\":\"" + api + "\",\"keycloak\":\"" + keycloak + "\",\"modell\":\""
                + modell + "\"}\n");
        try {
            Instant ende = Instant.now().plus(Duration.ofMinutes(60));
            while (!Files.exists(STOPP) && Instant.now().isBefore(ende)) {
                anfragenBearbeiten();
                Thread.sleep(200);
            }
        } finally {
            embedding.setzen(null);
            reranker.setzen(null);
            chat.zuruecksetzen();
            Files.deleteIfExists(BEREIT);
            Files.deleteIfExists(STOPP);
        }
    }

    static void aufMinioWarten(URI endpoint, Duration frist) throws InterruptedException {
        HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(1)).build();
        long ende = System.nanoTime() + frist.toNanos();
        while (true) {
            long verbleibend = ende - System.nanoTime();
            if (verbleibend <= 0) {
                throw new IllegalStateException("Objektspeicher MinIO innerhalb der Frist nicht bereit");
            }
            HttpRequest anfrage = HttpRequest.newBuilder(endpoint.resolve("/minio/health/ready"))
                    .timeout(Duration.ofNanos(Math.min(verbleibend, Duration.ofSeconds(1).toNanos())))
                    .GET().build();
            var antwort = client.sendAsync(anfrage, HttpResponse.BodyHandlers.discarding());
            try {
                if (antwort.get(Math.min(verbleibend, Duration.ofSeconds(1).toNanos()),
                        TimeUnit.NANOSECONDS).statusCode() == 200) {
                    return;
                }
            } catch (TimeoutException e) {
                // MinIO kann während des Starts noch nicht antworten.
            } catch (ExecutionException e) {
                if (!(e.getCause() instanceof IOException)) {
                    throw new IllegalStateException("Objektspeicher MinIO: Bereitschaftsprüfung fehlgeschlagen");
                }
            } finally {
                antwort.cancel(true);
            }
            verbleibend = ende - System.nanoTime();
            if (verbleibend > 0) {
                TimeUnit.NANOSECONDS.sleep(Math.min(verbleibend, Duration.ofMillis(200).toNanos()));
            }
        }
    }

    static void browserTestSecretAnlegen(Path runnerTemp) throws IOException {
        Path dateien = Files.createDirectories(runnerTemp.resolve("secret-dateien"));
        Files.writeString(dateien.resolve("archiv_api_token_pepper"),
                "synthetischer-browser-test-platzhalter-ohne-geheimnis",
                StandardCharsets.UTF_8, StandardOpenOption.CREATE_NEW);
    }

    private boolean imRegister(String code) throws Exception {
        try (Connection verbindung = datenbank.getConnection(); PreparedStatement abfrage =
                verbindung.prepareStatement("select 1 from public.mandant where code = ?")) {
            abfrage.setString(1, code);
            try (ResultSet zeile = abfrage.executeQuery()) {
                return zeile.next();
            }
        }
    }

    /** Bearbeitet die Anfragen der Testhilfe für den Status; jede bekommt eine Antwort, auch bei einem Fehler. */
    private void anfragenBearbeiten() throws IOException {
        if (!Files.isDirectory(ANFRAGEN)) {
            return;
        }
        List<Path> anfragen;
        try (Stream<Path> dateien = Files.list(ANFRAGEN)) {
            anfragen = dateien.filter(p -> ANFRAGE.matcher(p.getFileName().toString()).matches()).sorted().toList();
        }
        for (Path anfrage : anfragen) {
            String antwort;
            try {
                JsonNode daten = json.readTree(anfrage.toFile());
                if ("EXPORT_ABARBEITEN".equals(daten.path("aktion").asText())) {
                    exportAbarbeiten(UUID.fromString(daten.path("exportId").asText()));
                } else if ("ARCHIVIEREN_ABARBEITEN".equals(daten.path("aktion").asText())) {
                    archivierungAbarbeiten(daten);
                } else {
                    statusSetzen(daten);
                }
                antwort = "{\"ok\":true}";
            } catch (Exception e) {
                antwort = json.writeValueAsString(Map.of("ok", false, "fehler", e.getClass().getSimpleName() + ": "
                        + e.getMessage()));
            }
            String name = anfrage.getFileName().toString().replace(".json", "");
            Path entwurf = ANFRAGEN.resolve(name + ".antwort.tmp");
            Files.writeString(entwurf, antwort);
            Files.move(entwurf, ANFRAGEN.resolve(name + ".antwort.json"), StandardCopyOption.ATOMIC_MOVE);
            Files.delete(anfrage);
        }
    }

    private void exportAbarbeiten(UUID exportId) throws Exception {
        var geholt = auftraege.holen(Set.of(ExportJahrHandler.TYP), 1);
        if (geholt.size() != 1) {
            throw new IllegalStateException("Erwarteter Exportauftrag nicht verfügbar");
        }
        var auftrag = geholt.getFirst();
        try {
            if (auftrag.nutzlast().uuid(ExportJahrHandler.EXPORT_ID).filter(exportId::equals).isEmpty()) {
                throw new IllegalStateException("Ein anderer Exportauftrag wurde geholt");
            }
            try (var thread = Executors.newSingleThreadExecutor()) {
                thread.submit(() -> mandanten.mit(auftrag.mandant(), () -> {
                    try {
                        export.ausfuehren(auftrag);
                    } catch (Exception e) {
                        throw new IllegalStateException("Exportauftrag fehlgeschlagen", e);
                    }
                })).get(30, TimeUnit.SECONDS);
            }
        } catch (Exception e) {
            if (!auftraege.freigeben(auftrag)) {
                e.addSuppressed(new IllegalStateException("Exportauftrag nicht freigegeben"));
            }
            throw e;
        }
        if (!auftraege.abschliessen(auftrag)) {
            throw new IllegalStateException("Exportauftrag nicht abgeschlossen");
        }
    }

    private void archivierungAbarbeiten(JsonNode anfrage) throws Exception {
        String mandant = anfrage.path("mandant").asText();
        String dokument = anfrage.path("dokument").asText();
        if (!MANDANTEN.contains(mandant)) {
            throw new IllegalArgumentException("Mandant nicht zulässig");
        }
        UUID dokumentId = UUID.fromString(dokument);
        if (!dokumentId.toString().equals(dokument)) {
            throw new IllegalArgumentException("Dokument-ID keine UUID");
        }

        var geholt = auftraege.holen(Set.of(ArchivierenHandler.TYP), 100);
        var ziel = geholt.stream()
                .filter(auftrag -> auftrag.mandant().wert().equals(mandant)
                        && auftrag.nutzlast().uuid(ArchivierenHandler.DOKUMENT_ID)
                                .filter(dokumentId::equals).isPresent())
                .findFirst()
                .orElse(null);
        for (var auftrag : geholt) {
            if (auftrag != ziel && !auftraege.freigeben(auftrag)) {
                throw new IllegalStateException("Nicht benötigter Archivierungsauftrag nicht freigegeben");
            }
        }
        if (ziel == null) {
            throw new IllegalStateException("Archivierungsauftrag nicht gefunden");
        }

        try {
            try (var thread = Executors.newSingleThreadExecutor()) {
                thread.submit(() -> mandanten.mit(ziel.mandant(), () -> {
                    try {
                        archivieren.ausfuehren(ziel);
                    } catch (Exception e) {
                        throw new IllegalStateException("Archivierungsauftrag fehlgeschlagen", e);
                    }
                })).get(30, TimeUnit.SECONDS);
            }
        } catch (Exception e) {
            if (!auftraege.freigeben(ziel)) {
                e.addSuppressed(new IllegalStateException("Archivierungsauftrag nicht freigegeben"));
            }
            throw e;
        }
        if (!auftraege.abschliessen(ziel)) {
            throw new IllegalStateException("Archivierungsauftrag nicht abgeschlossen");
        }
    }

    /**
     * Setzt ein hochgeladenes Dokument von {@code NEU} auf den Zielstatus, wie die Java-Szenarien: {@code EINGANGSKORB}
     * mit optionaler synthetischer PDF/A-Fassung in der Ablage und {@code seiten = 1} ({@code BestaetigenSchritte}),
     * {@code FEHLER} mit Fehlertext ({@code GeneratorSchritte}); der offene Auftrag {@code VERARBEITEN} entfällt.
     */
    private void statusSetzen(JsonNode anfrage) throws Exception {
        String mandant = anfrage.path("mandant").asText();
        String dokument = anfrage.path("dokument").asText();
        String status = anfrage.path("status").asText();
        String titel = anfrage.hasNonNull("titel") ? anfrage.path("titel").asText() : null;
        Integer seiten = anfrage.hasNonNull("seiten") ? anfrage.path("seiten").asInt() : null;
        boolean vorschlagVorhanden = anfrage.path("vorschlag").asBoolean(false);
        boolean pdfaVorhanden = anfrage.path("pdfa").asBoolean(true);
        String art = anfrage.path("art").asText("QUITTUNG");
        if (titel != null && (titel.isBlank() || titel.length() > 200)) {
            throw new IllegalArgumentException("Titel nicht zulässig");
        }
        if (seiten != null && (seiten < 1 || seiten > 9999)) {
            throw new IllegalArgumentException("Seitenzahl nicht zulässig");
        }
        if (vorschlagVorhanden && titel == null) {
            throw new IllegalArgumentException("Vorschlag benötigt einen Titel");
        }
        if (vorschlagVorhanden && !Set.of("QUITTUNG", "VERTRAG").contains(art)) {
            throw new IllegalArgumentException("Testvorschlag hat keine zulässige Dokumentart");
        }
        if (!MANDANTEN.contains(mandant)) {
            throw new IllegalArgumentException("Mandant nicht zulässig");
        }
        UUID id = UUID.fromString(dokument);
        if (!id.toString().equals(dokument)) {
            throw new IllegalArgumentException("Dokument-ID keine UUID");
        }
        if (!ZIELSTATUS.contains(status)) {
            throw new IllegalArgumentException("Zielstatus nicht zulässig");
        }
        MandantCode code = new MandantCode(mandant);
        String schema = code.schema();
        try (Connection verbindung = datenbank.getConnection()) {
            Instant eingang;
            try (PreparedStatement abfrage = verbindung.prepareStatement("select eingang from " + schema
                    + ".dokument where id = ? and status = 'NEU'")) {
                abfrage.setObject(1, id);
                try (ResultSet zeile = abfrage.executeQuery()) {
                    if (!zeile.next()) {
                        throw new IllegalStateException("Kein Dokument in NEU: " + id);
                    }
                    eingang = zeile.getTimestamp(1).toInstant();
                }
            }
            try (PreparedStatement loeschen = verbindung.prepareStatement("delete from public.auftrag "
                    + "where typ = 'VERARBEITEN' and nutzlast ->> 'dokumentId' = ?")) {
                loeschen.setString(1, id.toString());
                loeschen.executeUpdate();
            }
            PreparedStatement aendern;
            if (status.equals("EINGANGSKORB")) {
                if (seiten != null) {
                    vorschauenAnlegen(code, id, seiten);
                }
                String vorschlagText = null;
                String sicherheitText = null;
                if (vorschlagVorhanden) {
                    Map<String, Object> vorschlag = art.equals("QUITTUNG")
                            ? Map.of("art", art, "titel", titel, "datum", "2026-03-10", "richtung", "AUSGABE",
                                    "betrag", 12.5, "waehrung", "CHF")
                            : Map.of("art", art, "titel", titel);
                    Map<String, Object> sicherheit = art.equals("QUITTUNG")
                            ? Map.of("art", 0.99, "titel", 0.99, "datum", 0.99, "richtung", 0.99,
                                    "betrag", 0.99, "waehrung", 0.99)
                            : Map.of("art", 0.99, "titel", 0.99);
                    vorschlagText = json.writeValueAsString(vorschlag);
                    sicherheitText = json.writeValueAsString(sicherheit);
                }
                if (pdfaVorhanden) {
                    byte[] pdfa = ("%PDF-1.4 synthetisch PDF/A " + UUID.randomUUID()).getBytes(StandardCharsets.US_ASCII);
                    DateiSchluessel schluessel = DateiSchluessel.pdfa(eingang.atZone(ZUERICH).getYear(), id);
                    AbgelegteDatei abgelegt = ablage.ablegenEingang(code, schluessel, new ByteArrayInputStream(pdfa),
                            pdfa.length);
                    aendern = verbindung.prepareStatement("update " + schema + ".dokument set status = 'EINGANGSKORB', "
                            + "titel = ?, ki_vorschlag = cast(? as jsonb), ki_sicherheit = cast(? as jsonb), "
                            + "sha256_pdfa = ?, s3_pdfa = ?, s3_version_pdfa = ?, seiten = ? "
                            + "where id = ? and status = 'NEU'");
                    aendern.setString(4, abgelegt.sha256());
                    aendern.setString(5, schluessel.pfad(Ablageort.EINGANG));
                    aendern.setString(6, abgelegt.versionId());
                    aendern.setInt(7, seiten == null ? 1 : seiten);
                    aendern.setObject(8, id);
                } else {
                    aendern = verbindung.prepareStatement("update " + schema + ".dokument set status = 'EINGANGSKORB', "
                            + "titel = ?, ki_vorschlag = cast(? as jsonb), ki_sicherheit = cast(? as jsonb), seiten = ? "
                            + "where id = ? and status = 'NEU'");
                    aendern.setInt(4, seiten == null ? 1 : seiten);
                    aendern.setObject(5, id);
                }
                aendern.setString(1, titel);
                aendern.setString(2, vorschlagText);
                aendern.setString(3, sicherheitText);
            } else {
                aendern = verbindung.prepareStatement("update " + schema + ".dokument set status = 'FEHLER', "
                        + "titel = null, ki_vorschlag = null, fehler = 'Probe: Verarbeitung gescheitert' "
                        + "where id = ? and status = 'NEU'");
                aendern.setObject(1, id);
            }
            try (aendern) {
                if (aendern.executeUpdate() != 1) {
                    throw new IllegalStateException("Status nicht gesetzt: " + id);
                }
            }
        }
    }

    private void vorschauenAnlegen(MandantCode code, UUID dokument, int seiten) throws IOException {
        Path bild = Files.createTempFile("archiv-browser-vorschau-", ".png");
        try {
            for (int seite = 1; seite <= seiten; seite++) {
                Files.write(bild, OcrTestdateien.png(OcrTestdateien.seite(0, "Synthetische Testseite " + seite)));
                ablage.ablegenVorschau(code, dokument, seite, bild);
            }
        } finally {
            Files.deleteIfExists(bild);
        }
    }
}
