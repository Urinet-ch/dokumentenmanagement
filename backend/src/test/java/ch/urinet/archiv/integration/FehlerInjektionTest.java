package ch.urinet.archiv.integration;

import ch.urinet.archiv.ablage.S3Stoerung;
import ch.urinet.archiv.ablage.TestAblage;
import ch.urinet.archiv.ablage.domain.Pruefsumme;
import ch.urinet.archiv.ablage.adapter.out.AblageEinstellungen;
import ch.urinet.archiv.ablage.adapter.out.s3.BypassVerbot;
import ch.urinet.archiv.ablage.adapter.out.s3.S3Ablage;
import ch.urinet.archiv.benutzer.adapter.out.keycloak.KeycloakAdminAdapter;
import ch.urinet.archiv.benutzer.adapter.out.stub.IdentitaetsDienstStub;
import ch.urinet.archiv.benutzer.application.IdentitaetsDienst;
import ch.urinet.archiv.dokument.Testdateien;
import ch.urinet.archiv.dokument.Testdokumente;
import ch.urinet.archiv.dokument.adapter.out.persistence.PanacheDokumentSuche;
import ch.urinet.archiv.dokument.application.Aenderung;
import ch.urinet.archiv.dokument.application.DokumentAendern;
import ch.urinet.archiv.dokument.application.DokumentLesen;
import ch.urinet.archiv.dokument.application.Seite;
import ch.urinet.archiv.dokument.domain.Dokument;
import ch.urinet.archiv.dokumentart.application.DokumentartVerwaltung;
import ch.urinet.archiv.dokumentart.domain.Dokumentart;
import ch.urinet.archiv.gemeinsam.LogMitschnitt;
import ch.urinet.archiv.gemeinsam.Testanmeldung;
import ch.urinet.archiv.protokoll.InMemoryZugriffProtokoll;
import ch.urinet.archiv.integration.application.webseite.WebseiteLesen;
import ch.urinet.archiv.integration.application.webseite.WebseiteSuche;
import ch.urinet.archiv.integration.domain.webseite.Lesezugriff;
import ch.urinet.archiv.integration.domain.webseite.ListenFilter;
import ch.urinet.archiv.integration.domain.webseite.WebseiteReihe;
import ch.urinet.archiv.integration.domain.webseite.WebseiteSeite;
import ch.urinet.archiv.integration.domain.webseite.WebseiteSortierung;
import ch.urinet.archiv.ki.application.chat.VollstaendigkeitAbfrage;
import ch.urinet.archiv.ki.application.chat.WerkzeugKontext;
import ch.urinet.archiv.ki.application.chat.ChatVerlauf;
import ch.urinet.archiv.ki.domain.chat.GespraechKopf;
import ch.urinet.archiv.kontakt.application.KontaktSeite;
import ch.urinet.archiv.kontakt.application.KontaktSuche;
import ch.urinet.archiv.kontakt.application.KontaktVerwaltung;
import ch.urinet.archiv.kontakt.application.KontaktVerweise;
import ch.urinet.archiv.kontakt.domain.Kontakt;
import ch.urinet.archiv.kontakt.domain.KontaktAngaben;
import ch.urinet.archiv.konfiguration.application.KlassifikationVerwaltung;
import ch.urinet.archiv.konfiguration.application.KonfigurationsdateiVerwaltung;
import ch.urinet.archiv.konfiguration.application.KonfigurationVerwaltung;
import ch.urinet.archiv.konfiguration.domain.ArtKlassifikation;
import ch.urinet.archiv.konfiguration.domain.Klassifikation;
import ch.urinet.archiv.konfiguration.domain.Konfiguration;
import ch.urinet.archiv.konfiguration.domain.KonfigurationsVersion;
import ch.urinet.archiv.mandant.application.MandantProvisionierung;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherheit.ProblemDetails;
import ch.urinet.archiv.sicherheit.application.ApiTokenVerwaltung;
import ch.urinet.archiv.sicherheit.application.WebseitenSchluesselVerwaltung;
import ch.urinet.archiv.sicherheit.application.SchluesselEreignisProtokoll;
import ch.urinet.archiv.sicherheit.application.SchluesselEreignisProtokollTesthelfer;
import ch.urinet.archiv.sicherheit.domain.ApiClient;
import ch.urinet.archiv.sicherheit.domain.ApiToken;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Sichtregel;
import ch.urinet.archiv.suche.application.SuchePort;
import ch.urinet.archiv.suche.domain.Suchanfrage;
import ch.urinet.archiv.suche.domain.Suchergebnis;
import ch.urinet.archiv.verarbeitung.AuftragRestPruefung;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.agroal.api.AgroalDataSource;
import io.quarkus.arc.ClientProxy;
import io.quarkus.runtime.configuration.MemorySize;
import io.quarkus.test.junit.QuarkusMock;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.RestAssured;
import io.restassured.builder.MultiPartSpecBuilder;
import jakarta.inject.Inject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.eclipse.microprofile.config.ConfigProvider;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.Socket;
import java.net.URI;
import java.net.SocketTimeoutException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLTransientConnectionException;
import java.sql.Statement;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertAll;

/** Reale REST-Anfragen mit gezielt simulierten Ausfällen; keine fremden Datenbanken werden angehalten. */
@QuarkusTest
class FehlerInjektionTest {
    private static final String MARKER = "SYNTHETISCHER_INHALT_7F42";

    private record UploadProbe(String mandant, String dateiname) { }
    private final List<UploadProbe> uploadProben = new ArrayList<>();
    private Set<Long> auftraegeVorher = Set.of();

    @Inject MandantProvisionierung provisionierung;
    @Inject AgroalDataSource datenbank;
    @Inject SuchePort suche;
    @Inject WebseiteLesen webseiteLesen;
    @Inject WebseiteSuche webseiteSuche;
    @Inject WebseitenSchluesselVerwaltung schluesselVerwaltung;
    @Inject ApiTokenVerwaltung apiTokens;
    @Inject KontaktVerwaltung kontaktVerwaltung;
    @Inject DokumentLesen dokumentLesen;
    @Inject DokumentAendern dokumentAendern;
    @Inject DokumentartVerwaltung dokumentarten;
    @Inject KonfigurationVerwaltung konfiguration;
    @Inject KonfigurationsdateiVerwaltung konfigurationsdatei;
    @Inject KlassifikationVerwaltung klassifikationen;
    @Inject VollstaendigkeitAbfrage vollstaendigkeit;
    @Inject ChatVerlauf chatVerlauf;
    @Inject S3Ablage s3Ablage;
    @Inject AblageEinstellungen ablageEinstellungen;
    @Inject IdentitaetsDienst identitaetsDienst;

    enum Ausfall { DATENBANK, ZEITUEBERSCHREITUNG }
    enum Klientenfehler { FEHLENDE_ANMELDUNG, KEIN_RECHT, UNGUELTIGE_GROESSE, UNBEKANNTER_BENUTZER }

    @BeforeEach
    void mandanten() throws Exception {
        for (String code : List.of("urinet", "vhf-gsk")) {
            try (Connection c = datenbank.getConnection();
                 PreparedStatement s = c.prepareStatement("select 1 from public.mandant where code = ?")) {
                s.setString(1, code);
                try (var zeilen = s.executeQuery()) {
                    if (!zeilen.next()) provisionierung.anlegen(code, null, null);
                }
            }
        }
        auftraegeVorher = AuftragRestPruefung.bestand(datenbank);
    }

    @AfterEach
    void auftraegeAufraeumen() throws Exception {
        for (UploadProbe probe : uploadProben) {
            String schema = new MandantCode(probe.mandant()).schema();
            try (Connection c = datenbank.getConnection();
                 PreparedStatement s = c.prepareStatement("""
                         delete from public.auftrag
                         where mandant = ? and typ = 'VERARBEITEN' and nutzlast->>'dokumentId' in (
                             select id::text from %s.dokument where dateiname = ?
                         )
                         """.formatted(schema))) {
                s.setString(1, probe.mandant());
                s.setString(2, probe.dateiname());
                s.executeUpdate();
            }
        }
        AuftragRestPruefung.keineNeuen(datenbank, auftraegeVorher);
    }

    @Test
    void alleOpenApiOperationenLiefernUnangemeldetSaubereProblemDetails() throws Exception {
        String dokumentation = given().when().get("/q/openapi?format=json")
                .then().statusCode(200).extract().asString();
        var pfade = new ObjectMapper().readTree(dokumentation).path("paths");
        assertThat(pfade.isObject()).isTrue();

        record Operation(String methode, String pfad) { }
        List<Operation> operationen = new ArrayList<>();
        Set<String> methoden = Set.of("get", "post", "put", "patch", "delete", "head", "options");
        pfade.fields().forEachRemaining(pfad -> pfad.getValue().fields().forEachRemaining(operation -> {
            if (methoden.contains(operation.getKey())) {
                operationen.add(new Operation(operation.getKey(), pfad.getKey()));
            }
        }));
        assertThat(operationen).hasSizeGreaterThan(100);

        try (LogMitschnitt log = LogMitschnitt.starten()) {
            for (Operation operation : operationen) {
                String pfad = operation.pfad()
                        .replaceAll("\\{(nummer|nr|jahr|seite|groesse)\\}", "1")
                        .replaceAll("\\{[^/}]+\\}", "00000000-0000-0000-0000-000000000001");
                int erwarteterStatus = 401;
                String erwarteterCode = "NICHT_ANGEMELDET";
                var anfrage = given().queryParam("probe", MARKER);
                if (pfad.equals("/api/v1/branding")) {
                    anfrage.queryParam("domain", MARKER);
                    erwarteterStatus = 400;
                    erwarteterCode = "ANFRAGE_UNGUELTIG";
                }
                var antwort = anfrage.when().request(operation.methode(), pfad);
                String aufruf = operation.methode().toUpperCase(java.util.Locale.ROOT) + " " + operation.pfad();
                assertThat(antwort.statusCode()).as(aufruf).isEqualTo(erwarteterStatus);
                assertThat(ProblemDetails.pruefen(antwort, erwarteterStatus))
                        .as(aufruf)
                        .isEqualTo(erwarteterCode);
                assertThat(antwort.asString())
                        .as(aufruf)
                        .doesNotContain(MARKER, "Exception", "\tat ", "Caused by:");
            }
            assertThat(log.volltext()).doesNotContain(MARKER, "\tat ", "Caused by:");
        }
    }

