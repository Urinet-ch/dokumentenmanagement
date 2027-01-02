package ch.urinet.archiv.konfiguration.application;

import ch.urinet.archiv.konfiguration.domain.Konfiguration;
import ch.urinet.archiv.mandant.domain.MandantCode;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class KonfigurationCacheVersionenTest {

    @Test
    void mehrereVersionenBleibenMandantenspezifischUndNachInvalidierungErneutSpeicherbar() {
        var cache = new KonfigurationCache();
        var urinet = new MandantCode("urinet");
        var vhf = new MandantCode("vhf-gsk");
        var urinetVersionEins = konfiguration(1, "URINET_V1");
        var urinetVersionZwei = konfiguration(2, "URINET_V2");
        var vhfVersionEins = konfiguration(1, "VHF_V1");

        cache.speichern(urinet, urinetVersionEins);
        cache.speichern(urinet, urinetVersionZwei);
        cache.speichern(vhf, vhfVersionEins);

        assertThat(cache.finden(urinet, 1)).contains(urinetVersionEins);
        assertThat(cache.finden(urinet, 2)).contains(urinetVersionZwei);
        assertThat(cache.finden(vhf, 1)).contains(vhfVersionEins);
        assertThat(cache.finden(urinet, 3)).isEmpty();
        assertThat(cache.finden(vhf, 2)).isEmpty();

        cache.invalidieren(urinet);

        assertThat(cache.finden(urinet, 1)).isEmpty();
        assertThat(cache.finden(urinet, 2)).isEmpty();
        assertThat(cache.finden(vhf, 1)).contains(vhfVersionEins);

        cache.speichern(urinet, urinetVersionZwei);

        assertThat(cache.finden(urinet, 2)).contains(urinetVersionZwei);
    }

    private static Konfiguration konfiguration(int version, String code) {
        var art = new Konfiguration.Art(code, code, null, List.of("frei"), List.of(),
                "{\"type\":\"object\"}", "NORMAL", new Konfiguration.Aufbewahrung(null, null), false, true);
        return new Konfiguration(version, new Konfiguration.Einstellungen("12-31",
                new Konfiguration.Kennungen(null, List.of())), List.of(art));
    }
}
