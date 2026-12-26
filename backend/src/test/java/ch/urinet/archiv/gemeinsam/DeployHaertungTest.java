package ch.urinet.archiv.gemeinsam;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Härtung des Deploys nach der Compose-Policy der VPS (tech.md «Plattform und Betrieb», Aufgabe 1.9, Review PR #42
 * S1 und S2). Die Policy des Infra-Repos prüft Limits, {@code cap_drop}, {@code no-new-privileges} und die uid nur für
 * Apps auf {@code -api}, nicht für {@code archiv}; darum prüft das Repo sie selbst – auch für die Restore-Probe
 * ({@code deploy/probe/compose.yml}).
 */
@Tag("spec-01")
@Tag("req-16.28")
@Tag("req-16.30")
class DeployHaertungTest {

    private static final Path REPO = GemeinsamSchritte.REPO;
    private static final Path COMPOSE = REPO.resolve("deploy/infomaniak/compose.yml");
    private static final Path WORKFLOW = REPO.resolve(".github/workflows/infomaniak-deploy.yml");
    private static final Pattern UID = Pattern.compile("[1-9]\\d*(:\\d+)?");
    private static final Pattern MEM = Pattern.compile("(\\d+)([kmg]?)b?");
    private static final Pattern ROUTER_REGEL = Pattern.compile("traefik\\.http\\.routers\\.([^.]+)\\.rule");
    private static final Pattern HOST = Pattern.compile("Host\\(`([^`]*)`\\)");
    private static final Pattern ROUTEN_HOST = Pattern.compile("^\\s*Host\\(`[^`]+`\\)\\s*&&\\s*");
    private static final Pattern VARIABLE = Pattern.compile("\\$\\{[A-Za-z_][A-Za-z0-9_]*:-([^}]*)}");
    /** Schreibt eine Datei: Umleitung (auch {@code 2>}) ausser nach /dev/null, auf einen Deskriptor oder in die
     *  Dateien von Actions ({@code $GITHUB_OUTPUT} u. a.), oder ein Befehl, der Dateien anlegt. */
    private static final Pattern SCHREIBT = Pattern.compile(
            "(?<![<>&])\\d?>{1,2}(?![>&])\\s*(?!/dev/null|\"?\\$\\{?GITHUB_(?:OUTPUT|ENV|PATH|STEP_SUMMARY)\\b)\\S"
                    + "|\\b(?:tee|cp|mv|mkdir|install|touch)\\s|\\bdocker\\s+save\\b"
                    + "|\\bcurl\\b[^\\n]*\\s-o\\s*(?!/dev/null)\\S");

    @ParameterizedTest
    @ValueSource(strings = {"deploy/infomaniak/compose.yml", "deploy/probe/compose.yml"})
    void jederDienstGehaertet(String datei) throws IOException {
        List<String> fehler = new ArrayList<>();
        dienste(REPO.resolve(datei)).forEach((name, dienst) -> {
            if (!(dienst.get("cap_drop") instanceof List<?> drop) || !drop.contains("ALL")) {
                fehler.add(name + ": cap_drop ohne ALL");
            }
            if (!(dienst.get("security_opt") instanceof List<?> opt)
                    || opt.stream().map(String::valueOf).noneMatch(o -> o.startsWith("no-new-privileges"))) {
                fehler.add(name + ": security_opt ohne no-new-privileges");
            }
            if (!UID.matcher(String.valueOf(dienst.get("user"))).matches()) {
                fehler.add(name + ": user nicht numerisch oder uid 0");
            }
            if (!Boolean.TRUE.equals(dienst.get("read_only"))) {
                fehler.add(name + ": read_only fehlt");
            }
            if (dienst.get("mem_limit") == null || dienst.get("cpus") == null) {
                fehler.add(name + ": mem_limit oder cpus fehlt");
            }
            for (String verboten : List.of("ports", "privileged", "cap_add", "network_mode", "pid", "ipc",
                    "devices", "env_file")) {
                if (dienst.containsKey(verboten)) {
                    fehler.add(name + ": " + verboten + " nicht erlaubt");
                }
            }
        });
        assertThat(fehler).isEmpty();
    }

    /**
     * Der Start der App legt das Verzeichnis für Uploads unter {@code /var/lib/archiv/arbeit} an, auch bei
     * Kommandos ohne HTTP-Server. Mit read_only und ohne beschreibbares Arbeitsverzeichnis scheitert er.
     */
    @ParameterizedTest
    @ValueSource(strings = {"deploy/infomaniak/compose.yml", "deploy/probe/compose.yml",
            "deploy/backup/test/restore-compose.yml"})
    void jederAppDienstHatBeschreibbaresArbeitsverzeichnis(String datei) throws IOException {
        String arbeit = "/var/lib/archiv/arbeit";
        List<String> geprueft = new ArrayList<>();
        dienste(REPO.resolve(datei)).forEach((name, dienst) -> {
            if (!String.valueOf(dienst.get("environment")).contains("ARCHIV_STUFE")) {
                return;
            }
            geprueft.add(name);
            boolean tmpfs = dienst.get("tmpfs") instanceof List<?> liste && liste.stream()
                    .map(String::valueOf).anyMatch(t -> t.startsWith(arbeit + ":"));
            boolean volume = dienst.get("volumes") instanceof List<?> liste && liste.stream()
                    .anyMatch(v -> v instanceof Map<?, ?> m ? arbeit.equals(m.get("target"))
                            && !Boolean.TRUE.equals(m.get("read_only")) : String.valueOf(v).endsWith(":" + arbeit));
            assertThat(tmpfs || volume || !Boolean.TRUE.equals(dienst.get("read_only")))
                    .as("%s: %s beschreibbar", name, arbeit).isTrue();
        });
        assertThat(geprueft).isNotEmpty();
    }

    /** Die Infra-Compose-Policy erlaubt nur pids_limit (höchstens 64); ulimits/logging brächen das Deploy ab. */
    @Test
    void prozessgrenzeNurWoGemessenUndKeineUnzulaessigenSchluessel() throws IOException {
        dienste().forEach((name, dienst) -> {
            if (java.util.Set.of("db", "sftp", "werkzeuge").contains(name)) {
                assertThat(dienst.get("pids_limit")).as("%s pids_limit", name).isEqualTo(64);
            } else if (dienst.containsKey("pids_limit")) {
                assertThat((Integer) dienst.get("pids_limit")).as("%s pids_limit", name).isBetween(1, 64);
            }
            assertThat(dienst).as("%s Policy-Schlüssel", name).doesNotContainKeys("ulimits", "logging");
        });
    }

