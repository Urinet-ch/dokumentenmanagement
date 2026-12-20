package ch.urinet.archiv.sicherung.adapter.in.kommando;

import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherung.application.RestoreIndex;
import ch.urinet.archiv.sicherung.application.Wissenszaehler;
import ch.urinet.archiv.sicherung.domain.SicherungsArt;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PrintStream;
import java.nio.ByteBuffer;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.util.Base64;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import java.util.regex.Pattern;

/** Prüft OIDC und den geschützten API-Zugriff mit einem nur für diesen Probe-Lauf erzeugten Benutzer. */
@ApplicationScoped
public class RestoreAnmeldungKommando {

    public static final String AUFRUF = "Aufruf: archiv restore anmeldung [datei]";
    private static final String REALM = "urinet-archiv";
    private static final Pattern ID = Pattern.compile("[0-9a-fA-F]{8}-(?:[0-9a-fA-F]{4}-){3}[0-9a-fA-F]{12}");
    private static final Pattern FEHLERCODE = Pattern.compile("[A-Za-z0-9._-]{1,64}");
    private static final Pattern TRANSPORT_FEHLERKLASSE = Pattern.compile("[A-Za-z0-9]{1,80}");
    private static final int TOTP_STELLEN = 6;
    private static final int TOTP_PERIODE_SEKUNDEN = 30;

    private final ObjectMapper json;
    private final HttpClient http;
    private final Path verzeichnis;
    private final String adminBenutzername;
    private final Path adminPasswortDatei;
    private final URI keycloak;
    private final URI api;
    private final Optional<URI> s3;
    private final boolean stufeP;
    private final Supplier<String> zufallswert;
    private final Clock uhr;
    private final Wissenszaehlvergleich wissenszaehlvergleich;

    @Inject
    public RestoreAnmeldungKommando(ObjectMapper json,
                                    @ConfigProperty(name = "archiv.restore.verzeichnis", defaultValue = "/run/restore")
                                    Path verzeichnis,
                                    @ConfigProperty(name = "archiv.restore.keycloak-admin-benutzer",
                                            defaultValue = "archiv-admin") String adminBenutzername,
                                    @ConfigProperty(name = "archiv.restore.keycloak-admin-datei",
                                            defaultValue = "/run/secrets/keycloak_admin") Path adminPasswortDatei,
                                    @ConfigProperty(name = "archiv.restore.keycloak-url", defaultValue = "http://kc:8080")
                                    URI keycloak,
                                    @ConfigProperty(name = "archiv.restore.api-url", defaultValue = "http://api:8080")
                                    URI api,
                                    @ConfigProperty(name = "archiv.stufe", defaultValue = "A") String stufe,
                                    @ConfigProperty(name = "quarkus.s3.endpoint-override") Optional<URI> s3,
                                    Wissenszaehlvergleich wissenszaehlvergleich) {
        this(json, HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build(), verzeichnis,
                adminBenutzername,
                adminPasswortDatei, keycloak, api, "P".equals(stufe), zufallsquelle(), Clock.systemUTC(),
                wissenszaehlvergleich, s3);
    }

    RestoreAnmeldungKommando(ObjectMapper json, HttpClient http, Path verzeichnis, String adminBenutzername,
                             Path adminPasswortDatei, URI keycloak, URI api, boolean stufeP,
                             Supplier<String> zufallswert, Clock uhr, Wissenszaehlvergleich wissenszaehlvergleich) {
        this(json, http, verzeichnis, adminBenutzername, adminPasswortDatei, keycloak, api, stufeP,
                zufallswert, uhr, wissenszaehlvergleich, Optional.empty());
    }

