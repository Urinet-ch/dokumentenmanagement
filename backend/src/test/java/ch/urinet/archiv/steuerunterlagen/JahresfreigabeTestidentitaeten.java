package ch.urinet.archiv.steuerunterlagen;

import ch.urinet.archiv.benutzer.adapter.out.stub.IdentitaetsDienstStub;
import ch.urinet.archiv.benutzer.application.IdentitaetsDienst;
import ch.urinet.archiv.gemeinsam.Testanmeldung;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import io.cucumber.java.Before;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.ConfigProvider;

import java.net.URI;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

import static io.restassured.RestAssured.given;

/** Stellt Test-Realm-Benutzer und die dazugehörigen Identitäten im Stub bereit. */
@ApplicationScoped
public class JahresfreigabeTestidentitaeten {

    private static final ConcurrentMap<String, String> SUBS = new ConcurrentHashMap<>();

    @Inject
    IdentitaetsDienst identitaet;

    @Before("@infra-jahresfreigabe-testidentitaeten")
    public void testbenutzerBereitstellen() {
        if (!(identitaet instanceof IdentitaetsDienstStub stub)) {
            throw new IllegalStateException("Test-Identitätsdienst ist nicht verfügbar");
        }
        benutzerImTestRealmBereitstellen("treuhaender-vhf-gsk", "vhf-gsk", Rolle.TREUHAENDER);
        benutzerSetzen(stub, "urinet", "treuhaender-urinet", Rolle.TREUHAENDER);
        benutzerSetzen(stub, "vhf-gsk", "treuhaender-vhf-gsk", Rolle.TREUHAENDER);
    }

    @Before("@infra-jahresfreigabe-privat-export")
    public void privatExportBenutzerBereitstellen() {
        if (!(identitaet instanceof IdentitaetsDienstStub stub)) {
            throw new IllegalStateException("Test-Identitätsdienst ist nicht verfügbar");
        }
        for (var eintrag : Map.of("inhaber-kbexport-test", Rolle.INHABER,
                "treuhaender-kbexport-test", Rolle.TREUHAENDER).entrySet()) {
            benutzerImTestRealmBereitstellen(eintrag.getKey(), "fabian-aschwanden", eintrag.getValue());
            benutzerSetzen(stub, "fabian-aschwanden", eintrag.getKey(), eintrag.getValue());
        }
    }

    @Before("@infra-jahresfreigabe-zielpruefung")
    public void weitereTestbenutzerBereitstellen() {
        if (!(identitaet instanceof IdentitaetsDienstStub stub)) {
            throw new IllegalStateException("Test-Identitätsdienst ist nicht verfügbar");
        }
        benutzerSetzen(stub, "urinet", "mitarbeiter-urinet", Rolle.MITARBEITER);
        benutzerSetzen(stub, "vhf-gsk", "inhaber-vhf-gsk", Rolle.INHABER);
    }

    private static void benutzerImTestRealmBereitstellen(String name, String mandant, Rolle rolle) {
        String realmUrl = ConfigProvider.getConfig().getValue("quarkus.oidc.auth-server-url", String.class);
        URI realm = URI.create(realmUrl);
        if (!"http".equals(realm.getScheme()) || !List.of("localhost", "127.0.0.1").contains(realm.getHost())) {
            throw new IllegalStateException("Testidentitäten benötigen einen lokalen Keycloak-Dev-Service");
        }
        String basis = realmUrl.substring(0, realmUrl.indexOf("/realms/"));
        String adminPfad = basis + "/admin/realms/urinet-archiv";
        String admin = given().formParam("grant_type", "password").formParam("client_id", "admin-cli")
                .formParam("username", "admin").formParam("password", "admin")
                .post(basis + "/realms/master/protocol/openid-connect/token")
                .then().statusCode(200).extract().path("access_token");
        Map<String, Object> passwort = Map.of("type", "password", "value", Testanmeldung.PASSWORT, "temporary", false);
        Map<String, Object> otp = Map.of("type", "otp", "userLabel", "Test",
                "secretData", "{\"value\":\"" + Testanmeldung.OTP_SECRET + "\"}",
                "credentialData", "{\"subType\":\"totp\",\"digits\":6,\"counter\":0,\"period\":30,"
                        + "\"algorithm\":\"HmacSHA1\"}");
        Map<String, Object> benutzer = Map.of("username", name, "enabled", true,
                "email", name + "@example.invalid", "emailVerified", true,
                "firstName", rolle == Rolle.TREUHAENDER ? "Treuhaender" : "Inhaber", "lastName", "Test",
                "attributes", Map.of("mandant", List.of(mandant)), "requiredActions", List.of(),
                "credentials", List.of(passwort, otp));
        given().auth().oauth2(admin).contentType("application/json")
                .body(Map.of("ifResourceExists", "SKIP", "users", List.of(benutzer)))
                .post(adminPfad + "/partialImport").then().statusCode(200);
        String id = given().auth().oauth2(admin).queryParam("username", name)
                .queryParam("exact", true).get(adminPfad + "/users")
                .then().statusCode(200).extract().path("[0].id");
        Map<String, Object> rollenDaten = given().auth().oauth2(admin)
                .get(adminPfad + "/roles/" + rolle.name().toLowerCase(Locale.ROOT))
                .then().statusCode(200).extract().jsonPath().getMap("$");
        given().auth().oauth2(admin).contentType("application/json").body(List.of(rollenDaten))
                .post(adminPfad + "/users/" + id + "/role-mappings/realm").then().statusCode(204);
    }

    private static void benutzerSetzen(IdentitaetsDienstStub stub, String mandant, String benutzername,
                                       Rolle... rollen) {
        String id = SUBS.computeIfAbsent(benutzername, Testanmeldung::sub);
        stub.testBenutzerSetzen(mandant, new IdentitaetsDienst.Benutzer(id, benutzername,
                benutzername + "@example.invalid", benutzername, "Test", true, Set.of(rollen), Set.of(),
                false, false));
    }
}
