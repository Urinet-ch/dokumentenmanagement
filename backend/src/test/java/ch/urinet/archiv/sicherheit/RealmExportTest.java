package ch.urinet.archiv.sicherheit;

import ch.urinet.archiv.sicherheit.domain.ApiTokenScope;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import jakarta.annotation.security.RolesAllowed;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.lang.reflect.AnnotatedElement;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Der Realm-Export enthält nur das Dienstkonto und keine Dienstkonto-Secrets; der Test-Realm ist der Export
 * plus Testanteile (Benutzer, Clients {@code archiv-test*}, localhost für {@code archiv-pwa}).
 */
class RealmExportTest {

    private static final Path KEYCLOAK = Path.of("../deploy/keycloak");
    /** Felder der Keycloak-Darstellung, die Benutzer oder Geheimnisse tragen (Realm, Clients, SMTP, Schlüssel, IdP, LDAP). */
    private static final Set<String> HEIKLE_FELDER = Set.of("users", "federatedUsers", "credentials", "secret",
            "secretData", "password", "privateKey", "clientSecret", "bindCredential", "registrationAccessToken",
            "keystorePassword", "keyPassword", "client.secret.rotated", "authTokenClientSecret",
            "saml.signing.private.key", "saml.encryption.private.key");
    private static final String LOKAL = "http://localhost:8080";
    private static final ObjectMapper JSON = new ObjectMapper();

    @Test
    void passwortlisteIstImImageUndEnthaeltHaeufigeEintraege() throws IOException {
        Path liste = Path.of("../deploy/infomaniak/keycloak/haeufige-passwoerter.txt");
        List<String> eintraege = Files.readAllLines(liste);
        assertThat(eintraege).hasSize(10_000).doesNotHaveDuplicates().contains("123456789012");
        assertThat(eintraege).allMatch(eintrag -> eintrag.matches("[a-z0-9]{12,40}"));
        assertThat(Files.readString(Path.of("../deploy/infomaniak/keycloak/Dockerfile")))
                .contains("infomaniak/keycloak/haeufige-passwoerter.txt /opt/keycloak/data/password-blacklists/haeufige-passwoerter.txt",
                        "infomaniak/keycloak/passwortliste-lizenz.txt /opt/keycloak/data/archiv-lizenzen/passwortliste-lizenz.txt");
    }