    /** Ein allfälliger Worker läuft nie als root; die Restore-Probe selbst hat keinen Worker. */
    @ParameterizedTest
    @ValueSource(strings = {"deploy/infomaniak/compose.yml", "deploy/probe/compose.yml"})
    void workerDienstLaeuftMitNumerischerNichtRootUid(String datei) throws IOException {
        List<Map.Entry<String, Map<String, Object>>> worker = dienste(REPO.resolve(datei)).entrySet().stream()
                .filter(e -> hatWorkerRolle(e.getValue()))
                .toList();

        if (datei.equals("deploy/probe/compose.yml")) {
            assertThat(worker).isEmpty();
        } else {
            assertThat(worker).isNotEmpty();
        }
        assertThat(worker).allSatisfy(e ->
                assertThat(String.valueOf(e.getValue().get("user"))).as(e.getKey()).matches(UID));
    }

    @Test
    void netzeUndSecretsNurAnVorgesehenenDiensten() throws IOException {
        Map<String, Map<String, Object>> dienste = dienste();
        assertThat(fehlerNetzeUndSecrets(dienste)).isEmpty();
        Map<String, Object> netze = karte(yaml(COMPOSE).get("networks"));
        assertThat(fehlerNetznamen(netze)).isEmpty();
        dienste.get("db").put("networks", Map.of("intern", Map.of(), "web-archiv", Map.of()));
        assertThat(fehlerNetzeUndSecrets(dienste)).contains("db: Netze");
        dienste.get("kc").put("networks", Map.of("intern", Map.of()));
        assertThat(fehlerNetzeUndSecrets(dienste)).contains("kc: Netze");
        dienste.get("db").put("secrets", List.of("archiv_manifest_key"));
        assertThat(fehlerNetzeUndSecrets(dienste)).contains("db: Secrets");
        assertThat(fehlerNetzeUndSecrets(dienste)).doesNotContain("sftp: Netze");
        dienste.get("sftp").put("networks", Map.of("intern", Map.of(), "web-archiv", Map.of()));
        assertThat(fehlerNetzeUndSecrets(dienste)).contains("sftp: Netze");
        dienste.get("sftp").put("ports", List.of("2222:22"));
        assertThat(fehlerNetzeUndSecrets(dienste)).contains("sftp: Ports");
    }

    @Test
    void tatsaechlicheNetznamenWerdenGeprueft() throws IOException {
        Map<String, Object> netze = karte(yaml(COMPOSE).get("networks"));
        netze.put("web-archiv", Map.of("external", true, "name", "web-archiv"));
        assertThat(fehlerNetznamen(netze)).isEmpty();
        netze.put("web-archiv", Map.of("external", true, "name", "web"));
        assertThat(fehlerNetznamen(netze)).contains("web-archiv: Name oder external", "web-archiv: geteiltes Netz");
        netze.put("web-archiv", Map.of("external", true, "name", "anderes-netz"));
        assertThat(fehlerNetznamen(netze)).contains("web-archiv: Name oder external");
        netze.put("web-archiv", Map.of("external", false, "name", "web-archiv"));
        assertThat(fehlerNetznamen(netze)).contains("web-archiv: Name oder external");
        netze.put("web-archiv", Map.of("external", true));
        netze.put("intern", Map.of("internal", true, "name", "web"));
        assertThat(fehlerNetznamen(netze)).contains("intern: geteiltes Netz");
        netze.put("intern", Map.of("internal", true, "name", "web-archiv"));
        assertThat(fehlerNetznamen(netze)).contains("intern: externes Netz");
        netze.put("extern", Map.of("external", true, "name", "anderes-externes-netz"));
        netze.put("intern", Map.of("internal", true, "name", "anderes-externes-netz"));
        assertThat(fehlerNetznamen(netze)).contains("intern: externes Netz");
        netze.put("intern", Map.of("internal", true, "name", "eigenes-internes-netz"));
        assertThat(fehlerNetznamen(netze)).isEmpty();
        netze.put("intern", Map.of("internal", false));
        assertThat(fehlerNetznamen(netze)).contains("intern: nicht isoliert");
        netze.put("intern", Map.of());
        assertThat(fehlerNetznamen(netze)).contains("intern: nicht isoliert");
    }

    private static List<String> fehlerNetznamen(Map<String, Object> netze) {
        List<String> fehler = new ArrayList<>();
        Map<String, Object> intern = netze.get("intern") == null ? Map.of() : karte(netze.get("intern"));
        if (!Boolean.TRUE.equals(intern.get("internal"))) {
            fehler.add("intern: nicht isoliert");
        }
        Map<String, Object> archivnetz = karte(netze.get("web-archiv"));
        if (!Boolean.TRUE.equals(archivnetz.get("external"))
                || !"web-archiv".equals(archivnetz.getOrDefault("name", "web-archiv"))) {
            fehler.add("web-archiv: Name oder external");
        }
        netze.forEach((name, wert) -> {
            Map<String, Object> netz = wert == null ? Map.of() : karte(wert);
            if ("web".equals(netz.getOrDefault("name", name))) {
                fehler.add(name + ": geteiltes Netz");
            }
        });
        Object internerName = intern.get("name");
        if (internerName != null && ("web".equals(internerName) || "web-archiv".equals(internerName)
                || netze.entrySet().stream().anyMatch(e -> {
                    Map<String, Object> netz = e.getValue() == null ? Map.of() : karte(e.getValue());
                    return Boolean.TRUE.equals(netz.get("external"))
                            && internerName.equals(netz.getOrDefault("name", e.getKey()));
                }))) {
            fehler.add("intern: externes Netz");
        }
        return fehler;
    }

