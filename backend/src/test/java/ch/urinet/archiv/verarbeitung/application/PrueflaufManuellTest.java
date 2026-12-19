package ch.urinet.archiv.verarbeitung.application;

import ch.urinet.archiv.mandant.application.MandantKontext;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.verarbeitung.application.PrueflaufRegister.Zaehler;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PrueflaufManuellTest {

    private static final MandantCode MANDANT = new MandantCode("urinet");

    @Test
    void vorgemerkterLaufVerhindertDenManuellenStartUndGibtSperreFrei() {
        AtomicBoolean freigegeben = new AtomicBoolean();
        PrueflaufSperre sperre = mandant -> Optional.of(() -> freigegeben.set(true));
        PrueflaufSpeichern speichern = new PrueflaufSpeichern(null, null, null, null) {
            @Override
            public boolean prueflaufOffen() {
                return true;
            }
        };
        PrueflaufManuell manuell = new PrueflaufManuell(null, speichern, sperre, kontext());

        assertThatThrownBy(() -> manuell.ausfuehren(MANDANT)).isInstanceOf(PrueflaufSperre.Belegt.class);
        assertThat(freigegeben).isTrue();
    }

    @Test
    void startetNurDenAngegebenenMandanten() {
        var ergebnis = new PrueflaufHandler.ErgebnisProbe(UUID.randomUUID(), Zaehler.NULL, false);
        PrueflaufHandler handler = new PrueflaufHandler(null, null, null, null, null, Optional.of("B"),
                Optional.empty(), Optional.empty(), 100, 500, 5) {
            @Override
            public ErgebnisProbe manuell(MandantCode mandant) {
                assertThat(mandant).isEqualTo(MANDANT);
                return ergebnis;
            }
        };
        PrueflaufSpeichern speichern = new PrueflaufSpeichern(null, null, null, null) {
            @Override
            public boolean prueflaufOffen() {
                return false;
            }
        };
        PrueflaufManuell manuell = new PrueflaufManuell(handler, speichern,
                mandant -> Optional.of(() -> { }), kontext());

        assertThat(manuell.ausfuehren(MANDANT)).isSameAs(ergebnis);
    }

    private static MandantKontext kontext() {
        return new MandantKontext(null, null, null) {
            @Override
            public <T> T mit(MandantCode mandant, Supplier<T> arbeit) {
                assertThat(mandant).isEqualTo(MANDANT);
                return arbeit.get();
            }
        };
    }
}
