package ch.urinet.archiv.dokument;

import ch.urinet.archiv.ArchivMain;
import ch.urinet.archiv.gemeinsam.StartfehlerProfil;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import io.quarkus.test.junit.main.Launch;
import io.quarkus.test.junit.main.LaunchResult;
import io.quarkus.test.junit.main.QuarkusMainTest;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("start-2")
@QuarkusMainTest
@TestProfile(GeschaeftsjahrStartfehlerTest.UngueltigerCode.class)
class GeschaeftsjahrStartfehlerTest {
    public static class UngueltigerCode implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return StartfehlerProfil.ohneDatenbankUndOidc(
                    "archiv.mandant.geschaeftsjahr-folgt-belegdatum", "urinet,Ungueltig");
        }
    }

    @AfterAll
    static void kommandoEinstellungenEntfernen() {
        ArchivMain.KOMMANDO.keySet().forEach(System::clearProperty);
    }

    @Test
    @Launch(value = {"mandant", "anlegen", "probe-startfehler"}, exitCode = 3)
    void ungueltigerCodeVerhindertDenStart(LaunchResult ergebnis) {
        assertThat(ergebnis.getErrorOutput())
                .contains("Start fehlgeschlagen",
                        "Ungültiger Mandant-Code in archiv.mandant.geschaeftsjahr-folgt-belegdatum");
    }
}
