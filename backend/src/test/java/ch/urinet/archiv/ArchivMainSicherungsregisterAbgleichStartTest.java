package ch.urinet.archiv;

import ch.urinet.archiv.gemeinsam.SecretDateienTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import io.quarkus.test.junit.main.QuarkusMainLauncher;
import io.quarkus.test.junit.main.QuarkusMainTest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@QuarkusMainTest
@Tag("start-3")
@TestProfile(ArchivMainSicherungsregisterAbgleichStartTest.IsolierterStart.class)
class ArchivMainSicherungsregisterAbgleichStartTest {

    public static class IsolierterStart implements QuarkusTestProfile {
        @Override
        public String getConfigProfile() {
            return "prod";
        }

        @Override
        public Map<String, String> getConfigOverrides() {
            Map<String, String> werte = new HashMap<>(SecretDateienTest.prodOhneDienste("vollstaendig"));
            werte.put("archiv.stufe", "P");
            werte.put("archiv.ablage.manifest-sperrmodus", "COMPLIANCE");
            werte.put("archiv.ablage.max-sperrfrist", "P1D");
            werte.put("archiv.ablage.manifest-max-sperrfrist", "P1D");
            werte.put("archiv.ablage.bucket-praefix", "urinet-archiv-p-");
            werte.put("quarkus.datasource.jdbc.url", "jdbc:postgresql://127.0.0.1:9/keine");
            return werte;
        }
    }

    @AfterEach
    void kommandoEinstellungenEntfernen() {
        ArchivMain.KOMMANDO.keySet().forEach(System::clearProperty);
        ArchivMain.ISOLIERTER_REGISTERABGLEICH.keySet().forEach(System::clearProperty);
    }

    @Test
    void startetOhneDatenbankUndVerarbeitetNurLokaleEingaben(QuarkusMainLauncher starter) {
        var ergebnis = starter.launch("sicherung", "register-abgleichen", "/nicht-vorhanden",
                "lauf-auswahl", "lauf-spaeter");

        assertThat(ergebnis.exitCode()).isEqualTo(18);
        assertThat(ergebnis.getOutput()).contains("\"status\":\"NACHWEIS_UNGUELTIG\"")
                .doesNotContain("sha256", "hash", "/nicht-vorhanden");
        assertThat(ergebnis.getErrorOutput()).doesNotContain("Start fehlgeschlagen");
    }
}
