package ch.urinet.archiv.benutzer;

import ch.urinet.archiv.benutzer.application.StepUp;
import ch.urinet.archiv.benutzer.adapter.out.stepup.StepUpMitAuthTime;
import io.quarkus.arc.ClientProxy;
import io.quarkus.test.junit.QuarkusMock;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;
import org.opentest4j.MultipleFailuresError;

import java.lang.reflect.Field;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

@QuarkusTest
class BenutzerAufraeumenMockTest {

    @Inject StepUp stepUp;

    @Test
    void setztStepUpAuchNachFehlerDerErstenAufraeumarbeitZurueck() throws Exception {
        StepUp original = ClientProxy.unwrap(stepUp);
        AtomicInteger aufrufe = new AtomicInteger();
        BenutzerVerwaltungSchritte schritte = new BenutzerVerwaltungSchritte();
        setzen(schritte, "startseitenProbe", true);
        setzen(schritte, "eigeneId", "synthetisch");
        setzen(schritte, "urspruenglichesStepUp", new StepUpMitAuthTime(null, Duration.ofMinutes(5)) {
            @Override
            public void pruefen() {
                aufrufe.incrementAndGet();
            }
        });
        QuarkusMock.installMockForType(new StepUpMitAuthTime(null, Duration.ofMinutes(5)) {
            @Override
            public void pruefen() {
                throw new AssertionError("Der Szenario-Mock darf nicht mehr installiert sein");
            }
        }, StepUp.class);
        try {
            assertThrows(MultipleFailuresError.class, schritte::aufraeumen);
            stepUp.pruefen();
            assertThat(aufrufe).hasValue(1);
        } finally {
            QuarkusMock.installMockForType(original, StepUp.class);
        }
    }

    private static void setzen(BenutzerVerwaltungSchritte schritte, String name, Object wert) throws Exception {
        Field feld = BenutzerVerwaltungSchritte.class.getDeclaredField(name);
        feld.setAccessible(true);
        feld.set(schritte, wert);
    }
}
