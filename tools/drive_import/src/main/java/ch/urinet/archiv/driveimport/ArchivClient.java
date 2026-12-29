package ch.urinet.archiv.driveimport;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.DeserializationFeature;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.Writer;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.channels.SeekableByteChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Sendet eine Datei an {@code POST /api/v1/dokumente} (Req 12.1, 12.8): eine Datei je Anfrage, Multipart mit den
 * Teilen {@code hinweis} und {@code dateien}, immer mit {@code Content-Length} (design.md «Umsetzung 2.4»). Das
 * Archiv behandelt sie wie jeden Upload: neues Dokument im Eingangskorb, Dublette oder Ablehnung mit Grund.
 * 429 wird nach {@code Retry-After} wiederholt, 5xx und Netzfehler höchstens fünfmal. 401 und 403 brechen den Lauf ab.
 * Das Token steht nur im Header {@code Authorization}, nie in einer Meldung; Weiterleitungen folgt der Client nicht.
 */
final class ArchivClient {

    static final class ArchivFehler extends RuntimeException {
        private final int httpStatus;

        ArchivFehler(String meldung) {
            this(meldung, 0);
        }

        ArchivFehler(String meldung, int httpStatus) {
            super(meldung);
            this.httpStatus = httpStatus;
        }

        int httpStatus() {
            return httpStatus;
        }
    }

    static final class LaufBereitsAbgeschlossen extends RuntimeException {
    }

    static final String PFAD = "/api/v1/dokumente";
    private static final String QUELLEN_PFAD = "/api/v1/quellen";
    private static final String PRUEFSUMMEN_PFAD = "/api/v1/dokumente/pruefsummen";
    static final int MAX_VERSUCHE = 5;
    static final Duration MAX_WARTEN = Duration.ofSeconds(60);
    static final Duration STANDARD_MAX_WARTEN = Duration.ofHours(1);
    static final Duration NETZ_PAUSE = Duration.ofSeconds(5);
    private static final Duration KONTINGENT_MELDEABSTAND = Duration.ofMinutes(5);
    static final String NICHT_LESBAR = "Datei nicht lesbar, bitte Leserechte prüfen (bei Google Drive für Desktop "
            + "die Datei offline verfügbar machen)";

    enum Status { UEBERTRAGEN, SCHON_VORHANDEN, ABGELEHNT, ABBRUCH, WIEDERHOLEN }

    /** {@code fehlercode}: Fehlercode des Archivs oder des Clients (z. B. {@code HTTP_503}); sonst {@code null}. */
    record Ergebnis(Status status, String grund, String fehlercode, Duration retryAfter) {
        Ergebnis(Status status, String grund, String fehlercode) {
            this(status, grund, fehlercode, null);
        }

        Ergebnis(Status status, String grund) {
            this(status, grund, null, null);
        }
    }

    record QuelllaufZaehler(int gefunden, int neu, int dublettePruefsumme, int uebersprungen, int fehler) {
    }

    private static final ObjectMapper JSON = new ObjectMapper().enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
    private static final SecureRandom ZUFALL = new SecureRandom();

    private final URI ziel;
    private final String token;
    private final HttpClient http;
    private final DriveImport.Warten warten;
    private final PrintWriter fortschritt;
    private final Duration maxWartezeit;
    private final Clock uhr;

    ArchivClient(URI archiv, String token, DriveImport.Warten warten) {
        this(archiv, token, warten, new PrintWriter(Writer.nullWriter()), STANDARD_MAX_WARTEN,
                Clock.systemUTC());
    }

    ArchivClient(URI archiv, String token, DriveImport.Warten warten, PrintWriter fortschritt, Duration maxWartezeit) {
        this(archiv, token, warten, fortschritt, maxWartezeit, Clock.systemUTC());
    }

