package ch.urinet.archiv.sicherheit.application;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.assertj.core.api.Assertions.assertThat;

class VerweigerungTest {

    @ParameterizedTest
    @EnumSource(Verweigerung.Grund.class)
    void jederGrundHatDenBisherigenProtokollCode(Verweigerung.Grund grund) {
        String erwartet = switch (grund) {
            case NICHT_GEFUNDEN -> "NICHT_GEFUNDEN";
            case NICHT_ERLAUBT -> "NICHT_ERLAUBT";
            case ZWEITER_FAKTOR_NOETIG -> "ZWEITER_FAKTOR_NOETIG";
            case ZUGANGSWEG -> "ZUGANGSWEG";
            case ESKALATION_VERBOTEN -> "ESKALATION_VERBOTEN";
            case MANDANT_FEHLT -> "MANDANT_FEHLT";
        };
        assertThat(grund.protokollCode()).isEqualTo(erwartet);
    }
}
