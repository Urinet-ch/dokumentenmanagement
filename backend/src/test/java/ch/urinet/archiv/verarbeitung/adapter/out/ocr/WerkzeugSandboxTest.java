package ch.urinet.archiv.verarbeitung.adapter.out.ocr;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("spec-01")
class WerkzeugSandboxTest {

    @Test
    @Tag("req-5.1")
    void composeHaertetDenDauerhaftenDienstImInternenNetz() throws Exception {
        String compose = Files.readString(repoDatei("deploy/infomaniak/compose.yml"));
        int start = compose.indexOf("\n  werkzeuge:\n    image:");
        String dienst = compose.substring(start, compose.indexOf("\nnetworks:", start));

        assertThat(dienst).contains("image: ${ARCHIV_WERKZEUGE_IMAGE:-archiv:werkzeuge-current}", "read_only: true",
                "user: \"10001:10001\"", "cap_drop: [ALL]", "no-new-privileges",
                "mem_limit: 1024m", "cpus: 0.5", "pids_limit: 64", "source: ocr_arbeit", "target: /work");
        assertThat(dienst).doesNotContain("ports:", "docker.sock", "secrets:");
        assertThat(compose).contains("werkzeuge:\n    name: archiv_werkzeuge\n    driver: bridge\n    internal: true");
    }

    @Test
    @Tag("req-5.1")
    void dienstErlaubtNurFesteWerkzeugeUndBegrenztAuftragUndRessourcen() throws Exception {
        String quelle = Files.readString(repoDatei("backend/src/main/docker/werkzeug-dienst.py"));
        String app = Files.readString(repoDatei("backend/src/main/java/ch/urinet/archiv/verarbeitung/adapter/out/ocr/"
                + "Werkzeugstarter.java"));

        assertThat(quelle).contains("PROGRAMS =", "\"ocrmypdf\"", "\"pruefe-bild\"",
                "program not in PROGRAMS", "MAX_REQUEST = 65536", "MAX_FILES = 2048",
                "MAX_BYTES = 4 * 1024 * 1024 * 1024", "MAX_FILE_BYTES = 1024 * 1024 * 1024",
                "MAX_SECONDS = 1500", "PIXEL_LIMIT = 36", "BILD_MAX_SPEICHER = 768 * 1024 * 1024",
                "IMG2PDF_MAX_SPEICHER = 256 * 1024 * 1024",
                "OCRMYPDF_MAX_SPEICHER = 768 * 1024 * 1024",
                "image.getexif()", "if code in (-9, 137)",
                "\"img2pdf\": IMG2PDF_MAX_SPEICHER", "\"ocrmypdf\": OCRMYPDF_MAX_SPEICHER",
                "f\"--as={speicher}\"", "--cpu=750",
                "--fsize={MAX_FILE_BYTES}",
                "candidate.is_symlink()", "Nicht freigegebener Werkzeugaufruf", "MAX_OUTPUT = 1024 * 1024");
        assertThat(app).contains("image.getexif()", "case \"img2pdf\" -> IMG2PDF_MAX_SPEICHER",
                "case \"ocrmypdf\" -> OCRMYPDF_MAX_SPEICHER");
        assertThat(quelle).doesNotContain("\"sh\"", "\"bash\"", "\"python3\"");
        assertThat(app).doesNotContainIgnoringCase("docker", "DOCKER_HOST");
    }

    private static Path repoDatei(String pfad) {
        Path direkt = Path.of(pfad);
        return Files.exists(direkt) ? direkt : Path.of("..").resolve(pfad);
    }
}
