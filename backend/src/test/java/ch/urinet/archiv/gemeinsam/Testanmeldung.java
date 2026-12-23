package ch.urinet.archiv.gemeinsam;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import org.eclipse.microprofile.config.ConfigProvider;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.HttpCookie;
import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.Base64;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static io.restassured.RestAssured.given;

/**
 * Tokens der Testbenutzer aus {@code deploy/keycloak/realm-test.json} (nur Entwicklung und Tests): Passwort und TOTP
 * mit bekanntem Test-Secret über die Clients {@code archiv-test*}, die es nur im Test-Realm gibt.
 */
public final class Testanmeldung {

    public static final String PASSWORT = "Test-Passwort-1";
    public static final String OTP_SECRET = "urinet-archiv-test-otp-nur-lokal";
    private static final long TOTP_SCHRITT_MILLIS = 30_000;
    private static final long TOTP_MIN_RESTZEIT_MILLIS = 6_000; // 1 s Reserve vor dem nötigen 5-s-Puffer

    private record Token(String wert, long gueltigBis) {
    }

    private static final Map<String, Token> TOKENS = new ConcurrentHashMap<>();
    private static final Map<String, Object> ANMELDE_SPERREN = new ConcurrentHashMap<>();
    // Keycloak nimmt denselben TOTP-Code je Benutzer nur einmal an.
    private static final Map<String, Long> LETZTER_SCHRITT = new ConcurrentHashMap<>();

    private Testanmeldung() {
    }