    @Test
    void alleWebseitenvertragsoperationenLiefernSaubereFehler() throws Exception {
        String vertrag = Files.readString(Path.of("..", "docs", "schnittstelle", "public-v1.yaml"),
                StandardCharsets.UTF_8);
        var pfade = PublicVertrag.roh(vertrag).path("paths");
        record Operation(String methode, String pfad) { }
        List<Operation> operationen = new ArrayList<>();
        Set<String> methoden = Set.of("get", "post", "put", "patch", "delete", "head", "options");
        pfade.fields().forEachRemaining(pfad -> pfad.getValue().fields().forEachRemaining(operation -> {
            if (methoden.contains(operation.getKey())) {
                operationen.add(new Operation(operation.getKey(), pfad.getKey()));
            }
        }));
        assertThat(operationen).hasSizeGreaterThan(20);

        try (LogMitschnitt log = LogMitschnitt.starten()) {
            for (Operation operation : operationen) {
                String pfad = operation.pfad()
                        .replaceAll("\\{(nummer|nr|jahr|seite|groesse)\\}", "1")
                        .replaceAll("\\{[^/}]+\\}", "00000000-0000-0000-0000-000000000001");
                var antwort = given().header("X-Archiv-Zugriff", MARKER)
                        .queryParam("probe", MARKER).when().request(operation.methode(), pfad);
                String aufruf = operation.methode().toUpperCase(java.util.Locale.ROOT) + " " + operation.pfad();
                assertThat(antwort.statusCode()).as(aufruf).isBetween(400, 499);
                assertThat(ProblemDetails.pruefen(antwort, antwort.statusCode()))
                        .as(aufruf)
                        .isNotBlank();
                assertThat(antwort.asString())
                        .as(aufruf)
                        .doesNotContain(MARKER, "Exception", "\tat ", "Caused by:");
            }
            assertThat(log.volltext()).doesNotContain(MARKER, "\tat ", "Caused by:");
        }
    }

    @ParameterizedTest
    @EnumSource(Klientenfehler.class)
    void benutzerverwaltungBeiKlientenfehlerOhneEingabeUndStacktrace(Klientenfehler fehler) {
        String inhaber = Testanmeldung.token("inhaber-urinet");
        String mitarbeiter = Testanmeldung.token("mitarbeiter-urinet");
        given().auth().oauth2(inhaber).queryParam("q", MARKER)
                .when().get("/api/v1/benutzer").then().statusCode(200);
        try (LogMitschnitt log = LogMitschnitt.starten()) {
            var antwort = switch (fehler) {
                case FEHLENDE_ANMELDUNG -> given().queryParam("q", MARKER)
                        .when().get("/api/v1/benutzer");
                case KEIN_RECHT -> given().auth().oauth2(mitarbeiter).queryParam("q", MARKER)
                        .when().get("/api/v1/benutzer");
                case UNGUELTIGE_GROESSE -> given().auth().oauth2(inhaber).queryParam("q", MARKER)
                        .queryParam("groesse", 51).when().get("/api/v1/benutzer");
                case UNBEKANNTER_BENUTZER -> given().auth().oauth2(inhaber).queryParam("q", MARKER)
                        .when().get("/api/v1/benutzer/" + UUID.randomUUID());
            };
            int status = switch (fehler) {
                case FEHLENDE_ANMELDUNG -> 401;
                case KEIN_RECHT -> 403;
                case UNGUELTIGE_GROESSE -> 400;
                case UNBEKANNTER_BENUTZER -> 404;
            };
            assertThat(ProblemDetails.pruefen(antwort, status)).isNotBlank();
            String text = antwort.asString();
            assertThat(text.contains(MARKER) || text.contains(inhaber) || text.contains(mitarbeiter)
                    || text.contains("Exception") || text.contains("\tat ") || text.contains("Caused by:"))
                    .as("Antwort enthält Eingabe, Token oder Stacktrace").isFalse();
            String protokoll = log.volltext();
            assertThat(protokoll.contains(MARKER) || protokoll.contains(inhaber) || protokoll.contains(mitarbeiter)
                    || protokoll.contains("\tat ") || protokoll.contains("Caused by:"))
                    .as("Log enthält Eingabe, Token oder Stacktrace").isFalse();
        }
    }

    @Test
    @Tag("spec-13")
    @Tag("req-5.2")
    @Tag("mf-43")
    void wiederholenBeiStatuskonfliktOhneEingabeUndStacktrace() throws Exception {
        for (String mandant : List.of("urinet", "vhf-gsk")) {
            String token = Testanmeldung.token("inhaber-" + mandant);
            UUID id = Testdokumente.anlegen(datenbank, new Testdokumente.Angaben(
                    mandant, null, "NORMAL", false, "probe", null, "EINGANGSKORB"));
            try {
                String pfad = "/api/v1/dokumente/" + id;
                var gelesen = given().auth().oauth2(token).when().get(pfad);
                assertThat(gelesen.statusCode()).isEqualTo(200);
                assertThat(gelesen.header("ETag")).isNotBlank();
                try (LogMitschnitt log = LogMitschnitt.starten()) {
                    var antwort = given().auth().oauth2(token).header("If-Match", gelesen.header("ETag"))
                            .queryParam("probe", MARKER).when().post(pfad + "/wiederholen");
                    assertThat(ProblemDetails.pruefen(antwort, 409)).isEqualTo("STATUS_KONFLIKT");
                    assertThat(antwort.asString()).doesNotContain(MARKER, token, "Exception", "\tat ", "Caused by:");
                    assertThat(log.volltext()).doesNotContain(MARKER, token, "\tat ", "Caused by:");
                }
            } finally {
                Testdokumente.loeschen(datenbank, mandant, List.of(id));
            }
        }
    }

    @Test
    void uebergrosseJsonAnfrageOhneEingabeUndStacktrace() throws IOException, InterruptedException {
        int grenze = Math.toIntExact(ConfigProvider.getConfig()
                .getValue("archiv.http.max-anfrage", MemorySize.class).asLongValue());
        String token = Testanmeldung.token("inhaber-urinet");
        given().auth().oauth2(token).when().get("/api/v1/kontakte").then().statusCode(200);
        String body = "{\"name\":\"" + MARKER + "x".repeat(grenze) + "\"}";
        try (LogMitschnitt log = LogMitschnitt.starten()) {
            var anfrage = HttpRequest.newBuilder(
                            URI.create("http://127.0.0.1:" + RestAssured.port + "/api/v1/kontakte"))
                    .header("Authorization", "Bearer " + token)
                    .header("Content-Type", "application/json")
                    .expectContinue(true)
                    .timeout(Duration.ofSeconds(30))
                    .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                    .build();
            var antwort = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build()
                    .send(anfrage, HttpResponse.BodyHandlers.ofString());
            assertThat(antwort.statusCode()).isEqualTo(413);
            assertThat(antwort.headers().firstValue("Content-Type").orElse(""))
                    .startsWith("application/problem+json");
            var problem = new ObjectMapper().readTree(antwort.body());
            assertThat(problem.path("fehlercode").asText()).isEqualTo("DATEI_ZU_GROSS");
            assertThat(problem.path("status").asInt()).isEqualTo(413);
            assertThat(antwort.body()).doesNotContain(MARKER, token, "Exception", "\tat ", "Caused by:");
            assertThat(log.volltext()).doesNotContain(MARKER, token, "\tat ", "Caused by:");
        }
    }

    @Test
    void multipartGrenzeGiltNachPfadVorDerAnmeldungFuerContentLengthUndChunked() throws Exception {
        long grenze = ConfigProvider.getConfig().getValue("archiv.http.max-anfrage", MemorySize.class)
                .asLongValue();
        String token = Testanmeldung.token("inhaber-urinet");
        byte[] koerper = multipartDatei(Math.toIntExact(grenze + 1));

        for (String anmeldung : List.of("", token)) {
            assert413Problem(multipartContentLengthAnfrage(anmeldung, "/api/v1/kontakte", koerper.length), anmeldung);
        }
        assert413Problem(chunkedAnfrage("/api/v1/kontakte",
                "multipart/form-data; boundary=grenztest", token, koerper), token);
    }

    @Test
    void anonymeChunkedAnfragenAntwortenOhneVollstaendigenKoerper() throws Exception {
        for (String pfad : List.of("/api/v1/kontakte", "/api/v1/dokumente",
                "/api/v1/chat/gespraeche", "/public/v1/erfassung/dokumente")) {
            try (Socket socket = new Socket("127.0.0.1", RestAssured.port)) {
                socket.setSoTimeout(5_000);
                var aus = socket.getOutputStream();
                aus.write(("POST " + pfad + " HTTP/1.1\r\nHost: localhost\r\n"
                        + "Content-Type: multipart/form-data; boundary=grenztest\r\n"
                        + "Transfer-Encoding: chunked\r\nConnection: close\r\n\r\n"
                        + "5\r\nprobe\r\n").getBytes(StandardCharsets.US_ASCII));
                aus.flush();
                BufferedReader leser = new BufferedReader(new InputStreamReader(socket.getInputStream(),
                        StandardCharsets.UTF_8));
                assertThat(leser.readLine()).as(pfad).contains(" 401 ");
                String zeile;
                boolean problem = false;
                while ((zeile = leser.readLine()) != null && !zeile.isEmpty()) {
                    if (zeile.toLowerCase(java.util.Locale.ROOT).startsWith("content-type: application/problem+json")) {
                        problem = true;
                    }
                }
                assertThat(problem).as(pfad).isTrue();
            }
        }
    }

    @Test
    void internerWebseitenpfadBleibtAuchMitGrossemContentLengthGesperrt() throws Exception {
        long grenze = ConfigProvider.getConfig().getValue("archiv.upload.max-anfrage", MemorySize.class)
                .asLongValue();
        try (Socket socket = new Socket("127.0.0.1", RestAssured.port)) {
            socket.setSoTimeout(5_000);
            socket.getOutputStream().write(("POST /api/v1/public/v1/erfassung/dokumente HTTP/1.1\r\n"
                    + "Host: localhost\r\nContent-Type: multipart/form-data; boundary=grenztest\r\n"
                    + "Content-Length: " + (grenze + 1) + "\r\nConnection: close\r\n\r\n")
                    .getBytes(StandardCharsets.US_ASCII));
            socket.getOutputStream().flush();
            BufferedReader leser = new BufferedReader(new InputStreamReader(socket.getInputStream(),
                    StandardCharsets.UTF_8));
            assertThat(leser.readLine()).contains(" 404 ");
        }
    }

    @Test
    void uebergrosseChunkedJsonAnfrageLegtKeinenKontaktAn() throws Exception {
        long grenze = ConfigProvider.getConfig().getValue("archiv.http.max-anfrage", MemorySize.class)
                .asLongValue();
        String name = "Grenzpruefung " + UUID.randomUUID();
        String json = "{\"typ\":\"ORGANISATION\",\"name\":\"" + name + "\"}";
        byte[] koerper = (json + " ".repeat(Math.toIntExact(grenze + 1 - json.length())))
                .getBytes(StandardCharsets.UTF_8);
        String token = Testanmeldung.token("inhaber-urinet");

        try {
            String antwort = chunkedAnfrage("/api/v1/kontakte", "application/json", token, koerper);
            assert413Problem(antwort, token);
            assertThat(kontaktAnzahl(name)).isZero();
        } finally {
            try (Connection c = datenbank.getConnection();
                 PreparedStatement s = c.prepareStatement(
                         "delete from " + new MandantCode("urinet").schema() + ".kontakt where name = ?")) {
                s.setString(1, name);
                s.executeUpdate();
            }
        }
    }

