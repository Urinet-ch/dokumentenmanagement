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
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("spec-15")
@Tag("req-8.1")
class ZugangswegComposeTest {

    private static final String TRAEFIK = "172.31.254.2";
    private static final String HEADER = "traefik.http.middlewares.archiv-api-";
    private static final String ZUGANGSWEG = "headers.customrequestheaders.X-Archiv-Zugangsweg";
    private static final String TAILNET_ROUTER = "traefik.http.routers.archiv-api-tailnet";
    private static final Pattern ROUTER = Pattern.compile("traefik\\.http\\.routers\\.([^.]+)\\..+");
    private static final Set<String> HTTP_ENTRYPOINTS = Set.of("websecure", "tailnet");

    @Test
    @Tag("spec-16")
    @Tag("req-10.1")
    void notfallschalterWerdenAnDieApiWeitergegeben() throws IOException {
        Map<?, ?> services = map(compose().get("services"));
        Map<?, ?> umgebung = map(map(services.get("api")).get("environment"));
        assertThat(umgebung.get("ARCHIV_LANDSPERRE")).isEqualTo("${ARCHIV_LANDSPERRE-ein}");
        assertThat(umgebung.get("ARCHIV_NUR_TAILNET_NOTAUS")).isEqualTo("${ARCHIV_NUR_TAILNET_NOTAUS-aus}");
    }

    /** SR-B16-03: Das Merkmal gilt nur von der festen Traefik-Adresse in web-archiv (Infra-Repo traefik/compose.yml);
     *  die übrigen Mitglieder des Netzes sind fest anders adressiert, keines davon ist vertrauenswürdig. */
    @Test
    void merkmalNurVonDerFestenTraefikAdresse() throws IOException {
        Map<?, ?> services = map(compose().get("services"));
        Map<?, ?> umgebung = map(map(services.get("api")).get("environment"));
        assertThat(umgebung.get("ARCHIV_LESE_TOKEN_VERTRAUENSWUERDIGE_PROXIES")).isEqualTo(TRAEFIK + "/32");

        Map<String, String> adressen = new TreeMap<>();
        for (String dienst : List.of("api", "kc", "sftp")) {
            Map<?, ?> netz = map(map(map(services.get(dienst)).get("networks")).get("web-archiv"));
            adressen.put(dienst, String.valueOf(netz.get("ipv4_address")));
        }
        assertThat(adressen).isEqualTo(Map.of(
                "api", "172.31.254.11", "kc", "172.31.254.12", "sftp", "172.31.254.13"));
        assertThat(adressen.values()).doesNotContain(TRAEFIK, "172.31.254.1");
    }

    @Test
    void oeffentlicherApiRouterEntferntDenZugangswegUndTailnetMiddlewareSetztIhn() throws IOException {
        Map<?, ?> labels = apiLabels();
        String mittlere = String.valueOf(labels.get("traefik.http.routers.archiv-api.middlewares"));

        assertThat(mittlere.split(",")).contains("archiv-api-oeffentlich");
        assertThat(labels.get(HEADER + "oeffentlich." + ZUGANGSWEG)).isEqualTo("");
        assertThat(labels.get(HEADER + "tailnet." + ZUGANGSWEG)).isEqualTo("tailnet");
        assertThat(mittlere).doesNotContain("archiv-api-tailnet");
    }

    @Test
    void oeffentlicheRouterEntfernenTailscaleKopfzeilen() throws IOException {
        Map<?, ?> labels = apiLabels();
        for (String header : List.of("Tailscale-User-Login", "Tailscale-User-Name",
                "Tailscale-User-Profile-Pic", "Tailscale-App-Capabilities")) {
            assertThat(labels.get(HEADER + "oeffentlich.headers.customrequestheaders." + header)).isEqualTo("");
            assertThat(labels.containsKey(HEADER + "tailnet.headers.customrequestheaders." + header)).isFalse();
            alleLabels().forEach((key, value) -> {
                if (key.toLowerCase(Locale.ROOT).endsWith(".customrequestheaders." + header.toLowerCase(Locale.ROOT))) {
                    assertThat(value).as(key).isEmpty();
                }
            });
        }
    }

    @Test
    @Tag("spec-16")
    @Tag("req-4.1")
    void laendersperreStehtAnAllenOeffentlichenHttpRouternVoran() throws IOException {
        Map<String, String> labels = alleLabels();
        Set<String> router = new TreeSet<>();
        labels.forEach((schluessel, wert) -> {
            Matcher matcher = ROUTER.matcher(schluessel);
            if (matcher.matches() && schluessel.endsWith(".entrypoints")) {
                List<String> entrypoints = Arrays.asList(wert.replace(" ", "").split(","));
                if (entrypoints.contains("websecure") && !matcher.group(1).equals("archiv-health")) {
                    assertThat(entrypoints).as(matcher.group(1)).containsExactly("websecure");
                    router.add(matcher.group(1));
                }
            }
        });

        assertThat(router).isNotEmpty();
        for (String name : router) {
            String middleware = labels.get("traefik.http.routers." + name + ".middlewares");
            assertThat(middleware).as(name).isNotBlank();
            assertThat(middleware.replace(" ", "").split(",")[0]).as(name).isEqualTo("geo-ch@file");
        }
        assertThat(labels.get("traefik.http.routers.archiv-health.rule"))
                .contains("Path(`/q/health/live`)")
                .doesNotContain("PathPrefix");
        assertThat(labels.keySet())
                .noneMatch(k -> k.toLowerCase(Locale.ROOT).contains(".ipallowlist.ipstrategy."));
    }

