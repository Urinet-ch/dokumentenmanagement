package ch.urinet.archiv.sicherheit;

import ch.urinet.archiv.benutzer.adapter.out.keycloak.KeycloakAdminAdapter;
import ch.urinet.archiv.benutzer.application.DienstkontoAlarm;
import ch.urinet.archiv.benutzer.application.IdentitaetsDienst;
import ch.urinet.archiv.benutzer.application.IdentitaetsDienst.Aenderung;
import ch.urinet.archiv.benutzer.application.IdentitaetsDienst.KonfliktException;
import ch.urinet.archiv.benutzer.application.IdentitaetsDienst.Neuanlage;
import ch.urinet.archiv.gemeinsam.Testanmeldung;
import ch.urinet.archiv.mandant.MandantBucketAttrappe;
import ch.urinet.archiv.mandant.application.MandantProvisionierung;
import ch.urinet.archiv.sicherheit.application.TokenWiderruf;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.agroal.api.AgroalDataSource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import jakarta.inject.Inject;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.TestMethodOrder;

import java.net.HttpCookie;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Req 2.1 gegen den in Keycloak importierten Realm-Export (Stufe A und B): ohne Passkey oder TOTP kein Token über
 * irgendeinen Client oder Ablauf, und die API nimmt nur Tokens mit Audience {@code archiv-api} an. Gegenprobe:
 * {@code mvn verify -Dtest=RealmExportKeycloakTest -Darchiv.realm-export=<alter Export>} muss rot werden.
 */
