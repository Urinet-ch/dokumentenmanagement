package ch.urinet.archiv.gemeinsam;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("spec-15")
@Tag("req-8.1")
class ZugangswegComposeTest {

    private static final String HEADER = "traefik.http.middlewares.archiv-api-";
    private static final String ZUGANGSWEG = "headers.customrequestheaders.X-Archiv-Zugangsweg";

    @Test
    void oeffentlicherApiRouterEntferntDenZugangswegUndTailnetMiddlewareIstVorbereitet() throws IOException {
        Map<?, ?> labels = apiLabels();
        String mittlere = String.valueOf(labels.get("traefik.http.routers.archiv-api.middlewares"));

        assertThat(mittlere.split(",")).contains("archiv-api-oeffentlich");
        assertThat(labels.get(HEADER + "oeffentlich." + ZUGANGSWEG)).isEqualTo("");
        assertThat(labels.get(HEADER + "tailnet." + ZUGANGSWEG)).isEqualTo("tailnet");
        assertThat(mittlere).doesNotContain("archiv-api-tailnet");
        assertThat(labels.keySet()).noneMatch(key -> String.valueOf(key).startsWith("traefik.http.routers.")
                && String.valueOf(key).contains("tailnet"));
    }

    @Test
    void jederOeffentlicheRouterZurAppEntferntDenZugangsweg() throws IOException {
        Map<?, ?> labels = apiLabels();
        var router = labels.keySet().stream().map(String::valueOf)
                .filter(k -> k.startsWith("traefik.http.routers.") && k.endsWith(".service"))
                .filter(k -> "archiv".equals(String.valueOf(labels.get(k))))
                .map(k -> k.substring(0, k.length() - ".service".length()))
                .toList();
        assertThat(router).hasSizeGreaterThanOrEqualTo(4);
        for (String r : router) {
            assertThat(String.valueOf(labels.get(r + ".middlewares")).split(","))
                    .as(r).contains("archiv-api-oeffentlich").doesNotContain("archiv-api-tailnet");
        }
    }

    private static Map<?, ?> apiLabels() throws IOException {
        Path compose = GemeinsamSchritte.REPO.resolve("deploy/infomaniak/compose.yml");
        Map<?, ?> root = map(new Yaml(new SafeConstructor(new LoaderOptions()))
                .load(Files.readString(compose, StandardCharsets.UTF_8)));
        Map<?, ?> services = map(root.get("services"));
        Map<?, ?> api = map(services.get("api"));
        return map(api.get("labels"));
    }

    private static Map<?, ?> map(Object value) {
        assertThat(value).isInstanceOf(Map.class);
        return (Map<?, ?>) value;
    }
}