    RestoreAnmeldungKommando(ObjectMapper json, HttpClient http, Path verzeichnis, String adminBenutzername,
                             Path adminPasswortDatei, URI keycloak, URI api, boolean stufeP,
                             Supplier<String> zufallswert, Clock uhr, Wissenszaehlvergleich wissenszaehlvergleich,
                             Optional<URI> s3) {
        this.json = json;
        this.http = http;
        this.verzeichnis = verzeichnis;
        this.adminBenutzername = adminBenutzername;
        this.adminPasswortDatei = adminPasswortDatei;
        this.keycloak = keycloak;
        this.api = api;
        this.s3 = s3;
        this.stufeP = stufeP;
        this.zufallswert = zufallswert;
        this.uhr = uhr;
        this.wissenszaehlvergleich = wissenszaehlvergleich;
    }

    public int ausfuehren(List<String> argumente, PrintStream aus, PrintStream fehler) {
        if (!argumente.isEmpty() && !argumente.equals(List.of("datei"))) {
            fehler.println(AUFRUF);
            return 2;
        }
        if (!stufeP) {
            fehler.println("Restore-Anmeldung ist nur in Stufe P zulässig.");
            return 3;
        }
        try {
            pruefen(!argumente.isEmpty());
            aus.println("{\"anmeldung\":\"ok\"}");
            return aus.checkError() ? 3 : 0;
        } catch (RestoreFehler e) {
            fehler.println(e.diagnose());
            for (Throwable bereinigung : e.getSuppressed()) {
                if (bereinigung instanceof RestoreFehler restoreFehler) {
                    fehler.println(restoreFehler.diagnose());
                }
            }
            return 3;
        } catch (RuntimeException e) {
            fehler.println(new RestoreFehler(Phase.VORBEREITUNG, null, null, null).diagnose());
            return 3;
        }
    }

    private void pruefen(boolean dateiPruefen) throws RestoreFehler {
        RestoreIndex.Inhalt index;
        try (var leser = Files.newBufferedReader(verzeichnis.resolve(RestoreProbeKommando.INDEX_DATEI),
                StandardCharsets.UTF_8)) {
            index = RestoreIndex.lesen(leser);
        } catch (IOException | RuntimeException e) {
            throw new RestoreFehler(Phase.VORBEREITUNG, null, null, null);
        }
        Map<MandantCode, Wissenszaehler.Anzahl> soll;
        try {
            soll = wissenszaehlvergleich.soll(verzeichnis.resolve(index.allgemein().get(SicherungsArt.REALM)),
                    index.mandanten().keySet());
        } catch (IOException | RuntimeException e) {
            throw new RestoreFehler(Phase.VORBEREITUNG, null, null, null);
        }
        String adminPasswort;
        try {
            adminPasswort = Files.readString(adminPasswortDatei, StandardCharsets.UTF_8).stripTrailing();
        } catch (IOException e) {
            throw new RestoreFehler(Phase.VORBEREITUNG, null, null, null);
        }
        if (adminPasswort.isEmpty()) {
            throw new RestoreFehler(Phase.VORBEREITUNG, null, null, null);
        }

        boolean dateiGeoeffnet = false;
        for (var eintrag : index.mandanten().keySet().stream()
                .sorted(Comparator.comparing(MandantCode::wert)).toList()) {
            if (dateiPruefen) {
                boolean stimmt;
                try {
                    stimmt = soll.get(eintrag).dokumente().isPresent()
                            && wissenszaehlvergleich.stimmt(eintrag, soll.get(eintrag));
                } catch (RuntimeException e) {
                    throw new RestoreFehler(Phase.ZAEHLVERGLEICH, null, null, null);
                }
                if (!stimmt) {
                    throw new RestoreFehler(Phase.ZAEHLVERGLEICH, null, null, null);
                }
            }
            String adminToken = adminTokenHolen(adminPasswort);
            JsonNode rolle = jsonAntwort(anfrage("GET", keycloak.resolve("/admin/realms/" + REALM
                    + "/roles/inhaber"), adminToken, null, Phase.ROLLE_LESEN, Dienst.KEYCLOAK),
                    200, Phase.ROLLE_LESEN, Dienst.KEYCLOAK);
            if (!"inhaber".equals(rolle.path("name").asText())
                    || !ID.matcher(rolle.path("id").asText()).matches()) {
                throw new RestoreFehler(Phase.ROLLE_LESEN, 200, null, Dienst.KEYCLOAK);
            }
            dateiGeoeffnet |= pruefenFuerMandant(eintrag.wert(), soll.get(eintrag), rolle, adminToken, adminPasswort,
                    dateiPruefen && !dateiGeoeffnet);
        }
        if (dateiPruefen && !dateiGeoeffnet) {
            throw new RestoreFehler(Phase.DATEI_LESEN, null, null, Dienst.API);
        }
    }