    @Test
    void chunkedAnfrageWirdVorKoerperendeBegrenzt() throws Exception {
        long grenze = ConfigProvider.getConfig().getValue("archiv.http.max-anfrage", MemorySize.class)
                .asLongValue();
        String token = Testanmeldung.token("inhaber-urinet");
        try (Socket socket = new Socket(java.net.InetAddress.getLoopbackAddress(), RestAssured.port)) {
            socket.setSoTimeout(10_000);
            var aus = socket.getOutputStream();
            aus.write(("POST /api/v1/kontakte HTTP/1.1\r\nHost: " + socket.getInetAddress().getHostName() + "\r\n"
                    + "Authorization: Bearer " + token + "\r\nContent-Type: application/json\r\n"
                    + "Transfer-Encoding: chunked\r\nConnection: close\r\n\r\n"
                    + Long.toHexString(grenze + 65_536) + "\r\n").getBytes(StandardCharsets.US_ASCII));
            byte[] daten = new byte[8192];
            long gesendet = 0;
            while (gesendet <= grenze) {
                int anzahl = (int) Math.min(daten.length, grenze + 1 - gesendet);
                aus.write(daten, 0, anzahl);
                gesendet += anzahl;
            }
            aus.flush();
            BufferedReader leser = new BufferedReader(new InputStreamReader(socket.getInputStream(),
                    StandardCharsets.UTF_8));
            assertThat(leser.readLine()).contains(" 413 ");
        }
    }

    @Test
    void angemeldeteChunkedJsonAnfrageInnerhalbDerGrenzeWirdVerarbeitet() throws Exception {
        String name = "Grenzpruefung " + UUID.randomUUID();
        String json = "{\"typ\":\"ORGANISATION\",\"name\":\"" + name + "\"}";
        String token = Testanmeldung.token("inhaber-urinet");
        try {
            String antwort = chunkedAnfrage("/api/v1/kontakte", "application/json", token,
                    json.getBytes(StandardCharsets.UTF_8));
            assertThat(antwort).contains(" 201 ");
            assertThat(kontaktAnzahl(name)).isEqualTo(1);
        } finally {
            try (Connection c = datenbank.getConnection();
                 PreparedStatement s = c.prepareStatement(
                         "delete from " + new MandantCode("urinet").schema() + ".kontakt where name = ?")) {
                s.setString(1, name);
                s.executeUpdate();
            }
        }
    }

    @Test
    void chunkedUploadVerwendetDieBestehendeAnfragegrenzeUndSchreibtKeinDokument() throws Exception {
        long grenze = ConfigProvider.getConfig().getValue("archiv.upload.max-anfrage", MemorySize.class)
                .asLongValue();
        String dateiname = "beispiel-" + UUID.randomUUID() + ".pdf";
        String token = Testanmeldung.token("inhaber-urinet");

        for (String anmeldung : List.of("", token)) {
            String contentLengthAntwort = multipartContentLengthAnfrage(
                    anmeldung, "/api/v1/dokumente", grenze + 1);
            assert413Problem(contentLengthAntwort, anmeldung);
        }

        for (String pfad : List.of("/api/v1/dokumente", "/api/v1/dokumente/generator",
                "/api/v1/importe/crm", "/api/v1/wissensentwuerfe/import")) {
            assert413Problem(chunkedUploadAnfrage(pfad, token, grenze + 1, dateiname), token);
        }
        assertThat(dokumentAnzahl(dateiname)).isZero();
    }

    @Test
    void uebergrosserChunkedWebseitenUploadWirdBegrenzt() throws Exception {
        long grenze = ConfigProvider.getConfig().getValue("archiv.upload.max-anfrage", MemorySize.class)
                .asLongValue();
        String webseite = "qa-grenze-" + UUID.randomUUID().toString().substring(0, 8);
        String token = schluesselVerwaltung.erstellen("urinet", webseite,
                "erfassung", null, false).token().text();
        try {
            given().auth().oauth2(token).contentType("application/json").body(Map.of("name", "Testperson"))
                    .when().put("/public/v1/erfassung/bearbeiter/wp:1").then().statusCode(204);
            assert413Problem(chunkedUploadAnfrage("/public/v1/erfassung/dokumente",
                    token, grenze + 1, "leer.pdf"), token);
        } finally {
            try (Connection c = datenbank.getConnection();
                 PreparedStatement s = c.prepareStatement("delete from public.api_client where id = ?")) {
                s.setString(1, ApiToken.lesen(token).orElseThrow().id());
                s.executeUpdate();
            }
        }
    }

    @Test
    void kleinerChunkedUploadErreichtDieDateipruefung() throws Exception {
        String token = Testanmeldung.token("inhaber-urinet");
        byte[] koerper = ("--grenztest\r\nContent-Disposition: form-data; name=\"dateien\"; "
                + "filename=\"leer.pdf\"\r\nContent-Type: application/pdf\r\n\r\n"
                + "\r\n--grenztest--\r\n").getBytes(StandardCharsets.US_ASCII);
        String antwort = chunkedAnfrage("/api/v1/dokumente",
                "multipart/form-data; boundary=grenztest", token, koerper);
        assertThat(antwort).contains(" 422 ", "\"fehlercode\":\"DATEI_UNGUELTIG\"");
    }

    private static byte[] multipartDatei(int groesse) throws IOException {
        byte[] anfang = ("--grenztest\r\nContent-Disposition: form-data; name=\"datei\"; "
                + "filename=\"beispiel.pdf\"\r\nContent-Type: application/pdf\r\n\r\n")
                .getBytes(StandardCharsets.US_ASCII);
        byte[] ende = "\r\n--grenztest--\r\n".getBytes(StandardCharsets.US_ASCII);
        ByteArrayOutputStream koerper = new ByteArrayOutputStream(groesse + anfang.length + ende.length);
        koerper.write(anfang);
        koerper.write("x".repeat(groesse).getBytes(StandardCharsets.US_ASCII));
        koerper.write(ende);
        return koerper.toByteArray();
    }

    private static String multipartContentLengthAnfrage(String anmeldung, String pfad, long koerperLaenge)
            throws IOException {
        byte[] anfang = ("--grenztest\r\nContent-Disposition: form-data; name=\"datei\"; "
                + "filename=\"beispiel.pdf\"\r\nContent-Type: application/pdf\r\n\r\n")
                .getBytes(StandardCharsets.US_ASCII);
        byte[] ende = "\r\n--grenztest--\r\n".getBytes(StandardCharsets.US_ASCII);
        byte[] block = "x".repeat(8192).getBytes(StandardCharsets.US_ASCII);
        long dateiLaenge = koerperLaenge - anfang.length - ende.length;
        if (dateiLaenge < 0) {
            throw new IllegalArgumentException("Multipart-Körpergrenze zu klein");
        }
        try (Socket socket = new Socket("127.0.0.1", RestAssured.port)) {
            socket.setSoTimeout(60_000);
            var aus = socket.getOutputStream();
            String kopf = "POST " + pfad + " HTTP/1.1\r\nHost: localhost\r\n"
                    + (anmeldung.isBlank() ? "" : "Authorization: Bearer " + anmeldung + "\r\n")
                    + "Content-Type: multipart/form-data; boundary=grenztest\r\n"
                    + "Content-Length: " + koerperLaenge + "\r\nExpect: 100-continue\r\n"
                    + "Connection: close\r\n\r\n";
            aus.write(kopf.getBytes(StandardCharsets.US_ASCII));
            aus.flush();
            BufferedReader leser = new BufferedReader(new InputStreamReader(socket.getInputStream(),
                    StandardCharsets.UTF_8));
            String status = leser.readLine();
            if (status != null && status.contains(" 100 ")) {
                String zeile;
                while ((zeile = leser.readLine()) != null && !zeile.isEmpty()) {
                    // Kopfzeilen der Zwischenantwort
                }
                aus.write(anfang);
                while (dateiLaenge > 0) {
                    int laenge = (int) Math.min(dateiLaenge, block.length);
                    aus.write(block, 0, laenge);
                    dateiLaenge -= laenge;
                }
                aus.write(ende);
                aus.flush();
                status = leser.readLine();
            }
            return httpAntwort(leser, status);
        }
    }

    private static String chunkedAnfrage(String pfad, String inhaltstyp, String anmeldung, byte[] koerper)
            throws IOException {
        try (Socket socket = new Socket("127.0.0.1", RestAssured.port)) {
            socket.setSoTimeout(30_000);
            var aus = socket.getOutputStream();
            String kopf = "POST " + pfad + " HTTP/1.1\r\nHost: localhost\r\n"
                    + (anmeldung.isBlank() ? "" : "Authorization: Bearer " + anmeldung + "\r\n")
                    + "Content-Type: " + inhaltstyp + "\r\nTransfer-Encoding: chunked\r\n"
                    + "Connection: close\r\n\r\n";
            aus.write(kopf.getBytes(StandardCharsets.US_ASCII));
            for (int offset = 0; offset < koerper.length; offset += 8192) {
                int laenge = Math.min(8192, koerper.length - offset);
                aus.write((Integer.toHexString(laenge) + "\r\n").getBytes(StandardCharsets.US_ASCII));
                aus.write(koerper, offset, laenge);
                aus.write("\r\n".getBytes(StandardCharsets.US_ASCII));
            }
            aus.write("0\r\n\r\n".getBytes(StandardCharsets.US_ASCII));
            aus.flush();
            return httpAntwort(socket);
        }
    }

    private static String chunkedUploadAnfrage(String pfad, String anmeldung, long groesse, String dateiname)
            throws IOException {
        byte[] anfang = ("--grenztest\r\nContent-Disposition: form-data; name=\"dateien\"; filename=\""
                + dateiname + "\"\r\nContent-Type: application/pdf\r\n\r\n").getBytes(StandardCharsets.US_ASCII);
        byte[] ende = "\r\n--grenztest--\r\n".getBytes(StandardCharsets.US_ASCII);
        byte[] block = "x".repeat(8192).getBytes(StandardCharsets.US_ASCII);
        long uebrig = groesse - anfang.length - ende.length;
        if (uebrig < 0) {
            throw new IllegalArgumentException("Multipart-Körpergrenze zu klein");
        }
        try (Socket socket = new Socket("127.0.0.1", RestAssured.port)) {
            socket.setSoTimeout(60_000);
            var aus = socket.getOutputStream();
            String kopf = "POST " + pfad + " HTTP/1.1\r\nHost: localhost\r\n"
                    + "Authorization: Bearer " + anmeldung + "\r\nX-Archiv-Bearbeiter: wp:1\r\n"
                    + "Content-Type: multipart/form-data; boundary=grenztest\r\n"
                    + "Transfer-Encoding: chunked\r\nConnection: close\r\n\r\n";
            aus.write(kopf.getBytes(StandardCharsets.US_ASCII));
            IOException schreibfehler = null;
            try {
                ueberschreiben(aus, anfang);
                while (uebrig > 0) {
                    int laenge = (int) Math.min(uebrig, block.length);
                    aus.write((Integer.toHexString(laenge) + "\r\n").getBytes(StandardCharsets.US_ASCII));
                    aus.write(block, 0, laenge);
                    aus.write("\r\n".getBytes(StandardCharsets.US_ASCII));
                    uebrig -= laenge;
                }
                ueberschreiben(aus, ende);
                aus.write("0\r\n\r\n".getBytes(StandardCharsets.US_ASCII));
                aus.flush();
            } catch (IOException e) {
                schreibfehler = e;
            }
            String antwort = httpAntwort(socket);
            if (schreibfehler != null && !antwort.contains(" 413 ")) {
                throw schreibfehler;
            }
            return antwort;
        }
    }