    private static List<String> fehlerNetzeUndSecrets(Map<String, Map<String, Object>> dienste) {
        Map<String, Set<String>> secrets = Map.of(
                "api", Set.of("archiv_db_app", "archiv_api_token_pepper", "s3_app_zugang_id",
                        "s3_app_zugang_geheimnis", "infomaniak_ai_token", "archiv_manifest_key",
                        "archiv_data_key", "archiv_data_key_vorher", "archiv_smtp_passwort", "namenssperre_salz",
                        "keycloak_verwaltung_secret"),
                "migration", Set.of("archiv_db_app", "archiv_db_owner", "namenssperre_salz",
                        "archiv_data_key", "archiv_data_key_vorher"),
                "db", Set.of("archiv_db_postgres", "archiv_db_owner_scram", "archiv_db_app_scram", "keycloak_db_scram"),
                "kc", Set.of("keycloak_db", "keycloak_admin", "keycloak_smtp_passwort",
                        "google_client_id", "google_client_secret"),
                "sftp", Set.of("archiv_sftp_hostkey", "archiv_sftp_schluessel"));
        List<String> fehler = new ArrayList<>();
        dienste.forEach((name, dienst) -> {
            Set<String> erwartet = switch (name) {
                case "api" -> Set.of("intern", "web-archiv", "werkzeuge");
                case "kc" -> Set.of("intern", "web-archiv");
                case "sftp" -> Set.of("web-archiv");
                case "migration" -> Set.of("intern", "migration-ausgang");
                case "werkzeuge" -> Set.of("werkzeuge");
                default -> Set.of("intern");
            };
            Object netze = dienst.get("networks");
            Set<?> angebunden = netze instanceof Map<?, ?> map ? map.keySet()
                    : netze instanceof List<?> liste ? Set.copyOf(liste) : Set.of();
            if (!angebunden.equals(erwartet)) {
                fehler.add(name + ": Netze");
            }
            if (dienst.containsKey("ports")) {
                fehler.add(name + ": Ports");
            }
            if (Set.of("api", "kc", "sftp").contains(name)
                    && !"web-archiv".equals(karte(dienst.get("labels")).get("traefik.docker.network"))) {
                fehler.add(name + ": Traefik-Netz");
            }
            if (!Set.copyOf(secretNamen(dienst)).equals(secrets.getOrDefault(name, Set.of()))) {
                fehler.add(name + ": Secrets");
            }
        });
        return fehler;
    }

    @Test
    void restoreIstEinzigerDienstMitAusgangsnetzUndS3ProbeZugang() throws IOException {
        Map<String, Object> compose = yaml(REPO.resolve("deploy/probe/compose.yml"));
        Map<String, Map<String, Object>> services = dienste(REPO.resolve("deploy/probe/compose.yml"));
        Map<String, Object> restore = services.get("restore");
        Map<String, Object> vorbereitung = services.get("restore-vorbereitung");
        Map<String, Object> api = services.get("api");
        Map<String, Object> netze = karte(compose.get("networks"));
        Map<String, Object> restoreUmgebung = karte(restore.get("environment"));

        assertThat(services).containsKeys("restore", "restore-vorbereitung").doesNotContainKey("worker");
        assertThat(restore.get("restart")).isEqualTo("no");
        assertThat(vorbereitung.get("restart")).isEqualTo("no");
        assertThat(restoreUmgebung).containsEntry("ARCHIV_ROLLE", "kommando")
                .containsEntry("ARCHIV_KOMMANDO_API_TOKEN_AKTIV", "false")
                .containsEntry("ARCHIV_STUFE", "P")
                .containsEntry("ARCHIV_RESTORE_QUELLSTUFE", "B")
                .containsEntry("ARCHIV_RESTORE_VERZEICHNIS", "/run/restore/s3");
        assertThat(karte(vorbereitung.get("environment")))
                .containsEntry("ARCHIV_ROLLE", "kommando")
                .containsEntry("ARCHIV_KOMMANDO_API_TOKEN_AKTIV", "false")
                .containsEntry("ARCHIV_RESTORE_VERZEICHNIS", "/run/restore")
                .containsEntry("ARCHIV_RESTORE_VORBEREITETES_VERZEICHNIS",
                        "/var/lib/archiv/arbeit/restore-sammlung");
        assertThat(karte(netze.get("intern"))).containsEntry("internal", true);
        assertThat(netze).containsKey("ausgang");
        assertThat(karte(karte(netze.get("ausgang")).get("driver_opts")))
                .containsEntry("com.docker.network.bridge.name", "br-archiv-probe");
        assertThat(restore.get("networks")).isEqualTo(List.of("intern", "ausgang"));
        assertThat(vorbereitung.get("networks")).isEqualTo(List.of("intern"));
        assertThat(services.entrySet().stream()
                .filter(e -> !"restore".equals(e.getKey()))
                .filter(e -> e.getValue().get("networks") instanceof List<?> liste && liste.contains("ausgang"))
                .map(Map.Entry::getKey).toList()).isEmpty();
        assertThat(api.get("networks")).isEqualTo(List.of("intern"));
        assertThat(restore.get("ports")).isNull();
        assertThat(restore.get("labels")).isNull();
        assertThat(((List<?>) restore.get("volumes")).stream().map(DeployHaertungTest::karte)
                .filter(volume -> "restore_sammlung".equals(volume.get("source"))).findFirst().orElseThrow())
                .containsEntry("target", "/run/restore").containsEntry("read_only", true);
        assertThat(((List<?>) vorbereitung.get("volumes")).stream().map(DeployHaertungTest::karte)
                .filter(volume -> "/run/archiv-probe-sammlung".equals(volume.get("source")))
                .findFirst().orElseThrow()).containsEntry("read_only", true);
        assertThat(((List<?>) restore.get("volumes")).stream().map(DeployHaertungTest::karte)
                .noneMatch(volume -> "/run/archiv-probe-sammlung".equals(volume.get("source")))).isTrue();
        assertThat((List<?>) restore.get("volumes")).anySatisfy(volume ->
                assertThat(karte(volume)).containsEntry("source", "arbeit")
                        .containsEntry("target", "/var/lib/archiv/arbeit/ablage"));
        assertThat(karte(compose.get("volumes"))).containsKeys("arbeit", "restore_sammlung");

        List<String> secrets = ((List<?>) restore.get("secrets")).stream()
                .map(secret -> secret instanceof Map<?, ?> map
                        ? String.valueOf(map.get("source")) : String.valueOf(secret))
                .toList();
        assertThat(secrets).contains("s3_probe_zugang_id", "s3_probe_zugang_geheimnis");
        assertThat(secrets).doesNotContain("archiv_api_token_pepper", "keycloak_admin", "keycloak_db");
        assertThat(secretNamen(vorbereitung)).doesNotContain("s3_probe_zugang_id", "s3_probe_zugang_geheimnis",
                "archiv_api_token_pepper", "archiv_manifest_key", "keycloak_verwaltung_secret",
                "keycloak_admin", "keycloak_db");
        assertThat(((List<?>) api.get("secrets")).stream().map(String::valueOf))
                .noneMatch(secret -> secret.contains("s3_"));
    }