    @Test
    void passwortlistenVorlageBewahrtBestehendeRegeln() throws IOException, InterruptedException {
        Process lauf = new ProcessBuilder("bash",
                "../deploy/infomaniak/keycloak/test/sr-b2-05-passwortliste-vorlage-test.sh")
                .redirectErrorStream(true).start();
        String ausgabe = new String(lauf.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertThat(lauf.waitFor()).as(ausgabe).isZero();
    }

    /** Mapper, die den Claim {@code acr} selbst setzen (jeder Typ, an Clients und Client-Scopes); nur Keycloak setzt ihn. */
    static List<String> acrMapper(JsonNode realm) {
        List<String> treffer = new ArrayList<>();
        for (String bereich : List.of("clients", "clientScopes")) {
            for (JsonNode traeger : realm.path(bereich)) {
                for (JsonNode mapper : traeger.path("protocolMappers")) {
                    if ("acr".equals(mapper.path("config").path("claim.name").asText())) {
                        treffer.add(bereich + "/" + traeger.path(bereich.equals("clients") ? "clientId" : "name").asText()
                                + "/" + mapper.path("name").asText());
                    }
                }
            }
        }
        return treffer;
    }

    @Test
    void acrMapperWerdenAuchInClientScopesUndJedenTypsErkannt() throws IOException {
        JsonNode realm = JSON.readTree("""
                {"clients": [{"clientId": "a", "protocolMappers": [
                   {"name": "fest", "protocolMapper": "oidc-hardcoded-claim-mapper",
                    "config": {"claim.name": "acr", "claim.value": "2"}},
                   {"name": "anderer", "protocolMapper": "oidc-usermodel-attribute-mapper",
                    "config": {"claim.name": "mandant"}}]}],
                 "clientScopes": [{"name": "s", "protocolMappers": [
                   {"name": "attribut", "protocolMapper": "oidc-usermodel-attribute-mapper",
                    "config": {"claim.name": "acr"}},
                   {"name": "stufe", "protocolMapper": "oidc-acr-mapper", "config": {}}]}]}
                """);
        assertThat(acrMapper(realm)).containsExactly("clients/a/fest", "clientScopes/s/attribut");
        assertThat(acrMapper(JSON.readTree(KEYCLOAK.resolve("realm-test.json").toFile())))
                .as("der Testweg im Test-Realm wird erkannt").contains("clients/archiv-test/test-passkey-acr");
    }

    @Test
    void passkeyStepUpIstAufWebauthnUndStufeZweiBegrenzt() throws IOException {
        JsonNode export = JSON.readTree(KEYCLOAK.resolve("realm-export.json").toFile());
        JsonNode mapping = JSON.readTree(client(export, "archiv-pwa").path("attributes").path("acr.loa.map").asText());
        assertThat(mapping.path("2").asInt()).isEqualTo(2);
        assertThat(acrMapper(export)).isEmpty();
        JsonNode flows = export.path("authenticationFlows");
        JsonNode stufe = null;
        JsonNode anmeldung = null;
        for (JsonNode flow : flows) {
            if ("browser-passkey-stufe-2".equals(flow.path("alias").asText())) stufe = flow;
            if ("browser-passkey-step-up".equals(flow.path("alias").asText())) anmeldung = flow;
        }
        assertThat(stufe).isNotNull();
        assertThat(anmeldung).isNotNull();
        assertThat(anmeldung.path("authenticationExecutions")).hasSize(2);
        assertThat(anmeldung.path("authenticationExecutions").get(1).path("flowAlias").asText())
                .isEqualTo("browser-passkey-stufe-2");
        assertThat(anmeldung.path("authenticationExecutions").get(1).path("requirement").asText())
                .isEqualTo("CONDITIONAL");
        JsonNode schritte = stufe.path("authenticationExecutions");
        assertThat(schritte).hasSize(2);
        assertThat(schritte.get(0).path("authenticator").asText()).isEqualTo("conditional-level-of-authentication");
        assertThat(schritte.get(0).path("authenticatorConfig").asText()).isEqualTo("api-token-loa-2");
        assertThat(schritte.get(0).path("requirement").asText()).isEqualTo("REQUIRED");
        assertThat(schritte.get(1).path("authenticator").asText()).isEqualTo("webauthn-authenticator-passwordless");
        assertThat(schritte.get(1).path("requirement").asText()).isEqualTo("REQUIRED");
        JsonNode konfig = null;
        for (JsonNode eintrag : export.path("authenticatorConfig")) {
            if ("api-token-loa-2".equals(eintrag.path("alias").asText())) konfig = eintrag.path("config");
        }
        assertThat(konfig).isNotNull();
        assertThat(konfig.path("loa-condition-level").asText()).isEqualTo("2");
        assertThat(konfig.path("loa-max-age").asText()).isEqualTo("0");
    }

    @Test
    @Tag("spec-01")
    @Tag("teilnachweis-2.1")
    void realmKonfiguriertBegrenzteAnmeldeversuche() throws IOException {
        JsonNode export = JSON.readTree(KEYCLOAK.resolve("realm-export.json").toFile());
        assertThat(export.path("bruteForceProtected").isBoolean()).isTrue();
        assertThat(export.path("bruteForceProtected").asBoolean()).isTrue();
        assertThat(export.path("permanentLockout").isBoolean()).isTrue();
        assertThat(export.path("permanentLockout").asBoolean()).isFalse();
        assertThat(export.path("failureFactor").isIntegralNumber()).isTrue();
        assertThat(export.path("failureFactor").asInt()).isPositive();
    }

    @Test
    void scopeMappingsEnthaltenAlleVerwendetenRealmRollen() throws IOException {
        Set<String> apiScopes = Arrays.stream(ApiTokenScope.values()).map(ApiTokenScope::rolle)
                .collect(Collectors.toSet());
        Set<String> rollen = new ClassFileImporter().withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                .importPackages("ch.urinet.archiv").stream().map(JavaClass::reflect)
                .flatMap(klasse -> Stream.concat(Stream.of(klasse), Arrays.stream(klasse.getDeclaredMethods())))
                .map(element -> ((AnnotatedElement) element).getAnnotation(RolesAllowed.class))
                .filter(java.util.Objects::nonNull).flatMap(annotation -> Arrays.stream(annotation.value()))
                .filter(rolle -> !apiScopes.contains(rolle)).collect(Collectors.toSet());
        Set<String> archivRollen = Arrays.stream(Rolle.values()).map(Rolle::code).collect(Collectors.toSet());
        assertThat(rollen).isNotEmpty().containsAll(archivRollen);
        assertThat(archivRollen).containsAll(rollen);
        JsonNode export = JSON.readTree(KEYCLOAK.resolve("realm-export.json").toFile());
        for (String client : List.of("archiv-pwa", "archiv-verwaltung")) {
            List<JsonNode> mappings = new ArrayList<>();
            export.path("scopeMappings").forEach(mapping -> {
                if (client.equals(mapping.path("client").asText())) {
                    mappings.add(mapping);
                }
            });
            assertThat(mappings).as("Scope-Zuordnung für %s", client).hasSize(1);
            assertThat(mappings.getFirst().path("roles")).extracting(JsonNode::asText).containsAll(rollen);
        }
    }

    @Test
    void exportOhnePersonenUndOhneSecrets() throws IOException {
        JsonNode export = JSON.readTree(KEYCLOAK.resolve("realm-export.json").toFile());
        JsonNode google = export.path("identityProviders").path(0);
        assertThat(export.path("identityProviders").size()).isEqualTo(1);
        assertThat(google.path("alias").asText()).isEqualTo("google");
        assertThat(google.path("providerId").asText()).isEqualTo("google");
        assertThat(google.path("enabled").asBoolean()).isFalse();
        assertThat(google.path("trustEmail").asBoolean()).isFalse();
        assertThat(google.path("storeToken").asBoolean()).isFalse();
        assertThat(google.path("config").path("syncMode").asText()).isEqualTo("IMPORT");
        assertThat(google.path("firstBrokerLoginFlowAlias").asText()).isEqualTo("google-nur-verknuepft");
        assertThat(google.path("postBrokerLoginFlowAlias").asText()).isEqualTo("google-totp-pflicht");
        assertThat(google.path("config").path("clientId").asText()).isEqualTo("${GOOGLE_CLIENT_ID}");
        assertThat(google.path("config").path("clientSecret").asText()).isEqualTo("${GOOGLE_CLIENT_SECRET}");
        assertThat(google.path("mappers").isMissingNode()).isTrue();

        JsonNode verwaltung = client(export, "archiv-verwaltung");
        JsonNode pwa = client(export, "archiv-pwa");
        assertThat(pwa.path("fullScopeAllowed").asBoolean(true)).isFalse();
        assertThat(verwaltung.path("fullScopeAllowed").asBoolean(true)).isFalse();
        List<JsonNode> defaultRoles = new ArrayList<>();
        export.path("roles").path("realm").forEach(role -> {
            if ("default-roles-urinet-archiv".equals(role.path("name").asText())) {
                defaultRoles.add(role);
            }
        });
        assertThat(defaultRoles).hasSize(1);
        assertThat(pwa.path("defaultClientScopes")).extracting(JsonNode::asText)
                .containsExactly("web-origins", "acr", "profile", "roles", "basic", "email");
        assertThat(pwa.path("optionalClientScopes")).isEmpty();
        assertThat(defaultRoles.getFirst().path("composites").path("realm"))
                .extracting(JsonNode::asText).doesNotContain("offline_access");
        assertThat(export.path("revokeRefreshToken").asBoolean()).isTrue();
        assertThat(export.path("refreshTokenMaxReuse").asInt()).isZero();
        assertThat(export.path("offlineSessionIdleTimeout").asInt()).isEqualTo(1800);
        assertThat(export.path("offlineSessionMaxLifespanEnabled").asBoolean()).isTrue();
        assertThat(export.path("offlineSessionMaxLifespan").asInt()).isEqualTo(2592000);
        assertThat(pwa.path("redirectUris")).extracting(JsonNode::asText)
                .containsExactly("${ARCHIV_BASIS_URL}/anmeldung")
                .allSatisfy(uri -> assertThat(uri).doesNotContain("*"));
        assertThat(pwa.path("webOrigins")).extracting(JsonNode::asText).containsExactly("${ARCHIV_BASIS_URL}");
        assertThat(pwa.path("attributes").path("post.logout.redirect.uris").asText())
                .isEqualTo("${ARCHIV_BASIS_URL}/")
                .doesNotContain("*");
        assertThat(verwaltung.has("secret")).isFalse();
        assertThat(verwaltung.path("publicClient").asBoolean(true)).isFalse();
        assertThat(verwaltung.path("bearerOnly").asBoolean(true)).isFalse();
        assertThat(verwaltung.path("serviceAccountsEnabled").asBoolean()).isTrue();
        assertThat(verwaltung.path("standardFlowEnabled").asBoolean(true)).isFalse();
        assertThat(verwaltung.path("implicitFlowEnabled").asBoolean(true)).isFalse();
        assertThat(verwaltung.path("directAccessGrantsEnabled").asBoolean(true)).isFalse();
        assertThat(verwaltung.path("defaultClientScopes")).extracting(JsonNode::asText).contains("kc-admin-api", "roles");
        assertThat(export.path("users")).hasSize(1);
        JsonNode dienstkonto = export.path("users").get(0);
        assertThat(dienstkonto.path("serviceAccountClientId").asText()).isEqualTo("archiv-verwaltung");
        assertThat(dienstkonto.path("username").asText()).isEqualTo("service-account-archiv-verwaltung");
        assertThat(dienstkonto.path("clientRoles").size()).isEqualTo(1);
        assertThat(dienstkonto.path("clientRoles").path("realm-management")).extracting(JsonNode::asText)
                .containsExactlyInAnyOrder("query-users", "view-users", "manage-users");
        assertThat(dienstkonto.has("realmRoles")).isFalse();
        ObjectNode bereinigt = export.deepCopy();
        bereinigt.remove("identityProviders");
        JsonNode passkeyConfig = bereinigt.path("authenticatorConfig").get(0);
        assertThat(passkeyConfig.path("alias").asText()).isEqualTo("otp-nur-ohne-passkey");
        assertThat(passkeyConfig.path("config").path("credentials").asText()).isEqualTo("webauthn-passwordless");
        ((ObjectNode) passkeyConfig.path("config")).remove("credentials");
        ((ObjectNode) bereinigt.path("users").get(0)).remove("clientRoles");
        ArrayNode konten = (ArrayNode) bereinigt.remove("users");
        assertThat(heikleFelder(konten)).isEmpty();
        assertThat(heikleFelder(bereinigt)).as("Personen oder Secrets im Realm-Export").isEmpty();
        for (JsonNode client : export.path("clients")) {
            boolean ohneSecret = client.path("publicClient").asBoolean() || client.path("bearerOnly").asBoolean()
                    || "archiv-verwaltung".equals(client.path("clientId").asText());
            assertThat(ohneSecret).as(client.path("clientId").asText()).isTrue();
            assertThat(client.has("secret")).as(client.path("clientId").asText()).isFalse();
        }
        assertThat(export.toString()).doesNotContain("localhost");
        assertThat(export.path("eventsEnabled").asBoolean()).isTrue();
        assertThat(export.path("eventsListeners")).isEmpty();
        assertThat(export.path("adminEventsEnabled").asBoolean()).isTrue();
        assertThat(export.path("adminEventsDetailsEnabled").asBoolean()).isFalse();
        assertThat(export.path("eventsExpiration").asInt()).isEqualTo(400 * 24 * 60 * 60);
        assertThat(export.path("attributes").path("adminEventsExpiration").asText()).isEqualTo("34560000");
        assertThat(export.path("accessTokenLifespan").asInt()).isEqualTo(300);
        assertThat(export.path("actionTokenGeneratedByAdminLifespan").asInt()).isEqualTo(86400);
        assertThat(export.path("passwordPolicy").asText()).isEqualTo(
                "length(12) and notUsername and notEmail and passwordBlacklist(haeufige-passwoerter.txt)");
        List<JsonNode> mapper = new ArrayList<>();
        client(export, "archiv-pwa").path("protocolMappers").forEach(k -> {
            if ("auth_time".equals(k.path("name").asText())) {
                mapper.add(k);
            }
        });
        assertThat(mapper).hasSize(1);
        assertThat(mapper.getFirst().path("protocolMapper").asText()).isEqualTo("oidc-usersessionmodel-note-mapper");
        assertThat(mapper.getFirst().path("config").path("user.session.note").asText()).isEqualTo("AUTH_TIME");
        assertThat(mapper.getFirst().path("config").path("claim.name").asText()).isEqualTo("auth_time");
        assertThat(mapper.getFirst().path("config").path("jsonType.label").asText()).isEqualTo("long");
        assertThat(mapper.getFirst().path("config").path("access.token.claim").asText()).isEqualTo("true");
        assertThat(export.path("enabledEventTypes"))
                .extracting(JsonNode::asText)
                .contains("LOGIN", "LOGIN_ERROR", "LOGOUT", "CODE_TO_TOKEN", "REFRESH_TOKEN_ERROR",
                        "IDENTITY_PROVIDER_LOGIN", "IDENTITY_PROVIDER_LOGIN_ERROR",
                        "IDENTITY_PROVIDER_FIRST_LOGIN_ERROR", "FEDERATED_IDENTITY_LINK",
                        "REMOVE_FEDERATED_IDENTITY", "UPDATE_CREDENTIAL", "REMOVE_CREDENTIAL",
                        "UPDATE_TOTP", "REMOVE_TOTP");
        assertThat(export.path("authenticationFlows").findValuesAsText("alias"))
                .contains("google-nur-verknuepft", "google-totp-pflicht");
    }

    /**
     * Das Benutzerverzeichnis (Req 10.10) übernimmt den Benutzernamen als Name, weil nur der Admin ihn ändern darf
     * (Review PR #88, S4). Seit Spec 06, Req 11.5 (Entscheid Fabian 28.11.2026) ändert der Benutzer in der Kontoverwaltung
     * auch Vor- und Nachname nicht mehr selbst; Wirkung gegen Keycloak: {@code RealmExportKeycloakTest}.
     */
    @Test
    @Tag("req-5.2")
    @Tag("mf-05")
    void benutzerprofilBehaeltSeineBerechtigungen() throws IOException {
        JsonNode export = JSON.readTree(KEYCLOAK.resolve("realm-export.json").toFile());
        assertThat(export.path("editUsernameAllowed").asBoolean(true)).isFalse();
        List<JsonNode> profile = export.findValues("kc.user.profile.config");
        assertThat(profile).hasSize(1);
        JsonNode attribute = JSON.readTree(profile.getFirst().get(0).asText()).path("attributes");
        Map<String, List<String>> bearbeiten = new java.util.HashMap<>();
        Map<String, List<String>> ansehen = new java.util.HashMap<>();
        for (JsonNode attribut : attribute) {
            String name = attribut.path("name").asText();
            List<String> edit = new ArrayList<>();
            List<String> view = new ArrayList<>();
            attribut.path("permissions").path("edit").forEach(r -> edit.add(r.asText()));
            attribut.path("permissions").path("view").forEach(r -> view.add(r.asText()));
            assertThat(bearbeiten.put(name, edit)).as("Doppeltes Profilattribut").isNull();
            ansehen.put(name, view);
        }
        assertThat(bearbeiten).containsOnlyKeys("username", "email", "firstName", "lastName", "mandant");
        assertThat(bearbeiten.get("username")).containsExactly("admin");
        assertThat(bearbeiten.get("email")).containsExactly("admin");
        assertThat(bearbeiten.get("mandant")).containsExactly("admin");
        assertThat(bearbeiten.get("firstName")).containsExactly("admin");
        assertThat(bearbeiten.get("lastName")).containsExactly("admin");
        assertThat(ansehen.get("mandant")).containsExactly("admin");
        JsonNode mandant = null;
        for (JsonNode attribut : attribute) {
            if ("mandant".equals(attribut.path("name").asText())) {
                mandant = attribut;
            }
        }
        assertThat(mandant.path("multivalued").asBoolean(true)).isFalse();
        assertThat(mandant.path("required").path("roles")).extracting(JsonNode::asText).containsExactly("admin");
        assertThat(mandant.path("validations").path("pattern").path("pattern").asText())
                .isEqualTo("^[a-z0-9]+(-[a-z0-9]+)*$");
        JsonNode mandantMapper = null;
        for (JsonNode mapper : client(export, "archiv-pwa").path("protocolMappers")) {
            if ("mandant".equals(mapper.path("name").asText())) {
                mandantMapper = mapper;
            }
        }
        assertThat(mandantMapper).isNotNull();
        assertThat(mandantMapper.path("protocolMapper").asText()).isEqualTo("oidc-usermodel-attribute-mapper");
        assertThat(mandantMapper.path("config").path("user.attribute").asText()).isEqualTo("mandant");
        assertThat(mandantMapper.path("config").path("claim.name").asText()).isEqualTo("mandant");
        assertThat(mandantMapper.path("config").path("multivalued").asText()).isEqualTo("false");
        assertThat(mandantMapper.path("config").path("access.token.claim").asText()).isEqualTo("true");
        for (String name : List.of("username", "email", "firstName", "lastName")) {
            assertThat(ansehen.get(name)).containsExactly("admin", "user");
        }
    }

    @Test
    void passkeyIstFreiwilligUndVerlangtPersonenpruefung() throws IOException {
        JsonNode export = JSON.readTree(KEYCLOAK.resolve("realm-export.json").toFile());
        assertThat(export.path("webAuthnPolicyPasswordlessRpId").asText()).isEqualTo("${ARCHIV_PASSKEY_RP_ID}");
        assertThat(export.path("webAuthnPolicyPasswordlessAttestationConveyancePreference").asText()).isEqualTo("none");
        assertThat(export.path("webAuthnPolicyPasswordlessResidentKey").asText()).isEqualTo("required");
        assertThat(export.path("webAuthnPolicyPasswordlessUserVerificationRequirement").asText()).isEqualTo("required");
        assertThat(export.path("webAuthnPolicyPasswordlessPasskeysEnabled").asBoolean()).isTrue();
        assertThat(export.path("webAuthnPolicyPasswordlessMediation").asText()).isEqualTo("conditional");
        for (String alias : List.of("webauthn-register-passwordless", "delete_credential")) {
            List<JsonNode> aktionen = new ArrayList<>();
            export.path("requiredActions").forEach(a -> {
                if (alias.equals(a.path("alias").asText())) {
                    aktionen.add(a);
                }
            });
            assertThat(aktionen).hasSize(1);
            assertThat(aktionen.getFirst().path("providerId").asText()).isEqualTo(alias);
            assertThat(aktionen.getFirst().path("enabled").asBoolean()).isTrue();
            assertThat(aktionen.getFirst().path("defaultAction").asBoolean()).isFalse();
        }
        JsonNode scope = export.path("clientScopeMappings").path("account").path(0);
        assertThat(scope.path("client").asText()).isEqualTo("account-console");
        assertThat(scope.path("roles")).extracting(JsonNode::asText)
                .containsExactlyInAnyOrder("manage-account", "view-profile");
    }

    @Test
    void testRealmIstExportPlusTestanteile() throws IOException {
        ObjectNode test = (ObjectNode) JSON.readTree(KEYCLOAK.resolve("realm-test.json").toFile());
        assertThat(test.path("users")).isNotEmpty();
        assertThat(test.path("smtpServer").path("host").asText()).isEqualTo("mailpit");
        assertThat(test.path("smtpServer").path("port").asText()).isEqualTo("1025");
        test.remove("smtpServer");
        ObjectNode verwaltung = (ObjectNode) client(test, "archiv-verwaltung");
        assertThat(verwaltung.path("secret").asText()).isEqualTo(ExportKeycloak.VERWALTUNG_TESTWERT);
        verwaltung.remove("secret");
        JsonNode testPwa = client(test, "archiv-pwa");
        assertThat(testPwa.path("redirectUris").toString()).doesNotContain("*");
        assertThat(testPwa.path("attributes").path("post.logout.redirect.uris").asText()).doesNotContain("*");
        ArrayNode benutzer = (ArrayNode) test.path("users");
        for (int i = benutzer.size() - 1; i >= 0; i--) {
            if (!"archiv-verwaltung".equals(benutzer.get(i).path("serviceAccountClientId").asText())) {
                benutzer.remove(i);
            }
        }
        ArrayNode clients = (ArrayNode) test.path("clients");
        for (int i = clients.size() - 1; i >= 0; i--) {
            JsonNode client = clients.get(i);
            if (client.path("clientId").asText().startsWith("archiv-test")) {
                clients.remove(i);
            } else if ("archiv-pwa".equals(client.path("clientId").asText())) {
                ohneLokal((ArrayNode) client.path("redirectUris"));
                ohneLokal((ArrayNode) client.path("webOrigins"));
                assertThat(client.path("redirectUris")).extracting(JsonNode::asText)
                        .containsExactly(ExportKeycloak.PWA_TEST_URL + "/anmeldung");
                assertThat(client.path("webOrigins")).extracting(JsonNode::asText)
                        .containsExactly(ExportKeycloak.PWA_TEST_URL);
                ((ArrayNode) client.path("redirectUris")).set(0,
                        JSON.getNodeFactory().textNode("${ARCHIV_BASIS_URL}/anmeldung"));
                ((ArrayNode) client.path("webOrigins")).set(0, JSON.getNodeFactory().textNode("${ARCHIV_BASIS_URL}"));
                ObjectNode attribute = (ObjectNode) client.path("attributes");
                assertThat(attribute.path("post.logout.redirect.uris").asText())
                        .isEqualTo(ExportKeycloak.PWA_TEST_URL + "/##" + LOKAL + "/");
                attribute.put("post.logout.redirect.uris", "${ARCHIV_BASIS_URL}/");
            }
        }
        ArrayNode identityProviders = (ArrayNode) test.path("identityProviders");
        for (int i = identityProviders.size() - 1; i >= 0; i--) {
            if ("archiv-test-oidc".equals(identityProviders.get(i).path("alias").asText())) {
                identityProviders.remove(i);
            }
        }
        ObjectNode export = (ObjectNode) JSON.readTree(KEYCLOAK.resolve("realm-export.json").toFile());
        assertThat(test.path("webAuthnPolicyPasswordlessRpId").asText()).isEqualTo("localhost");
        assertThat(export.path("webAuthnPolicyPasswordlessRpId").asText()).isEqualTo("${ARCHIV_PASSKEY_RP_ID}");
        test.put("webAuthnPolicyPasswordlessRpId", "${ARCHIV_PASSKEY_RP_ID}");
        assertThat(export.remove("loginTheme").asText()).isEqualTo("urinet-archiv");
        assertThat(export.remove("emailTheme").asText()).isEqualTo("urinet-archiv");
        assertThat(test).isEqualTo(export);
    }

    @Test
    void erkenntHeikleFelderUndUebergehtHarmlose() {
        JsonNode probe = JSON.valueToTree(Map.of(
                "users", List.of(),
                "smtpServer", Map.of("host", "mail.example.invalid", "password", "x", "authTokenClientSecret", "x"),
                "clients", List.of(Map.of("clientId", "c", "secret", "x", "registrationAccessToken", "x",
                        "attributes", Map.of("client.secret.rotated", "x", "saml.signing.private.key", "x",
                                "saml.encryption.private.key", "x"))),
                "components", Map.of("keys", List.of(Map.of("config", Map.of("privateKey", List.of("x"),
                        "keystorePassword", List.of("x"), "keyPassword", List.of("x"))))),
                "identityProviders", List.of(Map.of("config", Map.of("clientSecret", "x"))),
                "resetPasswordAllowed", false,
                "passwordPolicy", "length(12)",
                "requiredCredentials", List.of("password"),
                "otpPolicyType", "totp"));
        assertThat(heikleFelder(probe)).containsExactlyInAnyOrder("$.users", "$.smtpServer.password",
                "$.smtpServer.authTokenClientSecret",
                "$.clients[0].secret", "$.clients[0].registrationAccessToken",
                "$.clients[0].attributes.client.secret.rotated", "$.clients[0].attributes.saml.signing.private.key",
                "$.clients[0].attributes.saml.encryption.private.key",
                "$.components.keys[0].config.privateKey", "$.components.keys[0].config.keystorePassword",
                "$.components.keys[0].config.keyPassword", "$.identityProviders[0].config.clientSecret");
    }

    private static List<String> heikleFelder(JsonNode wurzel) {
        List<String> funde = new ArrayList<>();
        durchsuchen(wurzel, "$", funde);
        return funde;
    }

    private static JsonNode client(JsonNode realm, String clientId) {
        List<JsonNode> treffer = new ArrayList<>();
        realm.path("clients").forEach(client -> {
            if (clientId.equals(client.path("clientId").asText())) {
                treffer.add(client);
            }
        });
        assertThat(treffer).hasSize(1);
        return treffer.getFirst();
    }

    private static void durchsuchen(JsonNode knoten, String pfad, List<String> funde) {
        if (knoten.isObject()) {
            knoten.properties().forEach(e -> {
                String unterpfad = pfad + "." + e.getKey();
                if (HEIKLE_FELDER.contains(e.getKey())) {
                    funde.add(unterpfad);
                }
                durchsuchen(e.getValue(), unterpfad, funde);
            });
        } else if (knoten.isArray()) {
            for (int i = 0; i < knoten.size(); i++) {
                durchsuchen(knoten.get(i), pfad + "[" + i + "]", funde);
            }
        }
    }

    private static void ohneLokal(ArrayNode werte) {
        for (int i = werte.size() - 1; i >= 0; i--) {
            if (werte.get(i).asText().startsWith(LOKAL)
                    || "http://127.0.0.1/passkey-test-callback".equals(werte.get(i).asText())) {
                werte.remove(i);
            }
        }
    }
}
