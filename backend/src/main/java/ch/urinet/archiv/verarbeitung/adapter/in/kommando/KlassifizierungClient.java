package ch.urinet.archiv.verarbeitung.adapter.in.kommando;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** HTTP-Client für die drei ausschliesslich dem Scope {@code klassifizieren} zugänglichen Endpunkte. */
final class KlassifizierungClient {

    static final class ArchivFehler extends Exception {
        private static final long serialVersionUID = 1L;
        private final int status;
        private final String code;

        ArchivFehler(int status, String code) {
            super(code);
            this.status = status;
            this.code = code;
        }

        int status() {
            return status;
        }

        String code() {
            return code;
        }
    }

    record Eingabe(UUID sperre, UUID dokumentId, int dokumentVersion, Instant laeuftAb, String sha256, String volltext,
                   JsonNode qrDaten, int konfigurationVersion, String promptVersion, String schemaVersion,
                   boolean bildweg, Integer seiten, boolean letzteSeiteAnhaengen) {
    }

    record Antwort(int status, String code) {
    }

    private static final Duration ANFRAGE_FRIST = Duration.ofSeconds(30);
    private static final String PFAD = "/api/v1/klassifizierung";
    private static final String ERWARTETER_MANDANT = "X-Archiv-Erwarteter-Mandant";

    private final URI archiv;
    private final String token;
    private final HttpClient http;
    private final ObjectMapper json;

    KlassifizierungClient(URI archiv, String token, ObjectMapper json) {
        this.archiv = archiv;
        this.token = token;
        this.json = json;
        this.http = HttpClient.newBuilder().connectTimeout(ANFRAGE_FRIST)
                .followRedirects(HttpClient.Redirect.NEVER).build();
    }

    List<Eingabe> abholen(String erwarteterMandant) throws ArchivFehler, InterruptedException {
        HttpResponse<byte[]> antwort = senden(anfrage(PFAD + "/abholen").POST(HttpRequest.BodyPublishers.noBody())
                .header("Content-Type", "application/json").header(ERWARTETER_MANDANT, erwarteterMandant).build());
        if (antwort.statusCode() != 200) {
            throw fehler(antwort);
        }
        try {
            return json.readValue(antwort.body(), new TypeReference<>() { });
        } catch (IOException e) {
            throw new ArchivFehler(200, "ARCHIV_ANTWORT_UNGUELTIG");
        }
    }

    byte[] seite(UUID sperre, int nr) throws ArchivFehler, InterruptedException {
        return seiteAbrufen(sperre, "/seiten/" + nr);
    }

    byte[] letzteSeite(UUID sperre) throws ArchivFehler, InterruptedException {
        return seiteAbrufen(sperre, "/seiten/letzte");
    }

    private byte[] seiteAbrufen(UUID sperre, String seitenPfad) throws ArchivFehler, InterruptedException {
        HttpResponse<byte[]> antwort = senden(anfrage(PFAD + "/" + sperre + seitenPfad).GET().build());
        if (antwort.statusCode() != 200) {
            throw fehler(antwort);
        }
        if (!antwort.headers().firstValue("Content-Type").orElse("").startsWith("image/png")) {
            throw new ArchivFehler(200, "ARCHIV_ANTWORT_UNGUELTIG");
        }
        return antwort.body();
    }

    Antwort vorschlag(UUID sperre, byte[] vorschlag, String promptVersion, String schemaVersion,
                      int konfigurationVersion) throws ArchivFehler, InterruptedException {
        JsonNode eintrag;
        try {
            eintrag = json.readTree(vorschlag);
            var anfrage = json.createObjectNode().put("promptVersion", promptVersion)
                    .put("schemaVersion", schemaVersion).put("konfigurationVersion", konfigurationVersion);
            anfrage.set("vorschlag", eintrag);
            HttpRequest request = anfrage(PFAD + "/" + sperre + "/vorschlag")
                    .header("Content-Type", "application/json")
                    .PUT(HttpRequest.BodyPublishers.ofByteArray(json.writeValueAsBytes(anfrage))).build();
            HttpResponse<byte[]> antwort = senden(request);
            if (antwort.statusCode() != 202) {
                return new Antwort(antwort.statusCode(), fehlercode(antwort.body()));
            }
            return new Antwort(202, null);
        } catch (IOException e) {
            throw new ArchivFehler(0, "ANFRAGE_UNGUELTIG");
        }
    }

    void freigeben(UUID sperre) throws ArchivFehler, InterruptedException {
        freigeben(sperre, false);
    }

    void freigeben(UUID sperre, boolean ohneErgebnis) throws ArchivFehler, InterruptedException {
        String pfad = PFAD + "/" + sperre + (ohneErgebnis ? "?ohneErgebnis=true" : "");
        HttpResponse<byte[]> antwort = senden(anfrage(pfad).DELETE().build());
        if (antwort.statusCode() != 204 && antwort.statusCode() != 404) {
            throw fehler(antwort);
        }
    }

    private HttpRequest.Builder anfrage(String pfad) {
        return HttpRequest.newBuilder(archiv.resolve(pfad)).timeout(ANFRAGE_FRIST)
                .header("Authorization", "Bearer " + token).header("Accept", "application/json");
    }

    private HttpResponse<byte[]> senden(HttpRequest request) throws ArchivFehler, InterruptedException {
        try {
            return http.send(request, HttpResponse.BodyHandlers.ofByteArray());
        } catch (IOException e) {
            throw new ArchivFehler(0, "ARCHIV_NICHT_ERREICHBAR");
        }
    }

    private ArchivFehler fehler(HttpResponse<byte[]> antwort) {
        return new ArchivFehler(antwort.statusCode(), fehlercode(antwort.body()));
    }

    private String fehlercode(byte[] body) {
        try {
            JsonNode problem = json.readTree(body);
            String code = problem.path("fehlercode").asText("");
            return code.matches("[A-Z0-9_]{1,64}") ? code : "HTTP_FEHLER";
        } catch (IOException e) {
            return "HTTP_FEHLER";
        }
    }
}