@Tag("start-5")
@QuarkusTest
@TestProfile(RealmExportKeycloakTest.MitExport.class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class RealmExportKeycloakTest {

    public static class MitExport implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of("quarkus.keycloak.devservices.enabled", "false",
                    "quarkus.compose.devservices.enabled", "false",
                    "archiv.ablage.stub", "true",
                    "quarkus.s3.aws.credentials.type", "anonymous",
                    "quarkus.s3.endpoint-override", "http://127.0.0.1:1",
                    "archiv.verwaltung.step-up-gueltigkeit", "PT1M");
        }

        @Override
        public Set<Class<?>> getEnabledAlternatives() {
            return Set.of(MandantBucketAttrappe.class);
        }

        @Override
        public List<TestResourceEntry> testResources() {
            return List.of(new TestResourceEntry(ExportKeycloak.class));
        }
    }

    private static final String REALM = "/admin/realms/urinet-archiv";
    private static final String PASSWORT = "Probe-Passwort-1";
    // Pfad unter /api/, den es nie geben wird: angemeldet ergibt immer 404
    private static final String PROBE_PFAD = "/api/v1/anmeldung-probe";
    private static final String ZUGANG_PROBE_PFAD = "/api/v1/mandant/einstellungen";

    private String admin;

    @Inject
    AgroalDataSource datenbank;

    @Inject
    MandantProvisionierung provisionierung;

    @Inject
    TokenWiderruf tokenWiderruf;

    @Inject
    ObjectMapper json;

    @Inject
    DienstkontoAlarm dienstkontoAlarm;

    @Test
    @Order(9)
    void zugangZuruecksetzenUndReaktivierenWiderrufenAlteZugaengeUndErlaubenNeueEinrichtung() throws Exception {
        KeycloakAdminAdapter verwaltung = keycloakAdminAdapter();
        for (boolean reaktivierung : List.of(false, true)) {
            String name = "zugang-" + (reaktivierung ? "reaktiv" : "reset") + "-"
                    + UUID.randomUUID().toString().substring(0, 8);
            importieren(Map.of("ifResourceExists", "SKIP", "users", List.of(benutzer(name, true))));
            String id = adminGet(REALM + "/users?exact=true&username={name}", name).path("[0].id");
            try {
                Map<String, Object> inhaberRolle = adminGet(REALM + "/roles/inhaber").as(Map.class);
                given().auth().oauth2(admin).contentType(ContentType.JSON).body(List.of(inhaberRolle))
                        .post(ExportKeycloak.basisUrl + REALM + "/users/" + id + "/role-mappings/realm")
                        .then().statusCode(204);
                given().auth().oauth2(admin).contentType(ContentType.JSON)
                        .body(Map.of("identityProvider", "google", "userId", "google-" + name, "userName", name))
                        .post(ExportKeycloak.basisUrl + REALM + "/users/" + id + "/federated-identity/google")
                        .then().statusCode(204);
                PwaBrowser browser = new PwaBrowser(pwaRueckruf());
                PwaBrowser.Anmeldung vorher = browser.anmeldenAls(name, PASSWORT);
                assertThat(given().auth().oauth2(vorher.accessToken()).get(ZUGANG_PROBE_PFAD).statusCode()).isEqualTo(200);
                if (reaktivierung) {
                    adminPut("/users/" + id, Map.of("enabled", false));
                }

                verwaltung.zugangErneuern("urinet", id, Set.of(IdentitaetsDienst.ErforderlicheAktion.UPDATE_PASSWORD,
                        IdentitaetsDienst.ErforderlicheAktion.CONFIGURE_TOTP), java.time.Duration.ofHours(1));
                Instant widerruf = Instant.ofEpochSecond(vorher.claims().path("iat").asLong() + 1);
                tokenWiderruf.setzen(id, widerruf);

                assertThat(given().auth().oauth2(vorher.accessToken()).get(ZUGANG_PROBE_PFAD).statusCode()).isEqualTo(401);
                assertThat(adminGet(REALM + "/users/{id}/credentials", id).jsonPath().getList("$")).isEmpty();
                assertThat(adminGet(REALM + "/users/{id}/federated-identity", id).jsonPath().getList("$")).isEmpty();
                assertThat(adminGet(REALM + "/users/{id}", id).jsonPath().getList("requiredActions"))
                        .contains("UPDATE_PASSWORD", "CONFIGURE_TOTP");
                assertThat(Testanmeldung.anmelden(realmUrl(), "archiv-test-oidc", name, PASSWORT,
                        Testanmeldung.OTP_SECRET).statusCode()).isNotEqualTo(200);
                assertThat(given().formParam("grant_type", "refresh_token").formParam("client_id", "archiv-pwa")
                        .formParam("refresh_token", vorher.refreshToken())
                        .post(realmUrl() + "/protocol/openid-connect/token").statusCode()).isNotEqualTo(200);

                long alteTokenSekunde = vorher.claims().path("iat").asLong();
                while (Instant.now().getEpochSecond() <= alteTokenSekunde) {
                    Thread.sleep(25);
                }
                String neuesPasswort = "Neue-Probe-" + UUID.randomUUID();
                importieren(Map.of("ifResourceExists", "OVERWRITE",
                        "users", List.of(benutzer(name, true, neuesPasswort))));
                id = adminGet(REALM + "/users?exact=true&username={name}", name).path("[0].id");
                Map<String, Object> inhaberRolleNachEinrichtung = adminGet(REALM + "/roles/inhaber").as(Map.class);
                given().auth().oauth2(admin).contentType(ContentType.JSON).body(List.of(inhaberRolleNachEinrichtung))
                        .post(ExportKeycloak.basisUrl + REALM + "/users/" + id + "/role-mappings/realm")
                        .then().statusCode(204);
                PwaBrowser.Anmeldung danach = new PwaBrowser(pwaRueckruf()).anmeldenAls(name, neuesPasswort);
                assertThat(given().auth().oauth2(danach.accessToken()).get(ZUGANG_PROBE_PFAD).statusCode()).isEqualTo(200);
            } finally {
                loeschenFallsVorhanden("/users/" + id);
            }
        }
    }

    @BeforeAll
    void vorbereiten() throws SQLException {
        admin = given().formParam("grant_type", "password").formParam("client_id", "admin-cli")
                .formParam("username", ExportKeycloak.ADMIN).formParam("password", ExportKeycloak.ADMIN_PASSWORT)
                .post(ExportKeycloak.basisUrl + "/realms/master/protocol/openid-connect/token").path("access_token");
        try (Connection verbindung = datenbank.getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(
                     "select 1 from public.mandant where code = 'urinet' and aktiv");
             ResultSet zeile = abfrage.executeQuery()) {
            if (!zeile.next()) {
                provisionierung.anlegen("urinet", null, null);
            }
        }
        // Getrennte PWA-Benutzer vermeiden TOTP-Wiederholungen zwischen den Tests.
        // Benutzer und Probe-Clients entstehen erst nach dem Import, wie es ein Administrator täte.
        importieren(Map.of("ifResourceExists", "SKIP",
                "users", List.of(benutzer("ohne-totp", false), benutzer("mit-totp-1", true),
                        benutzer("mit-totp-2", true), benutzer("step-up", true),
                        benutzer("pwa-offline", true), benutzer("pwa-consent", true),
                        benutzer("pwa-abmeldung", true), benutzer("pwa-widerruf", true),
                        benutzer("pwa-abgelaufen", true)),
                "clients", List.of(probeClient("probe-fremd", false), probeClient("probe-mit-audience", true))));
        Map<String, Object> standardRolle = adminGet(REALM + "/roles/default-roles-urinet-archiv").as(Map.class);
        for (String name : List.of("step-up", "mit-totp-1", "pwa-offline", "pwa-consent",
                "pwa-abmeldung", "pwa-widerruf", "pwa-abgelaufen")) {
            String benutzer = adminGet(REALM + "/users?exact=true&username=" + name).path("[0].id");
            given().auth().oauth2(admin).contentType(ContentType.JSON).body(List.of(standardRolle))
                    .post(ExportKeycloak.basisUrl + REALM + "/users/{id}/role-mappings/realm", benutzer)
                    .then().statusCode(204);
        }
        Map<String, Object> inhaberRolle = adminGet(REALM + "/roles/inhaber").as(Map.class);
        for (String name : List.of("step-up", "pwa-offline", "pwa-abmeldung", "pwa-widerruf", "pwa-abgelaufen")) {
            String benutzer = adminGet(REALM + "/users?exact=true&username=" + name).path("[0].id");
            given().auth().oauth2(admin).contentType(ContentType.JSON).body(List.of(inhaberRolle))
                    .post(ExportKeycloak.basisUrl + REALM + "/users/" + benutzer + "/role-mappings/realm")
                    .then().statusCode(204);
        }
        // Ohne offene Pflichtaktion: geprüft wird die Flow-Bindung, nicht CONFIGURE_TOTP als Standardaktion
        String id = adminGet(REALM + "/users?exact=true&username=ohne-totp").path("[0].id");
        given().auth().oauth2(admin).contentType(ContentType.JSON).body(Map.of("requiredActions", List.of()))
                .put(ExportKeycloak.basisUrl + REALM + "/users/" + id).then().statusCode(204);
    }

    @Test
    @Tag("spec-01")
    @Tag("req-2.1")
    void pwaAnmeldungPrueftDieRuecksprungadresse() throws Exception {
        URI erlaubt = URI.create(pwaRueckruf());
        URI andere = new URI(erlaubt.getScheme(), null, erlaubt.getHost() + ".invalid",
                erlaubt.getPort(), erlaubt.getPath(), null, null);

        assertThat(new PwaBrowser(erlaubt.toString()).scopeAnfordern("openid").statusCode()).isEqualTo(200);
        HttpResponse<String> antwort = new PwaBrowser(andere.toString()).scopeAnfordern("openid");
        assertThat(antwort.statusCode()).isEqualTo(400);
        // Fehlerseite statt Anmeldeformular; der Parametername ist unabhängig von der Sprache der Seite
        assertThat(antwort.body()).contains("data-page-id=\"login-error\"", "redirect_uri");
        assertThat(antwort.headers().firstValue("location")).isEmpty();
    }

    @Test
    @Tag("spec-01")
    @Tag("teilnachweis-2.1")
    void pwaAnmeldungPrueftUrsprungUndSchema() throws Exception {
        URI erlaubt = URI.create(pwaRueckruf());
        URI andererUrsprung = new URI(erlaubt.getScheme(), null, erlaubt.getHost(),
                erlaubt.getPort() + 1, erlaubt.getPath(), null, null);
        String anderesSchema = erlaubt.getScheme().equals("http") ? "https" : "http";
        URI anderesProtokoll = new URI(anderesSchema, null, erlaubt.getHost(),
                erlaubt.getPort(), erlaubt.getPath(), null, null);
        assertThat(new PwaBrowser(erlaubt.toString()).scopeAnfordern("openid").statusCode()).isEqualTo(200);
        for (URI adresse : List.of(andererUrsprung, anderesProtokoll)) {
            HttpResponse<String> antwort = new PwaBrowser(adresse.toString()).scopeAnfordern("openid");
            assertThat(antwort.statusCode()).isEqualTo(400);
            assertThat(antwort.body()).contains("data-page-id=\"login-error\"");
            assertThat(antwort.headers().firstValue("location")).isEmpty();
        }
    }

    @Test
    @Tag("spec-01")
    @Tag("teilnachweis-2.1")
    @Tag("spec-13")
    @Tag("req-5.2")
    @Tag("mf-06")
    void ungueltigeAnmeldungenZeigenDieselbeRueckmeldung() throws Exception {
        HttpResponse<String> bekannt = new PwaBrowser(pwaRueckruf())
                .nurPasswort("mit-totp-2", "Falsches-Probe-Passwort");
        HttpResponse<String> unbekannt = new PwaBrowser(pwaRueckruf())
                .nurPasswort("unbekannt-" + UUID.randomUUID(), "Falsches-Probe-Passwort");
        for (HttpResponse<String> antwort : List.of(bekannt, unbekannt)) {
            assertThat(antwort.statusCode()).isEqualTo(200);
            assertThat(antwort.body()).contains("Ungültiger Benutzername oder Passwort.")
                    .doesNotContain("name=\"otp\"");
            assertThat(antwort.headers().firstValue("location")).isEmpty();
        }
    }

    @Test
    @Order(1)
    void positivkontrolleMitEingebautemDirectGrant() {
        String eingebaut = null;
        for (Map<String, Object> flow : adminGet(REALM + "/authentication/flows").jsonPath().<Map<String, Object>>getList("$")) {
            if ("direct grant".equals(flow.get("alias"))) {
                eingebaut = (String) flow.get("id");
            }
        }
        assertThat(eingebaut).as("eingebauter Ablauf «direct grant»").isNotNull();
        Map<String, Object> client = new HashMap<>(probeClient("probe-override", false));
        client.put("authenticationFlowBindingOverrides", Map.of("direct_grant", eingebaut));
        importieren(Map.of("ifResourceExists", "SKIP", "clients", List.of(client)));
        try {
            // Der Test erkennt ein Token, wo es eines gibt, und die Prüfung je Client schlägt an
            Response antwort = Testanmeldung.anmelden(realmUrl(), "probe-override", "ohne-totp", PASSWORT, null);
            assertThat(antwort.statusCode()).isEqualTo(200);
            assertThat(ungeschuetzteClients()).containsExactly("probe-override");
        } finally {
            loeschen("/clients/" + clientId("probe-override"));
        }
    }

    @Test
    @Order(2)
    void jedeFlowBindungVerlangtTotpOderPasskey() {
        Map<String, Object> realm = adminGet(REALM).as(Map.class);
        List<Map<String, Object>> browser = schritte((String) realm.get("browserFlow"));
        assertThat(browser).hasSize(12);
        for (int position : List.of(3, 7, 10)) {
            assertThat(browser.get(position).get("authenticationConfig")).isInstanceOf(String.class);
        }
        Map<String, String> stufe1 = adminGet(REALM + "/authentication/config/{id}",
                browser.get(3).get("authenticationConfig")).path("config");
        Map<String, String> bedingung = adminGet(REALM + "/authentication/config/{id}",
                browser.get(7).get("authenticationConfig")).path("config");
        Map<String, String> stufe2 = adminGet(REALM + "/authentication/config/{id}",
                browser.get(10).get("authenticationConfig")).path("config");
        assertThat(OtpPruefung.passkeyStepUp(browser, bedingung, stufe1, stufe2)).isTrue();
        for (String bindung : List.of("directGrantFlow", "resetCredentialsFlow")) {
            String alias = (String) realm.get(bindung);
            assertThat(OtpPruefung.otpOhneBedingung(schritte(alias))).as(bindung + " = " + alias).isTrue();
        }
    }

    @Test
    @Order(2)
    void passkeyEinstellungenUndKontoScopeWerdenImportiert() {
        Map<String, Object> realm = adminGet(REALM).as(Map.class);
        assertThat(realm).containsEntry("webAuthnPolicyPasswordlessRpId", "localhost")
                .containsEntry("webAuthnPolicyPasswordlessAttestationConveyancePreference", "none")
                .containsEntry("webAuthnPolicyPasswordlessResidentKey", "required")
                .containsEntry("webAuthnPolicyPasswordlessUserVerificationRequirement", "required")
                .containsEntry("webAuthnPolicyPasswordlessPasskeysEnabled", true)
                .containsEntry("webAuthnPolicyPasswordlessMediation", "conditional");
        List<String> kontoRollen = adminGet(REALM + "/clients/{id}/scope-mappings/clients/{account}",
                clientId("account-console"), clientId("account")).jsonPath().getList("name");
        assertThat(kontoRollen).containsExactlyInAnyOrder("manage-account", "view-profile");
        for (String alias : List.of("webauthn-register-passwordless", "delete_credential")) {
            Response aktion = adminGet(REALM + "/authentication/required-actions/{alias}", alias);
            assertThat(aktion.jsonPath().getBoolean("enabled")).isTrue();
            assertThat(aktion.jsonPath().getBoolean("defaultAction")).isFalse();
        }
    }

    @Test
    @Order(2)
    void keinClientUeberschreibtDieFlowBindung() {
        assertThat(ungeschuetzteClients()).isEmpty();
    }

    @Test
    @Order(2)
    void googleProviderWirdMitTestSecretImportiert() {
        Map<String, Object> google = adminGet(REALM + "/identity-provider/instances/google").as(Map.class);
        assertThat(google.get("alias")).isEqualTo("google");
        assertThat(google.get("providerId")).isEqualTo("google");
        assertThat(google.get("enabled")).isEqualTo(false);
        assertThat(google.get("trustEmail")).isEqualTo(false);
        assertThat(google.get("storeToken")).isEqualTo(false);
        assertThat(google.get("firstBrokerLoginFlowAlias")).isEqualTo("google-nur-verknuepft");
        assertThat(google.get("postBrokerLoginFlowAlias")).isEqualTo("google-totp-pflicht");
        Map<String, String> googleConfig = (Map<String, String>) google.get("config");
        assertThat(googleConfig.get("syncMode")).isEqualTo("IMPORT");
        assertThat(googleConfig.get("clientId")).isEqualTo("synthetische-google-client-id.apps.test");
        assertThat(googleConfig.get("clientSecret")).isEqualTo("**********");
        Object mappers = google.get("mappers");
        assertThat(mappers == null || mappers.equals(List.of())).isTrue();
        assertThat(identityProvider()).containsExactlyInAnyOrder("google", "archiv-test-oidc");
        String oidcProviderId = adminGet(REALM + "/identity-provider/instances/archiv-test-oidc").path("providerId");
        assertThat(oidcProviderId).isEqualTo("oidc");
    }

    @Test
    @Order(2)
    void pwaAdressenWerdenAusDerKonfigurationImportiert() {
        Response pwa = adminGet(REALM + "/clients/{id}", clientId("archiv-pwa"));
        assertThat(pwa.jsonPath().<String>getList("redirectUris"))
                .containsExactly(ExportKeycloak.PWA_TEST_URL + "/anmeldung");
        assertThat(pwa.jsonPath().<String>getList("webOrigins"))
                .containsExactly(ExportKeycloak.PWA_TEST_URL);
        assertThat(pwa.jsonPath().getString("attributes.'post.logout.redirect.uris'"))
                .isEqualTo(ExportKeycloak.PWA_TEST_URL + "/");
    }

    @Test
    @Order(2)
    void pwaClientScopesSindFestgelegt() {
        String client = clientId("archiv-pwa");
        assertThat(adminGet(REALM + "/clients/{id}/default-client-scopes", client)
                .jsonPath().<String>getList("name"))
                .containsExactlyInAnyOrder("web-origins", "acr", "profile", "roles", "basic", "email");
        assertThat(adminGet(REALM + "/clients/{id}/optional-client-scopes", client)
                .jsonPath().<String>getList("name")).doesNotContain("offline_access");
    }

    @Test
    @Order(2)
    void verknuepfungIstNichtTeilDerBenutzerrolleUndEreignisseSindAktiv() {
        List<Map<String, Object>> composites = adminGet(
                REALM + "/clients/{id}/roles/manage-account/composites", clientId("account"))
                .jsonPath().getList("$");
        assertThat(composites).noneMatch(role -> "manage-account-links".equals(role.get("name")));

        Map<String, Object> realm = adminGet(REALM).as(Map.class);
        assertThat(realm.get("eventsEnabled")).isEqualTo(true);
        assertThat(realm.get("adminEventsEnabled")).isEqualTo(true);
        assertThat(realm.get("adminEventsDetailsEnabled")).isEqualTo(false);
        assertThat(realm.get("eventsExpiration")).isEqualTo(34560000);
        assertThat(((Map<String, Object>) realm.get("attributes")).get("adminEventsExpiration")).isEqualTo("34560000");
        assertThat(realm.get("accessTokenLifespan")).isEqualTo(300);
        assertThat(realm.get("revokeRefreshToken")).isEqualTo(true);
        assertThat(realm.get("refreshTokenMaxReuse")).isEqualTo(0);
        assertThat(realm.get("offlineSessionIdleTimeout")).isEqualTo(1800);
        assertThat(realm.get("offlineSessionMaxLifespanEnabled")).isEqualTo(true);
        assertThat(realm.get("offlineSessionMaxLifespan")).isEqualTo(2592000);
        assertThat(realm.get("actionTokenGeneratedByAdminLifespan")).isEqualTo(86400);
        assertThat(realm.get("passwordPolicy")).isEqualTo(
                "length(12) and notUsername and notEmail and passwordBlacklist(haeufige-passwoerter.txt)");
        assertThat((List<String>) realm.get("enabledEventTypes"))
                .contains("LOGIN", "LOGIN_ERROR", "LOGOUT", "CODE_TO_TOKEN", "REFRESH_TOKEN_ERROR",
                        "IDENTITY_PROVIDER_LOGIN", "IDENTITY_PROVIDER_LOGIN_ERROR",
                        "IDENTITY_PROVIDER_FIRST_LOGIN_ERROR", "FEDERATED_IDENTITY_LINK",
                        "REMOVE_FEDERATED_IDENTITY", "UPDATE_CREDENTIAL", "REMOVE_CREDENTIAL",
                        "UPDATE_TOTP", "REMOVE_TOTP");
    }

    @Test
    @Order(2)
    @Tag("req-5.2")
    @Tag("mf-07")
    void verwaltungDienstkontoHatNurVorgeseheneRechte() throws Exception {
        String client = clientId("archiv-verwaltung");
        String konto = adminGet(REALM + "/clients/{id}/service-account-user", client).path("id");
        String realmManagement = clientId("realm-management");
        List<String> rollen = adminGet(REALM + "/users/{user}/role-mappings/clients/{client}", konto, realmManagement)
                .jsonPath().getList("name");
        assertThat(rollen).containsExactlyInAnyOrder("query-users", "view-users", "manage-users");
        assertThat(adminGet(REALM + "/users/{user}/role-mappings/realm", konto).jsonPath().<String>getList("name"))
                .doesNotContain("realm-admin");

        String testSecret = adminGet(REALM + "/clients/{id}/client-secret", client).path("value");
        assertThat(testSecret != null && !testSecret.isBlank() && !testSecret.contains("${")).isTrue();
        String token = given().formParam("grant_type", "client_credentials")
                .formParam("client_id", "archiv-verwaltung")
                .formParam("client_secret", testSecret)
                .post(realmUrl() + "/protocol/openid-connect/token")
                .then().statusCode(200).extract().path("access_token");
        JsonNode claims = new ObjectMapper().readTree(Base64.getUrlDecoder().decode(token.split("\\.")[1]));
        assertThat(claims.path("scope").asText()).contains("kc-admin-api");
        assertThat(claims.path("resource_access").path("realm-management").path("roles").toString())
                .contains("query-users", "view-users", "manage-users")
                .doesNotContain("realm-admin", "manage-realm", "manage-clients", "impersonation");
        given().auth().oauth2(token).get(ExportKeycloak.basisUrl + REALM + "/users?max=1").then().statusCode(200);
        given().auth().oauth2(token).get(ExportKeycloak.basisUrl + REALM + "/clients").then().statusCode(403);
        String user = adminGet(REALM + "/users?exact=true&username=step-up").path("[0].id");
        given().auth().oauth2(token).get(ExportKeycloak.basisUrl + REALM + "/users/{id}/consents", user)
                .then().statusCode(200);
    }

    @Test
    @Order(3)
    void inhaberTokensSindAufJeEinenMandantenGebunden() throws Exception {
        Map<String, Object> urinetBenutzer = new HashMap<>(benutzer("inhaber-token-urinet", true));
        urinetBenutzer.put("realmRoles", List.of("inhaber", "default-roles-urinet-archiv"));
        Map<String, Object> privatBenutzer = new HashMap<>(benutzer("inhaber-token-privat", true));
        privatBenutzer.put("attributes", Map.of("mandant", List.of("fabian-aschwanden")));
        privatBenutzer.put("realmRoles", List.of("inhaber", "default-roles-urinet-archiv"));
        importieren(Map.of("ifResourceExists", "FAIL", "users", List.of(urinetBenutzer, privatBenutzer)));
        String urinetId = adminGet(REALM + "/users?exact=true&username=inhaber-token-urinet").path("[0].id");
        String privatId = adminGet(REALM + "/users?exact=true&username=inhaber-token-privat").path("[0].id");

        try {
            JsonNode urinet = new PwaBrowser(pwaRueckruf())
                    .anmeldenAls("inhaber-token-urinet", PASSWORT).claims();
            JsonNode privat = new PwaBrowser(pwaRueckruf())
                    .anmeldenAls("inhaber-token-privat", PASSWORT).claims();
            assertThat(urinet.path("mandant").asText()).isEqualTo("urinet");
            assertThat(privat.path("mandant").asText()).isEqualTo("fabian-aschwanden");
            assertThat(urinet.path("realm_access").path("roles").toString()).contains("inhaber");
            assertThat(privat.path("realm_access").path("roles").toString()).contains("inhaber");
        } finally {
            loeschenFallsVorhanden("/users/" + urinetId);
            loeschenFallsVorhanden("/users/" + privatId);
        }
    }

    @Test
    @Order(2)
    void eingeschraenkterScopeErhaeltTokenRollenFuerAlleTestkonten() throws Exception {
        JsonNode testRealm = json.readTree(Path.of("../deploy/keycloak/realm-test.json").toFile());
        List<JsonNode> testkonten = new ArrayList<>();
        testRealm.path("users").forEach(konto -> {
            if (!konto.has("serviceAccountClientId")) {
                testkonten.add(konto);
            }
        });
        assertThat(testkonten).isNotEmpty();
        String pwa = clientId("archiv-pwa");
        String verwaltung = clientId("archiv-verwaltung");
        Map<String, Object> pwaClient = adminGet(REALM + "/clients/{id}", pwa).as(Map.class);
        Map<String, Object> verwaltungsClient = adminGet(REALM + "/clients/{id}", verwaltung).as(Map.class);
        assertThat(pwaClient.get("fullScopeAllowed")).isEqualTo(false);
        assertThat(verwaltungsClient.get("fullScopeAllowed")).isEqualTo(false);
        String secret = adminGet(REALM + "/clients/{id}/client-secret", verwaltung).path("value");
        List<String> benutzerIds = new ArrayList<>();
        try {
            List<Map<String, Object>> importKonten = testkonten.stream()
                    .map(konto -> json.convertValue(konto, new TypeReference<Map<String, Object>>() { }))
                    .toList();
            importieren(Map.of("ifResourceExists", "FAIL", "users", importKonten));
            for (JsonNode konto : testkonten) {
                benutzerIds.add(adminGet(REALM + "/users?exact=true&username={name}",
                        konto.path("username").asText()).path("[0].id"));
            }
            pwaClient.put("fullScopeAllowed", true);
            verwaltungsClient.put("fullScopeAllowed", true);
            adminPut("/clients/" + pwa, pwaClient);
            adminPut("/clients/" + verwaltung, verwaltungsClient);

            Map<String, PwaBrowser.Anmeldung> vorher = new HashMap<>();
            String rueckruf = pwaRueckruf();
            for (JsonNode konto : testkonten) {
                String name = konto.path("username").asText();
                vorher.put(name, new PwaBrowser(rueckruf).anmeldenAls(name, "Test-Passwort-1"));
            }
            JsonNode dienstVorher = dienstkontoClaims(secret);

            pwaClient.put("fullScopeAllowed", false);
            verwaltungsClient.put("fullScopeAllowed", false);
            adminPut("/clients/" + pwa, pwaClient);
            adminPut("/clients/" + verwaltung, verwaltungsClient);
            for (JsonNode konto : testkonten) {
                String name = konto.path("username").asText();
                PwaBrowser.Anmeldung anmeldung = vorher.get(name);
                Response erneuert = given().formParam("grant_type", "refresh_token")
                        .formParam("client_id", "archiv-pwa").formParam("refresh_token", anmeldung.refreshToken())
                        .post(realmUrl() + "/protocol/openid-connect/token")
                        .then().statusCode(200).extract().response();
                assertThat(rollenClaims(jwtClaims(erneuert.path("access_token"))))
                        .as("Access-Token: %s", name).isEqualTo(rollenClaims(anmeldung.claims()));
                assertThat(rollenClaims(jwtClaims(erneuert.path("id_token"))))
                        .as("ID-Token: %s", name).isEqualTo(rollenClaims(jwtClaims(anmeldung.idToken())));
                for (JsonNode rolle : konto.path("realmRoles")) {
                    assertThat(rollenClaims(anmeldung.claims()).getOrDefault("realm", Set.of()))
                            .as("Rolle %s für %s", rolle.asText(), name).contains(rolle.asText());
                }
            }
            assertThat(rollenClaims(dienstkontoClaims(secret))).as("Dienstkonto")
                    .isEqualTo(rollenClaims(dienstVorher));
        } finally {
            pwaClient.put("fullScopeAllowed", false);
            verwaltungsClient.put("fullScopeAllowed", false);
            adminPut("/clients/" + pwa, pwaClient);
            adminPut("/clients/" + verwaltung, verwaltungsClient);
            for (String id : benutzerIds) {
                loeschenFallsVorhanden("/users/" + id);
            }
        }
    }

    private JsonNode dienstkontoClaims(String secret) throws Exception {
        String token = given().formParam("grant_type", "client_credentials")
                .formParam("client_id", "archiv-verwaltung").formParam("client_secret", secret)
                .post(realmUrl() + "/protocol/openid-connect/token")
                .then().statusCode(200).extract().path("access_token");
        return jwtClaims(token);
    }

    private static Map<String, Set<String>> rollenClaims(JsonNode claims) {
        Map<String, Set<String>> rollen = new HashMap<>();
        rollen.put("realm", rollenMenge(claims.path("realm_access").path("roles")));
        claims.path("resource_access").properties().forEach(e ->
                rollen.put(e.getKey(), rollenMenge(e.getValue().path("roles"))));
        return rollen;
    }

    private static Set<String> rollenMenge(JsonNode rollen) {
        Set<String> menge = new TreeSet<>();
        rollen.forEach(rolle -> menge.add(rolle.asText()));
        return menge;
    }

    @Test
    @Order(2)
    @Tag("spec-06")
    @Tag("req-5.2")
    void verwaltungDienstkontoKannKeineFremdenClientZugaengeLesen() {
        String client = clientId("archiv-verwaltung");
        String testSecret = adminGet(REALM + "/clients/{id}/client-secret", client).path("value");
        String token = given().formParam("grant_type", "client_credentials")
                .formParam("client_id", "archiv-verwaltung")
                .formParam("client_secret", testSecret)
                .post(realmUrl() + "/protocol/openid-connect/token")
                .then().statusCode(200).extract().path("access_token");
        given().auth().oauth2(token)
                .get(ExportKeycloak.basisUrl + REALM + "/clients/{id}/client-secret", clientId("archiv-api"))
                .then().statusCode(403);
    }

    @Test
    @Order(2)
    void einladungOhnePasswortErreichtMailpit() throws Exception {
        assertThat(adminGet(REALM).jsonPath().getString("emailTheme")).isEqualTo("urinet-archiv");
        assertThat(adminGet(REALM).jsonPath().getString("loginTheme")).isEqualTo("urinet-archiv");
        String name = "einladung-test";
        Map<String, Object> benutzer = Map.of("username", name, "enabled", true,
                "email", "einladung@example.invalid", "firstName", "Probe", "lastName", "Einladung",
                "attributes", Map.of("mandant", List.of("urinet")));
        given().auth().oauth2(admin).contentType(ContentType.JSON).body(benutzer)
                .post(ExportKeycloak.basisUrl + REALM + "/users").then().statusCode(201);
        String id = adminGet(REALM + "/users?exact=true&username={name}", name).path("[0].id");
        try {
            keycloakAdminAdapter().zugangErneuern("urinet", id,
                    Set.of(IdentitaetsDienst.ErforderlicheAktion.VERIFY_EMAIL,
                            IdentitaetsDienst.ErforderlicheAktion.UPDATE_PASSWORD,
                            IdentitaetsDienst.ErforderlicheAktion.CONFIGURE_TOTP), java.time.Duration.ofDays(1));
            tokenWiderruf.setzen(id, Instant.now());
            List<String> ids = given().queryParam("query", "to:einladung@example.invalid")
                    .get(ExportKeycloak.mailpitUrl + "/api/v1/search")
                    .then().statusCode(200).extract().jsonPath().getList("messages.ID");
            assertThat(ids).hasSize(1);
            Response mail = given().get(ExportKeycloak.mailpitUrl + "/api/v1/message/" + ids.getFirst())
                    .then().statusCode(200).extract().response();
            assertThat(mail.jsonPath().getString("Subject"))
                    .isEqualTo("UriNet Archiv: Zugang einrichten oder aktualisieren");
            assertThat(mail.jsonPath().getString("Text"))
                    .contains("Einmal-Link", "1 Tag", "angezeigten Schritte", "wenden Sie sich an die Verwaltung");
            String html = mail.jsonPath().getString("HTML");
            assertThat(html).contains("Zugang einrichten oder aktualisieren", "1 Tag");
            Matcher link = Pattern.compile("href=\"([^\"]*/login-actions/action-token\\?[^\"]+)\"")
                    .matcher(html);
            assertThat(link.find()).as("Einladungslink im HTML der E-Mail").isTrue();
            URI aktionsLink = URI.create(link.group(1).replace("&amp;", "&"));
            URI einloesbareUrl = URI.create(ExportKeycloak.basisUrl)
                    .resolve(aktionsLink.getRawPath() + "?" + aktionsLink.getRawQuery());
            PwaBrowser browser = new PwaBrowser(pwaRueckruf());
            HttpResponse<String> bestaetigung = browser.senden(HttpRequest.newBuilder(einloesbareUrl).GET());
            assertThat(bestaetigung.statusCode()).isEqualTo(200);
            Matcher fortfahren = Pattern.compile("href=\"([^\"]*/login-actions/action-token\\?[^\"]+)\"")
                    .matcher(bestaetigung.body());
            assertThat(fortfahren.find()).as("Bestätigung des Einladungslinks").isTrue();
            URI fortfahrenUrl = bestaetigung.uri().resolve(fortfahren.group(1).replace("&amp;", "&"));
            HttpResponse<String> einrichtung = browser.senden(HttpRequest.newBuilder(fortfahrenUrl).GET());
            String passwort = "Einrichtung-Probe-1";
            String totpSecret = null;
            boolean passwortGesetzt = false;
            for (int schritt = 0; schritt < 10; schritt++) {
                if (einrichtung.statusCode() >= 300 && einrichtung.statusCode() < 400) {
                    URI ziel = einrichtung.uri().resolve(einrichtung.headers().firstValue("location").orElseThrow());
                    einrichtung = browser.senden(HttpRequest.newBuilder(ziel).GET());
                } else if (einrichtung.body().contains("name=\"password-new\"")) {
                    einrichtung = browser.absenden(einrichtung, "password-new",
                            Map.of("password-new", passwort, "password-confirm", passwort));
                    passwortGesetzt = true;
                } else if (einrichtung.body().contains("name=\"totpSecret\"")) {
                    Matcher secret = Pattern.compile("name=\"totpSecret\"\\s+value=\"([^\"]+)\"")
                            .matcher(einrichtung.body());
                    assertThat(secret.find()).as("TOTP-Secret im Einrichtungsformular").isTrue();
                    totpSecret = secret.group(1);
                    einrichtung = browser.absenden(einrichtung, "totp",
                            Map.of("totpSecret", totpSecret, "totp",
                                    Testanmeldung.totp(totpSecret, System.currentTimeMillis() / 1000),
                                    "userLabel", "Probe"));
                } else {
                    break;
                }
            }
            assertThat(einrichtung.statusCode()).isEqualTo(200);
            assertThat(passwortGesetzt).as("Passwort eingerichtet").isTrue();
            assertThat(totpSecret).as("TOTP eingerichtet").isNotNull();
            assertThat(adminGet(REALM + "/users/{id}", id).jsonPath().getBoolean("emailVerified")).isTrue();
            assertThat(adminGet(REALM + "/users/{id}/credentials", id).jsonPath().<String>getList("type"))
                    .contains("password", "otp");
            aufNeuenTotpWarten();
            assertThat(Testanmeldung.anmelden(realmUrl(), "probe-mit-audience", name, passwort, totpSecret)
                    .statusCode()).isEqualTo(200);
            given().auth().oauth2(admin).contentType(ContentType.JSON)
                    .body(List.of("VERIFY_EMAIL", "UPDATE_PASSWORD", "CONFIGURE_TOTP"))
                    .queryParam("lifespan", 5400)
                    .put(ExportKeycloak.basisUrl + REALM + "/users/{id}/execute-actions-email", id)
                    .then().statusCode(204);
            List<String> beideIds = given().queryParam("query", "to:einladung@example.invalid")
                    .get(ExportKeycloak.mailpitUrl + "/api/v1/search")
                    .then().statusCode(200).extract().jsonPath().getList("messages.ID");
            assertThat(beideIds).hasSize(2);
            assertThat(beideIds.stream().map(mailId -> given()
                    .get(ExportKeycloak.mailpitUrl + "/api/v1/message/" + mailId)
                    .then().statusCode(200).extract().jsonPath().getString("Text")).toList())
                    .anySatisfy(text -> assertThat(text).contains("90 Minuten"));
        } finally {
            try {
                loeschen("/users/" + id);
            } finally {
                try (Connection verbindung = datenbank.getConnection();
                     PreparedStatement widerrufLoeschen = verbindung.prepareStatement(
                             "delete from public.token_widerruf where benutzer = ?")) {
                    widerrufLoeschen.setString(1, id);
                    widerrufLoeschen.executeUpdate();
                }
            }
        }
    }

    @Test
    @Order(11)
    void keycloakLehntRealmweitVergebeneEmailAuchMitAndererSchreibweiseAb() {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String fremderName = "mail-fremd-" + suffix;
        String zielName = "mail-ziel-" + suffix;
        String email = "belegt." + suffix + "@example.invalid";
        String zielEmail = "ziel." + suffix + "@example.invalid";
        String fremderId = null;
        String zielId = null;
        try {
            fremderId = benutzerMitEmail(fremderName, email, "vhf-gsk");
            String zielBenutzerId = benutzerMitEmail(zielName, zielEmail, "urinet");
            zielId = zielBenutzerId;
            KeycloakAdminAdapter verwaltung = keycloakAdminAdapter();
            for (int i = 0; i < 2; i++) {
                String variante = i == 0 ? email.toUpperCase(java.util.Locale.ROOT) : " " + email + " ";
                String neuerName = "mail-neu-" + suffix + "-" + i;
                assertThatThrownBy(() -> verwaltung.anlegen("urinet",
                        new Neuanlage(neuerName, variante, "Probe", "Person"), Rolle.MITARBEITER))
                        .isInstanceOf(KonfliktException.class);
                List<Object> neuAngelegt = adminGet(REALM + "/users?exact=true&username={name}", neuerName)
                        .jsonPath().getList("$");
                assertThat(neuAngelegt).isEmpty();

                assertThatThrownBy(() -> verwaltung.aktualisieren("urinet", zielBenutzerId,
                        new Aenderung(variante, null, null))).isInstanceOf(KonfliktException.class);
                String emailNachher = adminGet(REALM + "/users/{id}", zielBenutzerId).path("email");
                assertThat(emailNachher).isEqualTo(zielEmail);
            }
        } finally {
            if (fremderId != null) {
                loeschenFallsVorhanden("/users/" + fremderId);
            }
            if (zielId != null) {
                loeschenFallsVorhanden("/users/" + zielId);
            }
        }
    }

    @Test
    @Order(5)
    void stepUpVerlangtFrischeAuthentifizierungUndPromptLoginErneuertAuthTime() throws Exception {
        adminTokenErneuern();
        int bisher = adminGet(REALM).path("accessTokenLifespan");
        try {
            adminPut("", Map.of("accessTokenLifespan", 1800));
            prueftFrischeAuthentifizierung();
        } finally {
            adminTokenErneuern();
            adminPut("", Map.of("accessTokenLifespan", bisher));
        }
    }

    private void prueftFrischeAuthentifizierung() throws Exception {
        String client = clientId("archiv-pwa");
        String rueckruf = pwaRueckruf();
        var browser = new PwaBrowser(rueckruf);

        PwaBrowser.Anmeldung zuerst = browser.anmelden(false, true);
        assertThat(zuerst.claims().path("auth_time").isIntegralNumber()).isTrue();
        assertThat(zuerst.claims().path("mandant").asText()).isEqualTo("urinet");
        assertThat(zuerst.claims().path("realm_access").path("roles").toString()).contains("inhaber");
        long ersteZeit = zuerst.claims().path("auth_time").asLong();
        assertThat(ersteZeit).isPositive();
        Response frischeEinstellung = riskanteEinstellung(zuerst.accessToken());
        assertThat(frischeEinstellung.statusCode()).as(frischeEinstellung.asString()).isEqualTo(422);
        assertThat(frischeEinstellung.jsonPath().getString("fehlercode")).isEqualTo("KONFIGURATION_UNGUELTIG");
        gueltigeRiskanteEinstellung(zuerst.accessToken());

        PwaBrowser.Anmeldung sso = browser.anmelden(false, false);
        assertThat(sso.claims().path("auth_time").asLong()).isEqualTo(ersteZeit);

        Thread.sleep(61_000);
        Response zuAlt = stepUpAnfrage(zuerst.accessToken());
        assertThat(zuAlt.statusCode()).as(zuAlt.asString()).isEqualTo(401);
        assertThat(zuAlt.jsonPath().getString("fehlercode")).isEqualTo("STEP_UP_NOETIG");
        assertThat(zuAlt.header("WWW-Authenticate")).contains("insufficient_user_authentication", "max_age=\"60\"");
        Response alteEinstellung = riskanteEinstellung(zuerst.accessToken());
        assertThat(alteEinstellung.statusCode()).as(alteEinstellung.asString()).isEqualTo(401);
        assertThat(alteEinstellung.jsonPath().getString("fehlercode")).isEqualTo("STEP_UP_NOETIG");
        Response cookieAllein = stepUpAnfrage(sso.accessToken());
        assertThat(cookieAllein.statusCode()).isEqualTo(401);
        assertThat(cookieAllein.jsonPath().getString("fehlercode")).isEqualTo("STEP_UP_NOETIG");

        // Nach 61 Sekunden ist auch das 30-Sekunden-TOTP-Fenster der ersten Anmeldung abgelaufen.
        PwaBrowser.Anmeldung erneut = browser.anmelden(true, true);
        assertThat(erneut.claims().path("auth_time").isIntegralNumber()).isTrue();
        assertThat(erneut.claims().path("auth_time").asLong()).isGreaterThan(ersteZeit);
        Response frisch = stepUpAnfrage(erneut.accessToken());
        assertThat(frisch.statusCode()).isEqualTo(400);
        assertThat(frisch.jsonPath().getString("fehlercode")).isEqualTo("ANFRAGE_UNGUELTIG");
    }

    private Response stepUpAnfrage(String token) {
        return given().auth().oauth2(token).contentType(ContentType.JSON).body("{").post("/api/v1/benutzer");
    }

    private Response riskanteEinstellung(String token) {
        String pfad = "/api/v1/mandant/einstellungen";
        Response stand = given().auth().oauth2(token).get(pfad);
        assertThat(stand.statusCode()).as(stand.asString()).isEqualTo(200);
        return given().auth().oauth2(token).header("If-Match", stand.header("ETag"))
                .queryParam("bestaetigt", "chat.aufbewahrungMonate")
                .contentType("application/merge-patch+json").body("{\"chat\":{\"aufbewahrungMonate\":0}}")
                .patch(pfad);
    }

    private void gueltigeRiskanteEinstellung(String token) {
        String pfad = "/api/v1/mandant/einstellungen";
        Response ausgang = given().auth().oauth2(token).get("/api/v1/konfiguration");
        assertThat(ausgang.statusCode()).as(ausgang.asString()).isEqualTo(200);
        String bisher = ausgang.jsonPath().getString("einstellungen.geschaeftsjahrEnde");
        String neu = "06-30".equals(bisher) ? "09-30" : "06-30";
        Response geaendert = given().auth().oauth2(token).header("If-Match", ausgang.header("ETag"))
                .queryParam("bestaetigt", "geschaeftsjahrEnde")
                .contentType("application/merge-patch+json").body("{\"geschaeftsjahrEnde\":\"" + neu + "\"}")
                .patch(pfad);
        try {
            assertThat(geaendert.statusCode()).as(geaendert.asString()).isEqualTo(200);
            assertThat(geaendert.jsonPath().getBoolean("geaendert")).isTrue();
        } finally {
            if (geaendert.statusCode() == 200) {
                Response wiederhergestellt = given().auth().oauth2(token).header("If-Match", geaendert.header("ETag"))
                        .queryParam("bestaetigt", "geschaeftsjahrEnde").contentType(ContentType.JSON)
                        .body("{\"version\":" + ausgang.jsonPath().getInt("basisVersion") + "}")
                        .post(pfad + "/zuruecksetzen");
                assertThat(wiederhergestellt.statusCode()).as(wiederhergestellt.asString()).isEqualTo(200);
            }
        }
    }

    private static final class PwaBrowser {
        private static final Pattern FORM = Pattern.compile("(?is)<form\\b([^>]*)>(.*?)</form>");
        private static final Pattern ACTION = Pattern.compile("(?i)\\baction\\s*=\\s*['\"]([^'\"]*)['\"]");
        private static final Pattern INPUT = Pattern.compile("(?i)<input\\b([^>]*)>");
        private static final Pattern ATTRIBUT = Pattern.compile("(?i)\\b(type|name|value)\\s*=\\s*['\"]([^'\"]*)['\"]");
        private final HttpClient client = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).build();
        private final Map<String, String> cookies = new HashMap<>();
        private final String rueckruf;
        private final String verifier = "synthetischer-pkce-verifier-" + UUID.randomUUID();

        private PwaBrowser(String rueckruf) {
            this.rueckruf = rueckruf;
        }

        private record Anmeldung(JsonNode claims, String accessToken, String refreshToken, String idToken) {
        }

        private Anmeldung anmelden(boolean prompt, boolean interaktiv) throws Exception {
            return anmelden(prompt, interaktiv, "openid", "step-up", PASSWORT);
        }

        private Anmeldung anmelden(boolean prompt, boolean interaktiv, String scope) throws Exception {
            return anmelden(prompt, interaktiv, scope, "step-up", PASSWORT);
        }

        private Anmeldung anmeldenAls(String benutzer, String passwort) throws Exception {
            return anmelden(false, true, "openid", benutzer, passwort);
        }

        private Anmeldung anmelden(boolean prompt, boolean interaktiv, String scope, String benutzer,
                                   String passwort) throws Exception {
            String challenge = Base64.getUrlEncoder().withoutPadding().encodeToString(
                    MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII)));
            HttpResponse<String> antwort = senden(HttpRequest.newBuilder(
                    URI.create(autorisierungsUrl("openid", challenge, prompt))).GET());
            if (interaktiv) {
                assertThat(antwort.statusCode()).isEqualTo(200);
                Matcher css = Pattern.compile("href=\"([^\"]*css/urinet-archiv\\.css)\"").matcher(antwort.body());
                assertThat(css.find()).isTrue();
                HttpResponse<String> branding = senden(HttpRequest.newBuilder(
                        antwort.uri().resolve(css.group(1).replace("&amp;", "&"))).GET());
                assertThat(branding.statusCode()).isEqualTo(200);
                assertThat(branding.body()).contains("UriNet Archiv", "#eeb111");
                assertThat(antwort.body().contains("name=\"password\"")).as("Passwortformular vorhanden").isTrue();
                antwort = absenden(antwort, "password", Map.of("username", benutzer, "password", passwort));
                assertThat(antwort.statusCode()).as("Passwort-Anmeldung: Sitzungsfehler=%s, Zugangsdatenfehler=%s",
                        antwort.body().contains("session has expired"), antwort.body().contains("Invalid username or password"))
                        .isEqualTo(200);
                assertThat(antwort.body().contains("name=\"otp\"")).as("TOTP-Formular vorhanden").isTrue();
                antwort = absenden(antwort, "otp", Map.of("otp",
                        Testanmeldung.totp(Testanmeldung.OTP_SECRET, System.currentTimeMillis() / 1000)));
            }
            for (int i = 0; i < 10; i++) {
                if (antwort.statusCode() == 200 && antwort.body().contains("name=\"accept\"")) {
                    antwort = absenden(antwort, "accept", Map.of("accept", "yes"));
                    continue;
                }
                assertThat(antwort.statusCode()).isBetween(300, 399);
                URI ziel = antwort.uri().resolve(antwort.headers().firstValue("location").orElseThrow());
                if (ziel.toString().startsWith(rueckruf + "?")) {
                    String code = java.util.Arrays.stream(ziel.getRawQuery().split("&"))
                            .filter(paar -> paar.startsWith("code=")).findFirst().orElseThrow().substring(5);
                    Response token = tokenEinloesen(java.net.URLDecoder.decode(code, StandardCharsets.UTF_8))
                            .then().statusCode(200).extract().response();
                    String accessToken = token.path("access_token");
                    JsonNode claims = jwtClaims(accessToken);
                    return new Anmeldung(claims, accessToken, token.path("refresh_token"), token.path("id_token"));
                }
                antwort = senden(HttpRequest.newBuilder(ziel).GET());
            }
            throw new IllegalStateException("Zu viele Weiterleitungen bei der PWA-Anmeldung");
        }

        private HttpResponse<String> scopeAnfordern(String scope) throws Exception {
            String challenge = Base64.getUrlEncoder().withoutPadding().encodeToString(
                    MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII)));
            return senden(HttpRequest.newBuilder(URI.create(autorisierungsUrl(scope, challenge, false))).GET());
        }

        private String autorisierungsUrl(String scope, String challenge, boolean prompt) {
            return realmUrl() + "/protocol/openid-connect/auth?client_id=archiv-pwa&response_type=code"
                    + "&scope=" + enc(scope) + "&redirect_uri=" + enc(rueckruf)
                    + "&code_challenge_method=S256&code_challenge=" + enc(challenge)
                    + "&state=" + enc(UUID.randomUUID().toString())
                    + (prompt ? "&prompt=login" : "");
        }

        private Response tokenEinloesen(String code) {
            return given().formParam("grant_type", "authorization_code").formParam("client_id", "archiv-pwa")
                    .formParam("redirect_uri", rueckruf).formParam("code_verifier", verifier).formParam("code", code)
                    .post(realmUrl() + "/protocol/openid-connect/token");
        }

        private HttpResponse<String> abmelden(String idToken) throws Exception {
            String url = realmUrl() + "/protocol/openid-connect/logout?client_id=archiv-pwa&id_token_hint="
                    + enc(idToken) + "&post_logout_redirect_uri=" + enc(ExportKeycloak.PWA_TEST_URL + "/");
            return senden(HttpRequest.newBuilder(URI.create(url)).GET());
        }

        /** Nur der erste Schritt im Browser-Flow: Benutzername und Passwort; liefert die Antwort danach. */
        private HttpResponse<String> nurPasswort(String benutzer) throws Exception {
            return nurPasswort(benutzer, PASSWORT);
        }

        private HttpResponse<String> nurPasswort(String benutzer, String passwort) throws Exception {
            String url = realmUrl() + "/protocol/openid-connect/auth?client_id=archiv-pwa&response_type=code"
                    + "&scope=openid&redirect_uri=" + enc(rueckruf) + "&code_challenge_method=S256&code_challenge="
                    + enc(Base64.getUrlEncoder().withoutPadding().encodeToString(MessageDigest.getInstance("SHA-256")
                            .digest(verifier.getBytes(StandardCharsets.US_ASCII))))
                    + "&state=" + enc(UUID.randomUUID().toString());
            HttpResponse<String> antwort = senden(HttpRequest.newBuilder(URI.create(url)).GET());
            assertThat(antwort.statusCode()).isEqualTo(200);
            return absenden(antwort, "password", Map.of("username", benutzer, "password", passwort));
        }

        private HttpResponse<String> absenden(HttpResponse<String> seite, String feld, Map<String, String> werte)
                throws Exception {
            Matcher form = FORM.matcher(seite.body());
            while (form.find()) {
                if (form.group(2).contains("name=\"" + feld + "\"")) {
                    Matcher action = ACTION.matcher(form.group(1));
                    if (!action.find()) {
                        throw new IllegalStateException("Anmeldeformular ohne Ziel");
                    }
                    URI ziel = seite.uri().resolve(action.group(1).replace("&amp;", "&"));
                    // Versteckte Felder wie ein Browser mitsenden (Keycloak 26.8.4 verlangt session_code im Consent).
                    Map<String, String> felder = new java.util.LinkedHashMap<>();
                    Matcher input = INPUT.matcher(form.group(2));
                    while (input.find()) {
                        Map<String, String> attribute = new HashMap<>();
                        Matcher attribut = ATTRIBUT.matcher(input.group(1));
                        while (attribut.find()) {
                            attribute.put(attribut.group(1).toLowerCase(java.util.Locale.ROOT), attribut.group(2));
                        }
                        if ("hidden".equalsIgnoreCase(attribute.get("type")) && attribute.containsKey("name")) {
                            felder.put(attribute.get("name"), attribute.getOrDefault("value", "").replace("&amp;", "&"));
                        }
                    }
                    felder.putAll(werte);
                    String body = felder.entrySet().stream().map(e -> enc(e.getKey()) + "=" + enc(e.getValue()))
                            .collect(java.util.stream.Collectors.joining("&"));
                    return senden(HttpRequest.newBuilder(ziel)
                                    .header("Content-Type", "application/x-www-form-urlencoded")
                                    .POST(HttpRequest.BodyPublishers.ofString(body)));
                }
            }
            throw new IllegalStateException("Anmeldeformular fehlt");
        }

        private HttpResponse<String> senden(HttpRequest.Builder anfrage) throws Exception {
            if (!cookies.isEmpty()) {
                anfrage.header("Cookie", cookies.entrySet().stream().map(e -> e.getKey() + "=" + e.getValue())
                        .collect(java.util.stream.Collectors.joining("; ")));
            }
            HttpResponse<String> antwort = client.send(anfrage.build(), HttpResponse.BodyHandlers.ofString());
            antwort.headers().allValues("set-cookie").stream().flatMap(c -> HttpCookie.parse(c).stream())
                    .forEach(c -> {
                        if (c.hasExpired()) {
                            cookies.remove(c.getName());
                        } else {
                            cookies.put(c.getName(), c.getValue());
                        }
                    });
            return antwort;
        }

        private static String enc(String wert) {
            return URLEncoder.encode(wert, StandardCharsets.UTF_8);
        }
    }

    /**
     * Spec 06, Req 11.5: Die Kontoverwaltung ändert weder Benutzername, Name, E-Mail noch Mandant, verknüpft kein
     * Google-Konto (eine bestehende Verknüpfung darf der Benutzer lösen, protokolliert), und ohne Einmalcode verlangt die
     * nächste Anmeldung mit Passwort dessen neue Einrichtung. Der
     * Probe-Client hat dieselbe Rollenzuordnung wie {@code account-console}, damit das Token dieselben Rechte trägt.
     */
    @Test
    @Order(4)
    void kontoverwaltungAendertKeineStammdatenUndVerlangtDenZweitenFaktor() throws Exception {
        String benutzer = "konto-probe";
        importieren(Map.of("ifResourceExists", "SKIP", "users", List.of(benutzer(benutzer, true)),
                "clients", List.of(Map.of("clientId", "probe-kontoverwaltung", "enabled", true, "publicClient", true,
                        "standardFlowEnabled", false, "directAccessGrantsEnabled", true, "fullScopeAllowed", false,
                        "defaultClientScopes", List.of("web-origins", "acr", "profile", "roles", "basic", "email")))));
        String id = adminGet(REALM + "/users?exact=true&username=" + benutzer).path("[0].id");
        String probe = clientId("probe-kontoverwaltung");
        try {
            // Wie beim Anlegen über die Verwaltung: Standardrolle mit manage-account und view-profile
            Map<String, Object> standard = adminGet(REALM + "/roles/default-roles-urinet-archiv").as(Map.class);
            given().auth().oauth2(admin).contentType(ContentType.JSON).body(List.of(standard))
                    .post(ExportKeycloak.basisUrl + REALM + "/users/{id}/role-mappings/realm", id).then().statusCode(204);
            List<Map<String, Object>> kontoRollen = adminGet(REALM + "/clients/{id}/scope-mappings/clients/{account}",
                    clientId("account-console"), clientId("account")).jsonPath().getList("$");
            given().auth().oauth2(admin).contentType(ContentType.JSON).body(kontoRollen)
                    .post(ExportKeycloak.basisUrl + REALM + "/clients/{id}/scope-mappings/clients/{account}",
                            probe, clientId("account")).then().statusCode(204);
            String token = Testanmeldung.anmelden(realmUrl(), "probe-kontoverwaltung", benutzer, PASSWORT,
                    Testanmeldung.OTP_SECRET).then().statusCode(200).extract().path("access_token");
            String konto = realmUrl() + "/account/";

            Response profil = given().auth().oauth2(token).accept(ContentType.JSON).queryParam("userProfileMetadata", true).get(konto);
            assertThat(profil.statusCode()).isEqualTo(200);
            Map<String, Boolean> nurLesen = new HashMap<>();
            for (Map<String, Object> attribut : profil.jsonPath().<Map<String, Object>>getList("userProfileMetadata.attributes")) {
                nurLesen.put((String) attribut.get("name"), (Boolean) attribut.get("readOnly"));
            }
            assertThat(nurLesen).containsEntry("username", true).containsEntry("email", true)
                    .containsEntry("firstName", true).containsEntry("lastName", true).doesNotContainKey("mandant");
            Map<String, Object> vorher = Map.of("username", benutzer, "email", benutzer + "@example.invalid",
                    "firstName", "Probe", "lastName", benutzer);
            for (Map.Entry<String, Object> aenderung : List.of(Map.entry("username", (Object) "konto-neu"),
                    Map.entry("email", (Object) "neu@example.invalid"), Map.entry("firstName", (Object) "Neu"),
                    Map.entry("lastName", (Object) "Neu"),
                    Map.entry("attributes", (Object) Map.of("mandant", List.of("fremd"))))) {
                Map<String, Object> koerper = new HashMap<>(vorher);
                koerper.put(aenderung.getKey(), aenderung.getValue());
                Response antwort = given().auth().oauth2(token).accept(ContentType.JSON).contentType(ContentType.JSON).body(koerper).post(konto);
                assertThat(antwort.statusCode()).as(aenderung.getKey()).isEqualTo(400);
                assertThat(antwort.asString()).as(aenderung.getKey()).contains("error-user-attribute-read-only");
            }
            Response nachher = adminGet(REALM + "/users/{id}", id);
            assertThat(nachher.jsonPath().getString("username")).isEqualTo(benutzer);
            assertThat(nachher.jsonPath().getString("email")).isEqualTo(benutzer + "@example.invalid");
            assertThat(nachher.jsonPath().getString("firstName")).isEqualTo("Probe");
            assertThat(nachher.jsonPath().getString("lastName")).isEqualTo(benutzer);
            assertThat(nachher.jsonPath().<String>getList("attributes.mandant")).containsExactly("urinet");

            // Google verknüpfen: der alte Weg ist in Keycloak abgeschaltet, der neue (AIA idp_link) im Realm nicht aktiv
            Response verknuepfen = given().auth().oauth2(token).accept(ContentType.JSON).queryParam("providerId", "google")
                    .queryParam("redirectUri", konto).get(konto + "linked-accounts/google");
            assertThat(verknuepfen.statusCode()).isNotEqualTo(200);
            assertThat(adminGet(REALM + "/authentication/required-actions").jsonPath().<Map<String, Object>>getList("$"))
                    .noneMatch(aktion -> "idp_link".equals(aktion.get("alias")) && Boolean.TRUE.equals(aktion.get("enabled")));

            // Eine bestehende Verknüpfung darf der Benutzer selbst lösen (Spec 01, 2.27, entschieden von Fabian am
            // 28.11.2026); Keycloak hält das im Ereignisprotokoll fest
            given().auth().oauth2(admin).contentType(ContentType.JSON)
                    .body(Map.of("identityProvider", "google", "userId", "google-konto-probe", "userName", benutzer))
                    .post(ExportKeycloak.basisUrl + REALM + "/users/{id}/federated-identity/google", id)
                    .then().statusCode(204);
            given().auth().oauth2(token).accept(ContentType.JSON).delete(konto + "linked-accounts/google")
                    .then().statusCode(204);
            assertThat(adminGet(REALM + "/users/{id}/federated-identity", id).jsonPath().<Object>getList("$")).isEmpty();
            assertThat(given().auth().oauth2(admin).queryParam("user", id).queryParam("type", "REMOVE_FEDERATED_IDENTITY")
                    .get(ExportKeycloak.basisUrl + REALM + "/events").then().statusCode(200).extract().jsonPath()
                    .<Object>getList("$")).hasSize(1);

            // Einmalcode entfernen: danach kein Token mit Passwort allein, die Anmeldung verlangt die neue Einrichtung
            String otp = adminGet(REALM + "/users/{id}/credentials", id).jsonPath()
                    .<Map<String, Object>>getList("$").stream().filter(c -> "otp".equals(c.get("type")))
                    .map(c -> (String) c.get("id")).findFirst().orElseThrow();
            given().auth().oauth2(token).accept(ContentType.JSON).delete(konto + "credentials/{id}", otp).then().statusCode(204);
            Response ohneCode = Testanmeldung.anmelden(realmUrl(), "probe-kontoverwaltung", benutzer, PASSWORT, null);
            assertThat(ohneCode.statusCode()).isNotEqualTo(200);
            assertThat(ohneCode.asString()).doesNotContain("access_token");
            String rueckruf = pwaRueckruf();
            HttpResponse<String> nachPasswort = new PwaBrowser(rueckruf).nurPasswort(benutzer);
            assertThat(nachPasswort.statusCode()).isBetween(300, 399);
            assertThat(nachPasswort.headers().firstValue("location").orElseThrow())
                    .contains("required-action").contains("CONFIGURE_TOTP").doesNotStartWith(rueckruf);
        } finally {
            loeschen("/users/" + id);
            loeschen("/clients/" + probe);
        }
    }

    @Test
    @Order(2)
    void oidcTestProviderKannNebenGoogleBestehen() {
        Map<String, Object> oidc = adminGet(REALM + "/identity-provider/instances/archiv-test-oidc").as(Map.class);
        assertThat(oidc.get("providerId")).isEqualTo("oidc");
        assertThat(((Map<String, String>) oidc.get("config")).get("authorizationUrl"))
                .startsWith("http://host.testcontainers.internal:");
    }

    @Test
    @Order(2)
    void googleFlowsVerweigernUnbekannteKontenUndVerlangenTotp() {
        List<Map<String, Object>> unbekannt = schritte("google-nur-verknuepft");
        assertThat(unbekannt).hasSize(1);
        assertThat(unbekannt.getFirst().get("providerId")).isEqualTo("deny-access-authenticator");
        assertThat(unbekannt.getFirst().get("requirement")).isEqualTo("REQUIRED");

        assertThat(OtpPruefung.otpOhneBedingung(schritte("google-totp-pflicht"))).isTrue();
    }

    @Test
    @Order(3)
    void ohneTotpKeinTokenUeberIrgendeinenClient() {
        for (Map<String, Object> client : adminGet(REALM + "/clients").jsonPath().<Map<String, Object>>getList("$")) {
            String clientId = (String) client.get("clientId");
            Response antwort = Testanmeldung.anmelden(realmUrl(), clientId, "ohne-totp", PASSWORT, null);
            assertThat(antwort.statusCode()).as(clientId).isNotEqualTo(200);
            assertThat(antwort.body().asString()).as(clientId).doesNotContain("access_token");
        }
    }

    @Test
    @Order(3)
    void mitTotpAberOhneCodeKeinToken() {
        Response antwort = Testanmeldung.anmelden(realmUrl(), "probe-mit-audience", "mit-totp-1", PASSWORT, null);
        assertThat(antwort.statusCode()).isNotEqualTo(200);
        assertThat(antwort.body().asString()).doesNotContain("access_token");
    }

    @Test
    @Order(3)
    void apiNimmtNurTokensMitAudienceArchivApi() {
        String fremd = Testanmeldung.anmelden(realmUrl(), "probe-fremd", "mit-totp-1", PASSWORT,
                Testanmeldung.OTP_SECRET).path("access_token");
        String eigen = Testanmeldung.anmelden(realmUrl(), "probe-mit-audience", "mit-totp-2", PASSWORT,
                Testanmeldung.OTP_SECRET).path("access_token");
        assertThat(fremd).isNotNull();
        assertThat(eigen).isNotNull();
        given().auth().oauth2(fremd).get(PROBE_PFAD).then().statusCode(401);
        given().auth().oauth2(eigen).get(PROBE_PFAD).then().statusCode(404);
    }

    @Test
    @Order(4)
    void clientSecretRotationErlaubtUeberlappungUndWiderruf() {
        String vorherigeProfile = adminGet(REALM + "/client-policies/profiles").asString();
        String vorherigeRegeln = adminGet(REALM + "/client-policies/policies").asString();
        String clientName = "rotation-probe";
        String alterTestwert = UUID.randomUUID().toString();
        String client = null;
        try {
            adminPut("/client-policies/profiles", Map.of("profiles", List.of(Map.of(
                    "name", "rotation-probe",
                    "executors", List.of(Map.of("executor", "secret-rotation", "configuration", Map.of(
                            "expiration-period", 3600, "rotated-expiration-period", 600,
                            "remaining-rotation-period", 0)))))));
            adminPut("/client-policies/policies", Map.of("policies", List.of(Map.of(
                    "name", "rotation-probe", "enabled", true, "profiles", List.of("rotation-probe"),
                    "conditions", List.of(Map.of("condition", "client-access-type",
                            "configuration", Map.of("type", List.of("confidential"))))))));
            given().auth().oauth2(admin).contentType(ContentType.JSON).body(Map.of(
                    "clientId", clientName, "enabled", true, "protocol", "openid-connect",
                    "publicClient", false, "serviceAccountsEnabled", true, "standardFlowEnabled", false,
                    "directAccessGrantsEnabled", false, "secret", alterTestwert))
                    .post(ExportKeycloak.basisUrl + REALM + "/clients").then().statusCode(201);
            client = clientId(clientName);
            assertThat(clientTokenStatus(clientName, alterTestwert)).isEqualTo(200);
            Response rotation = given().auth().oauth2(admin)
                    .post(ExportKeycloak.basisUrl + REALM + "/clients/{id}/client-secret", client);
            assertThat(rotation.statusCode()).isEqualTo(200);
            String neuerTestwert = rotation.path("value");
            assertThat(neuerTestwert != null && !neuerTestwert.equals(alterTestwert)).isTrue();
            assertThat(clientTokenStatus(clientName, alterTestwert)).isEqualTo(200);
            assertThat(clientTokenStatus(clientName, neuerTestwert)).isEqualTo(200);
            given().auth().oauth2(admin)
                    .delete(ExportKeycloak.basisUrl + REALM + "/clients/{id}/client-secret/rotated", client)
                    .then().statusCode(204);
            assertThat(clientTokenStatus(clientName, alterTestwert)).isEqualTo(401);
            assertThat(clientTokenStatus(clientName, neuerTestwert)).isEqualTo(200);
        } finally {
            try {
                if (client != null) {
                    loeschen("/clients/" + client);
                }
            } finally {
                try {
                    adminPut("/client-policies/policies", vorherigeRegeln);
                } finally {
                    adminPut("/client-policies/profiles", vorherigeProfile);
                }
            }
        }
    }

    @Test
    @Order(6)
    @Tag("spec-06")
    @Tag("req-4.9")
    void pwaGewaehrtKeineOfflineSitzungAuchBeiAngefordertemScope() throws Exception {
        adminTokenErneuern();
        String benutzerId = adminGet(REALM + "/users?exact=true&username=pwa-offline").path("[0].id");
        PwaBrowser browser = new PwaBrowser(pwaRueckruf());
        PwaBrowser.Anmeldung anmeldung = browser.anmeldenAls("pwa-offline", PASSWORT);
        assertThat(anmeldung.refreshToken()).isNotBlank();
        assertThat(given().auth().oauth2(anmeldung.accessToken()).get(ZUGANG_PROBE_PFAD).statusCode()).isEqualTo(200);
        HttpResponse<String> anfrage = browser.scopeAnfordern("openid offline_access");
        assertThat(anfrage.statusCode()).isBetween(300, 399);
        URI weiterleitung = anfrage.uri().resolve(anfrage.headers().firstValue("location").orElseThrow());
        if (weiterleitung.toString().startsWith(browser.rueckruf + "?")) {
            String query = weiterleitung.getRawQuery();
            if (query.contains("code=")) {
                String code = java.util.Arrays.stream(query.split("&"))
                        .filter(paar -> paar.startsWith("code=")).findFirst().orElseThrow().substring(5);
                Response token = browser.tokenEinloesen(java.net.URLDecoder.decode(code, StandardCharsets.UTF_8));
                assertThat(token.statusCode()).isIn(200, 400);
                if (token.statusCode() == 200) {
                    JsonNode claims = jwtClaims(token.path("access_token"));
                    assertThat(claims.path("scope").asText()).doesNotContain("offline_access");
                    assertThat(jwtClaims(token.path("refresh_token")).path("typ").asText()).isNotEqualTo("Offline");
                }
            } else {
                assertThat(query).contains("error=");
            }
        } else {
            assertThat(weiterleitung.getRawQuery()).contains("error=");
        }
        assertThat(adminGet(REALM + "/users/{id}/offline-sessions/{client}", benutzerId, clientId("archiv-pwa"))
                .jsonPath().<List<Map<String, Object>>>getList("$")).isEmpty();
        assertThat(adminGet(REALM + "/users/{id}/consents", benutzerId)
                .jsonPath().<Map<String, Object>>getList("$"))
                .noneMatch(consent -> "archiv-pwa".equals(consent.get("clientId")));
    }

    @Test
    @Order(7)
    @Tag("spec-06")
    @Tag("req-4.9")
    void zugangZuruecksetzenWiderruftPwaEinwilligungUndToken() throws Exception {
        adminTokenErneuern();
        String benutzerId = adminGet(REALM + "/users?exact=true&username=pwa-consent").path("[0].id");
        String pwaClient = clientId("archiv-pwa");
        Map<String, Object> client = new HashMap<>(adminGet(REALM + "/clients/{id}", pwaClient).as(Map.class));
        Object consentRequired = client.get("consentRequired");
        boolean rolleHinzugefuegt = !adminGet(REALM + "/users/{user}/role-mappings/realm", benutzerId)
                .jsonPath().<String>getList("name").contains("inhaber");
        Map<String, Object> inhaberRolle = adminGet(REALM + "/roles/inhaber").as(Map.class);
        if (rolleHinzugefuegt) {
            given().auth().oauth2(admin).contentType(ContentType.JSON).body(List.of(inhaberRolle))
                    .post(ExportKeycloak.basisUrl + REALM + "/users/{user}/role-mappings/realm", benutzerId)
                    .then().statusCode(204);
        }

        try {
            client.put("consentRequired", true);
            adminPut("/clients/" + pwaClient, client);
            PwaBrowser benutzerBrowser = new PwaBrowser(pwaRueckruf());
            PwaBrowser.Anmeldung anmeldung = benutzerBrowser.anmeldenAls("pwa-consent", PASSWORT);
            assertThat(anmeldung.refreshToken()).isNotBlank();
            assertThat(given().auth().oauth2(anmeldung.accessToken()).get(ZUGANG_PROBE_PFAD).statusCode())
                    .isEqualTo(200);
            assertThat(adminGet(REALM + "/users/{id}/consents", benutzerId)
                    .jsonPath().<Map<String, Object>>getList("$"))
                    .anyMatch(consent -> "archiv-pwa".equals(consent.get("clientId")));

            String dienstkontoToken = given().formParam("grant_type", "client_credentials")
                    .formParam("client_id", "archiv-verwaltung")
                    .formParam("client_secret", ExportKeycloak.VERWALTUNG_TESTWERT)
                    .post(realmUrl() + "/protocol/openid-connect/token").then().statusCode(200)
                    .extract().path("access_token");
            Response dienstkontoZiel = given().auth().oauth2(dienstkontoToken)
                    .get(ExportKeycloak.basisUrl + REALM + "/users/{id}", benutzerId);
            assertThat(dienstkontoZiel.statusCode()).as(dienstkontoZiel.asString()).isEqualTo(200);
            assertThat(dienstkontoZiel.jsonPath().getString("attributes.mandant[0]")).isEqualTo("urinet");
            IdentitaetsDienst keycloak = new KeycloakAdminAdapter(json, Optional.of(ExportKeycloak.basisUrl),
                    "urinet-archiv", "archiv-verwaltung", Optional.of(ExportKeycloak.VERWALTUNG_TESTWERT),
                    "archiv-pwa", Optional.empty(), Duration.ofSeconds(2), Duration.ofSeconds(5), dienstkontoAlarm);
            keycloak.zugangErneuern("urinet", benutzerId, Set.of(IdentitaetsDienst.ErforderlicheAktion.UPDATE_PASSWORD),
                    Duration.ofHours(1));
            tokenWiderruf.setzen(benutzerId, Instant.ofEpochSecond(anmeldung.claims().path("iat").asLong() + 1));

            assertThat(adminGet(REALM + "/users/{id}/consents", benutzerId)
                    .jsonPath().<Map<String, Object>>getList("$"))
                    .noneMatch(consent -> "archiv-pwa".equals(consent.get("clientId")));
            given().auth().oauth2(anmeldung.accessToken()).get(ZUGANG_PROBE_PFAD).then().statusCode(401);
            assertThat(given().formParam("grant_type", "refresh_token").formParam("client_id", "archiv-pwa")
                    .formParam("refresh_token", anmeldung.refreshToken())
                    .post(realmUrl() + "/protocol/openid-connect/token").statusCode()).isNotEqualTo(200);
        } finally {
            adminTokenErneuern();
            client.put("consentRequired", consentRequired);
            adminPut("/clients/" + pwaClient, client);
            if (rolleHinzugefuegt) {
                given().auth().oauth2(admin).contentType(ContentType.JSON).body(List.of(inhaberRolle))
                        .delete(ExportKeycloak.basisUrl + REALM + "/users/{user}/role-mappings/realm", benutzerId)
                        .then().statusCode(204);
            }
        }
    }

    @Test
    @Order(8)
    void pwaAbmeldungBeendetDieErneuerung() throws Exception {
        PwaBrowser browser = new PwaBrowser(pwaRueckruf());
        PwaBrowser.Anmeldung anmeldung = browser.anmeldenAls("pwa-abmeldung", PASSWORT);
        assertThat(anmeldung.refreshToken()).isNotBlank();
        Response erneuert = given().formParam("grant_type", "refresh_token").formParam("client_id", "archiv-pwa")
                .formParam("refresh_token", anmeldung.refreshToken())
                .post(realmUrl() + "/protocol/openid-connect/token");
        assertThat(erneuert.statusCode()).isEqualTo(200);
        String refreshToken = erneuert.path("refresh_token");
        assertThat(refreshToken).isNotBlank().isNotEqualTo(anmeldung.refreshToken());
        assertThat(given().formParam("grant_type", "refresh_token").formParam("client_id", "archiv-pwa")
                .formParam("refresh_token", anmeldung.refreshToken())
                .post(realmUrl() + "/protocol/openid-connect/token").statusCode()).isNotEqualTo(200);

        HttpResponse<String> abmeldung = browser.abmelden(anmeldung.idToken());
        assertThat(abmeldung.statusCode()).isBetween(300, 399);
        assertThat(abmeldung.headers().firstValue("location"))
                .hasValue(ExportKeycloak.PWA_TEST_URL + "/");
        assertThat(given().formParam("grant_type", "refresh_token").formParam("client_id", "archiv-pwa")
                .formParam("refresh_token", refreshToken)
                .post(realmUrl() + "/protocol/openid-connect/token").statusCode()).isNotEqualTo(200);
    }

    @Test
    @Order(9)
    void widerrufenesTokenWirdAnDerApiAbgelehnt() throws Exception {
        PwaBrowser browser = new PwaBrowser(pwaRueckruf());
        String token = browser.anmeldenAls("pwa-widerruf", PASSWORT).accessToken();
        JsonNode claims = jwtClaims(token);
        assertThat(given().auth().oauth2(token).get(ZUGANG_PROBE_PFAD).statusCode()).isEqualTo(200);

        tokenWiderruf.setzen(claims.path("sub").asText(), Instant.ofEpochSecond(claims.path("iat").asLong() + 1));

        given().auth().oauth2(token).get(ZUGANG_PROBE_PFAD).then().statusCode(401);
    }

    @Test
    @Order(10)
    void abgelaufenesTokenWirdAnDerApiAbgelehnt() throws Exception {
        adminTokenErneuern();
        int bisher = adminGet(REALM).path("accessTokenLifespan");
        try {
            adminPut("", Map.of("accessTokenLifespan", 5));
            PwaBrowser browser = new PwaBrowser(pwaRueckruf());
            String token = browser.anmeldenAls("pwa-abgelaufen", PASSWORT).accessToken();
            assertThat(given().auth().oauth2(token).get(ZUGANG_PROBE_PFAD).statusCode()).isEqualTo(200);
            long frist = System.nanoTime() + TimeUnit.SECONDS.toNanos(7);
            int status = 200;
            while (status == 200 && System.nanoTime() < frist) {
                TimeUnit.MILLISECONDS.sleep(100);
                status = given().auth().oauth2(token).get(ZUGANG_PROBE_PFAD).statusCode();
            }
            assertThat(status).isEqualTo(401);
        } finally {
            adminTokenErneuern();
            adminPut("", Map.of("accessTokenLifespan", bisher));
        }
    }

    private String pwaRueckruf() {
        adminTokenErneuern();
        return adminGet(REALM + "/clients/{id}", clientId("archiv-pwa"))
                .jsonPath().<String>getList("redirectUris").getFirst();
    }

    private static JsonNode jwtClaims(String token) throws Exception {
        return new ObjectMapper().readTree(Base64.getUrlDecoder().decode(token.split("\\.")[1]));
    }

    private static void aufNeuenTotpWarten() throws InterruptedException {
        Thread.sleep((31 - (System.currentTimeMillis() / 1000) % 30) * 1000);
    }

    private void adminPut(String pfad, Object inhalt) {
        given().auth().oauth2(admin).contentType(ContentType.JSON).body(inhalt)
                .put(ExportKeycloak.basisUrl + REALM + pfad).then().statusCode(204);
    }

    private void adminTokenErneuern() {
        admin = given().formParam("grant_type", "password").formParam("client_id", "admin-cli")
                .formParam("username", ExportKeycloak.ADMIN).formParam("password", ExportKeycloak.ADMIN_PASSWORT)
                .post(ExportKeycloak.basisUrl + "/realms/master/protocol/openid-connect/token")
                .then().statusCode(200).extract().path("access_token");
    }

    private KeycloakAdminAdapter keycloakAdminAdapter() {
        adminTokenErneuern();
        String client = clientId("archiv-verwaltung");
        String secret = adminGet(REALM + "/clients/{id}/client-secret", client).path("value");
        return new KeycloakAdminAdapter(new ObjectMapper(), Optional.of(ExportKeycloak.basisUrl), "urinet-archiv",
                "archiv-verwaltung", Optional.of(secret), "archiv-pwa", Optional.empty(),
                java.time.Duration.ofSeconds(2), java.time.Duration.ofSeconds(5),
                status -> { throw new AssertionError("Unerwarteter Dienstkonto-Alarm: " + status); });
    }

    private int clientTokenStatus(String client, String testwert) {
        return given().formParam("grant_type", "client_credentials").formParam("client_id", client)
                .formParam("client_secret", testwert)
                .post(realmUrl() + "/protocol/openid-connect/token").statusCode();
    }

    /** Clients, deren eigene Flow-Bindung keinen OTP-Schritt ohne Bedingung verlangt. */
    private List<String> ungeschuetzteClients() {
        List<String> ungeschuetzt = new ArrayList<>();
        for (Map<String, Object> client : adminGet(REALM + "/clients").jsonPath().<Map<String, Object>>getList("$")) {
            Map<String, String> bindungen = (Map<String, String>) client.getOrDefault("authenticationFlowBindingOverrides", Map.of());
            for (String flowId : bindungen.values()) {
                String alias = adminGet(REALM + "/authentication/flows/{id}", flowId).path("alias");
                if (!OtpPruefung.otpOhneBedingung(schritte(alias))) {
                    ungeschuetzt.add((String) client.get("clientId"));
                }
            }
        }
        return ungeschuetzt;
    }

    private List<Map<String, Object>> schritte(String alias) {
        return adminGet(REALM + "/authentication/flows/{alias}/executions", alias).jsonPath().getList("$");
    }

    private List<String> identityProvider() {
        return adminGet(REALM + "/identity-provider/instances").jsonPath().getList("alias");
    }

    private String clientId(String clientId) {
        return adminGet(REALM + "/clients?clientId={c}", clientId).path("[0].id");
    }

    private void loeschen(String pfad) {
        given().auth().oauth2(admin).delete(ExportKeycloak.basisUrl + REALM + pfad).then().statusCode(204);
    }

    private void loeschenFallsVorhanden(String pfad) {
        int status = given().auth().oauth2(admin).delete(ExportKeycloak.basisUrl + REALM + pfad).statusCode();
        assertThat(status).isIn(204, 404);
    }

    private static Map<String, Object> benutzer(String name, boolean mitTotp) {
        return benutzer(name, mitTotp, PASSWORT);
    }

    private static Map<String, Object> benutzer(String name, boolean mitTotp, String passwort) {
        List<Map<String, Object>> zugang = mitTotp
                ? List.of(passwort(passwort), Map.of("type", "otp", "userLabel", "Probe",
                        "secretData", "{\"value\":\"" + Testanmeldung.OTP_SECRET + "\"}",
                        "credentialData", "{\"subType\":\"totp\",\"digits\":6,\"counter\":0,\"period\":30,\"algorithm\":\"HmacSHA1\"}"))
                : List.of(passwort(passwort));
        return Map.of("username", name, "enabled", true, "email", name + "@example.invalid", "emailVerified", true,
                "firstName", "Probe", "lastName", name, "attributes", Map.of("mandant", List.of("urinet")),
                "requiredActions", List.of(), "credentials", zugang);
    }

    private String benutzerMitEmail(String name, String email, String mandant) {
        Map<String, Object> benutzer = new HashMap<>(benutzer(name, false));
        benutzer.put("email", email);
        benutzer.put("attributes", Map.of("mandant", List.of(mandant)));
        given().auth().oauth2(admin).contentType(ContentType.JSON).body(benutzer)
                .post(ExportKeycloak.basisUrl + REALM + "/users").then().statusCode(201);
        return adminGet(REALM + "/users?exact=true&username={name}", name).path("[0].id");
    }

    private static Map<String, Object> passwort(String wert) {
        return Map.of("type", "password", "value", wert, "temporary", false);
    }

    /** Ein Client mit Direct Grant, wie ihn ein Administrator nachträglich anlegen könnte. */
    private static Map<String, Object> probeClient(String clientId, boolean mitAudience) {
        List<Map<String, Object>> mapper = mitAudience
                ? List.of(Map.of("name", "audience-archiv-api", "protocol", "openid-connect",
                    "protocolMapper", "oidc-audience-mapper",
                    "config", Map.of("included.client.audience", "archiv-api", "access.token.claim", "true")))
                : List.of();
        return Map.of("clientId", clientId, "enabled", true, "publicClient", true, "standardFlowEnabled", false,
                "directAccessGrantsEnabled", true, "protocolMappers", mapper);
    }

    private void importieren(Map<String, Object> inhalt) {
        given().auth().oauth2(admin).contentType(ContentType.JSON).body(inhalt)
                .post(ExportKeycloak.basisUrl + REALM + "/partialImport").then().statusCode(200);
    }

    private Response adminGet(String pfad, Object... parameter) {
        Response antwort = given().auth().oauth2(admin).get(ExportKeycloak.basisUrl + pfad, parameter);
        assertThat(antwort.statusCode()).as(pfad).isEqualTo(200);
        return antwort;
    }

    private static String realmUrl() {
        return ExportKeycloak.basisUrl + "/realms/urinet-archiv";
    }
}
