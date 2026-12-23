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
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("spec-15")
@Tag("req-8.1")
class ZugangswegComposeTest {

    private static final String HEADER = "traefik.http.middlewares.archiv-api-";
    private static final String ZUGANGSWEG = "headers.customrequestheaders.X-Archiv-Zugangsweg";
    private static final String TAILNET_ROUTER = "traefik.http.routers.archiv-api-tailnet";

    @Test
    void oeffentlicherApiRouterEntferntDenZugangswegUndTailnetMiddlewareSetztIhn() throws IOException {
        Map<?, ?> labels = apiLabels();
        String mittlere = String.valueOf(labels.get("traefik.http.routers.archiv-api.middlewares"));

        assertThat(mittlere.split(",")).contains("archiv-api-oeffentlich");
        assertThat(labels.get(HEADER + "oeffentlich." + ZUGANGSWEG)).isEqualTo("");
        assertThat(labels.get(HEADER + "tailnet." + ZUGANGSWEG)).isEqualTo("tailnet");
        assertThat(mittlere).doesNotContain("archiv-api-tailnet");
    }

    /** Genau ein Router setzt das Merkmal (Aufgabe 51.1): nur über den EntryPoint tailnet hinter tailscale serve,
     *  nur /api/, mit Quellsperre auf das Gateway von web-archiv; ohne TLS, weil tailscale serve TLS terminiert.
     *  Die Compose-Policy der VPS verlangt dieselbe Form. */
    @Test
    void nurDerTailnetRouterSetztDenZugangsweg() throws IOException {
        Map<?, ?> labels = apiLabels();
        assertThat(labels.get(TAILNET_ROUTER + ".entrypoints")).isEqualTo("tailnet");
        assertThat(labels.get(TAILNET_ROUTER + ".rule")).isEqualTo("PathPrefix(`/api/`)");
        assertThat(labels.get(TAILNET_ROUTER + ".service")).isEqualTo("archiv");
        assertThat(String.valueOf(labels.get(TAILNET_ROUTER + ".middlewares")).split(","))
                .containsSubsequence("archiv-api-tailnet-quelle", "archiv-api-tailnet")
                .contains("archiv-drossel", "archiv-api-gleichzeitig")
                .doesNotContain("archiv-api-oeffentlich");
        assertThat(labels.get(HEADER + "tailnet-quelle.ipallowlist.sourcerange")).isEqualTo("172.31.254.1/32");
        assertThat(labels.keySet().stream().map(String::valueOf))
                .noneMatch(k -> k.startsWith(TAILNET_ROUTER + ".tls"));

        List<String> mitTailnet = alleLabels().entrySet().stream()
                .filter(e -> e.getKey().matches("traefik\\.http\\.routers\\.[^.]+\\.(entrypoints|middlewares)"))
                .filter(e -> Arrays.stream(e.getValue().replace(" ", "").split(","))
                        .map(m -> m.replaceFirst("@docker$", ""))
                        .anyMatch(m -> List.of("tailnet", "archiv-api-tailnet", "archiv-api-tailnet-quelle").contains(m)))
                .map(e -> e.getKey().replaceFirst("\\.(entrypoints|middlewares)$", ""))
                .distinct()
                .toList();
        assertThat(mitTailnet).containsExactly(TAILNET_ROUTER);
    }

    @Test
    void jederOeffentlicheRouterZurAppEntferntDenZugangsweg() throws IOException {
        Map<?, ?> labels = apiLabels();
        var router = labels.keySet().stream().map(String::valueOf)
                .filter(k -> k.startsWith("traefik.http.routers.") && k.endsWith(".service"))
                .filter(k -> "archiv".equals(String.valueOf(labels.get(k))))
                .map(k -> k.substring(0, k.length() - ".service".length()))
                .filter(r -> !r.equals(TAILNET_ROUTER))
                .toList();
        assertThat(router).hasSizeGreaterThanOrEqualTo(4);
        for (String r : router) {
            assertThat(labels.get(r + ".entrypoints")).as(r).isEqualTo("websecure");
            assertThat(String.valueOf(labels.get(r + ".middlewares")).split(","))
                    .as(r).contains("archiv-api-oeffentlich")
                    .doesNotContain("archiv-api-tailnet", "archiv-api-tailnet-quelle");
        }
    }

    private static Map<String, String> alleLabels() throws IOException {
        Map<String, String> alle = new TreeMap<>();
        for (Object dienst : map(compose().get("services")).values()) {
            Object labels = map(dienst).get("labels");
            if (labels != null) {
                map(labels).forEach((k, v) -> alle.put(String.valueOf(k), String.valueOf(v)));
            }
        }
        return alle;
    }

    private static Map<?, ?> apiLabels() throws IOException {
        Map<?, ?> services = map(compose().get("services"));
        Map<?, ?> api = map(services.get("api"));
        return map(api.get("labels"));
    }

    private static Map<?, ?> compose() throws IOException {
        Path compose = GemeinsamSchritte.REPO.resolve("deploy/infomaniak/compose.yml");
        return map(new Yaml(new SafeConstructor(new LoaderOptions()))
                .load(Files.readString(compose, StandardCharsets.UTF_8)));
    }

    private static Map<?, ?> map(Object value) {
        assertThat(value).isInstanceOf(Map.class);
        return (Map<?, ?>) value;
    }
}