    ArchivClient(URI archiv, String token, DriveImport.Warten warten, PrintWriter fortschritt, Duration maxWartezeit,
                 Clock uhr) {
        if (maxWartezeit == null || maxWartezeit.isNegative() || maxWartezeit.isZero()) {
            throw new IllegalArgumentException("--max-wartezeit muss grösser als 0 sein");
        }
        this.ziel = archiv.resolve(PFAD);
        this.token = Objects.requireNonNull(token);
        this.warten = Objects.requireNonNull(warten);
        this.fortschritt = Objects.requireNonNull(fortschritt);
        this.maxWartezeit = maxWartezeit;
        this.uhr = Objects.requireNonNull(uhr);
        this.http = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(Duration.ofSeconds(30))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
    }

    Duration maxWartezeit() {
        return maxWartezeit;
    }

    boolean gleichesToken(ArchivClient anderer) {
        return token.equals(anderer.token);
    }

    Ergebnis senden(Path datei, String dateiname, String hinweis) throws InterruptedException {
        return senden(datei, dateiname, hinweis, null, Map.of(), null, null, null);
    }

    Ergebnis senden(Path datei, String dateiname, String hinweis, String art,
                    Map<String, List<String>> klassifikationen) throws InterruptedException {
        return senden(datei, dateiname, hinweis, art, klassifikationen, null, null, null);
    }

    Ergebnis senden(Path datei, String dateiname, String hinweis, String art,
                    Map<String, List<String>> klassifikationen, String quelllauf) throws InterruptedException {
        return senden(datei, dateiname, hinweis, art, klassifikationen, quelllauf, null, null);
    }

    Ergebnis sendenMitQuelle(Path datei, String dateiname, String hinweis, String quelle) throws InterruptedException {
        return senden(datei, dateiname, hinweis, null, Map.of(), null, quelle, null);
    }

    Ergebnis sendenMitQuelleOhneKontingentwarten(Path datei, String dateiname, String hinweis, String quelle)
            throws InterruptedException {
        return senden(datei, dateiname, hinweis, null, Map.of(), null, quelle, null, false);
    }

    /** Sendet Original und Vorschlagsdatei (Formularteil {@code vorschlag}) in einer Anfrage (Spec 09, 17.1). */
    Ergebnis sendenMitVorschlag(Path datei, String dateiname, String hinweis, String quelllauf, byte[] vorschlag)
            throws InterruptedException {
        return senden(datei, dateiname, hinweis, null, Map.of(), quelllauf, null, vorschlag);
    }

    private Ergebnis senden(Path datei, String dateiname, String hinweis, String art,
                            Map<String, List<String>> klassifikationen, String quelllauf, String quelle,
                            byte[] vorschlag)
            throws InterruptedException {
        return senden(datei, dateiname, hinweis, art, klassifikationen, quelllauf, quelle, vorschlag, true);
    }