    @Test
    @Tag("req-5.2")
    @Tag("mf-36")
    void amArchivnetzNurApiKeycloakUndSftp() throws IOException {
        List<String> amWeb = new ArrayList<>();
        dienste().forEach((name, dienst) -> {
            if (dienst.get("networks") instanceof Map<?, ?> netze && netze.containsKey("web-archiv")
                    || dienst.get("networks") instanceof List<?> liste && liste.contains("web-archiv")) {
                amWeb.add(name);
            }
        });
        assertThat(amWeb).containsExactlyInAnyOrder("api", "kc", "sftp");
        Map<String, Object> netze = karte(yaml(COMPOSE).get("networks"));
        assertThat(netze).doesNotContainKeys("web", "traefik_archiv");
        assertThat(karte(netze.get("intern")).get("internal")).isEqualTo(true);
        for (String dienst : List.of("api", "kc", "sftp")) {
            assertThat(karte(dienste().get(dienst).get("labels")))
                    .containsEntry("traefik.docker.network", "web-archiv");
        }
    }

    @Test
    void apiBegrenztGleichzeitigeAnfragenProQuelladresse() throws IOException {
        Map<String, Object> labels = karte(dienste().get("api").get("labels"));
        assertThat(labels)
                .containsEntry("traefik.http.middlewares.archiv-api-gleichzeitig.inflightreq.amount", "24")
                .containsEntry("traefik.http.middlewares.archiv-api-gleichzeitig.inflightreq.sourcecriterion.ipstrategy.depth",
                        "0")
                .containsEntry("traefik.http.routers.archiv-api.middlewares",
                        "geo-ch@file,archiv-sts,archiv-api-oeffentlich,archiv-drossel,archiv-api-gleichzeitig")
                .doesNotContainKeys(
                        "traefik.http.middlewares.archiv-api-gleichzeitig.inflightreq.sourcecriterion.requestheadername",
                        "traefik.http.middlewares.archiv-api-gleichzeitig.inflightreq.sourcecriterion.requesthost");
    }

    @Test
    void sftpIstNurMitArchivNetzenUndDemGemeinsamenEingangsvolumeVerbunden() throws IOException {
        Map<String, Map<String, Object>> alleDienste = dienste();
        Map<String, Object> sftp = alleDienste.get("sftp");
        Map<String, Object> composeNetze = karte(yaml(COMPOSE).get("networks"));
        Map<String, Object> apiEingang = mount(alleDienste.get("api"), "/srv/eingang");
        Map<String, Object> sftpEingang = mount(sftp, "/srv/eingang");

        assertThat(karte(sftp.get("networks")).keySet()).containsExactly("web-archiv");
        assertThat(karte(composeNetze.get("web-archiv")).get("external")).isEqualTo(true);
        assertThat(karte(sftp.get("labels")))
                .containsEntry("traefik.enable", "true")
                .containsEntry("traefik.tcp.routers.archiv-sftp.entrypoints", "sftp")
                .containsEntry("traefik.tcp.routers.archiv-sftp.rule", "HostSNI(`*`)")
                .containsEntry("traefik.tcp.routers.archiv-sftp.service", "archiv-sftp")
                .containsEntry("traefik.tcp.routers.archiv-sftp.middlewares", "archiv-sftp-allow")
                .containsEntry("traefik.tcp.middlewares.archiv-sftp-allow.ipallowlist.sourcerange",
                        "${ARCHIV_SFTP_ALLOWED_CIDRS:?ARCHIV_SFTP_ALLOWED_CIDRS fehlt}")
                .containsEntry("traefik.tcp.services.archiv-sftp.loadbalancer.server.port", "2222");
        assertThat(apiEingang.get("source")).isEqualTo(sftpEingang.get("source"));
        assertThat(karte(karte(yaml(COMPOSE).get("volumes")).get(apiEingang.get("source"))).get("name"))
                .isEqualTo("archiv_eingang");

        List<String> sftpSecrets = secretNamen(sftp);
        assertThat(sftpSecrets).containsExactlyInAnyOrder("archiv_sftp_hostkey", "archiv_sftp_schluessel");
        assertThat(secretNamen(alleDienste.get("api")))
                .doesNotContain("archiv_sftp_hostkey", "archiv_sftp_schluessel");
        assertThat(karte(yaml(COMPOSE).get("secrets")).keySet())
                .contains("archiv_sftp_hostkey", "archiv_sftp_schluessel");
    }

    @Test
    void scanEingangIstDemMandantenImApiDienstZugeordnet() throws IOException {
        Map<String, Object> api = dienste().get("api");
        Map<String, Object> umgebung = karte(api.get("environment"));

        assertThat(umgebung.get("ARCHIV_SCAN_MANDANTEN"))
                .isEqualTo("${ARCHIV_SCAN_MANDANTEN:-scan-urinet=urinet}");
    }

    @Test
    void sicherungspruefungIstNurInApiKonfigurierbarUndStandardmaessigAus() throws IOException {
        String variable = "ARCHIV_UEBERWACHUNG_SICHERUNG_AKTIV";
        dienste().forEach((name, dienst) -> {
            Map<String, Object> umgebung = dienst.containsKey("environment")
                    ? karte(dienst.get("environment")) : Map.of();
            if (name.equals("api")) {
                assertThat(umgebung).containsEntry(variable, "${ARCHIV_UEBERWACHUNG_SICHERUNG_AKTIV:-false}");
            } else {
                assertThat(umgebung).as(name).doesNotContainKey(variable);
            }
        });
    }

    @Test
    void leerstartVerwendetNeueDatenUndArbeitsvolumes() throws IOException {
        Map<String, Object> volumes = karte(yaml(COMPOSE).get("volumes"));
        assertThat(karte(volumes.get("daten"))).containsEntry("name", "archiv_daten_b");
        assertThat(karte(volumes.get("arbeit"))).containsEntry("name", "archiv_arbeit_b");
        assertThat(karte(volumes.get("ocr_arbeit"))).containsEntry("name", "archiv_ocr_arbeit_b");
        assertThat(mount(dienste().get("db"), "/var/lib/postgresql/data")).containsEntry("source", "daten");
        assertThat(mount(dienste().get("api"), "/var/lib/archiv/arbeit")).containsEntry("source", "arbeit");
        assertThat(mount(dienste().get("api"), "/var/lib/archiv/arbeit/ocr")).containsEntry("source", "ocr_arbeit");
        assertThat(mount(dienste().get("werkzeuge"), "/work")).containsEntry("source", "ocr_arbeit");
    }

