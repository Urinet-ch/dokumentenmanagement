package ch.urinet.archiv.dokumentart.domain;

import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AufbewahrungsregelTest {

    @Test
    void feldnamenSindAnBeidenLaengengrenzenGueltig() {
        String kuerzesterName = "a";
        String laengsterName = "a".repeat(63);

        assertThat(new Aufbewahrungsregel(10, AufbewahrungAb.FELD, kuerzesterName).feld())
                .isEqualTo(kuerzesterName);
        assertThat(new Aufbewahrungsregel(10, AufbewahrungAb.FELD, laengsterName).feld())
                .isEqualTo(laengsterName);
    }

    @Test
    void feldnameUeberDerMaximalenLaengeIstUngueltig() {
        assertKonfigurationsfehler("a".repeat(64));
    }

    @ParameterizedTest
    @ValueSource(strings = {"1datum", "_datum", "Datum"})
    void feldnameMussMitKleinbuchstabenBeginnen(String feld) {
        assertKonfigurationsfehler(feld);
    }

    @ParameterizedTest
    @ValueSource(strings = {"datum-feld", "datum.feld", "datum feld"})
    void feldnameEnthaeltKeineVerbotenenZeichen(String feld) {
        assertKonfigurationsfehler(feld);
    }

    @Test
    void feldfehlerUndUngueltigeJahreOderBezuegeHabenVerschiedeneFehlercodes() {
        assertThatThrownBy(() -> new Aufbewahrungsregel(10, AufbewahrungAb.FELD, "datum-feld"))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.KONFIGURATION_UNGUELTIG));
        assertThatThrownBy(() -> new Aufbewahrungsregel(0, AufbewahrungAb.GESCHAEFTSJAHR))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.ANFRAGE_UNGUELTIG));
        assertThatThrownBy(() -> new Aufbewahrungsregel(10, null))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.ANFRAGE_UNGUELTIG));
    }

    private static void assertKonfigurationsfehler(String feld) {
        assertThatThrownBy(() -> new Aufbewahrungsregel(10, AufbewahrungAb.FELD, feld))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.KONFIGURATION_UNGUELTIG));
    }
}
