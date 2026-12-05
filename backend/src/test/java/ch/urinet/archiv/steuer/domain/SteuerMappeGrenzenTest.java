package ch.urinet.archiv.steuer.domain;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SteuerMappeGrenzenTest {
    @Test
    void jedeBetriebsgrenzeIstInklusivUndUeberschreitungHatEinenKontrolliertenFehler() {
        assertThatCode(() -> SteuerMappeGrenzen.dokumente(200)).doesNotThrowAnyException();
        assertThatCode(() -> SteuerMappeGrenzen.seiten(2_000)).doesNotThrowAnyException();
        assertThatCode(() -> SteuerMappeGrenzen.eingabedatei(100L * 1024 * 1024)).doesNotThrowAnyException();
        assertThatCode(() -> SteuerMappeGrenzen.eingaben(500L * 1024 * 1024)).doesNotThrowAnyException();

        assertThatThrownBy(() -> SteuerMappeGrenzen.dokumente(201))
                .isInstanceOfSatisfying(SteuerMappeGrenzen.Ueberschritten.class,
                        e -> assertThat(e.grund()).isEqualTo(SteuerMappeGrenzen.Grund.DOKUMENTE));
        assertThatThrownBy(() -> SteuerMappeGrenzen.seiten(2_001))
                .isInstanceOfSatisfying(SteuerMappeGrenzen.Ueberschritten.class,
                        e -> assertThat(e.grund()).isEqualTo(SteuerMappeGrenzen.Grund.SEITEN));
        assertThatThrownBy(() -> SteuerMappeGrenzen.eingabedatei(100L * 1024 * 1024 + 1))
                .isInstanceOfSatisfying(SteuerMappeGrenzen.Ueberschritten.class,
                        e -> assertThat(e.grund()).isEqualTo(SteuerMappeGrenzen.Grund.EINGABEDATEI));
        assertThatThrownBy(() -> SteuerMappeGrenzen.eingaben(500L * 1024 * 1024 + 1))
                .isInstanceOfSatisfying(SteuerMappeGrenzen.Ueberschritten.class,
                        e -> assertThat(e.grund()).isEqualTo(SteuerMappeGrenzen.Grund.EINGABEN));
    }
}
