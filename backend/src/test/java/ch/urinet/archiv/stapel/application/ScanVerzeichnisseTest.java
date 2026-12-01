package ch.urinet.archiv.stapel.application;

import ch.urinet.archiv.mandant.domain.MandantCode;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class ScanVerzeichnisseTest {
    @Test
    void ordnetNurKonfigurierteVerzeichnisseZu() {
        assertThat(ScanVerzeichnisse.lesen("scan-urinet=urinet,scan-vhf-gsk=vhf-gsk"))
                .containsOnlyKeys("scan-urinet", "scan-vhf-gsk")
                .containsEntry("scan-urinet", new MandantCode("urinet"))
                .containsEntry("scan-vhf-gsk", new MandantCode("vhf-gsk"));
        assertThat(ScanVerzeichnisse.lesen("")).isEmpty();
    }

    @Test
    void lehntUngueltigeUndMehrfacheZuordnungenAb() {
        for (String eingabe : new String[]{"../scan-a=urinet", "scan-urinet=urinet,scan-urinet=urinet",
                "scan-a=../urinet", "scan-urinet=urinet,", "scan-a", "scan-vhf-gsk=urinet"}) {
            assertThatIllegalArgumentException().isThrownBy(() -> ScanVerzeichnisse.lesen(eingabe));
        }
    }
}