    private static void ueberschreiben(java.io.OutputStream aus, byte[] inhalt) throws IOException {
        aus.write((Integer.toHexString(inhalt.length) + "\r\n").getBytes(StandardCharsets.US_ASCII));
        aus.write(inhalt);
        aus.write("\r\n".getBytes(StandardCharsets.US_ASCII));
    }

    private static String httpAntwort(Socket socket) throws IOException {
        BufferedReader leser = new BufferedReader(new InputStreamReader(socket.getInputStream(),
                StandardCharsets.UTF_8));
        return httpAntwort(leser, leser.readLine());
    }

    private static String httpAntwort(BufferedReader leser, String status) throws IOException {
        StringBuilder antwort = new StringBuilder(status == null ? "" : status).append('\n');
        String zeile;
        while ((zeile = leser.readLine()) != null && !zeile.isEmpty()) {
            antwort.append(zeile).append('\n');
        }
        while ((zeile = leser.readLine()) != null) {
            antwort.append(zeile).append('\n');
        }
        return antwort.toString();
    }

    private int kontaktAnzahl(String name) throws Exception {
        try (Connection c = datenbank.getConnection();
             PreparedStatement s = c.prepareStatement(
                     "select count(*) from " + new MandantCode("urinet").schema() + ".kontakt where name = ?")) {
            s.setString(1, name);
            try (var ergebnis = s.executeQuery()) {
                ergebnis.next();
                return ergebnis.getInt(1);
            }
        }
    }

    private int dokumentAnzahl(String dateiname) throws Exception {
        try (Connection c = datenbank.getConnection();
             PreparedStatement s = c.prepareStatement(
                     "select count(*) from " + new MandantCode("urinet").schema()
                             + ".dokument where dateiname = ?")) {
            s.setString(1, dateiname);
            try (var ergebnis = s.executeQuery()) {
                ergebnis.next();
                return ergebnis.getInt(1);
            }
        }
    }

    private static void assert413Problem(String antwort, String anmeldung) {
        assertThat(antwort).contains(" 413 ", "application/problem+json",
                "\"fehlercode\":\"DATEI_ZU_GROSS\"");
        assertThat(antwort.toLowerCase(java.util.Locale.ROOT))
                .contains("content-security-policy:", "cache-control: no-store");
        if (!anmeldung.isBlank()) {
            assertThat(antwort).doesNotContain(anmeldung);
        }
    }

    @Test
    void uebergrosseChunkedAnfrageLiefertProblemDetail() throws Exception {
        long grenze = ConfigProvider.getConfig().getValue("archiv.http.max-anfrage", MemorySize.class)
                .asLongValue();
        String token = Testanmeldung.token("inhaber-urinet");
        given().auth().oauth2(token).when().get("/api/v1/kontakte").then().statusCode(200);
        try (LogMitschnitt log = LogMitschnitt.starten(); Socket socket = new Socket("127.0.0.1", RestAssured.port)) {
            socket.setSoTimeout(30_000);
            var aus = socket.getOutputStream();
            String kopf = "POST /api/v1/kontakte?probe=" + MARKER + " HTTP/1.1\r\nHost: localhost\r\n"
                    + "Authorization: Bearer " + token + "\r\n"
                    + "Content-Type: application/json\r\nTransfer-Encoding: chunked\r\nConnection: close\r\n\r\n";
            aus.write(kopf.getBytes(StandardCharsets.US_ASCII));
            aus.write((Long.toHexString(grenze + 1) + "\r\n").getBytes(StandardCharsets.US_ASCII));
            byte[] block = " ".repeat(8192).getBytes(StandardCharsets.US_ASCII);
            for (long uebrig = grenze + 1; uebrig > 0;) {
                int laenge = (int) Math.min(uebrig, block.length);
                aus.write(block, 0, laenge);
                uebrig -= laenge;
            }
            aus.flush();
            BufferedReader leser = new BufferedReader(new InputStreamReader(socket.getInputStream(),
                    StandardCharsets.UTF_8));
            assertThat(leser.readLine()).contains(" 413 ");
            String antwort = leser.lines().collect(java.util.stream.Collectors.joining("\n"));
            String protokoll = log.volltext();
            assertAll(
                    () -> assertThat(antwort.contains(MARKER)).as("Antwort enthält keine Eingabe").isFalse(),
                    () -> assertThat(antwort.contains(token)).as("Antwort enthält kein Token").isFalse(),
                    () -> assertThat(antwort.contains("Exception")).as("Antwort enthält keine Ausnahme").isFalse(),
                    () -> assertThat(antwort.contains("\tat ")).as("Antwort enthält keinen Stacktrace").isFalse(),
                    () -> assertThat(antwort.contains("Caused by:")).as("Antwort enthält keine Ursache").isFalse(),
                    () -> assertThat(protokoll.contains(MARKER)).as("Log enthält keine Eingabe").isFalse(),
                    () -> assertThat(protokoll.contains(token)).as("Log enthält kein Token").isFalse(),
                    () -> assertThat(protokoll.contains("\tat ")).as("Log enthält keinen Stacktrace").isFalse(),
                    () -> assertThat(protokoll.contains("Caused by:")).as("Log enthält keine Ursache").isFalse(),
                    () -> assertThat(antwort.toLowerCase(java.util.Locale.ROOT).contains("application/problem+json"))
                            .as("Antwort ist Problem Detail").isTrue(),
                    () -> assertThat(antwort.contains("\"fehlercode\"")).as("Antwort enthält Fehlercode").isTrue());
        }
    }

    @Test
    void chunkedAnfrageKnappUnterDerGrenzeWirdVollstaendigVerarbeitet() throws Exception {
        int grenze = Math.toIntExact(ConfigProvider.getConfig()
                .getValue("archiv.http.max-anfrage", MemorySize.class).asLongValue());
        String name = "Chunked " + UUID.randomUUID();
        String json = "{\"typ\":\"ORGANISATION\",\"name\":\"" + name + "\"}";
        String body = json + " ".repeat(grenze - json.length() - 1);
        assertThat(body.getBytes(StandardCharsets.UTF_8)).hasSize(grenze - 1);

        String token = Testanmeldung.token("inhaber-urinet");
        UUID kontaktId = null;
        HttpURLConnection verbindung = (HttpURLConnection) URI.create(
                "http://127.0.0.1:" + RestAssured.port + "/api/v1/kontakte").toURL().openConnection();
        try {
            verbindung.setConnectTimeout(10_000);
            verbindung.setReadTimeout(30_000);
            verbindung.setRequestMethod("POST");
            verbindung.setDoOutput(true);
            verbindung.setChunkedStreamingMode(8192);
            verbindung.setRequestProperty("Authorization", "Bearer " + token);
            verbindung.setRequestProperty("Content-Type", "application/json");
            try (var aus = verbindung.getOutputStream()) {
                aus.write(body.getBytes(StandardCharsets.UTF_8));
            }

            assertThat(verbindung.getResponseCode()).isEqualTo(201);
            try (var antwort = verbindung.getInputStream()) {
                var kontakt = new ObjectMapper().readTree(antwort);
                kontaktId = UUID.fromString(kontakt.path("id").asText());
                assertThat(kontakt.path("name").asText()).isEqualTo(name);
            }
        } finally {
            verbindung.disconnect();
            if (kontaktId != null) {
                try (Connection c = datenbank.getConnection();
                     PreparedStatement s = c.prepareStatement(
                             "delete from " + new MandantCode("urinet").schema() + ".kontakt where id = ?")) {
                    s.setObject(1, kontaktId);
                    s.executeUpdate();
                }
            }
        }
    }

    @ParameterizedTest
    @EnumSource(Ausfall.class)
    void lueckenberichtBeiAusfallOhneInhaltUndStacktrace(Ausfall ausfall) {
        List<String> tokens = List.of(Testanmeldung.token("inhaber-urinet"), Testanmeldung.token("inhaber-vhf-gsk"));
        for (String token : tokens) {
            given().auth().oauth2(token).queryParam("geschaeftsjahr", 2025)
                    .when().get("/api/v1/berichte/luecken").then().statusCode(200);
        }
        VollstaendigkeitAbfrage original = ClientProxy.unwrap(vollstaendigkeit);
        AtomicInteger getroffen = new AtomicInteger();
        QuarkusMock.installMockForType(new VollstaendigkeitAbfrage(null, null, null) {
            @Override
            public Antwort vollstaendigkeit(WerkzeugKontext kontext, Integer geschaeftsjahr) {
                getroffen.incrementAndGet();
                throw fehler(ausfall);
            }
        }, VollstaendigkeitAbfrage.class);
        try (LogMitschnitt log = LogMitschnitt.starten()) {
            for (String token : tokens) {
                var antwort = given().auth().oauth2(token).queryParam("geschaeftsjahr", 2025)
                        .when().get("/api/v1/berichte/luecken");
                assertThat(ProblemDetails.pruefen(antwort, 500)).isEqualTo("INTERNER_FEHLER");
                assertThat(antwort.asString()).doesNotContain(MARKER, token, "Exception", "\tat ", "Caused by:");
            }
            assertThat(getroffen).hasValue(2);
            assertThat(log.volltext()).doesNotContain(MARKER, "\tat ", "Caused by:");
            for (String token : tokens) assertThat(log.volltext()).doesNotContain(token);
        } finally {
            QuarkusMock.installMockForType(original, VollstaendigkeitAbfrage.class);
        }
    }

