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
    private static final Map<String, String> NOTFALL_MIDDLEWARES = Map.of(
            "archiv", "archiv-sts,archiv-api-oeffentlich,archiv-drossel",
            "archiv-api", "archiv-sts,archiv-api-oeffentlich,archiv-drossel,archiv-api-gleichzeitig",
            "archiv-public", "archiv-sts,archiv-api-oeffentlich,archiv-public-drossel,archiv-public-gleichzeitig",
            "archiv-public-suche",
            "archiv-sts,archiv-api-oeffentlich,archiv-public-suche-drossel,archiv-public-drossel,"
                    + "archiv-public-gleichzeitig",
            "archiv-auth", "archiv-auth-sts,archiv-auth-drossel");
    private static final Pattern ROUTER_LABEL =
            Pattern.compile("traefik\\.http\\.routers\\.([^.]+)\\.(entrypoints|middlewares|rule)");

    @Test
    @Tag("req-1.1")
    void alleOeffentlichenRouterBeginnenMitGeoChUndTailnetBleibtAusgenommen() throws IOException {
        Map<String, Map<String, String>> router = routerLabels("compose.yml");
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
        assertThat(middlewares(routerLabels("compose.yml").get("archiv-auth"))).startsWith("geo-ch@file");
    }

    @Test
    @Tag("req-10.1")
    void landessperreKannNurMitDerAusVarianteWeggelassenWerden() throws IOException {
        Map<String, Map<String, String>> standard = routerLabels("compose.yml");
        Map<String, Map<String, String>> notfall = routerLabels("compose.yml", "compose.land-sperre-aus.yml");

        for (String name : OEFFENTLICHE_ROUTER) {
            if (!name.equals("archiv-health")) {
                assertThat(middlewares(standard.get(name))).as(name).startsWith("geo-ch@file");
                assertThat(middlewares(notfall.get(name))).as(name)
                        .containsExactly(NOTFALL_MIDDLEWARES.get(name).split(","));
            }
        }
        assertThat(middlewares(notfall.get("archiv-health"))).doesNotContain("geo-ch@file");
        assertThat(middlewares(notfall.get("archiv-api-tailnet"))).doesNotContain("geo-ch@file");

        Map<String, Map<String, String>> beide =
                routerLabels("compose.yml", "compose.land-sperre-aus.yml", "compose.anmeldung-nur-tailnet.yml");
        assertThat(middlewares(beide.get("archiv-auth")))
                .containsExactly("archiv-auth-tailnet-quelle", "archiv-auth-sts", "archiv-auth-drossel");
        assertThat(middlewares(beide.get("archiv"))).doesNotContain("geo-ch@file");
    }

    @Test
    @Tag("req-2.4")
    @Tag("req-4.1")
    void archivComposeVerweistNurAufDieFesteFileMiddleware() throws IOException {
        for (String datei : List.of(
                "compose.yml", "compose.land-sperre-aus.yml", "compose.anmeldung-nur-tailnet.yml")) {
            Map<?, ?> services = map(compose(datei).get("services"));
            for (Object dienst : services.values()) {
                Object roheLabels = map(dienst).get("labels");
                if (roheLabels == null) {
                    continue;
                }
                map(roheLabels).forEach((schluessel, wert) -> {
                    String label = String.valueOf(schluessel);
                    assertThat(label).doesNotStartWith("traefik.http.middlewares.geo-ch.");
                    assertThat(label).doesNotContain(".ipallowlist.ipstrategy.");
                    if (label.contains(".ipallowlist.sourcerange")) {
                        assertThat(label).isIn(
                                "traefik.http.middlewares.archiv-api-tailnet-quelle.ipallowlist.sourcerange",
                                "traefik.http.middlewares.archiv-auth-tailnet-quelle.ipallowlist.sourcerange",
                                "traefik.tcp.middlewares.archiv-sftp-allow.ipallowlist.sourcerange");
                    }
                    if (label.endsWith(".middlewares")) {
                        for (String middleware : String.valueOf(wert).split(",")) {
                            if (middleware.contains("@file")) {
                                assertThat(middleware.trim()).isEqualTo("geo-ch@file");
                            }
                        }
                    } else {
                        assertThat(String.valueOf(wert)).doesNotContain("@file");
                    }
                });
            }
        }
    }

    @Test
    @Tag("req-7.2")
    void anmeldeHostKannAufTailnetQuellenBegrenztWerden() throws IOException {
        Map<String, Map<String, String>> standard = routerLabels("compose.yml");
        Map<String, Map<String, String>> tailnet =
                routerLabels("compose.yml", "compose.anmeldung-nur-tailnet.yml");

        assertThat(middlewares(standard.get("archiv-auth"))).startsWith("geo-ch@file");
        assertThat(middlewares(tailnet.get("archiv-auth")))
                .containsExactly("archiv-auth-tailnet-quelle", "archiv-auth-sts", "archiv-auth-drossel");
        assertThat(middlewares(tailnet.get("archiv"))).startsWith("geo-ch@file");

        Map<String, String> labels = dienstLabels("compose.anmeldung-nur-tailnet.yml", "kc");
        assertThat(labels.get("traefik.http.middlewares.archiv-auth-tailnet-quelle.ipallowlist.sourcerange"))
                .isEqualTo("${ARCHIV_TAILNET_BEREICHE:?ARCHIV_TAILNET_BEREICHE fehlt}");
    }

    @Test
    @Tag("req-7.2")
    void apiUndKeycloakTeilenDasInterneNetz() throws IOException {
        Map<?, ?> services = map(compose("compose.yml").get("services"));
        Map<?, ?> api = map(services.get("api"));
        Map<?, ?> keycloak = map(services.get("kc"));
        Map<?, ?> apiNetze = map(api.get("networks"));
        Map<?, ?> keycloakNetze = map(keycloak.get("networks"));

        assertThat(apiNetze.containsKey("intern")).isTrue();
        assertThat(map(keycloakNetze.get("intern")).get("aliases")).isEqualTo(List.of("kc-intern"));
    }

    @Test
    void composeOverridesLegenAuchDenIssuerFest() throws IOException {
        Path deploy = GemeinsamSchritte.REPO.resolve("deploy");
        List<Path> dateien;
        try (var pfade = Files.walk(deploy)) {
            dateien = new java.util.ArrayList<>(pfade.filter(Files::isRegularFile)
                    .filter(pfad -> pfad.getFileName().toString().matches(".*compose.*\\.ya?ml"))
                    .toList());
        }
        dateien.add(GemeinsamSchritte.REPO.resolve("backend/compose-devservices.yml"));
        int overrides = 0;
        for (Path datei : dateien) {
            Map<?, ?> services = map(map(new Yaml(new SafeConstructor(new LoaderOptions()))
                    .load(Files.readString(datei, StandardCharsets.UTF_8))).get("services"));
            for (var dienst : services.entrySet()) {
                Object umgebung = map(dienst.getValue()).get("environment");
                if (umgebung == null) {
                    continue;
                }
                Map<String, String> variablen = umgebungsvariablen(umgebung);
                if (variablen.containsKey("QUARKUS_OIDC_AUTH_SERVER_URL")) {
                    overrides++;
                    assertThat(variablen.get("ARCHIV_OIDC_PUBLIC_ISSUER"))
                            .as("%s: %s", datei, dienst.getKey()).isNotBlank();
                }
            }
        }
        assertThat(overrides).isGreaterThanOrEqualTo(4);
    }

    @Test
    void nebenstacksVerwendenDenIssuerIhresKeycloak() throws IOException {
        Map<String, List<String>> stacks = Map.of(
                "deploy/backup/test/restore-compose.yml", List.of("api", "api_restore"),
                "deploy/last/compose.yml", List.of("api"),
                "deploy/probe/compose.yml", List.of("api"));
        for (var stack : stacks.entrySet()) {
            Path datei = GemeinsamSchritte.REPO.resolve(stack.getKey());
            Map<?, ?> services = map(map(new Yaml(new SafeConstructor(new LoaderOptions()))
                    .load(Files.readString(datei, StandardCharsets.UTF_8))).get("services"));
            for (String dienst : stack.getValue()) {
                Map<String, String> variablen = umgebungsvariablen(map(services.get(dienst)).get("environment"));
                assertThat(variablen.get("ARCHIV_OIDC_PUBLIC_ISSUER")).as("%s: %s", datei, dienst)
                        .isEqualTo(variablen.get("QUARKUS_OIDC_AUTH_SERVER_URL")).isNotBlank();
            }
        }
    }

    @Test
    @Tag("req-1.6")
    void livenessRouterBeantwortetNurDenLivePfadOhneGeoCh() throws IOException {
        Map<String, String> health = routerLabels("compose.yml").get("archiv-health");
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

    private static Map<String, Map<String, String>> routerLabels(String... dateien) throws IOException {
        Map<String, Map<String, String>> router = new TreeMap<>();
        for (String datei : dateien) {
            Map<?, ?> services = map(compose(datei).get("services"));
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
        }
        return router;
    }

    private static Map<String, String> dienstLabels(String datei, String dienst) throws IOException {
        Map<?, ?> services = map(compose(datei).get("services"));
        Map<String, String> labels = new TreeMap<>();
        map(map(services.get(dienst)).get("labels"))
                .forEach((key, value) -> labels.put(String.valueOf(key), String.valueOf(value)));
        return labels;
    }

    private static Map<?, ?> compose(String datei) throws IOException {
        Path compose = GemeinsamSchritte.REPO.resolve("deploy/infomaniak").resolve(datei);
        return map(new Yaml(new SafeConstructor(new LoaderOptions()))
                .load(Files.readString(compose, StandardCharsets.UTF_8)));
    }

    private static Map<?, ?> map(Object value) {
        assertThat(value).isInstanceOf(Map.class);
        return (Map<?, ?>) value;
    }

    private static Map<String, String> umgebungsvariablen(Object value) {
        Map<String, String> variablen = new TreeMap<>();
        if (value instanceof List<?> liste) {
            for (Object eintrag : liste) {
                String[] teile = String.valueOf(eintrag).split("=", 2);
                variablen.put(teile[0], teile.length == 2 ? teile[1] : "");
            }
        } else {
            map(value).forEach((key, eintrag) -> variablen.put(String.valueOf(key),
                    eintrag == null ? "" : String.valueOf(eintrag)));
        }
        return variablen;
    }
}
