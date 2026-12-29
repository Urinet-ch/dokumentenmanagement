package ch.urinet.archiv.sicherheit.application;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@QuarkusTest
@TestProfile(KlassifizierungsZugangsprotokollKonfigurationTest.Grenzen.class)
@Tag("start-2")
class KlassifizierungsZugangsprotokollKonfigurationTest {

    public static class Grenzen implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of("archiv.klassifizierung.abholungen-pro-minute", "2",
                    "archiv.webseite.grenzen.max-schluessel", "2");
        }
    }

    @Inject
    KlassifizierungsZugangsprotokollGrenze grenze;

    @Test
    void konfigurierteGrenzenWirkenUnabhaengigAufAnzahlUndToken() {
        String a = UUID.randomUUID().toString();
        String b = UUID.randomUUID().toString();
        String c = UUID.randomUUID().toString();

        assertThat(grenze.darfProtokollieren(a)).isTrue();
        assertThat(grenze.darfProtokollieren(a)).isTrue();
        assertThat(grenze.darfProtokollieren(a)).isFalse();
        assertThat(grenze.darfProtokollieren(b)).isTrue();
        assertThat(grenze.darfProtokollieren(c)).isFalse();
    }
}
