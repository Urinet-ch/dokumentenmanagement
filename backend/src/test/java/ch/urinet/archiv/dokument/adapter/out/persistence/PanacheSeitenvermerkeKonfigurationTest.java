package ch.urinet.archiv.dokument.adapter.out.persistence;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PanacheSeitenvermerkeKonfigurationTest {

    @Test
    void inaktiveOptionIgnoriertUngueltigeSchwellenAuchBeiVerarbeitung() {
        var vermerke = new PanacheSeitenvermerke(null, false, "ungueltig", "ungueltig");

        assertThatCode(() -> vermerke.speichern(UUID.randomUUID(), "Text")).doesNotThrowAnyException();
    }

    @Test
    void aktiveOptionBrichtBeiUngueltigenSchwellenAb() {
        assertThatThrownBy(() -> new PanacheSeitenvermerke(null, true, "ungueltig", "20"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("archiv.qualitaet");
        assertThatThrownBy(() -> new PanacheSeitenvermerke(null, true, "290", "0"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("müssen positiv sein");
    }
}
