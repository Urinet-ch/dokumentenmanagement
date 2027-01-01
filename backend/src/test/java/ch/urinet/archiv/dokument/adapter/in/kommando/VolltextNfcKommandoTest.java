package ch.urinet.archiv.dokument.adapter.in.kommando;

import ch.urinet.archiv.mandant.domain.MandantCode;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class VolltextNfcKommandoTest {

    @Test
    void ohneSchreiboptionIstDerAufrufEinPrueflauf() {
        assertThat(VolltextNfcKommando.lesen(List.of("urinet")))
                .contains(new VolltextNfcKommando.Aufruf(new MandantCode("urinet"), false));
        assertThat(VolltextNfcKommando.lesen(List.of("urinet", "--schreiben")))
                .contains(new VolltextNfcKommando.Aufruf(new MandantCode("urinet"), true));
        assertThat(VolltextNfcKommando.lesen(List.of("--schreiben", "urinet"))).isEmpty();
        assertThat(VolltextNfcKommando.lesen(List.of("urinet", "--dry-run"))).isEmpty();
        assertThat(VolltextNfcKommando.lesen(List.of("../fremd"))).isEmpty();
    }
}