    private String adminTokenHolen(String adminPasswort) throws RestoreFehler {
        return token("master", "admin-cli", adminBenutzername, adminPasswort, null, Phase.ADMIN_TOKEN);
    }

    private boolean pruefenFuerMandant(String mandant, Wissenszaehler.Anzahl soll, JsonNode rolle, String adminToken,
                                     String adminPasswort, boolean dateiPruefen) throws RestoreFehler {
        String lauf = zufallswert.get();
        String benutzer = "restore-probe-" + lauf;
        String client = "restore-probe-" + lauf;
        String benutzerId = null;
        String clientId = null;
        RestoreFehler fehler = null;
        boolean dateiGeoeffnet = false;
        try {
            String otpGeheimnis = zufallswert.get();
            benutzerId = idErzeugen(anfrage("POST", keycloak.resolve("/admin/realms/" + REALM + "/users"),
                    adminToken, benutzerJson(benutzer, mandant, otpGeheimnis),
                    Phase.BENUTZER_ANLEGEN, Dienst.KEYCLOAK), 201, Phase.BENUTZER_ANLEGEN);
            clientId = idErzeugen(anfrage("POST", keycloak.resolve("/admin/realms/" + REALM + "/clients"),
                    adminToken, clientJson(client), Phase.CLIENT_ANLEGEN, Dienst.KEYCLOAK),
                    201, Phase.CLIENT_ANLEGEN);

            String passwort = "Aa1!" + zufallswert.get();
            ObjectNode passwortJson = json.createObjectNode().put("type", "password")
                    .put("value", passwort).put("temporary", false);
            status(anfrage("PUT", keycloak.resolve("/admin/realms/" + REALM + "/users/" + benutzerId
                    + "/reset-password"), adminToken, passwortJson, Phase.PASSWORT_SETZEN, Dienst.KEYCLOAK),
                    204, Phase.PASSWORT_SETZEN, Dienst.KEYCLOAK);
            ObjectNode benutzerAktualisierung = json.createObjectNode().put("emailVerified", true);
            benutzerAktualisierung.putArray("requiredActions");
            status(anfrage("PUT", keycloak.resolve("/admin/realms/" + REALM + "/users/" + benutzerId),
                    adminToken, benutzerAktualisierung, Phase.PFLICHTAKTIONEN_SETZEN, Dienst.KEYCLOAK),
                    204, Phase.PFLICHTAKTIONEN_SETZEN, Dienst.KEYCLOAK);
            ArrayNode rollen = json.createArrayNode().add(rolle);
            status(anfrage("POST", keycloak.resolve("/admin/realms/" + REALM + "/users/" + benutzerId
                    + "/role-mappings/realm"), adminToken, rollen, Phase.ROLLE_ZUWEISEN, Dienst.KEYCLOAK),
                    204, Phase.ROLLE_ZUWEISEN, Dienst.KEYCLOAK);

            String totp = totp(otpGeheimnis, uhr.instant().getEpochSecond());
            String accessToken = token(REALM, client, benutzer, passwort, totp, Phase.TOKEN_HOLEN);
            geschuetztenAufrufPruefen(accessToken, soll);
            if (dateiPruefen) {
                dateiGeoeffnet = dateiAbrufen(accessToken, mandant);
            }
        } catch (RestoreFehler e) {
            fehler = e;
        } finally {
            if (benutzerId != null || clientId != null) {
                try {
                    adminToken = adminTokenHolen(adminPasswort);
                } catch (RestoreFehler e) {
                    fehler = zusammenfuegen(fehler, e);
                }
            }
            if (benutzerId != null) {
                try {
                    status(anfrage("DELETE", keycloak.resolve("/admin/realms/" + REALM + "/users/" + benutzerId),
                            adminToken, null, Phase.BENUTZER_LOESCHEN, Dienst.KEYCLOAK),
                            204, Phase.BENUTZER_LOESCHEN, Dienst.KEYCLOAK);
                } catch (RestoreFehler e) {
                    fehler = zusammenfuegen(fehler, e);
                }
            }
            if (clientId != null) {
                try {
                    status(anfrage("DELETE", keycloak.resolve("/admin/realms/" + REALM + "/clients/" + clientId),
                            adminToken, null, Phase.CLIENT_LOESCHEN, Dienst.KEYCLOAK),
                            204, Phase.CLIENT_LOESCHEN, Dienst.KEYCLOAK);
                } catch (RestoreFehler e) {
                    fehler = zusammenfuegen(fehler, e);
                }
            }
        }
        if (fehler != null) {
            throw fehler;
        }
        return dateiGeoeffnet;
    }