    private Ergebnis senden(Path datei, String dateiname, String hinweis, String art,
                            Map<String, List<String>> klassifikationen, String quelllauf, String quelle,
                            byte[] vorschlag, boolean kontingentWarten)
            throws InterruptedException {
        if (dateiname.codePoints().anyMatch(c -> Character.getType(c) == Character.CONTROL)) {
            return lokalerFehler(quelle, "Dateiname enthält Steuerzeichen, bitte umbenennen", "DATEINAME_UNGUELTIG");
        }
        if (!lesbar(datei)) {
            return lokalerFehler(quelle, NICHT_LESBAR, "DATEI_NICHT_LESBAR");
        }
        String grund = null;
        String code = null;
        int versucheOhneKontingent = 0;
        while (true) {
            HttpResponse<String> antwort;
            try {
                antwort = http.send(anfrage(datei, dateiname, hinweis, art, klassifikationen, quelllauf, quelle, vorschlag),
                        HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            } catch (FileNotFoundException e) {
                return lokalerFehler(quelle, NICHT_LESBAR, "DATEI_NICHT_LESBAR");
            } catch (IOException e) {
                grund = "Archiv nicht erreichbar (" + e.getClass().getSimpleName() + "), bitte später erneut starten";
                code = "NETZFEHLER";
                if (++versucheOhneKontingent >= MAX_VERSUCHE) {
                    return new Ergebnis(Status.WIEDERHOLEN, grund, code);
                }
                warten.warten(NETZ_PAUSE);
                continue;
            }
            int status = antwort.statusCode();
            if (status == 429) {
                Duration retry = retryAfter(antwort, uhr);
                if (!kontingentWarten) {
                    return new Ergebnis(Status.ABBRUCH, "Upload-Kontingent erreicht; Datei bleibt liegen.",
                            "HTTP_429", retry);
                }
                if (retry == null) {
                    return new Ergebnis(Status.ABBRUCH,
                            "Upload-Kontingent erreicht, aber keine Wartezeit angegeben oder gültigen Retry-After erhalten",
                            "HTTP_429");
                }
                if (retry.compareTo(maxWartezeit) > 0) {
                    return new Ergebnis(Status.ABBRUCH, "Upload-Kontingent erreicht; Retry-After ("
                            + retry.toSeconds() + " Sekunden) überschreitet die eingestellte Obergrenze "
                            + maxWartezeit + ". Quelldateien bleiben erhalten.", "HTTP_429", retry);
                }
                kontingentWarten(retry);
                continue;
            }
            if (status >= 500) {
                grund = beschreiben(antwort) + ", bitte später erneut starten";
                code = "HTTP_" + status;
                if (++versucheOhneKontingent >= MAX_VERSUCHE) {
                    return new Ergebnis(Status.WIEDERHOLEN, grund, code);
                }
                warten.warten(wartezeit(antwort));
                continue;
            }
            if (vorschlag != null && status >= 400 && status < 500 && status != 422) {
                Ergebnis abgelehnt = abgelehntesEinzelergebnis(antwort);
                if (status != 401 && status != 403 && abgelehnt != null) {
                    return abgelehnt;
                }
                return new Ergebnis(Status.ABBRUCH, beschreiben(antwort), "HTTP_" + status);
            }
            Ergebnis ergebnis = auswerten(antwort);
            if (vorschlag != null && ergebnis.status() == Status.UEBERTRAGEN
                    && !vorschlagAngenommen(antwort)) {
                return new Ergebnis(Status.UEBERTRAGEN, "Annahme des Vorschlags nicht bestätigt",
                        "VORSCHLAG_NICHT_BESTAETIGT");
            }
            if (ergebnis.status() != Status.WIEDERHOLEN) {
                return ergebnis;
            }
            grund = ergebnis.grund();
            code = ergebnis.fehlercode();
            if (++versucheOhneKontingent >= MAX_VERSUCHE) {
                return new Ergebnis(Status.WIEDERHOLEN, grund, code);
            }
            warten.warten(NETZ_PAUSE);
        }
    }

    private void kontingentWarten(Duration dauer) throws InterruptedException {
        fortschritt.println("Upload-Kontingent erreicht; warte " + dauer.toSeconds()
                + " Sekunden. Mit Ctrl+C abbrechen; Quelldateien bleiben erhalten.");
        Duration verbleibend = dauer;
        while (!verbleibend.isZero()) {
            Duration abschnitt = verbleibend.compareTo(KONTINGENT_MELDEABSTAND) > 0
                    ? KONTINGENT_MELDEABSTAND : verbleibend;
            warten.warten(abschnitt);
            verbleibend = verbleibend.minus(abschnitt);
            if (!verbleibend.isZero()) {
                fortschritt.println("Upload-Kontingent: Wartezeit läuft (noch " + verbleibend.toSeconds()
                        + " Sekunden).");
            }
        }
        fortschritt.println("Upload-Kontingent: Wartezeit abgelaufen; Import wird fortgesetzt.");
    }

    String quelllaufStarten(String quelle, boolean trockenlauf) {
        JsonNode antwort = postJson(QUELLEN_PFAD + "/" + quelle + "/laeufe",
                Map.of("art", trockenlauf ? "TROCKEN" : "ECHT"), 201);
        String id = antwort == null ? null : antwort.path("id").asText(null);
        if (id == null || id.isBlank()) {
            throw new ArchivFehler("Das Archiv hat keinen Quelllauf zurückgegeben.");
        }
        return id;
    }

    Set<String> pruefsummenAbfragen(List<String> sha256) {
        if (sha256.isEmpty() || sha256.size() > 1000) {
            throw new ArchivFehler("Die Prüfsummen-Abfrage muss 1 bis 1'000 Prüfsummen enthalten.");
        }
        JsonNode antwort = postJson(PRUEFSUMMEN_PFAD, Map.of("sha256", sha256), 200);
        JsonNode vorhanden = antwort == null ? null : antwort.path("vorhanden");
        if (vorhanden == null || !vorhanden.isArray()) {
            throw new ArchivFehler("Das Archiv hat keine gültige Prüfsummen-Antwort zurückgegeben.");
        }
        java.util.HashSet<String> ergebnis = new java.util.HashSet<>();
        vorhanden.forEach(wert -> ergebnis.add(wert.asText()));
        return Set.copyOf(ergebnis);
    }

    void zugangPruefen() {
        byte[] zufall = new byte[32];
        ZUFALL.nextBytes(zufall);
        try {
            String pruefsumme = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(zufall));
            pruefsummenAbfragen(List.of(pruefsumme));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 wird von der Laufzeit nicht unterstützt", e);
        }
    }

