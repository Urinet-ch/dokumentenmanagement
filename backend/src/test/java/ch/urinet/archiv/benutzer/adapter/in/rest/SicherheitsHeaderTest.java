package ch.urinet.archiv.benutzer.adapter.in.rest;

import ch.urinet.archiv.benutzer.adapter.out.stub.IdentitaetsDienstStub;
import ch.urinet.archiv.benutzer.application.IdentitaetsDienst;
import ch.urinet.archiv.gemeinsam.Testanmeldung;
import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.mandant.application.MandantProvisionierung;
import ch.urinet.archiv.mandant.application.MandantRegister;
import ch.urinet.archiv.mandant.domain.MandantCode;
import io.quarkus.arc.ClientProxy;
import io.quarkus.test.junit.QuarkusMock;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import io.restassured.response.Response;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.ConfigProvider;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.util.List;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.is;

@QuarkusTest
@Tag("start-4")
@TestProfile(VerwaltungCacheHttpTest.Isoliert.class)
class SicherheitsHeaderTest {

    @Inject
    IdentitaetsDienst identitaet;
    @Inject
    MandantProvisionierung provisionierung;
    @Inject
    MandantRegister register;

    @Test
    void webAppAntwortVerhindertEinbettungInFrames() {
        pruefeCsp(given().get("/"));
        pruefeCsp(given().get("/q/health/ready").then().statusCode(200).extract().response());
        pruefeCsp(given().get("/api/v1/benutzer").then().statusCode(401).extract().response());
    }

    @Test
    void sicherheitsHeaderAuchBeiErfolgUndFehlern() {
        pruefeHeader(given().queryParam("domain", "beispiel.test.invalid").get("/api/v1/branding"), 200, false);
        pruefeHeader(given().get("/api/v1/benutzer"), 401, false);
        pruefeHeader(given().get("/api/v1/public/v1/dokumente"), 404, false);
        pruefeHeader(given().get("/public/v1/dokumente"), 401, true);
        pruefeHeader(given().get("/q/health/ready"), 200, false);
    }

    @Test
    void pwaAntwortenErhaltenRessourcenUndCacheHeader() {
        Response startseite = given().get("/");
        pruefeHeader(startseite, startseite.statusCode(), false);
        assertThat(startseite.header("Cache-Control")).isEqualTo("no-cache");

        Response manifest = given().get("/manifest.webmanifest");
        pruefeHeader(manifest, manifest.statusCode(), false);
        assertThat(manifest.header("Content-Type")).isEqualTo("application/manifest+json");

        Response index = given().get("/index.html");
        pruefeHeader(index, index.statusCode(), false);
        assertThat(index.header("Cache-Control")).isEqualTo("no-cache");
    }

    @Test
    void scannerWorkerErhaeltEigeneCspUndDieUebrigenSicherheitsHeader() {
        Response worker = given().get("/worker-OTI2IWZW.js");
        assertThat(worker.header("Content-Security-Policy"))
                .contains("script-src 'self' 'unsafe-eval';")
                .contains("img-src 'self' data: blob:;");
        assertThat(worker.header("Permissions-Policy"))
                .isEqualTo("camera=(self), microphone=(), geolocation=(), payment=(), usb=()");
        assertThat(worker.header("Cross-Origin-Opener-Policy")).isEqualTo("same-origin");
        assertThat(worker.header("Cross-Origin-Resource-Policy")).isEqualTo("same-origin");
    }

    private static void pruefeHeader(Response antwort, int status, boolean ohneCorp) {
        assertThat(antwort.statusCode()).isEqualTo(status);
        pruefeCsp(antwort);
        assertThat(antwort.headers().getList("X-Content-Type-Options"))
                .extracting(io.restassured.http.Header::getValue).containsExactly("nosniff");
        assertThat(antwort.header("Referrer-Policy")).isEqualTo("strict-origin-when-cross-origin");
        assertThat(antwort.header("Permissions-Policy"))
                .isEqualTo("camera=(self), microphone=(), geolocation=(), payment=(), usb=()");
        assertThat(antwort.header("Cross-Origin-Opener-Policy")).isEqualTo("same-origin");
        assertThat(antwort.header("Cross-Origin-Embedder-Policy")).isNull();
        if (ohneCorp) {
            assertThat(antwort.headers().getList("Cross-Origin-Resource-Policy")).isEmpty();
        } else {
            assertThat(antwort.headers().getList("Cross-Origin-Resource-Policy"))
                    .extracting(io.restassured.http.Header::getValue).containsExactly("same-origin");
        }
    }

    private static void pruefeCsp(Response antwort) {
        String oidcUrl = ConfigProvider.getConfig().getValue("quarkus.oidc.auth-server-url", String.class);
        URI oidc = URI.create(oidcUrl);
        String oidcOrigin = oidc.getScheme() + "://" + oidc.getRawAuthority();
        assertThat(antwort.header("Content-Security-Policy"))
                .contains("default-src 'self'")
                .contains("base-uri 'self'")
                .contains("object-src 'none'")
                .contains("frame-ancestors 'none'")
                .contains("form-action 'self'")
                .contains("script-src 'self'")
                .contains("img-src 'self' data: blob:")
                .contains("connect-src 'self' " + oidcOrigin)
                .contains("frame-src 'none'")
                .doesNotContain("frame-src 'self'")
                .doesNotContain("script-src 'unsafe-inline'")
                .doesNotContain("'unsafe-eval'")
                .doesNotContain("*");
        assertThat(antwort.header("X-Frame-Options")).isEqualTo("DENY");
    }

    @Test
    void ausfallDesIdentitaetsdienstesBeeintraechtigtReadinessNicht() {
        if (!register.existiert(new MandantCode("urinet"))) {
            provisionierung.anlegen("urinet", null, null);
        }
        String token = Testanmeldung.token("inhaber-urinet");
        IdentitaetsDienst original = ClientProxy.unwrap(identitaet);
        IdentitaetsDienst nichtErreichbar = new IdentitaetsDienstStub() {
            @Override
            public synchronized List<IdentitaetsDienst.Benutzer> benutzerSuchen(
                    String mandant, String suche, int seite, int groesse) {
                throw new FachFehler(Fehlercode.IDENTITAETSDIENST_NICHT_ERREICHBAR);
            }

            @Override
            public synchronized IdentitaetsDienst.Benutzer benutzerLesen(String mandant, String id) {
                throw new FachFehler(Fehlercode.IDENTITAETSDIENST_NICHT_ERREICHBAR);
            }
        };
        QuarkusMock.installMockForType(nichtErreichbar, IdentitaetsDienst.class);
        try {
            given().get("/q/health/ready").then().statusCode(200).body("status", is("UP"));
            Response rollen = given().auth().oauth2(token).get("/api/v1/rollen");
            assertThat(rollen.statusCode()).isEqualTo(200);
            pruefeCsp(rollen);
            for (String pfad : List.of("/api/v1/benutzer",
                    "/api/v1/benutzer/11111111-1111-4111-8111-111111111111/rechte")) {
                Response antwort = given().auth().oauth2(token).get(pfad);
                assertThat(antwort.statusCode()).isEqualTo(503);
                assertThat(antwort.header("Retry-After")).isEqualTo("1");
                assertThat(antwort.body().asString())
                        .contains("IDENTITAETSDIENST_NICHT_ERREICHBAR");
                pruefeCsp(antwort);
            }
        } finally {
            QuarkusMock.installMockForType(original, IdentitaetsDienst.class);
        }
    }
}
