package ch.urinet.archiv.verarbeitung.adapter.in.job;

import ch.urinet.archiv.mandant.application.MandantRegister;
import ch.urinet.archiv.mandant.domain.Mandant;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.verarbeitung.application.PrueflaufStarten;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class PrueflaufZeitplanJahreswechselTest {

    @Test
    void verwendetDenZuercherMonatAmJahreswechsel() {
        MandantCode code = new MandantCode("urinet");
        Mandant mandant = new Mandant(code, "UriNet", code.schema(), "bucket", null, true);

        for (String zeitpunkt : new String[]{
                "2026-12-31T22:30:00Z", "2026-12-31T22:59:00Z", "2026-12-31T23:00:00Z",
                "2026-12-31T23:30:00Z",
                "2026-12-31T23:59:00Z", "2027-01-01T00:00:00Z", "2027-01-01T00:30:00Z"}) {
            AufzeichnenderStarten starten = new AufzeichnenderStarten();
            MandantRegister register = new MandantRegister() {
                @Override
                public boolean existiert(MandantCode mandantCode) {
                    return true;
                }

                @Override
                public void eintragen(Mandant neuerMandant) {
                    throw new UnsupportedOperationException();
                }

                @Override
                public List<Mandant> aktive() {
                    return List.of(mandant);
                }

                @Override
                public Optional<Instant> erstellt(MandantCode mandantCode) {
                    return Optional.empty();
                }
            };
            PrueflaufZeitplan zeitplan = new PrueflaufZeitplan(register, starten, "api,worker",
                    Clock.fixed(Instant.parse(zeitpunkt), ZoneOffset.UTC));

            zeitplan.starten();

            assertThat(starten.monat).as(zeitpunkt)
                    .contains(zeitpunkt.startsWith("2026-12-31T22:") ? YearMonth.of(2026, 12) : YearMonth.of(2027, 1));
        }
    }

    private static final class AufzeichnenderStarten extends PrueflaufStarten {
        private Optional<YearMonth> monat = Optional.empty();

        private AufzeichnenderStarten() {
            super(null, null, Optional.empty());
        }

        @Override
        public Optional<UUID> starten(MandantCode mandant, Optional<YearMonth> monat) {
            this.monat = monat;
            return Optional.empty();
        }
    }
}
