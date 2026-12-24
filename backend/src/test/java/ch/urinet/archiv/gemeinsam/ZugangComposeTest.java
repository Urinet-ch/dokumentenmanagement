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
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("spec-16")
class ZugangComposeTest {

    private static final Set<String> OEFFENTLICHE_ROUTER = Set.of(
            "archiv", "archiv-api", "archiv-public", "archiv-public-suche", "archiv-health", "archiv-auth");
    private static final Pattern ROUTER_LABEL =
            Pattern.compile("traefik\\.http\\.routers\\.([^.]+)\\.(entrypoints|middlewares|rule)");

    @Test
    @Tag("req-1.1")
    void alleOeffentlichenRouterBeginnenMitGeoChUndTailnetBleibtAusgenommen() throws IOException {
        Map<String, Map<String, String>> router = routerLabels();
        Set<String> websecure = new TreeSet<>();
        router.forEach((name, labels) -> {
            if ("websecure".equals(labels.get("entrypoints"))) {
                websecure.add(name);
            }
        });

        assertThat(websecure).isEqualTo(OEFFENTLICHE_ROUTER);
        for (String name : OEFFENTLICHE_ROUTER) {
            if (!name.equals("archiv-health")) {
                assertThat(middlewares(router.get(name))).as(name).startsWith("geo-ch@file");
            }
        }

        Map<String, String> tailnet = router.get("archiv-api-tailnet");
        assertThat(tailnet).isNotNull();
        assertThat(tailnet.get("entrypoints")).isEqualTo("tailnet");
        assertThat(middlewares(tailnet)).doesNotContain("geo-ch@file");
    }

    @Test
    @Tag("req-1.2")
    void anmeldeHostBeginntMitGeoCh() throws IOException {
        assertThat(middlewares(routerLabels().get("archiv-auth"))).startsWith("geo-ch@file");
    }

    @Test
    @Tag("req-1.6")
    void livenessRouterBeantwortetNurDenLivePfadOhneGeoCh() throws IOException {
        Map<String, String> health = routerLabels().get("archiv-health");
        String rule = health.get("rule").replaceAll("\\s+", "");
        assertThat(rule).contains("Path(`/q/health/live`)");
        assertThat(rule).doesNotContain("PathPrefix(");
        assertThat(rule.split("Path\\(")).hasSize(2);
        assertThat(middlewares(health)).doesNotContain("geo-ch@file");
    }

    private static String[] middlewares(Map<String, String> router) {
        return Arrays.stream(router.getOrDefault("middlewares", "").split(","))
                .map(String::trim)
                .toArray(String[]::new);
    }

    private static Map<String, Map<String, String>> routerLabels() throws IOException {
        Map<String, Map<String, String>> router = new TreeMap<>();
        Map<?, ?> services = map(compose().get("services"));
        for (Object dienst : services.values()) {
            Object labels = map(dienst).get("labels");
            if (labels == null) {
                continue;
            }
            map(labels).forEach((key, value) -> {
                Matcher treffer = ROUTER_LABEL.matcher(String.valueOf(key));
                if (treffer.matches()) {
                    router.computeIfAbsent(treffer.group(1), ignoriert -> new TreeMap<>())
                            .put(treffer.group(2), String.valueOf(value));
                }
            });
        }
        return router;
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
