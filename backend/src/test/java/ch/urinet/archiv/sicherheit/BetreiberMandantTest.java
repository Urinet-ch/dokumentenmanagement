package ch.urinet.archiv.sicherheit;

import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherheit.application.BetreiberMandant;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class BetreiberMandantTest {

    @Test
    void verwendetDenKonfiguriertenMandanten() {
        BetreiberMandant betreiber = new BetreiberMandant("vhf-gsk");

        assertThat(betreiber.istBetreiber(new MandantCode("vhf-gsk"))).isTrue();
        assertThat(betreiber.istBetreiber(new MandantCode("urinet"))).isFalse();
    }
}