    @Test
    void migrationLaeuftVorApiUndIstEinzigerDienstMitEigentuemerzugang() throws IOException {
        Map<String, Map<String, Object>> alleDienste = dienste();
        Map<String, Object> migration = alleDienste.get("migration");
        Map<String, Object> api = alleDienste.get("api");
        Map<String, Object> migrationUmgebung = karte(migration.get("environment"));
        Map<String, Object> abhaengigkeiten = karte(api.get("depends_on"));

        assertThat(migrationUmgebung).containsEntry("ARCHIV_ROLLE", "migration");
        assertThat(migration.get("image")).isEqualTo(api.get("image"));
        assertThat(migration.get("restart")).isEqualTo("no");
        assertThat(migration.get("command")).isEqualTo(List.of(
                "java", "-Djava.util.logging.manager=org.jboss.logmanager.LogManager",
                "-Xmx384m", "-XX:MaxMetaspaceSize=192m", "-XX:ReservedCodeCacheSize=32m",
                "-Xss512k", "-XX:+UseSerialGC", "-XX:+ExitOnOutOfMemoryError",
                "-Darchiv.secrets.pflicht=archiv_db_app",
                "-jar", "/deployments/quarkus-run.jar", "datenbank", "migrieren"));
        assertThat(karte(abhaengigkeiten.get("migration")))
                .containsEntry("condition", "service_completed_successfully");
        assertThat(secretNamen(migration)).containsExactlyInAnyOrder(
                "archiv_db_app", "archiv_db_owner", "namenssperre_salz",
                "archiv_data_key", "archiv_data_key_vorher");
        assertThat(karte(migration.get("networks")).keySet()).containsExactlyInAnyOrder("intern", "migration-ausgang");
        Map<String, Object> apiUmgebung = karte(api.get("environment"));
        for (String schluessel : List.of("ARCHIV_STUFE", "ARCHIV_ABLAGE_BUCKET_PRAEFIX",
                "ARCHIV_ABLAGE_MAX_SPERRFRIST", "ARCHIV_ABLAGE_MANIFEST_MAX_SPERRFRIST", "JAVA_OPTS_APPEND")) {
            assertThat(migrationUmgebung.get(schluessel)).as(schluessel).isEqualTo(apiUmgebung.get(schluessel));
        }
        assertThat(secretNamen(api)).doesNotContain("archiv_db_owner");
        alleDienste.forEach((name, dienst) -> {
            if (!name.equals("migration")) {
                assertThat(secretNamen(dienst)).as(name).doesNotContain("archiv_db_owner");
            }
        });
    }

    @Test
    void speicherbudgetDerStufeB() throws IOException {
        long budgetMib = 3040;
        BigDecimal budgetCpus = new BigDecimal("1.7");
        Map<String, Map<String, Object>> alleDienste = dienste();
        long gemeinsameBytes = 0;
        BigDecimal gemeinsameCpus = BigDecimal.ZERO;
        for (Map.Entry<String, Map<String, Object>> eintrag : alleDienste.entrySet()) {
            if (List.of("api", "migration").contains(eintrag.getKey())) {
                continue;
            }
            gemeinsameBytes += bytes(String.valueOf(eintrag.getValue().get("mem_limit")));
            gemeinsameCpus = gemeinsameCpus.add(new BigDecimal(String.valueOf(eintrag.getValue().get("cpus"))));
        }
        Map<String, Object> api = alleDienste.get("api");
        Map<String, Object> migration = alleDienste.get("migration");
        long deklarierteBytes = alleDienste.values().stream()
                .mapToLong(dienst -> bytes(String.valueOf(dienst.get("mem_limit")))).sum();
        long spitzenBytes = gemeinsameBytes + Math.max(bytes(String.valueOf(api.get("mem_limit"))),
                bytes(String.valueOf(migration.get("mem_limit"))));
        BigDecimal spitzenCpus = gemeinsameCpus.add(new BigDecimal(String.valueOf(api.get("cpus")))
                .max(new BigDecimal(String.valueOf(migration.get("cpus")))));
        assertThat(deklarierteBytes).isEqualTo(4064L * 1024 * 1024);
        assertThat(spitzenBytes).isEqualTo(3040L * 1024 * 1024);
        assertThat(spitzenBytes).isLessThanOrEqualTo(budgetMib * 1024 * 1024);
        assertThat(spitzenCpus).isLessThanOrEqualTo(budgetCpus);
    }

    @Test
    void probeHaeltBudgetInPhasenDesGeordnetenStartsEin() throws IOException {
        Map<String, Map<String, Object>> probe = dienste(REPO.resolve("deploy/probe/compose.yml"));
        assertThat(probe.keySet()).containsExactlyInAnyOrder(
                "db", "restore-db", "realm-import", "kc", "api", "restore-auth", "restore-vorbereitung", "restore");
        assertThat(bytes(String.valueOf(probe.get("api").get("mem_limit"))))
                .isEqualTo(384L * 1024 * 1024);
        assertThat(bytes(String.valueOf(probe.get("restore-vorbereitung").get("mem_limit"))))
                .isEqualTo(256L * 1024 * 1024);

        for (String dienst : List.of("restore-db", "realm-import", "restore-auth", "restore-vorbereitung",
                "restore")) {
            assertThat(probe.get(dienst).get("restart")).as(dienst).isEqualTo("no");
        }
        for (List<String> abhaengigkeit : List.of(
                List.of("realm-import", "restore-db"),
                List.of("kc", "realm-import"),
                List.of("api", "restore-db"),
                List.of("restore-vorbereitung", "restore-auth"),
                List.of("restore", "restore-vorbereitung"))) {
            Map<String, Object> dependsOn = karte(probe.get(abhaengigkeit.get(0)).get("depends_on"));
            assertThat(karte(dependsOn.get(abhaengigkeit.get(1))))
                    .as("%s nach %s", abhaengigkeit.get(0), abhaengigkeit.get(1))
                    .containsEntry("condition", "service_completed_successfully");
        }
        for (List<String> abhaengigkeit : List.of(
                List.of("api", "kc"), List.of("restore-auth", "api"))) {
            Map<String, Object> dependsOn = karte(probe.get(abhaengigkeit.get(0)).get("depends_on"));
            assertThat(karte(dependsOn.get(abhaengigkeit.get(1))))
                    .as("%s nach %s", abhaengigkeit.get(0), abhaengigkeit.get(1))
                    .containsEntry("condition", "service_healthy");
        }

        // Langsamer verfehlt Keycloak die Wartezeit der API (Lauf vom 15.12.2026)
        assertThat(new BigDecimal(String.valueOf(probe.get("kc").get("cpus"))))
                .isGreaterThanOrEqualTo(new BigDecimal("0.2"));
        assertThat(new BigDecimal(String.valueOf(probe.get("api").get("cpus"))))
                .isGreaterThanOrEqualTo(new BigDecimal("0.1"));

        long speicherBudget = 2048L * 1024 * 1024;
        // Entscheid Fabian 05.12.2026 (#945, Req 16.30), unabhängig vom Anteil der angehaltenen API
        BigDecimal cpuBudget = new BigDecimal("0.6");
        for (List<String> phase : List.of(
                List.of("db", "restore-db"),
                List.of("db", "realm-import"),
                List.of("db", "kc", "api", "restore-auth"),
                List.of("db", "kc", "api", "restore-vorbereitung"),
                List.of("db", "kc", "api", "restore"))) {
            long speicher = 0;
            BigDecimal cpus = BigDecimal.ZERO;
            for (String name : phase) {
                Map<String, Object> dienst = probe.get(name);
                speicher += bytes(String.valueOf(dienst.get("mem_limit")));
                cpus = cpus.add(new BigDecimal(String.valueOf(dienst.get("cpus"))));
            }
            assertThat(speicher).as("Speicher %s", phase).isLessThanOrEqualTo(speicherBudget);
            assertThat(cpus).as("CPU %s", phase).isLessThanOrEqualTo(cpuBudget);
        }
    }

