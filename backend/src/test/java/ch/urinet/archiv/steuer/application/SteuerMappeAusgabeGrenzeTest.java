package ch.urinet.archiv.steuer.application;

import ch.urinet.archiv.steuer.domain.SteuerMappeGrenzen;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SteuerMappeAusgabeGrenzeTest {
    @Test
    void brichtVorDemErstenByteUeberDerGrenzeKontrolliertAb() throws Exception {
        var ziel = new SteuerMappeHandler.AusgabeBegrenzer(java.io.OutputStream.nullOutputStream(), 3);
        ziel.write(new byte[]{1, 2});
        ziel.write(3);

        assertThatThrownBy(() -> ziel.write(4))
                .isInstanceOfSatisfying(SteuerMappeGrenzen.Ueberschritten.class,
                        e -> assertThat(e.grund()).isEqualTo(SteuerMappeGrenzen.Grund.AUSGABE));
    }
}
