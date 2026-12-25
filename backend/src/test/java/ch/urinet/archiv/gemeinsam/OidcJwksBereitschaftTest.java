package ch.urinet.archiv.gemeinsam;

import ch.urinet.archiv.gemeinsam.adapter.in.health.OidcBereitschaftWaechter;
import ch.urinet.archiv.gemeinsam.domain.Bereitschaftsfrist.Lage;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.ConfigProvider;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;

@Tag("start-3")
@QuarkusTest
@TestProfile(OidcJwksBereitschaftTest.ManuelleJwksKonfiguration.class)
class OidcJwksBereitschaftTest {

    @Inject
    OidcBereitschaftWaechter waechter;

    public static class ManuelleJwksKonfiguration implements QuarkusTestProfile {
        @Override
        public List<TestResourceEntry> testResources() {
            return List.of(new TestResourceEntry(FakeKeycloak.class));
        }

        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of(
                    "quarkus.oidc.discovery-enabled", "false",
                    "quarkus.oidc.jwks-path", "protocol/openid-connect/certs",
                    "quarkus.oidc.health.enabled", "false",
                    "quarkus.oidc.token.issuer", "${quarkus.oidc.auth-server-url}",
                    "archiv.oidc.jwks-bereitschaft.enabled", "true",
                    "archiv.oidc.public-issuer", "${quarkus.oidc.auth-server-url}");
        }
    }

    @Test
    void readinessUndTokenpruefungNutzenDenManuellenJwksEndpunkt() throws Exception {
        String issuer = ConfigProvider.getConfig().getValue("quarkus.oidc.auth-server-url", String.class);
        assertThat(ConfigProvider.getConfig().getValue("quarkus.oidc.discovery-enabled", boolean.class)).isFalse();
        assertThat(ConfigProvider.getConfig().getValue("quarkus.oidc.token.issuer", String.class)).isEqualTo(issuer);

        given().when().get("/q/health/ready").then().statusCode(200)
                .body(containsString("OIDC JWKS"));
        String token = FakeKeycloak.signiertesJwt(FakeKeycloak.schluesselDerRessource(), issuer);
        given().header("Authorization", "Bearer " + token)
                .when().get("/api/v1/api-tokens").then().statusCode(403);
        assertThat(waechter.pruefen(System.nanoTime())).contains(Lage.BEREIT);

        FakeKeycloak.spaeterNichtVerfuegbarMachen();
        given().when().get("/q/health/ready").then().statusCode(503)
                .body(containsString("OIDC JWKS"));
        assertThat(waechter.pruefen(System.nanoTime())).contains(Lage.WARTEN);

        FakeKeycloak.spaeterVerfuegbarMachen();
        given().when().get("/q/health/ready").then().statusCode(200);
    }
}
