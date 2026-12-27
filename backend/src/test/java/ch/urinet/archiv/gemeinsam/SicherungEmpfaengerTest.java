package ch.urinet.archiv.gemeinsam;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class SicherungEmpfaengerTest {

    @Test
    @Tag("spec-01")
    @Tag("req-16.8")
    @Tag("spec-13")
    @Tag("req-5.2")
    @Tag("mf-42")
    void ohneSicherungsempfaengerBeginntDerExportNicht(@TempDir Path temp) throws Exception {
        Path compose = Files.createFile(temp.resolve("compose.yml"));
        Path ausgabe = temp.resolve("sicherung");
        var prozess = new ProcessBuilder("bash",
                GemeinsamSchritte.REPO.resolve("deploy/backup/taeglich.sh").toString())
                .redirectErrorStream(true);
        prozess.environment().clear();
        prozess.environment().put("PATH", "/usr/bin:/bin");
        prozess.environment().put("ARCHIV_COMPOSE_FILE", compose.toString());
        prozess.environment().put("ARCHIV_SICHERUNGSVERZEICHNIS", ausgabe.toString());
        prozess.environment().put("ARCHIV_MANDANTEN", "probe");
        Process lauf = prozess.start();
        String meldung = new String(lauf.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertThat(lauf.waitFor()).isEqualTo(2);
        assertThat(meldung).contains("ARCHIV_AGE_EMPFAENGER_SICHERUNG fehlt");
        assertThat(ausgabe).doesNotExist();
    }

    @Test
    @Tag("spec-01")
    @Tag("req-16.8")
    @Tag("spec-13")
    @Tag("req-5.2")
    @Tag("mf-42")
    void mitUngueltigemEmpfaengerBeginntDerExportNicht(@TempDir Path temp) throws Exception {
        Path compose = Files.createFile(temp.resolve("compose.yml"));
        Path ausgabe = temp.resolve("sicherung");
        var prozess = new ProcessBuilder("bash",
                GemeinsamSchritte.REPO.resolve("deploy/backup/taeglich.sh").toString())
                .redirectErrorStream(true);
        prozess.environment().clear();
        prozess.environment().put("PATH", "/usr/bin:/bin");
        prozess.environment().put("ARCHIV_COMPOSE_FILE", compose.toString());
        prozess.environment().put("ARCHIV_SICHERUNGSVERZEICHNIS", ausgabe.toString());
        prozess.environment().put("ARCHIV_MANDANTEN", "probe");
        prozess.environment().put("ARCHIV_AGE_EMPFAENGER_SICHERUNG", "probe");
        prozess.environment().put("ARCHIV_AGE_EMPFAENGER_PROBE", "probe");
        Process lauf = prozess.start();
        String meldung = new String(lauf.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertThat(lauf.waitFor()).isEqualTo(2);
        assertThat(meldung).contains("Sicherungs-Empfänger");
        assertThat(ausgabe).doesNotExist();
    }

    @Test
    @Tag("spec-01")
    @Tag("req-16.8")
    void ohneBeideEmpfaengerBeginntDerExportNicht(@TempDir Path temp) throws Exception {
        Path compose = Files.createFile(temp.resolve("compose.yml"));
        Path ausgabe = temp.resolve("sicherung");
        var prozess = new ProcessBuilder("bash",
                GemeinsamSchritte.REPO.resolve("deploy/backup/taeglich.sh").toString())
                .redirectErrorStream(true);
        prozess.environment().clear();
        prozess.environment().put("PATH", "/usr/bin:/bin");
        prozess.environment().put("ARCHIV_COMPOSE_FILE", compose.toString());
        prozess.environment().put("ARCHIV_SICHERUNGSVERZEICHNIS", ausgabe.toString());
        prozess.environment().put("ARCHIV_MANDANTEN", "probe");
        prozess.environment().put("ARCHIV_AGE_EMPFAENGER_SICHERUNG", "age1" + "q".repeat(58));
        Process lauf = prozess.start();
        String meldung = new String(lauf.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertThat(lauf.waitFor()).isEqualTo(2);
        assertThat(meldung).contains("ARCHIV_AGE_EMPFAENGER_PROBE fehlt");
        assertThat(ausgabe).doesNotExist();
    }
}