    @ParameterizedTest
    @EnumSource(Ausfall.class)
    void konfigurationsdateiBeiAusfallOhneInhaltUndStacktrace(Ausfall ausfall) {
        record Probe(String token, String datei) { }
        List<Probe> proben = new ArrayList<>();
        for (String mandant : List.of("urinet", "vhf-gsk")) {
            String token = Testanmeldung.token("inhaber-" + mandant);
            var export = given().auth().oauth2(token).when().get("/api/v1/konfiguration");
            assertThat(export.statusCode()).isEqualTo(200);
            String datei = export.asString();
            given().auth().oauth2(token).when().get("/api/v1/konfiguration/ki-texte").then().statusCode(200);
            for (String aktion : List.of("pruefen", "vergleichen")) {
                var analyse = given().auth().oauth2(token).contentType("application/json").body(datei)
                        .when().post("/api/v1/konfiguration/" + aktion);
                assertThat(analyse.statusCode()).isEqualTo(200);
                assertThat(analyse.jsonPath().getBoolean("gueltig")).isTrue();
            }
            proben.add(new Probe(token, datei));
        }
        KonfigurationsdateiVerwaltung original = ClientProxy.unwrap(konfigurationsdatei);
        AtomicInteger getroffen = new AtomicInteger();
        QuarkusMock.installMockForType(new KonfigurationsdateiVerwaltung(
                null, null, null, null, null, null, null, null, null, null, null, null, Set::of) {
            private IllegalStateException ausfall() {
                getroffen.incrementAndGet();
                return fehler(ausfall);
            }

            @Override
            public Export exportieren() { throw ausfall(); }

            @Override
            public Analyse pruefen(String text) { throw ausfall(); }

            @Override
            public Analyse vergleichen(String text) { throw ausfall(); }

            @Override
            public Konfiguration.KiTexte kiTexte() { throw ausfall(); }
        }, KonfigurationsdateiVerwaltung.class);
        try (LogMitschnitt log = LogMitschnitt.starten()) {
            for (Probe probe : proben) {
                List<io.restassured.response.Response> antworten = new ArrayList<>();
                antworten.add(given().auth().oauth2(probe.token()).when().get("/api/v1/konfiguration"));
                antworten.add(given().auth().oauth2(probe.token()).when().get("/api/v1/konfiguration/ki-texte"));
                for (String aktion : List.of("pruefen", "vergleichen")) {
                    antworten.add(given().auth().oauth2(probe.token()).contentType("application/json")
                            .body(probe.datei()).when().post("/api/v1/konfiguration/" + aktion));
                }
                for (var antwort : antworten) {
                    assertThat(ProblemDetails.pruefen(antwort, 500)).isEqualTo("INTERNER_FEHLER");
                    assertThat(antwort.asString())
                            .doesNotContain(MARKER, probe.token(), "Exception", "\tat ", "Caused by:");
                }
            }
            assertThat(getroffen).hasValue(8);
            assertThat(log.volltext()).doesNotContain(MARKER, "\tat ", "Caused by:");
            for (Probe probe : proben) assertThat(log.volltext()).doesNotContain(probe.token());
        } finally {
            QuarkusMock.installMockForType(original, KonfigurationsdateiVerwaltung.class);
        }
    }

    @ParameterizedTest
    @EnumSource(Ausfall.class)
    void apiTokenVerwaltungBeiAusfallOhneInhaltUndStacktrace(Ausfall ausfall) throws Exception {
        record Probe(String anmeldung, String id, String token) { }
        List<Probe> proben = new ArrayList<>();
        String body = "{\"name\":\"" + MARKER + "\",\"scope\":\"generator\",\"umfangBestaetigt\":true}";
        String ablauf = "{\"gueltigBis\":\"" + LocalDate.now(ZoneId.of("Europe/Zurich")).plusDays(1) + "\"}";
        try {
            for (String mandant : List.of("urinet", "vhf-gsk")) {
                String anmeldung = Testanmeldung.passkeyToken("inhaber-" + mandant);
                given().auth().oauth2(anmeldung).when().get("/api/v1/api-tokens").then().statusCode(200);
                var erstellt = given().auth().oauth2(anmeldung).contentType("application/json").body(body)
                        .when().post("/api/v1/api-tokens");
                assertThat(erstellt.statusCode()).isEqualTo(201);
                proben.add(new Probe(anmeldung, erstellt.jsonPath().getString("id"),
                        erstellt.jsonPath().getString("token")));
                String pfad = "/api/v1/api-tokens/" + proben.get(proben.size() - 1).id() + "/gueltig-bis";
                given().auth().oauth2(anmeldung).contentType("application/json").body(ablauf)
                        .when().put(pfad).then().statusCode(204);
                given().auth().oauth2(anmeldung).when().delete(pfad).then().statusCode(204);
            }
            ApiTokenVerwaltung original = ClientProxy.unwrap(apiTokens);
            AtomicInteger getroffen = new AtomicInteger();
            QuarkusMock.installMockForType(new ApiTokenVerwaltung(null, null, null, null, null,
                    SchluesselEreignisProtokollTesthelfer.mitProtokoll(
                            new InMemoryZugriffProtokoll(eintrag -> { })), (client, benutzer, zeit) -> { }) {
                @Override
                public List<ApiClient> liste(MandantCode mandant) {
                    getroffen.incrementAndGet();
                    throw fehler(ausfall);
                }

                @Override
                public Erstellt erstellen(String mandant, String name, String scope, Optional<LocalDate> gueltigBis) {
                    getroffen.incrementAndGet();
                    throw fehler(ausfall);
                }

                @Override
                public Erstellt erstellen(String mandant, String name, String scope, Optional<LocalDate> gueltigBis,
                                          Optional<String> erfasstVon) {
                    getroffen.incrementAndGet();
                    throw fehler(ausfall);
                }

                @Override
                public Erstellt erstellen(String mandant, String name, String scope, Optional<LocalDate> gueltigBis,
                                          Optional<String> erfasstVon, Optional<String> halter) {
                    getroffen.incrementAndGet();
                    throw fehler(ausfall);
                }

                @Override
                public void gueltigBisSetzen(MandantCode mandant, String id, LocalDate datum) {
                    getroffen.incrementAndGet();
                    throw fehler(ausfall);
                }

                @Override
                public void gueltigBisSetzen(MandantCode mandant, String id, LocalDate datum,
                                             Optional<String> erfasstVon) {
                    getroffen.incrementAndGet();
                    throw fehler(ausfall);
                }

                @Override
                public void gueltigBisEntfernen(MandantCode mandant, String id) {
                    getroffen.incrementAndGet();
                    throw fehler(ausfall);
                }

                @Override
                public void gueltigBisEntfernen(MandantCode mandant, String id, Optional<String> erfasstVon) {
                    getroffen.incrementAndGet();
                    throw fehler(ausfall);
                }
            }, ApiTokenVerwaltung.class);
            try (LogMitschnitt log = LogMitschnitt.starten()) {
                for (Probe probe : proben) {
                    var liste = given().auth().oauth2(probe.anmeldung()).when().get("/api/v1/api-tokens");
                    var anlegen = given().auth().oauth2(probe.anmeldung()).contentType("application/json").body(body)
                            .when().post("/api/v1/api-tokens");
                    String pfad = "/api/v1/api-tokens/" + probe.id() + "/gueltig-bis";
                    var setzen = given().auth().oauth2(probe.anmeldung()).contentType("application/json").body(ablauf)
                            .when().put(pfad);
                    var entfernen = given().auth().oauth2(probe.anmeldung()).when().delete(pfad);
                    for (var antwort : List.of(liste, anlegen, setzen, entfernen)) {
                        assertThat(ProblemDetails.pruefen(antwort, 500)).isEqualTo("INTERNER_FEHLER");
                        assertThat(antwort.asString())
                                .doesNotContain(MARKER, probe.anmeldung(), probe.token(), "Exception", "\tat ", "Caused by:");
                    }
                }
                assertThat(getroffen).hasValue(8);
                assertThat(log.volltext()).doesNotContain(MARKER, "\tat ", "Caused by:");
                for (Probe probe : proben) {
                    assertThat(log.volltext()).doesNotContain(probe.anmeldung(), probe.token());
                }
            } finally {
                QuarkusMock.installMockForType(original, ApiTokenVerwaltung.class);
            }
        } finally {
            try (Connection c = datenbank.getConnection();
                 PreparedStatement s = c.prepareStatement("delete from public.api_client where id = ?")) {
                for (Probe probe : proben) {
                    s.setString(1, probe.id());
                    s.executeUpdate();
                }
            }
        }
    }

    @ParameterizedTest
    @EnumSource(Ausfall.class)
    void chatVerlaufBeiAusfallOhneInhaltUndStacktrace(Ausfall ausfall) throws Exception {
        record Probe(String mandant, String anmeldung, UUID id) { }
        List<Probe> proben = new ArrayList<>();
        try {
            for (String mandant : List.of("urinet", "vhf-gsk")) {
                String benutzer = "inhaber-" + mandant;
                Probe probe = new Probe(mandant, Testanmeldung.token(benutzer), UUID.randomUUID());
                String schema = new MandantCode(mandant).schema();
                try (Connection c = datenbank.getConnection();
                     PreparedStatement s = c.prepareStatement("insert into " + schema
                             + ".chat_gespraech (id, benutzer, titel, erstellt, geaendert) values (?, ?, ?, now(), now())")) {
                    s.setObject(1, probe.id());
                    s.setString(2, Testanmeldung.sub(benutzer));
                    s.setString(3, "Synthetisches Testgespräch");
                    s.executeUpdate();
                }
                proben.add(probe);
                try (Connection c = datenbank.getConnection();
                     PreparedStatement s = c.prepareStatement("insert into " + schema
                             + ".chat_nachricht (gespraech_id, rolle, inhalt, zeit) values (?, 'BENUTZER', ?, now())")) {
                    s.setObject(1, probe.id());
                    s.setString(2, MARKER);
                    s.executeUpdate();
                }
                var liste = given().auth().oauth2(probe.anmeldung()).when().get("/api/v1/chat/gespraeche");
                assertThat(liste.statusCode()).isEqualTo(200);
                assertThat(liste.asString()).contains(probe.id().toString());
                var detail = given().auth().oauth2(probe.anmeldung())
                        .when().get("/api/v1/chat/gespraeche/" + probe.id());
                assertThat(detail.statusCode()).isEqualTo(200);
                assertThat(detail.asString()).contains(MARKER);
            }
            ChatVerlauf original = ClientProxy.unwrap(chatVerlauf);
            AtomicInteger getroffen = new AtomicInteger();
            QuarkusMock.installMockForType(new ChatVerlauf(null, null, null) {
                @Override
                public List<GespraechKopf> gespraeche(Benutzer benutzer) {
                    getroffen.incrementAndGet();
                    throw fehler(ausfall);
                }

                @Override
                public ChatVerlauf.SichtbarerVerlauf gespraech(Benutzer benutzer, UUID id) {
                    getroffen.incrementAndGet();
                    throw fehler(ausfall);
                }
            }, ChatVerlauf.class);
            try (LogMitschnitt log = LogMitschnitt.starten()) {
                for (Probe probe : proben) {
                    var liste = given().auth().oauth2(probe.anmeldung()).when().get("/api/v1/chat/gespraeche");
                    var detail = given().auth().oauth2(probe.anmeldung())
                            .when().get("/api/v1/chat/gespraeche/" + probe.id());
                    for (var antwort : List.of(liste, detail)) {
                        assertThat(ProblemDetails.pruefen(antwort, 500)).isEqualTo("INTERNER_FEHLER");
                        assertThat(antwort.asString())
                                .doesNotContain(MARKER, probe.anmeldung(), "Exception", "\tat ", "Caused by:");
                    }
                }
                assertThat(getroffen).hasValue(4);
                assertThat(log.volltext()).doesNotContain(MARKER, "\tat ", "Caused by:");
                for (Probe probe : proben) assertThat(log.volltext()).doesNotContain(probe.anmeldung());
            } finally {
                QuarkusMock.installMockForType(original, ChatVerlauf.class);
            }
        } finally {
            for (Probe probe : proben) {
                try (Connection c = datenbank.getConnection();
                     PreparedStatement s = c.prepareStatement("delete from "
                             + new MandantCode(probe.mandant()).schema() + ".chat_gespraech where id = ?")) {
                    s.setObject(1, probe.id());
                    s.executeUpdate();
                }
            }
        }
    }