    private boolean dateiAbrufen(String accessToken, String mandant) throws RestoreFehler {
        JsonNode antwort = jsonAntwort(anfrage("GET",
                api.resolve("/api/v1/dokumente?status=ARCHIVIERT&groesse=1"), accessToken, null,
                Phase.DATEI_LESEN, Dienst.API), 200, Phase.DATEI_LESEN, Dienst.API);
        JsonNode treffer = antwort.path("treffer");
        if (!treffer.isArray()) {
            throw new RestoreFehler(Phase.DATEI_LESEN, 200, null, Dienst.API);
        }
        if (treffer.isEmpty()) {
            antwort = jsonAntwort(anfrage("GET", api.resolve("/api/v1/dokumente?groesse=1"), accessToken, null,
                    Phase.DATEI_LESEN, Dienst.API), 200, Phase.DATEI_LESEN, Dienst.API);
            treffer = antwort.path("treffer");
            if (!treffer.isArray()) {
                throw new RestoreFehler(Phase.DATEI_LESEN, 200, null, Dienst.API);
            }
            if (treffer.isEmpty()) {
                return false;
            }
        }
        String id = treffer.path(0).path("id").asText();
        if (!ID.matcher(id).matches()) {
            throw new RestoreFehler(Phase.DATEI_LESEN, 200, null, Dienst.API);
        }
        JsonNode datei = jsonAntwort(anfrage("GET", api.resolve("/api/v1/dokumente/" + id + "/datei?variante=original"),
                accessToken, null, Phase.DATEI_LESEN, Dienst.API), 200, Phase.DATEI_LESEN, Dienst.API);
        try {
            URI adresse = URI.create(datei.path("url").asText());
            URI endpoint = s3.orElseThrow();
            if (!"http".equals(adresse.getScheme())
                    || !List.of("minio", "localhost").contains(endpoint.getHost())
                    || !adresse.getScheme().equals(endpoint.getScheme())
                    || !endpoint.getHost().equals(adresse.getHost()) || endpoint.getPort() != adresse.getPort()
                    || adresse.getUserInfo() != null || adresse.getFragment() != null
                    || !adresse.getRawPath().startsWith("/urinet-archiv-p-" + mandant + "/")) {
                throw new RestoreFehler(Phase.DATEI_LESEN, null, null, Dienst.API);
            }
            HttpRequest request = HttpRequest.newBuilder(adresse).timeout(Duration.ofSeconds(60)).GET().build();
            HttpResponse<InputStream> ergebnis = http.send(request, HttpResponse.BodyHandlers.ofInputStream());
            try (InputStream inhalt = ergebnis.body()) {
                if (ergebnis.statusCode() != 200 || inhalt.transferTo(OutputStream.nullOutputStream()) == 0) {
                    throw new RestoreFehler(Phase.DATEI_LESEN, ergebnis.statusCode(), null, Dienst.API);
                }
            }
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RestoreFehler(Phase.DATEI_LESEN, null, null, Dienst.API);
        } catch (IOException | RuntimeException e) {
            throw new RestoreFehler(Phase.DATEI_LESEN, null, null, Dienst.API);
        }
    }

