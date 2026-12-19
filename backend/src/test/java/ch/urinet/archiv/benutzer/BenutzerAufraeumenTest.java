package ch.urinet.archiv.benutzer;

import ch.urinet.archiv.gemeinsam.LogMitschnitt;
import org.junit.jupiter.api.Test;
import org.opentest4j.MultipleFailuresError;

import java.lang.reflect.Field;
import java.util.UUID;
import java.util.logging.Logger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

class BenutzerAufraeumenTest {

    @Test
    void fehlerVerhindernWederWeitereArbeitenNochDasSchliessenDesLogs() throws Exception {
        BenutzerVerwaltungSchritte schritte = new BenutzerVerwaltungSchritte();
        int handlerVorher = Logger.getLogger("").getHandlers().length;
        LogMitschnitt log = LogMitschnitt.starten();
        try {
            setzen(schritte, "log", log);
            setzen(schritte, "startseitenProbe", true);
            setzen(schritte, "eigeneId", "synthetisch");
            setzen(schritte, "loeschDokument", UUID.randomUUID());

            MultipleFailuresError fehler = assertThrows(MultipleFailuresError.class, schritte::aufraeumen);

            assertThat(fehler.getFailures()).singleElement().isInstanceOfSatisfying(MultipleFailuresError.class,
                    rest -> assertThat(rest.getFailures()).hasSize(3));
            assertThat(Logger.getLogger("").getHandlers()).hasSize(handlerVorher);
        } finally {
            log.close();
        }
    }

    private static void setzen(BenutzerVerwaltungSchritte schritte, String name, Object wert) throws Exception {
        Field feld = BenutzerVerwaltungSchritte.class.getDeclaredField(name);
        feld.setAccessible(true);
        feld.set(schritte, wert);
    }
}
