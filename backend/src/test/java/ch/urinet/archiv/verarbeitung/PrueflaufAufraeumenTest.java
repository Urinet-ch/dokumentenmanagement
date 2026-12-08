package ch.urinet.archiv.verarbeitung;

import org.junit.jupiter.api.Test;
import org.opentest4j.MultipleFailuresError;

import java.lang.reflect.Field;
import java.util.concurrent.ExecutorService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PrueflaufAufraeumenTest {

    @Test
    void beendetThreadsTrotzMehrererAufraeumfehler() throws Exception {
        PrueflaufSchritte schritte = new PrueflaufSchritte();
        Field feld = PrueflaufSchritte.class.getDeclaredField("threads");
        feld.setAccessible(true);
        ExecutorService threads = (ExecutorService) feld.get(schritte);

        MultipleFailuresError fehler = assertThrows(MultipleFailuresError.class, schritte::aufraeumen);

        assertThat(fehler.getFailures()).hasSize(2);
        assertThat(threads.isShutdown()).isTrue();
    }
}