    @ParameterizedTest
    @EnumSource(Ausfall.class)
    void sucheBeiAusfallOhneInhaltUndStacktrace(Ausfall ausfall) {
        List<String> tokens = List.of(Testanmeldung.token("inhaber-urinet"), Testanmeldung.token("inhaber-vhf-gsk"));
        for (String token : tokens) {
            given().auth().oauth2(token).queryParam("modus", "volltext").queryParam("q", MARKER)
                    .when().get("/api/v1/dokumente").then().statusCode(200);
        }
        SuchePort original = ClientProxy.unwrap(suche);
        AtomicInteger getroffen = new AtomicInteger();
        QuarkusMock.installMockForType(new PanacheDokumentSuche(Duration.ofSeconds(1), new ObjectMapper()) {
            @Override
            public Suchergebnis suchen(Suchanfrage anfrage, Sichtregel sichtregel, boolean mitDateiname) {
                getroffen.incrementAndGet();
                throw fehler(ausfall);
            }
        }, SuchePort.class);
        try (LogMitschnitt log = LogMitschnitt.starten()) {
            for (String token : tokens) {
                var antwort = given().auth().oauth2(token).queryParam("modus", "volltext").queryParam("q", MARKER)
                        .when().get("/api/v1/dokumente");
                assertThat(ProblemDetails.pruefen(antwort, 500)).isEqualTo("INTERNER_FEHLER");
                assertThat(antwort.asString()).doesNotContain(MARKER, token, "Exception", "\tat ", "Caused by:");
            }
            assertThat(getroffen).hasValue(2);
            assertThat(log.volltext()).doesNotContain(MARKER, "\tat ", "Caused by:");
            for (String token : tokens) assertThat(log.volltext()).doesNotContain(token);
        } finally {
            QuarkusMock.installMockForType(original, SuchePort.class);
        }
    }

    @Test
    void datenbankfehlerNachS3UploadRolltDokumentAuftragUndDateiZurueck() throws Exception {
        String dateiname = "fehlerinjektion-" + UUID.randomUUID() + ".pdf";
        byte[] inhalt = Testdateien.erzeugen("pdf");
        byte[] probe = ("\n% " + MARKER + UUID.randomUUID()).getBytes(StandardCharsets.UTF_8);
        byte[] datei = new byte[inhalt.length + probe.length];
        System.arraycopy(inhalt, 0, datei, 0, inhalt.length);
        System.arraycopy(probe, 0, datei, inhalt.length, probe.length);
        String sha256 = Pruefsumme.von(datei);
        String mandant = "urinet";
        String schema = new MandantCode(mandant).schema();
        String funktion = "upload_fehler_" + UUID.randomUUID().toString().replace("-", "");
        String trigger = funktion + "_trigger";
        uploadProben.add(new UploadProbe(mandant, dateiname));
        List<String> s3Vorher = TestAblage.versionen(mandant, "eingang/");

        try (Connection c = datenbank.getConnection(); Statement ddl = c.createStatement()) {
            ddl.execute("create function " + schema + "." + funktion
                    + "() returns trigger language plpgsql as $$ begin "
                    + "if new.sha256 = '" + sha256 + "' and new.s3_version is not null then "
                    + "raise exception 'synthetic upload database interruption'; end if; "
                    + "return new; end $$");
            ddl.execute("create trigger " + trigger + " before update of s3_version on " + schema
                    + ".dokument_datei for each row execute function " + schema + "." + funktion + "()");
        }
        try {
            var antwort = given().auth().oauth2(Testanmeldung.token("inhaber-urinet"))
                    .contentType("multipart/form-data")
                    .multiPart(new MultiPartSpecBuilder(datei).controlName("dateien").fileName(dateiname)
                            .mimeType("application/octet-stream").build())
                    .when().post("/api/v1/dokumente");

            assertThat(ProblemDetails.pruefen(antwort, 500)).isEqualTo("INTERNER_FEHLER");
            assertThat(dokumentAnzahl(dateiname)).isZero();
            try (Connection c = datenbank.getConnection();
                 PreparedStatement s = c.prepareStatement("select count(*) from " + schema
                         + ".dokument_datei where sha256 = ?")) {
                s.setString(1, sha256);
                try (var zeilen = s.executeQuery()) {
                    assertThat(zeilen.next()).isTrue();
                    assertThat(zeilen.getLong(1)).isZero();
                }
            }
            assertThat(TestAblage.versionen(mandant, "eingang/"))
                    .containsExactlyInAnyOrderElementsOf(s3Vorher);
        } finally {
            try (Connection c = datenbank.getConnection(); Statement ddl = c.createStatement()) {
                ddl.execute("drop trigger if exists " + trigger + " on " + schema + ".dokument_datei");
                ddl.execute("drop function if exists " + schema + "." + funktion + "()");
            }
        }
    }

    @Test
    void speicherausfallBeimUploadOhneDokumentinhalt() throws Exception {
        List<String> tokens = List.of(Testanmeldung.token("inhaber-urinet"), Testanmeldung.token("inhaber-vhf-gsk"));
        ByteArrayOutputStream datei = new ByteArrayOutputStream();
        datei.write(Testdateien.erzeugen("pdf"));
        datei.write(("\n% " + MARKER).getBytes(StandardCharsets.UTF_8));
        try (LogMitschnitt log = LogMitschnitt.starten()) {
            S3Stoerung.ab(0, S3Stoerung.Art.NETZ);
            for (String token : tokens) {
                var antwort = given().auth().oauth2(token).contentType("multipart/form-data")
                        .multiPart(new MultiPartSpecBuilder(datei.toByteArray()).controlName("dateien")
                                .fileName("probe.pdf").mimeType("application/octet-stream").build())
                        .when().post("/api/v1/dokumente");
                assertThat(ProblemDetails.pruefen(antwort, 503, "ergebnisse"))
                        .isEqualTo("SPEICHER_NICHT_ERREICHBAR");
                assertThat(antwort.asString()).doesNotContain(MARKER, token, "Exception", "\tat ", "Caused by:");
            }

            assertThat(log.volltext()).doesNotContain(MARKER, "\tat ", "Caused by:");
            for (String token : tokens) assertThat(log.volltext()).doesNotContain(token);
        } finally {
            S3Stoerung.aus();
        }
    }