    /** Die Compose-Policy der VPS lehnt {@code priority} überall ab (Deploy vom 18.11.2026, PR #299). */
    @Test
    void keineTraefikPrioritaet() throws IOException {
        List<String> prioritaet = new ArrayList<>();
        labels().forEach((dienst, labels) -> labels.keySet().stream()
                .filter(k -> k.startsWith("traefik.") && k.endsWith(".priority"))
                .forEach(k -> prioritaet.add(dienst + ": " + k)));
        assertThat(prioritaet).isEmpty();
    }

    /** HSTS an jedem Router (ZAP-Baseline gegen die VPS, Regel 10035, 26.11.2026) und jede Middleware am Dienst des
     *  Routers definiert: Traefik führt Router nur für gesunde Container. Hing {@code archiv-auth} an einer Middleware
     *  des Dienstes {@code api}, warteten beide Dienste aufeinander (Deploy 26.11.2026: 404 auf archiv und archiv-auth). */
    @Test
    void jederRouterSetztHstsMitEigenerMiddlewareDesDienstes() throws IOException {
        List<String> befunde = new ArrayList<>();
        labels().forEach((dienst, labels) -> labels.forEach((schluessel, wert) -> {
            Matcher router = Pattern.compile("traefik\\.http\\.routers\\.([^.]+)\\.middlewares").matcher(schluessel);
            if (!router.matches()) {
                return;
            }
            List<String> mittel = List.of(wert.replace(" ", "").split(","));
            int sts = mittel.indexOf(dienst.equals("kc") ? "archiv-auth-sts" : "archiv-sts");
            int erwartet = mittel.getFirst().equals("geo-ch@file") ? 1 : 0;
            // geo-ch ist die äussere Sperre; HSTS muss danach vor der Drosselung laufen.
            if (sts != erwartet) {
                befunde.add(dienst + ": " + router.group(1) + " hat die Middleware-Reihenfolge geändert");
            }
            for (String m : mittel) {
                if (m.equals("geo-ch@file")) {
                    continue;
                }
                String praefix = "traefik.http.middlewares." + m + ".";
                if (labels.keySet().stream().noneMatch(k -> k.startsWith(praefix))) {
                    befunde.add(dienst + ": " + router.group(1) + " nutzt " + m + " ohne Definition am eigenen Dienst");
                }
            }
        }));
        assertThat(befunde).isEmpty();
        Map<String, String> alle = new java.util.TreeMap<>();
        labels().values().forEach(alle::putAll);
        for (String name : List.of("archiv-sts", "archiv-auth-sts")) {
            String basis = "traefik.http.middlewares." + name + ".headers.";
            assertThat(alle).containsEntry(basis + "stsincludesubdomains", "false");
            assertThat(alle).containsEntry(basis + "stspreload", "false");
            assertThat(alle).containsEntry(basis + "stsseconds", "31536000");
        }
    }

    /** Öffentlich nur archiv.… und archiv-auth.… (tech.md «Erreichbarkeit», ADR-010 P15); ein weiterer Host (z. B.
     *  VHF/GSK) braucht einen Entscheid von Fabian (Review PR #299, M1). Standardwerte von {@code ${…:-…}} gelten. */
    @Test
    void nurDieZweiOeffentlichenHosts() throws IOException {
        TreeSet<String> hosts = new TreeSet<>();
        routerRegeln().values().forEach(regel -> {
            Matcher host = HOST.matcher(regel);
            while (host.find()) {
                hosts.add(host.group(1).toLowerCase(Locale.ROOT));
            }
        });
        assertThat(hosts).containsExactly("archiv-auth.apps.urinet.ch", "archiv.apps.urinet.ch");
    }

    @Test
    void oeffentlicheRoutenEntsprechenDemSollstand() throws IOException {
        Map<String, Object> soll = yaml(REPO.resolve("deploy/infomaniak/oeffentliche-routen.json"));
        Map<String, Map<String, String>> labels = labels();
        assertThat(pfadregeln(labels)).isEqualTo(soll);
        labels.get("api").put("traefik.http.routers.gegenprobe.rule",
                "Host(`beispiel`) && PathPrefix(`/gegenprobe/`)");
        assertThat(pfadregeln(labels)).isNotEqualTo(soll);
        labels.get("api").remove("traefik.http.routers.gegenprobe.rule");
        labels.get("kc").replaceAll((key, value) -> key.endsWith(".rule")
                ? value.replace("/resources/", "/weitere/") : value);
        assertThat(pfadregeln(labels)).isNotEqualTo(soll);
    }

    private static Map<String, List<String>> pfadregeln(Map<String, Map<String, String>> dienste) {
        Map<String, List<String>> ergebnis = new TreeMap<>();
        dienste.forEach((dienst, labels) -> labels.forEach((key, regel) -> {
            if (ROUTER_REGEL.matcher(key).matches() && oeffentlich(labels, key)) {
                Matcher host = ROUTEN_HOST.matcher(regel);
                assertThat(host.find()).as("%s: unterstützte Routenregel", dienst).isTrue();
                String pfad = regel.substring(host.end()).replaceAll("\\s+", "");
                new Regel(pfad, "", "/").auswerten();
                ergebnis.computeIfAbsent(dienst, k -> new ArrayList<>()).add(pfad);
            }
        }));
        ergebnis.values().forEach(java.util.Collections::sort);
        return ergebnis;
    }