    private void geschuetztenAufrufPruefen(String accessToken, Wissenszaehler.Anzahl soll)
            throws RestoreFehler {
        boolean hatTreffer = dokumenteAbrufen(accessToken, "/api/v1/dokumente?groesse=1");
        if (soll.dokumente().isEmpty()) {
            if (!hatTreffer) {
                throw new RestoreFehler(Phase.GESCHUETZTER_AUFRUF, 200, null, Dienst.API);
            }
        } else if (soll.dokumente().getAsLong() == 0) {
            if (hatTreffer || dokumenteAbrufen(accessToken, "/api/v1/dokumente?status=VERWORFEN&groesse=1")) {
                throw new RestoreFehler(Phase.GESCHUETZTER_AUFRUF, 200, null, Dienst.API);
            }
        } else if (!hatTreffer
                && !dokumenteAbrufen(accessToken, "/api/v1/dokumente?status=VERWORFEN&groesse=1")) {
            throw new RestoreFehler(Phase.GESCHUETZTER_AUFRUF, 200, null, Dienst.API);
        }
    }

    private boolean dokumenteAbrufen(String accessToken, String pfad) throws RestoreFehler {
        JsonNode antwort = jsonAntwort(anfrage("GET", api.resolve(pfad), accessToken, null,
                Phase.GESCHUETZTER_AUFRUF, Dienst.API), 200, Phase.GESCHUETZTER_AUFRUF, Dienst.API);
        JsonNode treffer = antwort.path("treffer");
        JsonNode gesamt = antwort.path("gesamt");
        if (!treffer.isArray() || !gesamt.canConvertToLong() || gesamt.asLong() < 0
                || treffer.isEmpty() && gesamt.asLong() != 0) {
            throw new RestoreFehler(Phase.GESCHUETZTER_AUFRUF, 200, null, Dienst.API);
        }
        if (treffer.isEmpty()) {
            return false;
        }
        if (gesamt.asLong() < 1 || !ID.matcher(treffer.path(0).path("id").asText()).matches()) {
            throw new RestoreFehler(Phase.GESCHUETZTER_AUFRUF, 200, null, Dienst.API);
        }
        return true;
    }

    private static RestoreFehler zusammenfuegen(RestoreFehler bisher, RestoreFehler neu) {
        if (bisher == null) {
            return neu;
        }
        bisher.addSuppressed(neu);
        return bisher;
    }

    private String token(String realm, String client, String username, String password, String totp, Phase phase)
            throws RestoreFehler {
        String body = "grant_type=password&client_id=" + form(client)
                + "&username=" + form(username) + "&password=" + form(password);
        if (totp != null) {
            body += "&totp=" + form(totp);
        }
        HttpResponse<String> httpAntwort = anfrage("POST",
                keycloak.resolve("/realms/" + realm + "/protocol/openid-connect/token"), null, body,
                phase, Dienst.KEYCLOAK);
        JsonNode response = jsonAntwort(httpAntwort, 200, phase, Dienst.KEYCLOAK);
        String token = response.path("access_token").asText();
        if (token.isBlank()) {
            throw new RestoreFehler(phase, 200, null, Dienst.KEYCLOAK);
        }
        return token;
    }