    @Test
    void nichtErreichbarerS3EndpunktBeimUploadOhneDetails() throws Exception {
        List<String> tokens = List.of(Testanmeldung.token("inhaber-urinet"), Testanmeldung.token("inhaber-vhf-gsk"));
        ByteArrayOutputStream datei = new ByteArrayOutputStream();
        datei.write(Testdateien.erzeugen("pdf"));
        datei.write(("\n% " + MARKER).getBytes(StandardCharsets.UTF_8));
        ByteArrayOutputStream funktionierendeDatei = new ByteArrayOutputStream();
        datei.writeTo(funktionierendeDatei);
        funktionierendeDatei.write("\n% vor dem Ausfall".getBytes(StandardCharsets.UTF_8));
        for (int i = 0; i < tokens.size(); i++) {
            String dateiname = "fehlerinjektion-" + UUID.randomUUID() + ".pdf";
            uploadProben.add(new UploadProbe(List.of("urinet", "vhf-gsk").get(i), dateiname));
            given().auth().oauth2(tokens.get(i)).contentType("multipart/form-data")
                    .multiPart(new MultiPartSpecBuilder(funktionierendeDatei.toByteArray()).controlName("dateien")
                            .fileName(dateiname).mimeType("application/octet-stream").build())
                    .when().post("/api/v1/dokumente").then().statusCode(202);
        }
        var original = ClientProxy.unwrap(s3Ablage);
        try (S3Client client = S3Client.builder()
                .endpointOverride(URI.create("http://127.0.0.1:1"))
                .region(Region.US_EAST_1)
                .credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create("probe", "probe")))
                .forcePathStyle(true)
                .overrideConfiguration(c -> c.addExecutionInterceptor(new BypassVerbot())
                        .apiCallTimeout(Duration.ofSeconds(5)))
                .build();
             var presigner = S3Ablage.presigner(client, true);
             LogMitschnitt log = LogMitschnitt.starten()) {
            QuarkusMock.installMockForType(new S3Ablage(client, presigner, ablageEinstellungen,
                    java.time.Clock.systemUTC()), S3Ablage.class);
            for (String token : tokens) {
                var antwort = given().auth().oauth2(token).contentType("multipart/form-data")
                        .multiPart(new MultiPartSpecBuilder(datei.toByteArray()).controlName("dateien")
                                .fileName("probe.pdf").mimeType("application/octet-stream").build())
                        .when().post("/api/v1/dokumente");
                assertThat(ProblemDetails.pruefen(antwort, 503, "ergebnisse")).isEqualTo("SPEICHER_NICHT_ERREICHBAR");
                String antwortText = antwort.asString();
                assertThat(antwortText.contains(MARKER) || antwortText.contains(token)
                        || antwortText.contains("Exception") || antwortText.contains("\tat ")
                        || antwortText.contains("Caused by:"))
                        .as("Antwort enthält Eingabe, Token oder Stacktrace").isFalse();
            }
            String protokoll = log.volltext();
            assertThat(protokoll.contains(MARKER) || tokens.stream().anyMatch(protokoll::contains)
                    || protokoll.contains("\tat ") || protokoll.contains("Caused by:"))
                    .as("Log enthält Eingabe, Token oder Stacktrace").isFalse();
        } finally {
            QuarkusMock.installMockForType(original, S3Ablage.class);
        }
    }

    @Test
    void nichtErreichbarerKeycloakBeiBenutzerlisteOhneDetails() {
        List<String> tokens = List.of(Testanmeldung.token("inhaber-urinet"), Testanmeldung.token("inhaber-vhf-gsk"));
        for (String token : tokens) {
            given().auth().oauth2(token).queryParam("q", MARKER)
                    .when().get("/api/v1/benutzer").then().statusCode(200);
        }
        var original = ClientProxy.unwrap(identitaetsDienst);
        AtomicInteger alarme = new AtomicInteger();
        var adapter = new KeycloakAdminAdapter(new ObjectMapper(), Optional.of("http://127.0.0.1:1"),
                "urinet-archiv", "probe", Optional.of("synthetisches-secret"), "archiv-pwa", Optional.empty(),
                Duration.ofSeconds(1), Duration.ofSeconds(2), status -> alarme.incrementAndGet());
        var ersatz = new IdentitaetsDienstStub() {
            @Override
            public List<IdentitaetsDienst.Benutzer> benutzerSuchen(String mandant, String suche, int seite, int groesse) {
                return adapter.benutzerSuchen(mandant, suche, seite, groesse);
            }
        };
        try (LogMitschnitt log = LogMitschnitt.starten()) {
            QuarkusMock.installMockForType(ersatz, IdentitaetsDienst.class);
            for (String token : tokens) {
                var antwort = given().auth().oauth2(token).queryParam("q", MARKER)
                        .when().get("/api/v1/benutzer");
                assertThat(ProblemDetails.pruefen(antwort, 503)).isEqualTo("IDENTITAETSDIENST_NICHT_ERREICHBAR");
                String text = antwort.asString();
                assertThat(text.contains(MARKER) || text.contains(token) || text.contains("synthetisches-secret")
                        || text.contains("Exception") || text.contains("\tat ") || text.contains("Caused by:"))
                        .as("Antwort enthält Eingabe, Zugang oder Stacktrace").isFalse();
            }
            String protokoll = log.volltext();
            assertThat(protokoll.contains(MARKER) || tokens.stream().anyMatch(protokoll::contains)
                    || protokoll.contains("synthetisches-secret") || protokoll.contains("\tat ")
                    || protokoll.contains("Caused by:")).as("Log enthält Eingabe, Zugang oder Stacktrace").isFalse();
            assertThat(alarme).hasValue(0);
        } finally {
            QuarkusMock.installMockForType(original, IdentitaetsDienst.class);
        }
    }

    @ParameterizedTest
    @EnumSource(Ausfall.class)
    void webseitenLesepfadeBeiAusfallOhneInhaltUndStacktrace(Ausfall ausfall) throws Exception {
        List<String> tokens = new ArrayList<>();
        List<String> pfade = List.of("/public/v1/dokumente", "/public/v1/filter",
                "/public/v1/suche?q=" + MARKER);
        try {
            for (String mandant : List.of("urinet", "vhf-gsk")) {
                tokens.add(schluesselVerwaltung.erstellen(mandant, "qa-fehlerantwort",
                        "lesen", "oeffentlich", false).token().text());
            }
            for (String token : tokens) {
                for (String pfad : pfade) {
                    given().auth().oauth2(token).when().get(pfad).then().statusCode(200);
                }
            }
            WebseiteLesen original = ClientProxy.unwrap(webseiteLesen);
            WebseiteSuche originalSuche = ClientProxy.unwrap(webseiteSuche);
            AtomicInteger getroffen = new AtomicInteger();
            QuarkusMock.installMockForType(new WebseiteLesen(null) {
                @Override
                public Set<String> oeffentlicheKlassifikationsCodes() {
                    return Set.of();
                }

                @Override
                public WebseiteSeite liste(Lesezugriff zugriff, ListenFilter filter, WebseiteSortierung sortierung,
                                           int seite, int proSeite) {
                    getroffen.incrementAndGet();
                    throw fehler(ausfall);
                }

                @Override
                public List<WebseiteReihe> reihen(Lesezugriff zugriff) {
                    getroffen.incrementAndGet();
                    throw fehler(ausfall);
                }
            }, WebseiteLesen.class);
            try {
                QuarkusMock.installMockForType(new WebseiteSuche(null, null, null, null) {
                    @Override
                    public Ergebnis suchen(Lesezugriff zugriff, String begriff, ListenFilter filter) {
                        getroffen.incrementAndGet();
                        throw fehler(ausfall);
                    }
                }, WebseiteSuche.class);
                try (LogMitschnitt log = LogMitschnitt.starten()) {
                    for (String token : tokens) {
                        for (String pfad : pfade) {
                            var antwort = given().auth().oauth2(token).when().get(pfad);
                            assertThat(ProblemDetails.pruefen(antwort, 500)).isEqualTo("INTERNER_FEHLER");
                            assertThat(antwort.asString()).doesNotContain(MARKER, token, "Exception", "\tat ", "Caused by:");
                        }
                    }
                    assertThat(getroffen).hasValue(6);
                    assertThat(log.volltext()).doesNotContain(MARKER, "\tat ", "Caused by:");
                    for (String token : tokens) assertThat(log.volltext()).doesNotContain(token);
                }
            } finally {
                QuarkusMock.installMockForType(original, WebseiteLesen.class);
                QuarkusMock.installMockForType(originalSuche, WebseiteSuche.class);
            }
        } finally {
            try (Connection c = datenbank.getConnection();
                 PreparedStatement s = c.prepareStatement("delete from public.api_client where id = ?")) {
                for (String token : tokens) {
                    s.setString(1, ApiToken.lesen(token).orElseThrow().id());
                    s.executeUpdate();
                }
            }

        }
    }

    @ParameterizedTest
    @EnumSource(Ausfall.class)
    void klassifikationenBeiAusfallOhneInhaltUndStacktrace(Ausfall ausfall) {
        List<String> tokens = List.of(Testanmeldung.token("inhaber-urinet"), Testanmeldung.token("inhaber-vhf-gsk"));
        List<String> arten = new ArrayList<>();
        for (String token : tokens) {
            var liste = given().auth().oauth2(token).when().get("/api/v1/dokumentarten");
            liste.then().statusCode(200);
            String art = liste.jsonPath().getString("[0].code");
            assertThat(art).isNotBlank();
            arten.add(art);
            given().auth().oauth2(token).when().get("/api/v1/klassifikationen").then().statusCode(200);
            given().auth().oauth2(token).when().get("/api/v1/dokumentarten/" + art + "/klassifikationen")
                    .then().statusCode(200);
        }
        KlassifikationVerwaltung original = ClientProxy.unwrap(klassifikationen);
        AtomicInteger getroffen = new AtomicInteger();
        QuarkusMock.installMockForType(new KlassifikationVerwaltung(null, null, null) {
            @Override
            public List<Klassifikation> alle() {
                getroffen.incrementAndGet();
                throw fehler(ausfall);
            }

            @Override
            public List<ArtKlassifikation> artKlassifikationen(String art) {
                getroffen.incrementAndGet();
                throw fehler(ausfall);
            }
        }, KlassifikationVerwaltung.class);
        try (LogMitschnitt log = LogMitschnitt.starten()) {
            for (int i = 0; i < tokens.size(); i++) {
                String token = tokens.get(i);
                for (String pfad : List.of("/api/v1/klassifikationen",
                        "/api/v1/dokumentarten/" + arten.get(i) + "/klassifikationen")) {
                    var antwort = given().auth().oauth2(token).when().get(pfad);
                    assertThat(ProblemDetails.pruefen(antwort, 500)).isEqualTo("INTERNER_FEHLER");
                    assertThat(antwort.asString()).doesNotContain(MARKER, token, "Exception", "\tat ", "Caused by:");
                }
            }
            assertThat(getroffen).hasValue(4);
            assertThat(log.volltext()).doesNotContain(MARKER, "\tat ", "Caused by:");
            for (String token : tokens) assertThat(log.volltext()).doesNotContain(token);
        } finally {
            QuarkusMock.installMockForType(original, KlassifikationVerwaltung.class);
        }
    }

    @ParameterizedTest
    @EnumSource(Ausfall.class)
    void konfigurationsversionenBeiAusfallOhneInhaltUndStacktrace(Ausfall ausfall) {
        List<String> tokens = List.of(Testanmeldung.token("inhaber-urinet"), Testanmeldung.token("inhaber-vhf-gsk"));
        List<Integer> versionen = new ArrayList<>();
        for (String token : tokens) {
            var liste = given().auth().oauth2(token).when().get("/api/v1/konfiguration/versionen");
            liste.then().statusCode(200);
            int version = liste.jsonPath().getInt("[0].version");
            assertThat(version).isPositive();
            given().auth().oauth2(token).when().get("/api/v1/konfiguration/versionen/" + version)
                    .then().statusCode(200);
            versionen.add(version);
        }
        KonfigurationVerwaltung original = ClientProxy.unwrap(konfiguration);
        AtomicInteger getroffen = new AtomicInteger();
        QuarkusMock.installMockForType(new KonfigurationVerwaltung(null, null, null, null, null, null,
                null, null, null, null, null) {
            @Override
            public List<KonfigurationsVersion> versionen() {
                getroffen.incrementAndGet();
                throw fehler(ausfall);
            }

            @Override
            public KonfigurationsVersion version(int nummer) {
                getroffen.incrementAndGet();
                throw fehler(ausfall);
            }
        }, KonfigurationVerwaltung.class);
        try (LogMitschnitt log = LogMitschnitt.starten()) {
            for (int i = 0; i < tokens.size(); i++) {
                String token = tokens.get(i);
                for (String pfad : List.of("/api/v1/konfiguration/versionen",
                        "/api/v1/konfiguration/versionen/" + versionen.get(i))) {
                    var antwort = given().auth().oauth2(token).when().get(pfad);
                    assertThat(ProblemDetails.pruefen(antwort, 500)).isEqualTo("INTERNER_FEHLER");
                    assertThat(antwort.asString()).doesNotContain(MARKER, token, "Exception", "\tat ", "Caused by:");
                }
            }
            assertThat(getroffen).hasValue(4);
            assertThat(log.volltext()).doesNotContain(MARKER, "\tat ", "Caused by:");
            for (String token : tokens) assertThat(log.volltext()).doesNotContain(token);
        } finally {
            QuarkusMock.installMockForType(original, KonfigurationVerwaltung.class);
        }
    }

    @ParameterizedTest
    @EnumSource(Ausfall.class)
    void dokumentartenBeiAusfallOhneInhaltUndStacktrace(Ausfall ausfall) {
        List<String> tokens = List.of(Testanmeldung.token("inhaber-urinet"), Testanmeldung.token("inhaber-vhf-gsk"));
        for (String token : tokens) {
            given().auth().oauth2(token).when().get("/api/v1/dokumentarten").then().statusCode(200);
        }
        DokumentartVerwaltung original = ClientProxy.unwrap(dokumentarten);
        AtomicInteger getroffen = new AtomicInteger();
        QuarkusMock.installMockForType(new DokumentartVerwaltung(null, null, null, null, null, null) {
            @Override
            public List<Dokumentart> alle() {
                getroffen.incrementAndGet();
                throw fehler(ausfall);
            }
        }, DokumentartVerwaltung.class);
        try (LogMitschnitt log = LogMitschnitt.starten()) {
            for (String token : tokens) {
                var antwort = given().auth().oauth2(token).when().get("/api/v1/dokumentarten");
                assertThat(ProblemDetails.pruefen(antwort, 500)).isEqualTo("INTERNER_FEHLER");
                assertThat(antwort.asString()).doesNotContain(MARKER, token, "Exception", "\tat ", "Caused by:");
            }
            assertThat(getroffen).hasValue(2);
            assertThat(log.volltext()).doesNotContain(MARKER, "\tat ", "Caused by:");
            for (String token : tokens) assertThat(log.volltext()).doesNotContain(token);
        } finally {
            QuarkusMock.installMockForType(original, DokumentartVerwaltung.class);
        }
    }

    @ParameterizedTest
    @EnumSource(Ausfall.class)
    void kontakteBeiAusfallOhneInhaltUndStacktrace(Ausfall ausfall) {
        List<String> tokens = List.of(Testanmeldung.token("inhaber-urinet"), Testanmeldung.token("inhaber-vhf-gsk"));
        List<String> pfade = List.of("/api/v1/kontakte", "/api/v1/kontakte/liste");
        for (String token : tokens) {
            for (String pfad : pfade) {
                given().auth().oauth2(token).queryParam("q", MARKER).when().get(pfad).then().statusCode(200);
            }
        }
        KontaktVerwaltung original = ClientProxy.unwrap(kontaktVerwaltung);
        AtomicInteger getroffen = new AtomicInteger();
        QuarkusMock.installMockForType(new KontaktVerwaltung(null, null, null, null, null) {
            @Override
            public List<Kontakt> suchen(String text) {
                getroffen.incrementAndGet();
                throw fehler(ausfall);
            }

            @Override
            public KontaktSeite liste(String text, KontaktSuche.Status status, String quelle, Boolean nichtImExport,
                                     int seite, int groesse) {
                getroffen.incrementAndGet();
                throw fehler(ausfall);
            }
        }, KontaktVerwaltung.class);
        try (LogMitschnitt log = LogMitschnitt.starten()) {
            for (String token : tokens) {
                for (String pfad : pfade) {
                    var antwort = given().auth().oauth2(token).queryParam("q", MARKER).when().get(pfad);
                    assertThat(ProblemDetails.pruefen(antwort, 500)).isEqualTo("INTERNER_FEHLER");
                    assertThat(antwort.asString()).doesNotContain(MARKER, token, "Exception", "\tat ", "Caused by:");
                }
            }
            assertThat(getroffen).hasValue(4);
            assertThat(log.volltext()).doesNotContain(MARKER, "\tat ", "Caused by:");
            for (String token : tokens) assertThat(log.volltext()).doesNotContain(token);
        } finally {
            QuarkusMock.installMockForType(original, KontaktVerwaltung.class);
        }
    }

    @ParameterizedTest
    @EnumSource(Ausfall.class)
    void eingangskorbBeiAusfallOhneInhaltUndStacktrace(Ausfall ausfall) {
        List<String> tokens = List.of(Testanmeldung.token("inhaber-urinet"), Testanmeldung.token("inhaber-vhf-gsk"));
        for (String token : tokens) {
            given().auth().oauth2(token).when().get("/api/v1/eingangskorb").then().statusCode(200);
        }
        DokumentLesen original = ClientProxy.unwrap(dokumentLesen);
        AtomicInteger getroffen = new AtomicInteger();
        QuarkusMock.installMockForType(new DokumentLesen(null, null, null, null, null, null, null, null, null) {
            @Override
            public Seite<Dokument> eingangskorb(Benutzer benutzer, int seite, int groesse) {
                getroffen.incrementAndGet();
                throw fehler(ausfall);
            }
        }, DokumentLesen.class);
        try (LogMitschnitt log = LogMitschnitt.starten()) {
            for (String token : tokens) {
                var antwort = given().auth().oauth2(token).when().get("/api/v1/eingangskorb");
                assertThat(ProblemDetails.pruefen(antwort, 500)).isEqualTo("INTERNER_FEHLER");
                assertThat(antwort.asString()).doesNotContain(MARKER, token, "Exception", "\tat ", "Caused by:");
            }
            assertThat(getroffen).hasValue(2);
            assertThat(log.volltext()).doesNotContain(MARKER, "\tat ", "Caused by:");
            for (String token : tokens) assertThat(log.volltext()).doesNotContain(token);
        } finally {
            QuarkusMock.installMockForType(original, DokumentLesen.class);
        }
    }

    @ParameterizedTest
    @EnumSource(Ausfall.class)
    void kontaktBearbeitungBeiAusfallOhneInhaltUndStacktrace(Ausfall ausfall) throws Exception {
        record Probe(String mandant, String token, UUID id, String etag) { }
        List<Probe> proben = new ArrayList<>();
        String neuerKontakt = "{\"typ\":\"PERSON\",\"name\":\"" + MARKER + "\"}";
        try {
            for (String mandant : List.of("urinet", "vhf-gsk")) {
                String token = Testanmeldung.token("inhaber-" + mandant);
                var erstellt = given().auth().oauth2(token).contentType("application/json").body(neuerKontakt)
                        .when().post("/api/v1/kontakte");
                assertThat(erstellt.statusCode()).isEqualTo(201);
                UUID id = UUID.fromString(erstellt.jsonPath().getString("id"));
                proben.add(new Probe(mandant, token, id, erstellt.header("ETag")));
                String pfad = "/api/v1/kontakte/" + id;
                given().auth().oauth2(token).when().get(pfad).then().statusCode(200);
                given().auth().oauth2(token).when().get(pfad + "/verweise").then().statusCode(200);
                var geaendert = given().auth().oauth2(token).header("If-Match", erstellt.header("ETag"))
                        .contentType("application/json").body("{\"vorname\":\"Probe\"}")
                        .when().patch(pfad);
                assertThat(geaendert.statusCode()).isEqualTo(200);
                proben.set(proben.size() - 1, new Probe(mandant, token, id, geaendert.header("ETag")));
            }
            KontaktVerwaltung original = ClientProxy.unwrap(kontaktVerwaltung);
            AtomicInteger getroffen = new AtomicInteger();
            QuarkusMock.installMockForType(new KontaktVerwaltung(null, null, null, null, null) {
                @Override
                public Detail detail(UUID id) {
                    getroffen.incrementAndGet();
                    throw fehler(ausfall);
                }

                @Override
                public KontaktVerweise.Zahlen verweise(UUID id) {
                    getroffen.incrementAndGet();
                    throw fehler(ausfall);
                }

                @Override
                public Kontakt anlegen(KontaktAngaben angaben) {
                    getroffen.incrementAndGet();
                    throw fehler(ausfall);
                }

                @Override
                public Kontakt aendern(UUID id, int version, KontaktAngaben angaben) {
                    getroffen.incrementAndGet();
                    throw fehler(ausfall);
                }
            }, KontaktVerwaltung.class);
            try (LogMitschnitt log = LogMitschnitt.starten()) {
                for (Probe probe : proben) {
                    String pfad = "/api/v1/kontakte/" + probe.id();
                    var detail = given().auth().oauth2(probe.token()).when().get(pfad);
                    var verweise = given().auth().oauth2(probe.token()).when().get(pfad + "/verweise");
                    var anlegen = given().auth().oauth2(probe.token()).contentType("application/json")
                            .body(neuerKontakt).when().post("/api/v1/kontakte");
                    var aendern = given().auth().oauth2(probe.token()).header("If-Match", probe.etag())
                            .contentType("application/json").body("{\"vorname\":\"" + MARKER + "\"}")
                            .when().patch(pfad);
                    for (var antwort : List.of(detail, verweise, anlegen, aendern)) {
                        assertThat(ProblemDetails.pruefen(antwort, 500)).isEqualTo("INTERNER_FEHLER");
                        assertThat(antwort.asString())
                                .doesNotContain(MARKER, probe.token(), "Exception", "\tat ", "Caused by:");
                    }
                }
                assertThat(getroffen).hasValue(8);
                assertThat(log.volltext()).doesNotContain(MARKER, "\tat ", "Caused by:");
                for (Probe probe : proben) assertThat(log.volltext()).doesNotContain(probe.token());
            } finally {
                QuarkusMock.installMockForType(original, KontaktVerwaltung.class);
            }
        } finally {
            for (Probe probe : proben) {
                try (Connection c = datenbank.getConnection();
                     PreparedStatement s = c.prepareStatement("delete from "
                             + new MandantCode(probe.mandant()).schema() + ".kontakt where id = ?")) {
                    s.setObject(1, probe.id());
                    s.executeUpdate();
                }
            }
        }
    }

    @ParameterizedTest
    @EnumSource(Ausfall.class)
    void dokumentBeiAusfallOhneInhaltUndStacktrace(Ausfall ausfall) throws Exception {
        record Probe(String mandant, String token, UUID id, String etag) { }
        List<Probe> proben = new ArrayList<>();
        try {
            for (String mandant : List.of("urinet", "vhf-gsk")) {
                String token = Testanmeldung.token("inhaber-" + mandant);
                UUID id = Testdokumente.anlegen(datenbank, new Testdokumente.Angaben(
                        mandant, null, "NORMAL", false, "probe", null, "EINGANGSKORB"));
                proben.add(new Probe(mandant, token, id, null));
                String pfad = "/api/v1/dokumente/" + id;
                var gelesen = given().auth().oauth2(token).when().get(pfad);
                assertThat(gelesen.statusCode()).isEqualTo(200);
                var geaendert = given().auth().oauth2(token).header("If-Match", gelesen.header("ETag"))
                        .contentType("application/json").body("{\"titel\":\"Probe\"}").when().patch(pfad);
                assertThat(geaendert.statusCode()).isEqualTo(200);
                proben.set(proben.size() - 1, new Probe(mandant, token, id, geaendert.header("ETag")));
            }
            DokumentLesen originalesLesen = ClientProxy.unwrap(dokumentLesen);
            DokumentAendern originalesAendern = ClientProxy.unwrap(dokumentAendern);
            AtomicInteger gelesen = new AtomicInteger();
            AtomicInteger geaendert = new AtomicInteger();
            QuarkusMock.installMockForType(new DokumentLesen(null, null, null, null, null, null, null, null, null) {
                @Override
                public Ansicht ansicht(Benutzer benutzer, UUID id) {
                    gelesen.incrementAndGet();
                    throw fehler(ausfall);
                }
            }, DokumentLesen.class);
            try {
                QuarkusMock.installMockForType(new DokumentAendern(null, null, null, null, null, null, null,
                        null, null, null, null, null, null, null, null) {
                    @Override
                    public int aendern(Benutzer benutzer, UUID id, int version, Supplier<Aenderung> angaben) {
                        geaendert.incrementAndGet();
                        throw fehler(ausfall);
                    }
                }, DokumentAendern.class);
                try (LogMitschnitt log = LogMitschnitt.starten()) {
                    for (Probe probe : proben) {
                        String pfad = "/api/v1/dokumente/" + probe.id();
                        var detail = given().auth().oauth2(probe.token()).when().get(pfad);
                        var patch = given().auth().oauth2(probe.token()).header("If-Match", probe.etag())
                                .contentType("application/json").body("{\"titel\":\"" + MARKER + "\"}")
                                .when().patch(pfad);
                        for (var antwort : List.of(detail, patch)) {
                            assertThat(ProblemDetails.pruefen(antwort, 500)).isEqualTo("INTERNER_FEHLER");
                            assertThat(antwort.asString())
                                    .doesNotContain(MARKER, probe.token(), "Exception", "\tat ", "Caused by:");
                        }
                    }
                    assertThat(gelesen).hasValue(2);
                    assertThat(geaendert).hasValue(2);
                    assertThat(log.volltext()).doesNotContain(MARKER, "\tat ", "Caused by:");
                    for (Probe probe : proben) assertThat(log.volltext()).doesNotContain(probe.token());
                } finally {
                    QuarkusMock.installMockForType(originalesAendern, DokumentAendern.class);
                }
            } finally {
                QuarkusMock.installMockForType(originalesLesen, DokumentLesen.class);
            }
        } finally {
            for (Probe probe : proben) Testdokumente.loeschen(datenbank, probe.mandant(), List.of(probe.id()));
        }
    }

    private static IllegalStateException fehler(Ausfall ausfall) {
        Exception ursache = switch (ausfall) {
            case DATENBANK -> new SQLTransientConnectionException(MARKER);
            case ZEITUEBERSCHREITUNG -> new SocketTimeoutException(MARKER);
        };
        return new IllegalStateException(MARKER, ursache);
    }
}