    @Test
    @Tag("spec-16")
    @Tag("req-6.3")
    void wiederherstellungsStacksProtokollierenDenWiederhergestelltenTailnetZustandVorDemZuruecksetzen()
            throws IOException {
        ruecksetzenPruefen("deploy/probe/compose.yml", "restore-db", "api", "archiv");
        ruecksetzenPruefen("deploy/backup/test/restore-compose.yml", "restore_db", "api_restore", "archiv_restore");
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

    /** Jeder Router zum Dienst api, auch ohne explizites {@code service} (Traefik nimmt dann den einzigen Service des
     *  Containers), und jeder Router mit {@code service: archiv} in einem anderen Dienst entfernt das Merkmal. */
    @Test
    void jederOeffentlicheRouterZurAppEntferntDenZugangsweg() throws IOException {
        Set<String> router = new TreeSet<>();
        Map<?, ?> api = apiLabels();
        api.keySet().stream().map(String::valueOf).map(ROUTER::matcher).filter(Matcher::matches)
                .forEach(m -> router.add(m.group(1)));
        alleLabels().forEach((k, v) -> {
            Matcher m = ROUTER.matcher(k);
            if (m.matches() && k.endsWith(".service") && "archiv".equals(v)) {
                router.add(m.group(1));
            }
        });
        router.remove("archiv-api-tailnet");
        assertThat(router).hasSizeGreaterThanOrEqualTo(4);
        Map<String, String> alle = alleLabels();
        for (String r : router) {
            String praefix = "traefik.http.routers." + r;
            assertThat(alle.get(praefix + ".entrypoints")).as(r).isEqualTo("websecure");
            assertThat(String.valueOf(alle.get(praefix + ".middlewares")).replace(" ", "").split(","))
                    .as(r).contains("archiv-api-oeffentlich")
                    .doesNotContain("archiv-api-tailnet", "archiv-api-tailnet-quelle");
        }
    }

    @Test
    @Tag("spec-16")
    @Tag("req-1.1")
    void httpRouterenNutzenNurFreigegebeneEntryPoints() throws IOException {
        Map<String, String> labels = alleLabels();
        Set<Map.Entry<String, String>> entrypoints = labels.entrySet().stream()
                .filter(e -> e.getKey().matches("traefik\\.http\\.routers\\.[^.]+\\.entrypoints"))
                .collect(java.util.stream.Collectors.toSet());

        assertThat(entrypoints).isNotEmpty().allSatisfy(e ->
                assertThat(e.getValue()).as(e.getKey()).isIn(HTTP_ENTRYPOINTS));
    }

    /** Nur archiv-api-tailnet setzt das Merkmal; jede andere Middleware (Schreibweise egal) darf es nur leeren. */
    @Test
    void merkmalWirdAusserhalbDerTailnetMiddlewareNurGeleert() throws IOException {
        Map<String, String> setzen = new TreeMap<>();
        alleLabels().forEach((k, v) -> {
            String klein = k.toLowerCase(Locale.ROOT);
            if (klein.endsWith(".customrequestheaders.x-archiv-zugangsweg")) {
                setzen.put(klein, v);
            }
        });
        assertThat(setzen).containsEntry(HEADER + "tailnet." + ZUGANGSWEG.toLowerCase(Locale.ROOT), "tailnet");
        setzen.remove(HEADER + "tailnet." + ZUGANGSWEG.toLowerCase(Locale.ROOT));
        assertThat(setzen).isNotEmpty().allSatisfy((k, v) -> assertThat(v).as(k).isEmpty());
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

    private static void ruecksetzenPruefen(String datei, String restoreDienst, String apiDienst, String datenbank)
            throws IOException {
        Path pfad = GemeinsamSchritte.REPO.resolve(datei);
        Map<?, ?> stack = map(new Yaml(new SafeConstructor(new LoaderOptions()))
                .load(Files.readString(pfad, StandardCharsets.UTF_8)));
        Map<?, ?> services = map(stack.get("services"));
        Map<?, ?> restore = map(services.get(restoreDienst));
        String skript = String.valueOf(((List<?>) restore.get("command")).get(3));
        int zustandLesen = skript.indexOf("SELECT nur_tailnet FROM public.zugang_einstellung WHERE id=1");
        int protokollieren = skript.indexOf("Wiederhergestellter Schalter «nur Tailnet»: $$zugang_wiederhergestellt");
        int zuruecksetzen = skript.indexOf("SET nur_tailnet = false");

        assertThat(skript).contains("to_regclass('public.zugang_einstellung')", "--dbname=" + datenbank);
        assertThat(skript).doesNotContain("SET nur_tailnet = true");
        assertThat(zustandLesen).isGreaterThanOrEqualTo(0);
        assertThat(protokollieren).isGreaterThan(zustandLesen);
        assertThat(zuruecksetzen).isGreaterThan(protokollieren);
        assertThat(map(map(map(services.get(apiDienst)).get("depends_on")).get(restoreDienst)).get("condition"))
                .isEqualTo("service_completed_successfully");
    }

    private static Map<?, ?> map(Object value) {
        assertThat(value).isInstanceOf(Map.class);
        return (Map<?, ?>) value;
    }
}
