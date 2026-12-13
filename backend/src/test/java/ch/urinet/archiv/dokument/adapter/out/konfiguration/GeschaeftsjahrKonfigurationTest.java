package ch.urinet.archiv.dokument.adapter.out.konfiguration;

import ch.urinet.archiv.mandant.domain.MandantCode;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GeschaeftsjahrKonfigurationTest {

    @Test
    void standardGiltNurFuerUrinet() throws Exception {
        String standard = GeschaeftsjahrKonfiguration.class.getConstructors()[0].getParameters()[0]
                .getAnnotation(ConfigProperty.class).defaultValue();
        var richtlinie = new GeschaeftsjahrKonfiguration(standard);
        assertThat(standard).isEqualTo("urinet");
        assertThat(richtlinie.folgtBelegdatum(new MandantCode("urinet"))).isTrue();
        assertThat(richtlinie.folgtBelegdatum(new MandantCode("vhf-gsk"))).isFalse();
    }

    @Test
    void privateMandantenKoennenErgaenztWerden() {
        var richtlinie = new GeschaeftsjahrKonfiguration("urinet, privat-test");
        assertThat(richtlinie.folgtBelegdatum(new MandantCode("urinet"))).isTrue();
        assertThat(richtlinie.folgtBelegdatum(new MandantCode("privat-test"))).isTrue();
        assertThat(richtlinie.folgtBelegdatum(new MandantCode("vhf-gsk"))).isFalse();
    }

    @Test
    void ungueltigeCodesVerhindernDenStart() {
        for (String codes : new String[]{"urinet,Privat", "urinet,", "p-test", "urinet,ein_code"}) {
            assertThatThrownBy(() -> new GeschaeftsjahrKonfiguration(codes))
                    .as(codes)
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("archiv.mandant.geschaeftsjahr-folgt-belegdatum");
        }
    }
}