    /** Ohne {@code priority} entschiede bei Überschneidung die Regellänge: Jede Anfrage trifft genau den erwarteten
     *  Router oder keinen (Spec 03, design.md 11.6; Review PR #299, S2). «-» heisst kein Router (404 von Traefik). */
    @ParameterizedTest(name = "{0}{1} → {2}")
    @CsvSource({
            "archiv.apps.urinet.ch, /public/v1/suche, archiv-public-suche",
            "archiv.apps.urinet.ch, /public/v1/suche/, archiv-public-suche",
            "archiv.apps.urinet.ch, /public/v1/dokumente, archiv-public",
            "archiv.apps.urinet.ch, /public/v1/erfassung, archiv-public",
            "archiv.apps.urinet.ch, /public/v1/suchen, archiv-public",
            "archiv.apps.urinet.ch, /public, archiv",
            "archiv.apps.urinet.ch, /, archiv",
            "archiv.apps.urinet.ch, /eingangskorb, archiv",
            "archiv.apps.urinet.ch, /api/v1/dokumente, archiv-api",
            "archiv.apps.urinet.ch, /q/health/live, archiv-health",
            "archiv.apps.urinet.ch, /q/health, -",
            "archiv.apps.urinet.ch, /q/health/, -",
            "archiv.apps.urinet.ch, /q/health/ready, -",
            "archiv.apps.urinet.ch, /q/health/started, -",
            "archiv.apps.urinet.ch, /q/health/well, -",
            "archiv.apps.urinet.ch, /q/health/group/detail, -",
            "archiv.apps.urinet.ch, /q/metrics, -",
            "archiv.apps.urinet.ch, /q/openapi, -",
            "archiv.apps.urinet.ch, /q/swagger-ui, -",
            "archiv.apps.urinet.ch, /q/swagger-ui/, -",
            "ARCHIV.apps.urinet.ch, /api/v1/x, archiv-api",
            "archiv-auth.apps.urinet.ch, /realms/urinet-archiv/protocol/openid-connect/auth, archiv-auth",
            "archiv-auth.apps.urinet.ch, /resources/x/login.css, archiv-auth",
            "archiv-auth.apps.urinet.ch, /realms/master/, -",
            "archiv-auth.apps.urinet.ch, /admin/, -",
            "archiv-vhf-gsk.apps.urinet.ch, /, -",
            "archiv-vhf-gsk.apps.urinet.ch, /api/v1/branding, -"
    })
    void jedeAnfrageTrifftHoechstensEinenRouter(String host, String pfad, String erwartet) throws IOException {
        List<String> treffer = new ArrayList<>();
        routerRegeln().forEach((router, regel) -> {
            if (new Regel(regel, host, pfad).auswerten()) {
                treffer.add(router);
            }
        });
        assertThat(treffer).isEqualTo("-".equals(erwartet) ? List.of() : List.of(erwartet));
    }

    @Test
    void regelAuswerterKenntUndUndOderNicht() {
        String regel = "Host(`a.b`) && (Path(`/x`) || PathPrefix(`/y/`)) && !Path(`/y/z`)";
        assertThat(new Regel(regel, "a.b", "/x").auswerten()).isTrue();
        assertThat(new Regel(regel, "a.b", "/y/q").auswerten()).isTrue();
        assertThat(new Regel(regel, "a.b", "/y/z").auswerten()).isFalse();
        assertThat(new Regel(regel, "c.b", "/x").auswerten()).isFalse();
        assertThat(new Regel("Host(`a`) || Host(`b`) && Path(`/p`)", "a", "/q").auswerten()).isTrue();
        assertThatThrownBy(() -> new Regel("Method(`GET`)", "a", "/").auswerten())
                .isInstanceOf(IllegalArgumentException.class);
    }

    /** Schritte, die Dateien schreiben, setzen zuerst {@code umask 077} (kein Fenster mit 0644): nicht nur die mit
     *  Secrets aus {@code env:}, auch Status, Logs und Merkdateien vom Server (Review PR #42, Kann). */
    @Test
    void geheimnisseNurMitUmask077InDateien() throws IOException {
        List<String> fehler = new ArrayList<>();
        for (Object job : karte(yaml(WORKFLOW).get("jobs")).values()) {
            for (Object eintrag : (List<?>) karte(job).get("steps")) {
                Map<String, Object> schritt = karte(eintrag);
                String run = Objects.toString(schritt.get("run"), "");
                if (schreibt(run) && !ersteZeile(run).equals("umask 077")) {
                    fehler.add(String.valueOf(schritt.get("name")));
                }
            }
        }
        assertThat(fehler).as("Schritte ohne umask 077 am Anfang").isEmpty();
    }

    @Test
    void erkenntSchreibendeBefehle() {
        assertThat(List.of("ssh host status > status.txt", "x 2>fehler.log", "a | tee deploy.log", "cp a b",
                "mkdir -p bundle", "install -d -m 700 ~/.ssh", "docker save t -o x.tar", "curl -s -o seite.html u",
                "echo x >> \"$RUNNER_TEMP/merk\""))
                .allSatisfy(run -> assertThat(schreibt(run)).as(run).isTrue());
        assertThat(List.of("x 2>/dev/null", "x > /dev/null 2>&1", "echo a >> \"$GITHUB_OUTPUT\"",
                "echo a >> $GITHUB_STEP_SUMMARY", "curl -s -o /dev/null u", "grep -c x <<< \"$a\"",
                "rm -f status.txt", "[ \"$a\" -ne 0 ]"))
                .allSatisfy(run -> assertThat(schreibt(run)).as(run).isFalse());
    }

    private static boolean schreibt(String run) {
        return run.lines().map(String::strip).filter(z -> !z.startsWith("#")).anyMatch(z -> SCHREIBT.matcher(z).find());
    }

    private static String ersteZeile(String run) {
        return run.lines().map(String::strip).filter(z -> !z.isEmpty() && !z.startsWith("#"))
                .findFirst().orElse("");
    }

