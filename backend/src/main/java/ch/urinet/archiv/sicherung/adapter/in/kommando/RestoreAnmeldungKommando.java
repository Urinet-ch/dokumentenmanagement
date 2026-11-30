package ch.urinet.archiv.sicherung.adapter.in.kommando;

import ch.urinet.archiv.sicherung.application.RestoreIndex;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.io.IOException;
import java.io.PrintStream;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.function.Supplier;
import java.util.regex.Pattern;

/** Prüft OIDC und den geschützten API-Zugriff mit einem nur für diesen Probe-Lauf erzeugten Benutzer. */
@ApplicationScoped
public class RestoreAnmeldungKommando {

    public static final String AUFRUF = "Aufruf: archiv restore anmeldung";
    private static final String REALM = "urinet-archiv";
    private static final Pattern ID = Pattern.compile("[0-9a-fA-F-]{36}");

    private final ObjectMapper json;
    private final HttpClient http;
    private final Path verzeichnis;
    private final Path adminPasswortDatei;
    private final URI keycloak;
    private final URI api;
    private final boolean stufeP;
    private final Supplier<String> zufallswert;

    @Inject
    public RestoreAnmeldungKommando(ObjectMapper json,
                                    @ConfigProperty(name = "archiv.restore.verzeichnis", defaultValue = "/run/restore")
                                    Path verzeichnis,
                                    @ConfigProperty(name = "archiv.restore.keycloak-admin-datei",
                                            defaultValue = "/run/secrets/keycloak_admin") Path adminPasswortDatei,
                                    @ConfigProperty(name = "archiv.restore.keycloak-url", defaultValue = "http://kc:8080")
                                    URI keycloak,
                                    @ConfigProperty(name = "archiv.restore.api-url", defaultValue = "http://api:8080")
                                    URI api,
                                    @ConfigProperty(name = "archiv.stufe", defaultValue = "A") String stufe) {
        this(json, HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build(), verzeichnis,
                adminPasswortDatei, keycloak, api, "P".equals(stufe), zufallsquelle());
    }

    RestoreAnmeldungKommando(ObjectMapper json, HttpClient http, Path verzeichnis, Path adminPasswortDatei,
                             URI keycloak, URI api, boolean stufeP, Supplier<String> zufallswert) {
        this.json = json;
        this.http = http;
        this.verzeichnis = verzeichnis;
        this.adminPasswortDatei = adminPasswortDatei;
        this.keycloak = keycloak;
        this.api = api;
        this.stufeP = stufeP;
        this.zufallswert = zufallswert;
    }

    public int ausfuehren(List<String> argumente, PrintStream aus, PrintStream fehler) {
        if (!argumente.isEmpty()) {
            fehler.println(AUFRUF);
            return 2;
        }
        if (!stufeP) {
            fehler.println("Restore-Anmeldung ist nur in Stufe P zulässig.");
            return 3;
        }
        try {
            pruefen();
            aus.println("{\"anmeldung\":\"ok\"}");
            return aus.checkError() ? 3 : 0;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            fehler.println("Restore-Anmeldung fehlgeschlagen.");
            return 3;
        } catch (IOException | RuntimeException e) {
            fehler.println("Restore-Anmeldung fehlgeschlagen.");
            return 3;
        }
    }

    private void pruefen() throws IOException, InterruptedException {
        RestoreIndex.Inhalt index;
        try (var leser = Files.newBufferedReader(verzeichnis.resolve(RestoreProbeKommando.INDEX_DATEI),
                StandardCharsets.UTF_8)) {
            index = RestoreIndex.lesen(leser);
        }
        String mandant = index.mandanten().keySet().stream().map(code -> code.wert()).sorted()
                .findFirst().orElseThrow(() -> new IllegalArgumentException("Mandant fehlt."));
        String adminPasswort = Files.readString(adminPasswortDatei, StandardCharsets.UTF_8).stripTrailing();
        if (adminPasswort.isEmpty()) {
            throw new IllegalArgumentException("Keycloak-Zugang fehlt.");
        }

        String adminToken = token("master", "admin-cli", "archiv-admin", adminPasswort);
        String lauf = zufallswert.get();
        String benutzer = "restore-probe-" + lauf;
        String client = "restore-probe-" + lauf;
        String benutzerId = null;
        String clientId = null;
        IOException fehler = null;
        try {
            JsonNode rolle = jsonAntwort(anfrage("GET", keycloak.resolve("/admin/realms/" + REALM
                    + "/roles/inhaber"), adminToken, null), 200);
            if (!"inhaber".equals(rolle.path("name").asText())
                    || !ID.matcher(rolle.path("id").asText()).matches()) {
                throw new IOException("Rolle für Restore-Anmeldung fehlt.");
            }

            benutzerId = idErzeugen(anfrage("POST", keycloak.resolve("/admin/realms/" + REALM + "/users"),
                    adminToken, benutzerJson(benutzer, mandant)), 201);
            clientId = idErzeugen(anfrage("POST", keycloak.resolve("/admin/realms/" + REALM + "/clients"),
                    adminToken, clientJson(client)), 201);

            String passwort = zufallswert.get();
            ObjectNode passwortJson = json.createObjectNode().put("type", "password")
                    .put("value", passwort).put("temporary", false);
            status(anfrage("PUT", keycloak.resolve("/admin/realms/" + REALM + "/users/" + benutzerId
                    + "/reset-password"), adminToken, passwortJson), 204);
            ArrayNode rollen = json.createArrayNode().add(rolle);
            status(anfrage("POST", keycloak.resolve("/admin/realms/" + REALM + "/users/" + benutzerId
                    + "/role-mappings/realm"), adminToken, rollen), 204);

            String accessToken = token(REALM, client, benutzer, passwort);
            URI dokumente = api.resolve("/api/v1/dokumente?groesse=1");
            JsonNode antwort = jsonAntwort(anfrage("GET", dokumente, accessToken, null), 200);
            JsonNode treffer = antwort.path("treffer");
            if (!treffer.isArray() || treffer.isEmpty() || !treffer.path(0).path("id").isTextual()
                    || !antwort.path("gesamt").canConvertToLong()
                    || antwort.path("gesamt").asLong() < 1) {
                throw new IOException("Geschützte API-Abfrage lieferte keine Dokumentdaten.");
            }
        } catch (IOException e) {
            fehler = e;
        } finally {
            if (benutzerId != null) {
                try {
                    status(anfrage("DELETE", keycloak.resolve("/admin/realms/" + REALM + "/users/" + benutzerId),
                            adminToken, null), 204);
                } catch (IOException e) {
                    fehler = e;
                }
            }
            if (clientId != null) {
                try {
                    status(anfrage("DELETE", keycloak.resolve("/admin/realms/" + REALM + "/clients/" + clientId),
                            adminToken, null), 204);
                } catch (IOException e) {
                    fehler = e;
                }
            }
        }
        if (fehler != null) {
            throw fehler;
        }
    }

