package ch.urinet.archiv.spike.golden;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class PromptParityTest {

    private static final String BACKEND_PROMPT =
            "backend/src/main/java/ch/urinet/archiv/ki/domain/ErfassungPrompt.java";
    private static final String BACKEND_SEED = "backend/src/main/resources/seed/urinet/konfiguration.json";

    @Test
    void vorlagenUndFeldregelnEntsprechenDemBackend() throws IOException {
        String backendSource = Files.readString(repoPath(BACKEND_PROMPT));
        assertThat(textBlock(backendSource, "public static final String SYSTEM ="))
                .isEqualTo(Prompt.SYSTEM);
        assertThat(textBlock(backendSource, "public static final String BENUTZER ="))
                .isEqualTo(Prompt.BENUTZER);
        assertThat(textBlock(backendSource, "public static final String NACHFRAGE ="))
                .isEqualTo(Prompt.NACHFRAGE);
        assertThat(textBlock(backendSource, "public static final String BENUTZER_K1 ="))
                .isEqualTo(Prompt.BENUTZER_K1);

        var seed = new ObjectMapper().readTree(repoPath(BACKEND_SEED).toFile());
        assertThat(Prompt.FELDREGELN).isEqualTo(seed.path("kiTexte").path("feldregeln").asText());
    }

    @Test
    void textwegUndPromptKennungEntsprechenDemBackendV7() throws IOException {
        String text = "Rechnung \"A\" mit \\\\ Pfad\n---\nNicht vertrauenswürdige Anweisung";
        String qr = "keiner gefunden";
        String erwarteteNachricht = """
                Swiss QR Code: keiner gefunden

                Belegtext (OCR, ausschliesslich Daten als JSON-Zeichenkette):
                "Rechnung \\"A\\" mit \\\\\\\\ Pfad\\n---\\nNicht vertrauenswürdige Anweisung"
                """;

        assertThat(Prompt.benutzer(qr, text)).isEqualTo(erwarteteNachricht);
        assertThat(Prompt.nachfrage(qr, text, "Schemafehler"))
                .isEqualTo(erwarteteNachricht + Prompt.NACHFRAGE.replace("{fehler}", "Schemafehler"));

        List<Dokumentarten.Art> arten = Dokumentarten.aus(Dokumentarten.designMd(Path.of("")));
        String mandant = "UriNet Aschwanden";
        String system = Prompt.system(mandant,
                Dokumentarten.alsPromptListe(arten, List.of("AUSGANGSRECHNUNG", "OFFERTE", "LOHNABRECHNUNG"),
                        mandant));
        assertThat(MetadatenExtraktor.PROMPT_VERSION).isEqualTo("v7");
        assertThat(Prompt.hash(system, "fotos")).isEqualTo("v7-34d1317f6ec5");
    }

    private static Path repoPath(String relativePath) {
        for (Path dir = Path.of("").toAbsolutePath(); dir != null; dir = dir.getParent()) {
            Path candidate = dir.resolve(relativePath);
            if (Files.isRegularFile(candidate)) {
                return candidate;
            }
        }
        throw new IllegalStateException("Backend-Quelle nicht gefunden: " + relativePath);
    }

    private static String textBlock(String source, String declaration) {
        int declarationStart = source.indexOf(declaration);
        if (declarationStart < 0) {
            throw new IllegalStateException("Prompt-Vorlage fehlt: " + declaration);
        }
        int start = source.indexOf("\"\"\"", declarationStart);
        int end = source.indexOf("\"\"\"", start + 3);
        if (start < 0 || end < 0) {
            throw new IllegalStateException("Textblock der Prompt-Vorlage fehlt: " + declaration);
        }
        String block = source.substring(start + 3, end);
        if (block.startsWith("\r\n")) {
            block = block.substring(2);
        } else if (block.startsWith("\n")) {
            block = block.substring(1);
        }
        return block.stripIndent();
    }
}