    private static Map<String, Map<String, String>> labels() throws IOException {
        Map<String, Map<String, String>> labels = new TreeMap<>();
        dienste().forEach((name, dienst) -> {
            Map<String, String> eigene = new TreeMap<>();
            if (dienst.get("labels") instanceof Map<?, ?> karte) {
                karte.forEach((k, v) -> eigene.put(String.valueOf(k), String.valueOf(v)));
            }
            labels.put(name, eigene);
        });
        return labels;
    }

    private static Map<String, Object> mount(Map<String, Object> dienst, String ziel) {
        List<?> volumes = (List<?>) dienst.get("volumes");
        return volumes.stream().map(DeployHaertungTest::karte)
                .filter(eintrag -> ziel.equals(eintrag.get("target")))
                .findFirst().orElseThrow(() -> new AssertionError("Volume-Mount fehlt: " + ziel));
    }

    private static List<String> secretNamen(Map<String, Object> dienst) {
        Object geheimnisse = dienst.get("secrets");
        if (!(geheimnisse instanceof List<?> liste)) {
            return List.of();
        }
        return liste.stream()
                .map(eintrag -> eintrag instanceof Map<?, ?> map
                        ? String.valueOf(map.get("source")) : String.valueOf(eintrag))
                .toList();
    }

    /** Router auf dem EntryPoint tailnet (nur hinter tailscale serve, Spec 15 Aufgabe 51.1, ZugangswegComposeTest)
     *  zählen nicht zu den öffentlichen Routen: Er hat keine Host-Regel und ist von aussen nicht erreichbar. */
    private static boolean oeffentlich(Map<String, String> labels, String regelSchluessel) {
        String entrypoints = labels.get(regelSchluessel.substring(0, regelSchluessel.length() - ".rule".length())
                + ".entrypoints");
        return !"tailnet".equals(entrypoints);
    }

    private static Map<String, String> routerRegeln() throws IOException {
        Map<String, String> regeln = new TreeMap<>();
        labels().values().forEach(l -> l.forEach((k, v) -> {
            Matcher router = ROUTER_REGEL.matcher(k);
            if (router.matches() && oeffentlich(l, k)) {
                regeln.put(router.group(1), VARIABLE.matcher(v).replaceAll(m -> Matcher.quoteReplacement(m.group(1))));
            }
        }));
        assertThat(regeln).isNotEmpty();
        return regeln;
    }

    /** Auswerter für den Teil der Traefik-Regelsprache, den compose.yml nutzt: {@code Host}, {@code Path},
     *  {@code PathPrefix}, {@code !}, {@code &&}, {@code ||} und Klammern ({@code &&} bindet stärker). Andere Matcher
     *  brechen ab, damit der Test sie nicht still falsch auswertet. */
    private static final class Regel {
        private final String text;
        private final String host;
        private final String pfad;
        private int pos;

        Regel(String text, String host, String pfad) {
            this.text = text;
            this.host = host;
            this.pfad = pfad;
        }

        boolean auswerten() {
            boolean wert = oder();
            leer();
            if (pos != text.length()) {
                throw new IllegalArgumentException("Regel nicht ausgewertet ab " + pos + ": " + text);
            }
            return wert;
        }

        private boolean oder() {
            boolean wert = und();
            while (nimm("||")) {
                wert |= und();
            }
            return wert;
        }

        private boolean und() {
            boolean wert = faktor();
            while (nimm("&&")) {
                wert &= faktor();
            }
            return wert;
        }

        private boolean faktor() {
            if (nimm("!")) {
                return !faktor();
            }
            if (nimm("(")) {
                boolean wert = oder();
                verlange(")");
                return wert;
            }
            leer();
            int start = pos;
            while (pos < text.length() && Character.isLetter(text.charAt(pos))) {
                pos++;
            }
            String matcher = text.substring(start, pos);
            verlange("(`");
            int ende = text.indexOf('`', pos);
            String wert = text.substring(pos, ende);
            pos = ende + 1;
            verlange(")");
            return switch (matcher) {
                case "Host" -> host.equalsIgnoreCase(wert);
                case "Path" -> pfad.equals(wert);
                case "PathPrefix" -> pfad.startsWith(wert);
                default -> throw new IllegalArgumentException("Matcher nicht unterstützt: " + matcher);
            };
        }

        private boolean nimm(String zeichen) {
            leer();
            if (text.startsWith(zeichen, pos)) {
                pos += zeichen.length();
                return true;
            }
            return false;
        }

        private void verlange(String zeichen) {
            if (!nimm(zeichen)) {
                throw new IllegalArgumentException("«" + zeichen + "» erwartet an " + pos + ": " + text);
            }
        }

        private void leer() {
            while (pos < text.length() && text.charAt(pos) == ' ') {
                pos++;
            }
        }
    }

    private static long bytes(String wert) {
        var treffer = MEM.matcher(wert.toLowerCase(Locale.ROOT));
        assertThat(treffer.matches()).as("mem_limit %s", wert).isTrue();
        long zahl = Long.parseLong(treffer.group(1));
        return switch (treffer.group(2)) {
            case "k" -> zahl * 1024;
            case "m" -> zahl * 1024 * 1024;
            case "g" -> zahl * 1024 * 1024 * 1024;
            default -> zahl;
        };
    }

    private static Map<String, Map<String, Object>> dienste() throws IOException {
        return dienste(COMPOSE);
    }

    private static Map<String, Map<String, Object>> dienste(Path compose) throws IOException {
        Map<String, Object> roh = karte(yaml(compose).get("services"));
        assertThat(roh).isNotEmpty();
        Map<String, Map<String, Object>> dienste = new TreeMap<>();
        roh.forEach((name, dienst) -> dienste.put(name, karte(dienst)));
        return dienste;
    }

    private static boolean hatWorkerRolle(Map<String, Object> dienst) {
        Object environment = dienst.get("environment");
        Object rolle = environment instanceof Map<?, ?> werte ? werte.get("ARCHIV_ROLLE") : null;
        return rolle != null && Arrays.stream(String.valueOf(rolle).split(","))
                .map(String::strip).anyMatch("worker"::equals);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> karte(Object wert) {
        assertThat(wert).isInstanceOf(Map.class);
        return (Map<String, Object>) wert;
    }

    private static Map<String, Object> yaml(Path datei) throws IOException {
        // «on:» bleibt mit SafeConstructor ein Boolean-Schlüssel; gelesen werden nur env und jobs
        return karte(new Yaml(new SafeConstructor(new LoaderOptions()))
                .load(Files.readString(datei, StandardCharsets.UTF_8)));
    }
}
