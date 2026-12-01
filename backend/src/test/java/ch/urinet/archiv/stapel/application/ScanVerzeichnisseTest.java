package ch.urinet.archiv.stapel.application;

import ch.urinet.archiv.mandant.domain.MandantCode;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class ScanVerzeichnisseTest {
    @Test
    void ordnetNurKonfigurierteVerzeichnisseZu() {
        assertThat(ScanVerzeichnisse.lesen("scan-geraet-a=urinet,scan-geraet-b=vhf-gsk"))
                .containsOnlyKeys("scan-geraet-a", "scan-geraet-b")
                .containsEntry("scan-geraet-a", new MandantCode("urinet"))
                .containsEntry("scan-geraet-b", new MandantCode("vhf-gsk"));
        assertThat(ScanVerzeichnisse.lesen("")).isEmpty();
    }

    @Test
    void lehntUngueltigeUndMehrfacheZuordnungenAb() {
        for (String eingabe : new String[]{"../scan-a=urinet", "scan-a=urinet,scan-a=vhf-gsk",
                "scan-a=../urinet", "scan-a=urinet,", "scan-a"}) {
            assertThatIllegalArgumentException().isThrownBy(() -> ScanVerzeichnisse.lesen(eingabe));
        }
    }
}