    private HttpResponse<String> anfrage(String methode, URI uri, String bearer, Object body,
                                         Phase phase, Dienst dienst) throws RestoreFehler {
        try {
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
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RestoreFehler(phase, null, null, dienst, e.getClass().getSimpleName());
        } catch (IOException | RuntimeException e) {
            String fehlerklasse = e.getClass().getSimpleName();
            if (!TRANSPORT_FEHLERKLASSE.matcher(fehlerklasse).matches()) {
                fehlerklasse = "nicht verfügbar";
            }
            throw new RestoreFehler(phase, null, null, dienst, fehlerklasse);
        }
    }

    private JsonNode jsonAntwort(HttpResponse<String> response, int erwartet, Phase phase, Dienst dienst)
            throws RestoreFehler {
        status(response, erwartet, phase, dienst);
        try {
            JsonNode antwort = json.readTree(response.body());
            if (antwort == null || !antwort.isObject()) {
                throw new RestoreFehler(phase, response.statusCode(), null, dienst);
            }
            return antwort;
        } catch (IOException e) {
            throw new RestoreFehler(phase, response.statusCode(), fehlercode(response, dienst), dienst,
                    keycloakHinweis(response, dienst), null);
        }
    }

    private void status(HttpResponse<String> response, int erwartet, Phase phase, Dienst dienst)
            throws RestoreFehler {
        if (response.statusCode() != erwartet) {
            throw new RestoreFehler(phase, response.statusCode(), fehlercode(response, dienst), dienst,
                    keycloakHinweis(response, dienst), null);
        }
    }

