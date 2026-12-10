package ch.urinet.archiv.sicherheit;

import ch.urinet.archiv.sicherheit.application.ApiTokenPruefung;
import ch.urinet.archiv.sicherheit.application.GeheimnisHasher;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

@QuarkusTest
@Tag("spec-01")
@Tag("req-2.5")
class ApiTokenAttrappeTest {

    @Inject
    ApiTokenPruefung pruefung;

    @Inject
    GeheimnisHasher hasher;

    @Test
    void attrappeHatGleichesFormatWieDerHasher() {
        String attrappe = pruefung.attrappeBerechnen();
        String echt = hasher.hashen("probe");

        assertThat(attrappe).startsWith("hmac-sha256$v1$");
        assertThat(echt).startsWith("hmac-sha256$v1$");
        assertThat(attrappe).isNotEqualTo(echt);
        assertThat(attrappe).as("beim Start berechnet, danach unverändert").isSameAs(pruefung.attrappeBerechnen());
    }
}
