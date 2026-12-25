package ch.urinet.archiv.sicherheit.adapter.in.start;

import ch.urinet.archiv.sicherheit.application.QuellAdresse;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class QuellAdresseStartpruefungTest {

    @Test
    void prodOhneVertrauenswuerdigeProxyNetzeBrichtDenStartAb() {
        assertThatThrownBy(() -> QuellAdresseStartpruefung.pruefen(true, new QuellAdresse(List.of())))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("ARCHIV_VERTRAUENSWUERDIGE_PROXY_NETZE");
    }

    @Test
    void prodMitVertrauenswuerdigenProxyNetzenStartet() {
        assertThatCode(() -> QuellAdresseStartpruefung.pruefen(true,
                new QuellAdresse(List.of("127.0.0.1/32"))))
                .doesNotThrowAnyException();
    }

    @Test
    void nichtProdDarfOhneVertrauenswuerdigeProxyNetzeStarten() {
        assertThatCode(() -> QuellAdresseStartpruefung.pruefen(false, new QuellAdresse(List.of())))
                .doesNotThrowAnyException();
    }
}