    QuelllaufZaehler quelllaufAbschliessen(String laufId, Bericht bericht, boolean trockenlauf,
                                            boolean abgebrochen) {
        return quelllaufAbschliessen(laufId, bericht, trockenlauf, abgebrochen, false);
    }

    QuelllaufZaehler quelllaufAbschliessenMitWiederholung(String laufId, Bericht bericht, boolean trockenlauf,
                                                          boolean abgebrochen) {
        return quelllaufAbschliessen(laufId, bericht, trockenlauf, abgebrochen, true);
    }

    private QuelllaufZaehler quelllaufAbschliessen(String laufId, Bericht bericht, boolean trockenlauf,
                                                    boolean abgebrochen, boolean wiederholen) {
        Map<String, Object> inhalt;
        if (trockenlauf) {
            inhalt = Map.of("zaehler", Map.of(
                    "gefunden", bericht.gefunden(),
                    "neu", bericht.anzahlUebertragen(),
                    "dublettePruefsumme", bericht.anzahlSchonVorhanden(),
                    "dubletteFachlich", 0,
                    "uebersprungen", bericht.uebersprungen(),
                    "fehler", bericht.abgelehnt()));
        } else {
            inhalt = Map.of("uebersprungen", bericht.uebersprungenFuerQuelllauf(),
                    "meldungen", List.of(), "abgebrochen", abgebrochen);
        }
        JsonNode antwort = postJson(QUELLEN_PFAD + "/laeufe/" + laufId + "/abschliessen", inhalt, 200,
                wiederholen);
        JsonNode zaehler = antwort == null ? null : antwort.path("zaehler");
        if (zaehler == null || !zaehler.isObject()) {
            throw new ArchivFehler("Das Archiv hat keine Laufzähler zurückgegeben.");
        }
        return new QuelllaufZaehler(zaehler.path("gefunden").asInt(), zaehler.path("neu").asInt(),
                zaehler.path("dublettePruefsumme").asInt(), zaehler.path("uebersprungen").asInt(),
                zaehler.path("fehler").asInt());
    }