    /** Benutzer-ID ({@code sub}) aus dem Token des Testbenutzers; so steht sie in {@code erstellt_von} und im Protokoll. */
    public static String sub(String benutzer) {
        String[] teile = token(benutzer).split("\\.");
        try {
            return new ObjectMapper().readTree(Base64.getUrlDecoder().decode(teile[1])).path("sub").asText();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Token über {@code archiv-test}; aus dem Cache, solange es noch mindestens 30 s gilt. */
    public static String token(String benutzer) {
        return token("archiv-test", benutzer);
    }

    public static String token(String client, String benutzer) {
        String schluessel = client + "/" + benutzer;
        String realmUrl = server();
        synchronized (anmeldeSperre(realmUrl, benutzer)) {
            Token token = TOKENS.get(schluessel);
            if (token == null || token.gueltigBis() < sekunden() + 30) {
                Response antwort = anmelden(realmUrl, client, benutzer, PASSWORT, OTP_SECRET);
                if (antwort.statusCode() != 200) {
                    throw new IllegalStateException("Anmeldung fehlgeschlagen für " + benutzer + ": "
                            + antwort.statusCode() + " (" + fehlergrund(antwort) + ")");
                }
                token = new Token(antwort.path("access_token"), sekunden() + antwort.<Integer>path("expires_in"));
                TOKENS.put(schluessel, token);
            }
            return token.wert();
        }
    }

    /** Test-Client mit synthetischer Passkey-Stufe; Browser-Anmeldung setzt das echte auth_time im Test-Realm. */
    public static String passkeyToken(String benutzer) {
        String realmUrl = server();
        synchronized (anmeldeSperre(realmUrl, benutzer)) {
            String schluessel = "passkey/" + benutzer;
            Token token = TOKENS.get(schluessel);
            if (token != null && token.gueltigBis() >= sekunden() + 30) return token.wert();
            try {
                HttpClient client = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).build();
                Map<String, String> cookies = new java.util.HashMap<>();
                String rueckruf = "https://example.invalid/callback";
                String url = realmUrl + "/protocol/openid-connect/auth?client_id=archiv-test"
                        + "&response_type=code&scope=openid&redirect_uri=" + enc(rueckruf);
                HttpResponse<String> seite = senden(client, cookies, HttpRequest.newBuilder(URI.create(url)).GET());
                seite = formular(client, cookies, seite, "password", Map.of("username", benutzer, "password", PASSWORT));
                String otp = totp(OTP_SECRET, freierSchritt(realmUrl + "/" + benutzer) * 30);
                seite = formular(client, cookies, seite, "otp", Map.of("otp", otp));
                String ziel = seite.headers().firstValue("location").orElseThrow();
                if (!ziel.startsWith(rueckruf + "?")) {
                    throw new IllegalStateException("Testanmeldung: unerwartete Weiterleitung");
                }
                String code = java.util.Arrays.stream(URI.create(ziel).getRawQuery().split("&"))
                        .filter(teil -> teil.startsWith("code=")).findFirst().orElseThrow().substring(5);
                Response antwort = given().formParam("grant_type", "authorization_code")
                        .formParam("client_id", "archiv-test").formParam("redirect_uri", rueckruf)
                        .formParam("code", URLDecoder.decode(code, StandardCharsets.UTF_8))
                        .post(realmUrl + "/protocol/openid-connect/token");
                if (antwort.statusCode() != 200) {
                    throw new IllegalStateException("Testanmeldung: Token-Endpunkt " + antwort.statusCode());
                }
                token = new Token(antwort.path("access_token"), sekunden() + antwort.<Integer>path("expires_in"));
                TOKENS.put(schluessel, token);
                return token.wert();
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(e);
            }
        }
    }

    private static HttpResponse<String> formular(HttpClient client, Map<String, String> cookies,
                                                 HttpResponse<String> seite, String feld, Map<String, String> werte)
            throws IOException, InterruptedException {
        if (seite.statusCode() != 200) {
            String pfad = seite.headers().firstValue("location").map(URI::create).map(URI::getPath).orElse("-");
            throw new IllegalStateException("Testanmeldung: Formular " + feld + " HTTP " + seite.statusCode()
                    + ", Weiterleitung " + pfad);
        }
        Matcher formen = Pattern.compile("(?is)<form\\b([^>]*)>(.*?)</form>").matcher(seite.body());
        while (formen.find()) {
            if (!formen.group(2).contains("name=\"" + feld + "\"")) continue;
            Matcher ziel = Pattern.compile("(?i)\\baction\\s*=\\s*['\"]([^'\"]*)['\"]").matcher(formen.group(1));
            if (!ziel.find()) throw new IllegalStateException("Testanmeldung: Formular ohne Ziel");
            Map<String, String> daten = new java.util.LinkedHashMap<>();
            Matcher inputs = Pattern.compile("(?i)<input\\b([^>]*)>").matcher(formen.group(2));
            while (inputs.find()) {
                Matcher attrs = Pattern.compile("(?i)\\b(type|name|value)\\s*=\\s*['\"]([^'\"]*)['\"]")
                        .matcher(inputs.group(1));
                Map<String, String> felder = new java.util.HashMap<>();
                while (attrs.find()) felder.put(attrs.group(1).toLowerCase(Locale.ROOT), attrs.group(2));
                if ("hidden".equalsIgnoreCase(felder.get("type")) && felder.containsKey("name")) {
                    daten.put(felder.get("name"), felder.getOrDefault("value", "").replace("&amp;", "&"));
                }
            }
            daten.putAll(werte);
            String body = daten.entrySet().stream().map(e -> enc(e.getKey()) + "=" + enc(e.getValue()))
                    .collect(java.util.stream.Collectors.joining("&"));
            URI adresse = seite.uri().resolve(ziel.group(1).replace("&amp;", "&"));
            return senden(client, cookies, HttpRequest.newBuilder(adresse)
                    .header("Content-Type", "application/x-www-form-urlencoded").POST(HttpRequest.BodyPublishers.ofString(body)));
        }
        throw new IllegalStateException("Testanmeldung: Formularfeld fehlt");
    }

    private static HttpResponse<String> senden(HttpClient client, Map<String, String> cookies, HttpRequest.Builder anfrage)
            throws IOException, InterruptedException {
        if (!cookies.isEmpty()) {
            anfrage.header("Cookie", cookies.entrySet().stream().map(e -> e.getKey() + "=" + e.getValue())
                    .collect(java.util.stream.Collectors.joining("; ")));
        }
        HttpResponse<String> antwort = client.send(anfrage.build(), HttpResponse.BodyHandlers.ofString());
        antwort.headers().allValues("set-cookie").stream().flatMap(c -> HttpCookie.parse(c).stream()).forEach(c -> {
            if (c.hasExpired()) cookies.remove(c.getName());
            else cookies.put(c.getName(), c.getValue());
        });
        return antwort;
    }

    private static String enc(String wert) {
        return URLEncoder.encode(wert, StandardCharsets.UTF_8);
    }

    static String fehlergrund(Response antwort) {
        String contentType = antwort.contentType();
        if (contentType == null || !contentType.toLowerCase(Locale.ROOT).startsWith("application/json")) {
            return "keine JSON-Fehlerantwort";
        }
        String beschreibung = antwort.jsonPath().getString("error_description");
        if ("Invalid user credentials".equals(beschreibung)) {
            return "ungültige Zugangsdaten oder TOTP";
        }
        if ("Account temporarily disabled, contact your administrator or try again later".equals(beschreibung)) {
            return "Testkonto vorübergehend gesperrt";
        }
        return "nicht klassifizierter Keycloak-Fehler";
    }

    public static Response anmelden(String benutzer, boolean mitTotp) {
        return anmelden(server(), "archiv-test", benutzer, PASSWORT, mitTotp ? OTP_SECRET : null);
    }

    /** Password Grant; mit {@code otpSecret} zusätzlich der aktuelle TOTP-Code (wartet, falls er schon benutzt ist). */
    public static Response anmelden(String realmUrl, String client, String benutzer, String passwort, String otpSecret) {
        RequestSpecification anfrage = given().formParam("grant_type", "password")
                .formParam("client_id", client)
                .formParam("username", benutzer)
                .formParam("password", passwort);
        if (otpSecret == null) {
            return anfrage.when().post(realmUrl + "/protocol/openid-connect/token");
        }
        synchronized (anmeldeSperre(realmUrl, benutzer)) {
            anfrage = anfrage.formParam("totp", totp(otpSecret, freierSchritt(realmUrl + "/" + benutzer) * 30));
            return anfrage.when().post(realmUrl + "/protocol/openid-connect/token");
        }
    }

    /** RFC 6238 mit HmacSHA1, 30 s, 6 Stellen; Keycloak verwendet die UTF-8-Bytes des Secrets als Schlüssel. */
    public static String totp(String secret, long sekunden) {
        try {
            Mac mac = Mac.getInstance("HmacSHA1");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA1"));
            byte[] hash = mac.doFinal(ByteBuffer.allocate(8).putLong(sekunden / 30).array());
            int versatz = hash[hash.length - 1] & 0x0f;
            int wert = (ByteBuffer.wrap(hash, versatz, 4).getInt() & 0x7fffffff) % 1_000_000;
            return String.format(Locale.ROOT, "%06d", wert);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    private static long freierSchritt(String benutzer) {
        while (true) {
            long jetztMillis = System.currentTimeMillis();
            long schritt = Math.floorDiv(jetztMillis, TOTP_SCHRITT_MILLIS);
            long restzeitMillis = TOTP_SCHRITT_MILLIS - Math.floorMod(jetztMillis, TOTP_SCHRITT_MILLIS);
            long wartezeitMillis = wartezeitBisSicheremSchritt(jetztMillis);
            if (Long.valueOf(schritt).equals(LETZTER_SCHRITT.get(benutzer))) {
                wartezeitMillis = Math.max(wartezeitMillis, restzeitMillis + 100);
            }
            if (wartezeitMillis == 0) {
                LETZTER_SCHRITT.put(benutzer, schritt);
                return schritt;
            }
            try {
                Thread.sleep(wartezeitMillis);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(e);
            }
        }
    }

    private static Object anmeldeSperre(String realmUrl, String benutzer) {
        return ANMELDE_SPERREN.computeIfAbsent(realmUrl + "/" + benutzer, ignoriert -> new Object());
    }

    static long wartezeitBisSicheremSchritt(long jetztMillis) {
        long restzeitMillis = TOTP_SCHRITT_MILLIS - Math.floorMod(jetztMillis, TOTP_SCHRITT_MILLIS);
        return restzeitMillis < TOTP_MIN_RESTZEIT_MILLIS ? restzeitMillis + 100 : 0;
    }

    private static long sekunden() {
        return System.currentTimeMillis() / 1000;
    }

    private static String server() {
        return ConfigProvider.getConfig().getValue("quarkus.oidc.auth-server-url", String.class);
    }
}
