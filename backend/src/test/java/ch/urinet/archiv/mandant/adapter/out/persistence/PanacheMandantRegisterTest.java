package ch.urinet.archiv.mandant.adapter.out.persistence;

import ch.urinet.archiv.mandant.application.MandantFehler;
import ch.urinet.archiv.mandant.domain.MandantCode;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PanacheMandantRegisterTest {

    @Test
    void abweichendesRegisterSchemaWirdVerweigert() {
        MandantEintrag eintrag = eintrag("abweichend");

        assertThatThrownBy(() -> PanacheMandantRegister.ausEintrag(eintrag))
                .isInstanceOfSatisfying(MandantFehler.class, fehler ->
                        assertThat(fehler.grund()).isEqualTo(MandantFehler.Grund.SCHEMA_ABWEICHUNG))
                .hasMessage("Schema im Register stimmt nicht mit dem Mandant-Code überein; Start abgebrochen (Mandant urinet)");
    }

    @Test
    void passendesRegistersSchemaWirdUebernommen() {
        assertThat(PanacheMandantRegister.ausEintrag(eintrag(new MandantCode("urinet").schema())).schema())
                .isEqualTo("m_urinet");
    }

    private static MandantEintrag eintrag(String schema) {
        MandantEintrag eintrag = new MandantEintrag();
        eintrag.code = "urinet";
        eintrag.name = "Mandant";
        eintrag.schemaName = schema;
        eintrag.bucket = "bucket";
        eintrag.geschaeftsjahrEnde = "12-31";
        eintrag.verwaltungRollen = new String[]{"inhaber"};
        eintrag.aktiv = true;
        return eintrag;
    }
}