    private String token(String realm, String client, String username, String password)
            throws IOException, InterruptedException {
        String body = "grant_type=password&client_id=" + form(client)
                + "&username=" + form(username) + "&password=" + form(password);
        JsonNode response = jsonAntwort(anfrage("POST",
                keycloak.resolve("/realms/" + realm + "/protocol/openid-connect/token"), null, body), 200);
        String token = response.path("access_token").asText();
        if (token.isBlank()) {
            throw new IOException("OIDC-Zugriffstoken fehlt.");
        }
        return token;
    }

    private HttpResponse<String> anfrage(String methode, URI uri, String bearer, Object body)
            throws IOException, InterruptedException {
        HttpRequest.Builder request = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(15))
                .header("Accept", "application/json");
        if (bearer != null) {
            request.header("Authorization", "Bearer " + bearer);
        }
        if (body instanceof String form) {
            request.header("Content-Type", "application/x-www-form-urlencoded")
                    .method(methode, HttpRequest.BodyPublishers.ofString(form));
        } else if (body != null) {
            request.header("Content-Type", "application/json")
                    .method(methode, HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)));
        } else {
            request.method(methode, HttpRequest.BodyPublishers.noBody());
        }
        return http.send(request.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private JsonNode jsonAntwort(HttpResponse<String> response, int erwartet) throws IOException {
        status(response, erwartet);
        try {
            return json.readTree(response.body());
        } catch (IOException e) {
            throw new IOException("Ungültige Antwort der Restore-Anmeldung.");
        }
    }

    private static void status(HttpResponse<String> response, int erwartet) throws IOException {
        if (response.statusCode() != erwartet) {
            throw new IOException("Unerwartete Antwort der Restore-Anmeldung.");
        }
    }

    private static String idErzeugen(HttpResponse<String> response, int erwartet) throws IOException {
        status(response, erwartet);
        String location = response.headers().firstValue("Location")
                .orElseThrow(() -> new IOException("ID der Restore-Anmeldung fehlt."));
        String id = location.substring(location.lastIndexOf('/') + 1);
        if (!ID.matcher(id).matches()) {
            throw new IOException("ID der Restore-Anmeldung ist ungültig.");
        }
        return id;
    }

    private ObjectNode benutzerJson(String benutzer, String mandant) {
        ObjectNode node = json.createObjectNode().put("username", benutzer).put("enabled", true)
                .put("firstName", "Restore").put("lastName", "Probe");
        node.putObject("attributes").putArray("mandant").add(mandant);
        return node;
    }

    private ObjectNode clientJson(String client) {
        ObjectNode node = json.createObjectNode().put("clientId", client).put("enabled", true)
                .put("protocol", "openid-connect").put("publicClient", true)
                .put("standardFlowEnabled", false).put("directAccessGrantsEnabled", true)
                .put("serviceAccountsEnabled", false);
        ArrayNode mapper = node.putArray("protocolMappers");
        mapper.add(mapper("mandant", "oidc-usermodel-attribute-mapper", json.createObjectNode()
                .put("user.attribute", "mandant").put("claim.name", "mandant").put("jsonType.label", "String")
                .put("access.token.claim", "true").put("id.token.claim", "false")
                .put("userinfo.token.claim", "false").put("multivalued", "false")));
        mapper.add(mapper("archiv-api", "oidc-audience-mapper", json.createObjectNode()
                .put("included.client.audience", "archiv-api").put("access.token.claim", "true")
                .put("id.token.claim", "false")));
        return node;
    }

    private ObjectNode mapper(String name, String type, ObjectNode config) {
        ObjectNode mapper = json.createObjectNode().put("name", name).put("protocol", "openid-connect")
                .put("protocolMapper", type);
        mapper.set("config", config);
        return mapper;
    }

    private static String zufallswert(SecureRandom zufall) {
        byte[] zufallBytes = new byte[32];
        zufall.nextBytes(zufallBytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(zufallBytes);
    }

    private static Supplier<String> zufallsquelle() {
        SecureRandom generator = new SecureRandom();
        return () -> zufallswert(generator);
    }

    private static String form(String wert) {
        return URLEncoder.encode(wert, StandardCharsets.UTF_8);
    }
}
