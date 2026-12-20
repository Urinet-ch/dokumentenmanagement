package ch.urinet.archiv.verarbeitung.application;

import ch.urinet.archiv.mandant.application.MandantKontext;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.verarbeitung.application.PrueflaufRegister.Zaehler;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PrueflaufProbeTest {

    private static final MandantCode MANDANT = new MandantCode("probe");
    private static final PrueflaufHandler.ErgebnisProbe ERGEBNIS =
            new PrueflaufHandler.ErgebnisProbe(UUID.randomUUID(), Zaehler.NULL, false);

    @Test
    void fuehrtDenPrueflaufImMandantenkontextAus() {
        PrueflaufProbe prueflauf = new PrueflaufProbe(handler(), kontext());

        assertThat(prueflauf.ausfuehren(MANDANT)).isSameAs(ERGEBNIS);
    }

    @Test
    void erhaeltBeiUnterbrechungDasInterruptFlag() {
        PrueflaufHandler handler = new PrueflaufHandler(null, null, null, null, null, Optional.of("P"),
                Optional.empty(), Optional.empty(), 100, 500, 5) {
            @Override
            public ErgebnisProbe probe(MandantCode mandant) throws InterruptedException {
                throw new InterruptedException();
            }
        };
        PrueflaufProbe prueflauf = new PrueflaufProbe(handler, kontext());

        try {
            assertThatThrownBy(() -> prueflauf.ausfuehren(MANDANT))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessage("Prüflauf unterbrochen");
            assertThat(Thread.currentThread().isInterrupted()).isTrue();
        } finally {
            Thread.interrupted();
        }
    }

    private static PrueflaufHandler handler() {
        return new PrueflaufHandler(null, null, null, null, null, Optional.of("P"),
                Optional.empty(), Optional.empty(), 100, 500, 5) {
            @Override
            public ErgebnisProbe probe(MandantCode mandant) {
                assertThat(mandant).isEqualTo(MANDANT);
                return ERGEBNIS;
            }
        };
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
