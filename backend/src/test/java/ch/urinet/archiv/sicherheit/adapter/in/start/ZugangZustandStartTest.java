package ch.urinet.archiv.sicherheit.adapter.in.start;

import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.protokoll.domain.Benutzerangaben;
import ch.urinet.archiv.protokoll.domain.ProtokollAktion;
import ch.urinet.archiv.verarbeitung.domain.Befund;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ZugangZustandStartTest {

    @Test
    @Tag("spec-16")
    @Tag("req-10.2")
    @Tag("req-10.3")
    void jederStartMitNotausSchreibtProtokollUndLoestAlarmAus() {
        ZugangStartTesthilfe.Ergebnis ergebnis = ZugangStartTesthilfe.notausStarten(2);

        assertThat(ergebnis.cache().nurTailnet()).isFalse();
        assertThat(ergebnis.protokoll().eintraege()).hasSize(2).allSatisfy(eintrag -> {
            assertThat(eintrag.mandant()).contains(new MandantCode("urinet"));
            assertThat(eintrag.eintrag().benutzer()).contains(Benutzerangaben.SYSTEM_KOMMANDO);
            assertThat(eintrag.eintrag().aktion()).isEqualTo(ProtokollAktion.ZUGANG_NOTFALL);
            assertThat(eintrag.eintrag().ip()).isEmpty();
        });
        assertThat(ergebnis.alarme()).extracting(Befund::status)
                .containsExactly(Befund.ZUGANG_NOTFALL, Befund.ZUGANG_NOTFALL);
    }
}
