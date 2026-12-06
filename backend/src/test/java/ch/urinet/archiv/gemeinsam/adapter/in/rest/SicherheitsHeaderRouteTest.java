package ch.urinet.archiv.gemeinsam.adapter.in.rest;

import io.smallrye.config.SmallRyeConfigBuilder;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SicherheitsHeaderRouteTest {

    @Test
    void contentSecurityPolicyBeschraenktRessourcenAufArchivUndIdentitaetsdienst() {
        String richtlinie = SicherheitsHeaderRoute.contentSecurityPolicy(
                Optional.of("https://auth.example.invalid/realms/archiv"));

        assertThat(richtlinie)
                .contains("default-src 'self'")
                .contains("object-src 'none'")
                .contains("script-src 'self';")
                .contains("img-src 'self' data: blob:;")
                .contains("style-src 'self' 'unsafe-inline'")
                .contains("connect-src 'self' https://auth.example.invalid")
                .contains("frame-src 'self' https://auth.example.invalid")
                .doesNotContain("realms/archiv")
                .doesNotContain("'unsafe-eval'")
                .doesNotContain("script-src 'unsafe-inline'")
                .doesNotContain("*");
    }

    @Test
    void ohneOidcAdresseErlaubtDieRichtlinieNurDenEigenenUrsprung() {
        var config = new SmallRyeConfigBuilder().build();

        String richtlinie = new SicherheitsHeaderRoute(config).contentSecurityPolicy("/");

        assertThat(richtlinie)
                .contains("connect-src 'self';")
                .endsWith("frame-src 'self'")
                .contains("script-src 'self';")
                .doesNotContain("http");
    }

    @Test
    void nurDerScannerWorkerDarfEvalVerwenden() {
        var route = new SicherheitsHeaderRoute(new SmallRyeConfigBuilder()
                .withDefaultValue("quarkus.oidc.auth-server-url", "https://auth.example.invalid/realms/archiv")
                .build());

        String scannerWorker = "/worker-OTI2IWZW.js";
        assertThat(SicherheitsHeaderRoute.SCANNER_WORKER_PFAD.matcher(scannerWorker).matches()).isTrue();
        assertThat(route.contentSecurityPolicy(scannerWorker))
                .contains("script-src 'self' 'unsafe-eval';")
                .contains("connect-src 'self' https://auth.example.invalid")
                .contains("object-src 'none'");
        for (String pfad : List.of("/", "/index.html", "/main-VRKZ4CIP.js", "/ngsw-worker.js", "/worker-basic.min.js",
                "/api/worker-OTI2IWZW.js", "/worker-OTI2IWZW.js.map", "/worker-a.js")) {
            assertThat(SicherheitsHeaderRoute.SCANNER_WORKER_PFAD.matcher(pfad).matches()).as(pfad).isFalse();
            assertThat(route.contentSecurityPolicy(pfad)).as(pfad)
                    .contains("script-src 'self';")
                    .doesNotContain("unsafe-eval");
        }
    }

    @Test
    void eineUngueltigeOidcAdresseBrichtDenStartAb() {
        var config = new SmallRyeConfigBuilder()
                .withDefaultValue("quarkus.oidc.auth-server-url", "kein uri")
                .build();

        assertThatThrownBy(() -> new SicherheitsHeaderRoute(config))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("quarkus.oidc.auth-server-url");
    }

    @Test
    void contentSecurityPolicyLehntUnsichereIdentitaetsdienstAdressenAb() {
        assertThatThrownBy(() -> SicherheitsHeaderRoute.contentSecurityPolicy(Optional.of("file:///tmp/realm")))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> SicherheitsHeaderRoute.contentSecurityPolicy(
                Optional.of("https://benutzer@auth.example.invalid/realm")))
                .isInstanceOf(IllegalStateException.class);
    }
}
