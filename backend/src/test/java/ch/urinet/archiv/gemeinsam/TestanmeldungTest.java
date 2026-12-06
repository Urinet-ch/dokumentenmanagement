package ch.urinet.archiv.gemeinsam;

import io.restassured.builder.ResponseBuilder;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;

@Isolated
class TestanmeldungTest {

    @Test
    void totpNachRfc6238() {
        // Testvektor aus RFC 6238, Anhang B (SHA1, T = 59 s), auf 6 Stellen gekürzt
        assertThat(Testanmeldung.totp("12345678901234567890", 59)).isEqualTo("287082");
    }

    @Test
    void totpVerwendetAuchBeiAnderemZahlensystemAsciiZiffern() {
        Locale vorher = Locale.getDefault(Locale.Category.FORMAT);
        try {
            Locale.setDefault(Locale.Category.FORMAT, Locale.forLanguageTag("ar-EG-u-nu-arab"));
            assertThat(Testanmeldung.totp("12345678901234567890", 59)).isEqualTo("287082");
        } finally {
            Locale.setDefault(Locale.Category.FORMAT, vorher);
        }
    }

    @ParameterizedTest
    @CsvSource({"0, 0", "23999, 0", "24000, 0", "24001, 6099", "25001, 5099", "29999, 101"})
    void totpWartetBeiZuWenigRestzeitBisZumNaechstenZeitfenster(long vergangeneMillis, long erwartetMillis) {
        long jetztMillis = 120_000 + vergangeneMillis;

        assertThat(Testanmeldung.wartezeitBisSicheremSchritt(jetztMillis)).isEqualTo(erwartetMillis);
    }

    @Test
    void anmeldefehlerNenntNurBekannteUrsachen() {
        var ungueltig = new ResponseBuilder().setContentType("application/json")
                .setBody("{\"error_description\":\"Invalid user credentials\"}").build();
        var unbekannt = new ResponseBuilder().setContentType("application/json")
                .setBody("{\"error_description\":\"nicht ausgeben\"}").build();
        var keinJson = new ResponseBuilder().setContentType("text/plain").setBody("nicht ausgeben").build();

        assertThat(Testanmeldung.fehlergrund(ungueltig)).isEqualTo("ungültige Zugangsdaten oder TOTP");
        assertThat(Testanmeldung.fehlergrund(unbekannt)).isEqualTo("nicht klassifizierter Keycloak-Fehler");
        assertThat(Testanmeldung.fehlergrund(keinJson)).isEqualTo("keine JSON-Fehlerantwort");
    }
}