    private String keycloakHinweis(HttpResponse<String> response, Dienst dienst) {
        if (dienst != Dienst.KEYCLOAK) {
            return null;
        }
        try {
            String beschreibung = json.readTree(response.body()).path("error_description").asText();
            return switch (beschreibung) {
                case "Invalid user credentials" -> "Zugangsdaten oder TOTP abgelehnt";
                case "Account is not fully set up" -> "interaktive Pflichtaktion offen";
                default -> null;
            };
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    private String idErzeugen(HttpResponse<String> response, int erwartet, Phase phase) throws RestoreFehler {
        status(response, erwartet, phase, Dienst.KEYCLOAK);
        String location = response.headers().firstValue("Location").orElse(null);
        if (location == null) {
            throw new RestoreFehler(phase, response.statusCode(), null, Dienst.KEYCLOAK);
        }
        String id = location.substring(location.lastIndexOf('/') + 1);
        if (!ID.matcher(id).matches()) {
            throw new RestoreFehler(phase, response.statusCode(), null, Dienst.KEYCLOAK);
        }
        return id;
    }

    private ObjectNode benutzerJson(String benutzer, String mandant, String otpGeheimnis) {
        ObjectNode node = json.createObjectNode().put("username", benutzer).put("enabled", true)
                .put("email", benutzer + "@example.invalid").put("emailVerified", true)
                .put("firstName", "Restore").put("lastName", "Probe");
        node.putObject("attributes").putArray("mandant").add(mandant);
        node.putArray("requiredActions");
        node.putArray("credentials").addObject()
                .put("type", "otp").put("userLabel", "Restore-Probe")
                .put("secretData", json.createObjectNode().put("value", otpGeheimnis).toString())
                .put("credentialData", "{\"subType\":\"totp\",\"digits\":6,\"counter\":0,"
                        + "\"period\":30,\"algorithm\":\"HmacSHA1\"}");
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

    private String fehlercode(HttpResponse<String> response, Dienst dienst) {
        String feld = dienst == Dienst.KEYCLOAK ? "error" : "fehlercode";
        try {
            String code = json.readTree(response.body()).path(feld).asText();
            return FEHLERCODE.matcher(code).matches() ? code : null;
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    static String totp(String geheimnis, long epochSekunden) {
        try {
            Mac mac = Mac.getInstance("HmacSHA1");
            mac.init(new SecretKeySpec(geheimnis.getBytes(StandardCharsets.UTF_8), "HmacSHA1"));
            byte[] hash = mac.doFinal(ByteBuffer.allocate(Long.BYTES)
                    .putLong(epochSekunden / TOTP_PERIODE_SEKUNDEN).array());
            int offset = hash[hash.length - 1] & 0x0f;
            int wert = (ByteBuffer.wrap(hash, offset, Integer.BYTES).getInt() & 0x7fffffff) % 1_000_000;
            return String.format(Locale.ROOT, "%0" + TOTP_STELLEN + "d", wert);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("TOTP konnte nicht berechnet werden.", e);
        }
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

    private enum Dienst {
        KEYCLOAK,
        API
    }

    private enum Phase {
        VORBEREITUNG("Vorbereitung"),
        ADMIN_TOKEN("Token holen (Admin)"),
        ROLLE_LESEN("Rolle lesen"),
        BENUTZER_ANLEGEN("Benutzer anlegen"),
        CLIENT_ANLEGEN("Client anlegen"),
        PASSWORT_SETZEN("Passwort setzen"),
        PFLICHTAKTIONEN_SETZEN("Pflichtaktionen setzen"),
        ROLLE_ZUWEISEN("Rolle zuweisen"),
        TOKEN_HOLEN("Token holen"),
        GESCHUETZTER_AUFRUF("Geschützter Aufruf"),
        ZAEHLVERGLEICH("Dokumentzahlen vergleichen"),
        DATEI_LESEN("Datei lesen"),
        BENUTZER_LOESCHEN("Benutzer löschen"),
        CLIENT_LOESCHEN("Client löschen");

        private final String beschriftung;

        Phase(String beschriftung) {
            this.beschriftung = beschriftung;
        }
    }

    private static final class RestoreFehler extends IOException {
        private static final long serialVersionUID = 1L;

        private final Phase phase;
        private final Integer httpStatus;
        private final String code;
        private final Dienst dienst;
        private final String keycloakHinweis;
        private final String transportFehlerklasse;

        private RestoreFehler(Phase phase, Integer httpStatus, String code, Dienst dienst) {
            this(phase, httpStatus, code, dienst, null, null);
        }

        private RestoreFehler(Phase phase, Integer httpStatus, String code, Dienst dienst,
                              String transportFehlerklasse) {
            this(phase, httpStatus, code, dienst, null, transportFehlerklasse);
        }

        private RestoreFehler(Phase phase, Integer httpStatus, String code, Dienst dienst,
                              String keycloakHinweis, String transportFehlerklasse) {
            this.phase = phase;
            this.httpStatus = httpStatus;
            this.code = code;
            this.dienst = dienst;
            this.keycloakHinweis = keycloakHinweis;
            this.transportFehlerklasse = transportFehlerklasse;
        }

        private String diagnose() {
            String status = httpStatus == null ? "ohne HTTP-Antwort" : "HTTP-Status " + httpStatus;
            String fehlercode;
            if (dienst == Dienst.KEYCLOAK) {
                fehlercode = "Keycloak-Fehlercode «" + (code == null ? "nicht verfügbar" : code) + "»";
            } else if (dienst == Dienst.API) {
                fehlercode = "API-Fehlercode «" + (code == null ? "nicht verfügbar" : code) + "»";
            } else {
                fehlercode = "Fehlercode «nicht verfügbar»";
            }
            String transport = transportFehlerklasse == null ? ""
                    : ", Transportfehler «" + transportFehlerklasse + "»";
            String hinweis = keycloakHinweis == null ? ""
                    : ", Keycloak-Hinweis «" + keycloakHinweis + "»";
            return "Restore-Anmeldung fehlgeschlagen: Phase «" + phase.beschriftung + "», " + status + ", "
                    + fehlercode + hinweis + transport + ", Exit-Code 3.";
        }
    }

    private static String form(String wert) {
        return URLEncoder.encode(wert, StandardCharsets.UTF_8);
    }
}
