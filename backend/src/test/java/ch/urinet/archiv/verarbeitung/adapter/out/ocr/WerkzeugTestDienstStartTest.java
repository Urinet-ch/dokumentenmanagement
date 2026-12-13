package ch.urinet.archiv.verarbeitung.adapter.out.ocr;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class WerkzeugTestDienstStartTest {

    private static final String PORT_BELEGT = "failed to bind host port: address already in use";

    @Test
    void waehltNachPortkonfliktEinenAnderenPort() throws Exception {
        List<Integer> ports = new ArrayList<>();

        int port = WerkzeugTestDienst.mitPortWiederholung(kandidat -> {
            ports.add(kandidat);
            if (ports.size() == 1) {
                throw new IllegalStateException(PORT_BELEGT);
            }
            return kandidat;
        });

        assertThat(ports).hasSize(2).doesNotHaveDuplicates();
        assertThat(port).isEqualTo(ports.get(1));
    }

    @Test
    void wiederholtAuchWennDockerDenPortAlsVergebenMeldet() throws Exception {
        List<Integer> ports = new ArrayList<>();

        WerkzeugTestDienst.mitPortWiederholung(port -> {
            ports.add(port);
            if (ports.size() == 1) {
                throw new IllegalStateException("Bind failed: port is already allocated");
            }
            return port;
        });

        assertThat(ports).hasSize(2).doesNotHaveDuplicates();
    }

    @Test
    void meldetAlleFehlerNachAusgeschoepftenVersuchen() {
        List<Integer> ports = new ArrayList<>();

        assertThatThrownBy(() -> WerkzeugTestDienst.mitPortWiederholung(port -> {
            ports.add(port);
            throw new IllegalStateException(PORT_BELEGT + " Versuch " + ports.size());
        })).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Versuch 5")
                .satisfies(fehler -> assertThat(fehler.getSuppressed()).hasSize(4));
        assertThat(ports).hasSize(5).doesNotHaveDuplicates();
    }

    @Test
    void wiederholtKeineAnderenFehlerOderFehlgeschlageneBereinigung() {
        List<Integer> ports = new ArrayList<>();
        IllegalStateException aufraeumfehler = new IllegalStateException("Aufräumen fehlgeschlagen");
        IllegalStateException ursache = new IllegalStateException(PORT_BELEGT);
        ursache.addSuppressed(aufraeumfehler);

        assertThatThrownBy(() -> WerkzeugTestDienst.mitPortWiederholung(port -> {
            ports.add(port);
            throw new IllegalStateException(PORT_BELEGT, ursache);
        })).hasCause(ursache);
        assertThat(ports).hasSize(1);

        ports.clear();
        assertThatThrownBy(() -> WerkzeugTestDienst.mitPortWiederholung(port -> {
            ports.add(port);
            throw new IllegalStateException("Docker nicht verfügbar");
        })).hasMessage("Docker nicht verfügbar");
        assertThat(ports).hasSize(1);
    }
}
