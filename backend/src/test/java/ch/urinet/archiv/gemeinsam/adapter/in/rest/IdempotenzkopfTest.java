package ch.urinet.archiv.gemeinsam.adapter.in.rest;

import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Locale;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Tag("spec-01")
@Tag("req-17.18")
class IdempotenzkopfTest {

    private static final String SCHLUESSEL = "0d9f4a52-6c1e-4b7a-9a53-2f1b6f0c7e11";

    @Test
    void ohneKopfGibtEsKeinenSchluessel() {
        assertThat(Idempotenzkopf.schluessel(null)).isNull();
    }

    @Test
    void grossUndKleinschreibungErgebenDenselbenSchluessel() {
        assertThat(Idempotenzkopf.schluessel(SCHLUESSEL)).isEqualTo(UUID.fromString(SCHLUESSEL));
        assertThat(Idempotenzkopf.schluessel(SCHLUESSEL.toUpperCase(Locale.ROOT)))
                .isEqualTo(UUID.fromString(SCHLUESSEL));
    }

    /** {@code UUID.fromString} nimmt verkürzte Gruppen an; sie ergäben für zwei Schreibweisen denselben Schlüssel. */
    @ParameterizedTest
    @ValueSource(strings = {"", " ", "kein-schluessel", "1-1-1-1-1", " " + SCHLUESSEL, SCHLUESSEL + "0"})
    void andereWerteSindUngueltig(String wert) {
        assertThatThrownBy(() -> Idempotenzkopf.schluessel(wert)).isInstanceOfSatisfying(FachFehler.class,
                fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.ANFRAGE_UNGUELTIG));
    }
}