    static String sha256(Path datei) {
        try (var eingabe = Files.newInputStream(datei)) {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] puffer = new byte[8192];
            int gelesen;
            while ((gelesen = eingabe.read(puffer)) != -1) {
                digest.update(puffer, 0, gelesen);
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (IOException e) {
            throw new ArchivFehler("Datei nicht lesbar, bitte Leserechte prüfen.");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 wird von der Laufzeit nicht unterstützt", e);
        }
    }

    /**
     * Öffnet die Datei einmal zur Probe, bevor sie gesendet wird: Fehlt das Leserecht, meldet {@code ofFile} das
     * sonst erst beim Senden als {@link IOException}, und der Lauf hielte es für einen Netzfehler (Review PR #64, S3).
     */
    private static boolean lesbar(Path datei) {
        try (SeekableByteChannel kanal = Files.newByteChannel(datei, StandardOpenOption.READ)) {
            return kanal.isOpen();
        } catch (IOException | SecurityException e) {
            return false;
        }
    }

    private HttpRequest anfrage(Path datei, String dateiname, String hinweis, String art,
                                Map<String, List<String>> klassifikationen, String quelllauf, String quelle,
                                byte[] vorschlag)
            throws FileNotFoundException {
        String grenze = "----drive-import-" + HexFormat.of().formatHex(zufall());
        String kopf = "--" + grenze + "\r\n"
                + "Content-Disposition: form-data; name=\"hinweis\"\r\n"
                + "Content-Type: text/plain; charset=UTF-8\r\n\r\n"
                + hinweis + "\r\n";
        if (quelllauf != null) {
            kopf += "--" + grenze + "\r\n"
                    + "Content-Disposition: form-data; name=\"quelllauf\"\r\n"
                    + "Content-Type: text/plain; charset=UTF-8\r\n\r\n"
                    + quelllauf + "\r\n";
        }
        if (quelle != null) {
            kopf += "--" + grenze + "\r\n"
                    + "Content-Disposition: form-data; name=\"quelle\"\r\n"
                    + "Content-Type: text/plain; charset=UTF-8\r\n\r\n"
                    + quelle + "\r\n";
        }
        if (art != null) {
            kopf += "--" + grenze + "\r\n"
                    + "Content-Disposition: form-data; name=\"art\"\r\n"
                    + "Content-Type: text/plain; charset=UTF-8\r\n\r\n"
                    + art + "\r\n"
                    + "--" + grenze + "\r\n"
                    + "Content-Disposition: form-data; name=\"klassifikationen\"\r\n"
                    + "Content-Type: application/json; charset=UTF-8\r\n\r\n"
                    + json(klassifikationen) + "\r\n";
        }
        if (vorschlag != null) {
            kopf += "--" + grenze + "\r\n"
                    + "Content-Disposition: form-data; name=\"vorschlag\"\r\n"
                    + "Content-Type: application/json\r\n\r\n"
                    + new String(vorschlag, StandardCharsets.UTF_8) + "\r\n";
        }
        kopf += "--" + grenze + "\r\n"
                + "Content-Disposition: form-data; name=\"dateien\"; filename=\"" + dateiname.replace("\"", "%22")
                + "\"\r\n"
                + "Content-Type: application/octet-stream\r\n\r\n";
        String fuss = "\r\n--" + grenze + "--\r\n";
        HttpRequest.BodyPublisher inhalt = HttpRequest.BodyPublishers.concat(
                HttpRequest.BodyPublishers.ofByteArray(kopf.getBytes(StandardCharsets.UTF_8)),
                HttpRequest.BodyPublishers.ofFile(datei),
                HttpRequest.BodyPublishers.ofByteArray(fuss.getBytes(StandardCharsets.UTF_8)));
        return HttpRequest.newBuilder(ziel)
                .timeout(Duration.ofMinutes(10))
                .header("Authorization", "Bearer " + token)
                .header("Accept", "application/json, application/problem+json")
                .header("Content-Type", "multipart/form-data; boundary=" + grenze)
                .POST(inhalt)
                .build();
    }

    private JsonNode postJson(String pfad, Object koerper, int erwarteterStatus) {
        return postJson(pfad, koerper, erwarteterStatus, false);
    }

    private JsonNode postJson(String pfad, Object koerper, int erwarteterStatus, boolean wiederholen) {
        String inhalt;
        try {
            inhalt = JSON.writeValueAsString(koerper);
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new IllegalStateException("Anfrage konnte nicht serialisiert werden", e);
        }
        HttpRequest anfrage = HttpRequest.newBuilder(ziel.resolve(pfad))
                .timeout(Duration.ofSeconds(30))
                .header("Authorization", "Bearer " + token)
                .header("Accept", "application/json, application/problem+json")
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(inhalt, StandardCharsets.UTF_8))
                .build();
        for (int versuch = 1; ; versuch++) {
            try {
                HttpResponse<String> antwort = http.send(anfrage,
                        HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
                if (antwort.statusCode() == erwarteterStatus) {
                    return json(antwort.body());
                }
                if (wiederholen && versuch > 1 && antwort.statusCode() == 409
                        && "STATUS_KONFLIKT".equals(code(json(antwort.body()), ""))) {
                    throw new LaufBereitsAbgeschlossen();
                }
                if (!wiederholen || versuch == MAX_VERSUCHE
                        || antwort.statusCode() != 429 && antwort.statusCode() < 500) {
                    throw new ArchivFehler(beschreiben(antwort), antwort.statusCode());
                }
                Duration pause = wartezeit(antwort);
                warten.warten(pause.compareTo(NETZ_PAUSE) > 0 ? NETZ_PAUSE : pause);
            } catch (IOException e) {
                if (!wiederholen || versuch == MAX_VERSUCHE) {
                    throw new ArchivFehler("Das Archiv ist für den Quelllauf nicht erreichbar.");
                }
                try {
                    warten.warten(NETZ_PAUSE);
                } catch (InterruptedException unterbrechung) {
                    Thread.currentThread().interrupt();
                    throw new ArchivFehler("Der Quelllauf wurde unterbrochen.");
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new ArchivFehler("Der Quelllauf wurde unterbrochen.");
            }
        }
    }

    private static String json(Map<String, List<String>> klassifikationen) {
        try {
            return JSON.writeValueAsString(klassifikationen);
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new IllegalStateException("Klassifikationen konnten nicht serialisiert werden", e);
        }
    }

    private static byte[] zufall() {
        byte[] bytes = new byte[12];
        ZUFALL.nextBytes(bytes);
        return bytes;
    }

    private static Ergebnis auswerten(HttpResponse<String> antwort) {
        int status = antwort.statusCode();
        JsonNode inhalt = json(antwort.body());
        String fehlercode = code(inhalt, "");
        if (status == 401 || status == 403) {
            String statusText = fehlercode.isBlank() ? Integer.toString(status) : status + " " + fehlercode;
            if (status == 401) {
                return new Ergebnis(Status.ABBRUCH, "Archiv lehnt das Token ab (" + statusText
                        + "); bitte ein gültiges Token mit Scope «import» ablegen", "HTTP_401");
            }
            return new Ergebnis(Status.ABBRUCH, "Token darf nicht erfassen (" + statusText
                    + "); bitte ein Token mit Scope «import» verwenden", "HTTP_403");
        }
        if (status == 413 && fehlercode.isBlank()) {
            return new Ergebnis(Status.ABGELEHNT,
                    "Die Stelle vor dem Archiv hat den Upload wegen der Dateigrösse abgelehnt (HTTP 413).",
                    "HTTP_413");
        }
        if (status >= 400 && status < 500 && !fehlercode.isBlank()) {
            return new Ergebnis(Status.ABGELEHNT, beschreiben(antwort), fehlercode);
        }
        JsonNode ergebnis = null;
        if (status == 202 && inhalt != null && inhalt.isArray() && inhalt.size() == 1) {
            ergebnis = inhalt.get(0);
        } else if (status >= 200 && status < 300 && inhalt != null
                && inhalt.path("ergebnisse").isArray() && inhalt.path("ergebnisse").size() == 1) {
            ergebnis = inhalt.path("ergebnisse").get(0);
        }
        if (ergebnis != null) {
            switch (ergebnis.path("status").asText()) {
                case "NEU":
                    return new Ergebnis(Status.UEBERTRAGEN, null);
                case "DUBLETTE":
                    return new Ergebnis(Status.SCHON_VORHANDEN, "schon vorhanden");
                case "ABGELEHNT":
                    JsonNode fehler = ergebnis.path("fehler");
                    return new Ergebnis(Status.ABGELEHNT, fehler.path("detail").asText("vom Archiv abgelehnt") + " ("
                            + fehler.path("status").asInt(status) + " " + fehler.path("fehlercode").asText("") + ")",
                            fehler.path("fehlercode").asText("ABGELEHNT"));
                default:
                    break;
            }
        }
        return new Ergebnis(Status.WIEDERHOLEN,
                "Archiv antwortet ohne gültiges Ergebnis (" + status + "), bitte später erneut starten",
                "ANTWORT_UNGUELTIG");
    }

    private static Ergebnis abgelehntesEinzelergebnis(HttpResponse<String> antwort) {
        JsonNode inhalt = json(antwort.body());
        JsonNode ergebnisse = inhalt == null ? null : inhalt.path("ergebnisse");
        if (ergebnisse == null || !ergebnisse.isArray() || ergebnisse.size() != 1
                || !"ABGELEHNT".equals(ergebnisse.get(0).path("status").asText())) {
            return null;
        }
        JsonNode fehler = ergebnisse.get(0).path("fehler");
        return new Ergebnis(Status.ABGELEHNT, beschreiben(antwort),
                fehler.path("fehlercode").asText("ABGELEHNT"));
    }

    private static boolean vorschlagAngenommen(HttpResponse<String> antwort) {
        JsonNode inhalt = json(antwort.body());
        JsonNode eintraege = inhalt != null && inhalt.isArray() ? inhalt
                : inhalt == null ? null : inhalt.path("ergebnisse");
        return eintraege != null && eintraege.isArray() && eintraege.size() == 1
                && "ANGENOMMEN".equals(eintraege.get(0).path("vorschlag").asText());
    }

    private static String beschreiben(HttpResponse<String> antwort) {
        JsonNode inhalt = json(antwort.body());
        String code = code(inhalt, "");
        String detail = inhalt == null ? "" : inhalt.path("detail").asText("");
        StringBuilder text = new StringBuilder(detail.isEmpty() ? "Archiv antwortet mit Fehler" : detail);
        text.append(" (").append(antwort.statusCode());
        if (!code.isEmpty()) {
            text.append(' ').append(code);
        }
        return text.append(')').toString();
    }

    private static String code(JsonNode inhalt, String sonst) {
        JsonNode code = inhalt == null ? null : inhalt.path("fehlercode");
        return code != null && code.isTextual() ? code.asText() : sonst;
    }

    private static Duration wartezeit(HttpResponse<String> antwort) {
        long sekunden = antwort.headers().firstValue("Retry-After").map(wert -> {
            try {
                return Long.parseLong(wert.strip());
            } catch (NumberFormatException e) {
                return -1L;
            }
        }).orElse(-1L);
        if (sekunden < 0) {
            sekunden = antwort.statusCode() == 429 ? 1 : 30;
        }
        Duration dauer = Duration.ofSeconds(sekunden);
        return dauer.compareTo(MAX_WARTEN) > 0 ? MAX_WARTEN : dauer;
    }

    private static Duration retryAfter(HttpResponse<String> antwort, Clock uhr) {
        return antwort.headers().firstValue("Retry-After").map(wert -> {
            try {
                long sekunden = Long.parseLong(wert.strip());
                return sekunden < 0 ? null : Duration.ofSeconds(Math.max(1, sekunden));
            } catch (NumberFormatException e) {
                try {
                    var zeitpunkt = java.time.ZonedDateTime.parse(wert.strip(),
                            java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME).toInstant();
                    Duration dauer = Duration.between(uhr.instant(), zeitpunkt);
                    if (dauer.isNegative() || dauer.isZero()) {
                        return Duration.ofSeconds(1);
                    }
                    return dauer;
                } catch (java.time.format.DateTimeParseException ungueltig) {
                    return null;
                }
            }
        }).orElse(null);
    }

    private static JsonNode json(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        try {
            return JSON.readTree(text);
        } catch (IOException e) {
            return null;
        }
    }

    private static Ergebnis lokalerFehler(String quelle, String grund, String fehlercode) {
        return new Ergebnis(quelle == null ? Status.ABGELEHNT : Status.WIEDERHOLEN, grund, fehlercode);
    }
}
