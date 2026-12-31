package ch.urinet.archiv.verarbeitung;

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

@Tag("start-3")
@QuarkusMainTest
@TestProfile(KiRenderPruefungStartTest.UngueltigeRendergrenzen.class)
class KiRenderPruefungStartTest {

    public static class UngueltigeRendergrenzen implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return StartfehlerProfil.ohneDatenbankUndOidc("archiv.ki.render-seiten-max", "0");
        }
    }

    @AfterAll
    static void kommandoEinstellungenEntfernen() {
        ArchivMain.KOMMANDO.keySet().forEach(System::clearProperty);
    }

    @Test
    @Launch(value = {"token", "erstellen", "probe-gibts-nicht", "Probe", "import"}, exitCode = 3)
    void ungueltigeRendergrenzenVerhindernDenStart(LaunchResult ergebnis) {
        assertThat(ergebnis.getErrorOutput())
                .contains("Start fehlgeschlagen",
                        "archiv.ki.render-seiten-max muss grösser als 0 sein");
    }
}
