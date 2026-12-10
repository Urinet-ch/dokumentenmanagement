package ch.urinet.archiv.spike.golden;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.tools.ToolProvider;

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
    void artenlisteEntsprichtDemBackend(@TempDir Path klassen) throws Exception {
        Path quelle = repoPath(BACKEND_PROMPT);
        Path sourceRoot = quelle.getParent().getParent().getParent().getParent().getParent().getParent();
        int ergebnis = ToolProvider.getSystemJavaCompiler().run(null, null, null, "-d", klassen.toString(),
                "-sourcepath", sourceRoot.toString(), quelle.toString());
        assertThat(ergebnis).as("Backend-Prompt kompilieren").isZero();

        JsonNode seed = new ObjectMapper().readTree(repoPath(BACKEND_SEED).toFile());
        List<JsonNode> seedArten = new ArrayList<>();
        seed.path("arten").forEach(art -> {
            if (art.path("aktiv").asBoolean() && art.path("kiVorschlag").asBoolean()) {
                seedArten.add(art);
            }
        });
        seedArten.sort(Comparator.comparingInt(art -> art.path("reihenfolge").asInt()));
        Set<String> eigene = new HashSet<>();
        List<Object> backendArten = new ArrayList<>();
        try (URLClassLoader loader = new URLClassLoader(new java.net.URL[]{klassen.toUri().toURL()})) {
            Class<?> artKlasse = loader.loadClass("ch.urinet.archiv.ki.domain.ArtEintrag");
            var konstruktor = artKlasse.getConstructor(String.class, String.class, String.class, String.class,
                    List.class, boolean.class, boolean.class, List.class, String.class, String.class, List.class,
                    String.class, int.class, String.class, Map.class, List.class, Map.class);
            for (JsonNode art : seedArten) {
                String code = art.path("code").asText();
                boolean selbst = art.path("selbstAusgestellt").asBoolean();
                if (selbst) {
                    eigene.add(code);
                }
                List<String> kiFelder = new ArrayList<>();
                art.path("kiFelder").forEach(feld -> kiFelder.add(feld.asText()));
                Map<String, String> typen = new HashMap<>();
                Map<String, String> beschreibungen = new HashMap<>();
                art.path("zusatzSchema").path("properties").properties().forEach(eintrag -> {
                    typen.put(eintrag.getKey(), eintrag.getValue().path("type").asText());
                    if (eintrag.getValue().hasNonNull("description")) {
                        beschreibungen.put(eintrag.getKey(), eintrag.getValue().path("description").asText());
                    }
                });
                backendArten.add(konstruktor.newInstance(code, art.path("name").asText(),
                        art.path("beschreibung").asText(null), art.path("vertraulichkeit").asText(),
                        List.of(), selbst, true, List.of(), null, null, kiFelder,
                        art.path("kiHinweise").asText(null), art.path("reihenfolge").asInt(),
                        art.path("zusatzSchema").toString(), typen, List.of(), beschreibungen));
            }
            String mandant = "UriNet Aschwanden";
            Class<?> backend = loader.loadClass("ch.urinet.archiv.ki.domain.ErfassungPrompt");
            String backendListe = (String) backend.getMethod("artListe", List.class, Set.class, String.class)
                    .invoke(null, backendArten, eigene, mandant);
            List<Dokumentarten.Art> spikeArten = Dokumentarten.aus(Dokumentarten.designMd(Path.of("")));
            assertThat(Dokumentarten.alsPromptListe(spikeArten, List.copyOf(eigene), mandant))
                    .isEqualTo(backendListe);
        }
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
