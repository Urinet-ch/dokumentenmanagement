package ch.urinet.archiv.gemeinsam;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class WorkflowDeploySicherheitTest {

    private enum Regel { RECHTE, SECRETS, PULL_REQUEST_TARGET }

    private record Ausnahme(String datei, Regel regel) {}

    private static final Map<Ausnahme, String> AUSNAHMEN = Map.of();
    private static final Set<String> BESTEHENDE_PR_WORKFLOWS = Set.of("ci.yml", "ceph.yml", "sicherheit.yml");
    private static final Pattern SECRET_KONTEXT = Pattern.compile("(?i)\\bsecrets\\b");

    @Test
    @Tag("spec-01")
    @Tag("req-16.10")
    @Tag("req-5.2")
    @Tag("mf-38")
    @Tag("mf-40")
    void deployWorkflowLaeuftNurVonHandAufMainUndHatNurLeserechte() throws Exception {
        var datei = GemeinsamSchritte.REPO.resolve(".github/workflows/infomaniak-deploy.yml");
        Map<?, ?> workflow = new Yaml(new SafeConstructor(new LoaderOptions())).load(Files.readString(datei));

        assertThat(workflow.get(Boolean.TRUE)).isInstanceOf(Map.class);
        Map<?, ?> ausloeser = (Map<?, ?>) workflow.get(Boolean.TRUE);
        assertThat(ausloeser.keySet().stream().map(Object::toString).toList())
                .containsExactly("workflow_dispatch");
        Map<?, ?> bauen = (Map<?, ?>) ((Map<?, ?>) workflow.get("jobs")).get("bauen");
        assertThat(bauen.get("if"))
                .isEqualTo("vars.DEPLOY_AKTIV == 'true' && github.ref == 'refs/heads/main'");

        assertThat(workflow.get("permissions")).isInstanceOf(Map.class);
        Map<?, ?> rechte = (Map<?, ?>) workflow.get("permissions");
        assertThat(rechte.keySet().stream().map(Object::toString).toList())
                .containsExactlyInAnyOrder("contents", "actions", "pull-requests");
        assertThat(rechte.values().stream().map(Object::toString).toList()).containsOnly("read");
    }

    @Test
    @Tag("spec-13")
    @Tag("req-5.2")
    @Tag("mf-41")
    void prePushHookSperrtMainUndErlaubtFeatureBranch(@TempDir Path temp) throws Exception {
        var hook = GemeinsamSchritte.REPO.resolve(".githooks/pre-push");
        Path ausgabe = temp.resolve("hook.log");
        assertThat(hookAusfuehren(hook, ausgabe, "main")).isEqualTo(1);
        assertThat(Files.readString(ausgabe)).contains("direkter Push auf main ist gesperrt");
        assertThat(hookAusfuehren(hook, ausgabe, "feature/test")).isZero();
    }

    private static int hookAusfuehren(Path hook, Path ausgabe, String ziel) throws Exception {
        Process prozess = new ProcessBuilder("bash", hook.toString())
                .redirectErrorStream(true).redirectOutput(ausgabe.toFile()).start();
        try {
            prozess.getOutputStream().write(("refs/heads/feature/test abc refs/heads/" + ziel + " def\n")
                    .getBytes(StandardCharsets.UTF_8));
            prozess.getOutputStream().close();
            assertThat(prozess.waitFor(10, TimeUnit.SECONDS)).as("pre-push-Zeitgrenze").isTrue();
            return prozess.exitValue();
        } finally {
            if (prozess.isAlive()) {
                prozess.destroyForcibly();
            }
        }
    }

    /** Spec 13, 42.6 (W2): Gebaut wird ohne Umgebung und ohne Geheimnisse, ausgeliefert wird ohne Build und ohne Caches. */
    @Test
    @Tag("spec-13")
    @Tag("req-5.2")
    @Tag("mf-39")
    @Tag("mf-40")
    void bauenUndAusliefernSindGetrennt() throws Exception {
        String inhalt = Files.readString(GemeinsamSchritte.REPO.resolve(".github/workflows/infomaniak-deploy.yml"));
        Map<?, ?> workflow = new Yaml(new SafeConstructor(new LoaderOptions())).load(inhalt);
        Map<?, ?> jobs = (Map<?, ?>) workflow.get("jobs");
        assertThat(jobs.keySet().stream().map(Object::toString).toList()).containsExactly("bauen", "deploy");
        Map<?, ?> bauen = (Map<?, ?>) jobs.get("bauen");
        Map<?, ?> deploy = (Map<?, ?>) jobs.get("deploy");

        assertThat(bauen.containsKey("environment")).isFalse();
        assertThat(bauen.get("permissions")).isEqualTo(Map.of("contents", "read"));
        assertThat(bauen.toString()).doesNotContain("secrets.", "github.token", "actions/cache")
                .doesNotContainPattern("(?<!-)\\bcache=");
        assertThat(bauen.toString()).contains("package-manager-cache=false", "retention-days=1");

        assertThat(deploy.get("environment")).isEqualTo("produktion");
        assertThat(deploy.get("needs")).isEqualTo("bauen");
        assertThat(aktionen(deploy)).containsExactly("actions/checkout", "actions/download-artifact");
        assertThat(deploy.toString()).doesNotContainPattern("\\b(npm|npx|node|mvn|java)\\s")
                .doesNotContain("docker build", "docker load", "docker run");
        assertThat(deploy.toString()).contains("SUMME=${{ needs.bauen.outputs.summe }}", "sha256sum --check --strict");
    }

    @Test
    @Tag("spec-13")
    @Tag("req-5.2")
    @Tag("mf-39")
    void externeWorkflowActionsSindAufCommitShaFixiert() throws Exception {
        pruefeActionReferenzen(GemeinsamSchritte.REPO.resolve(".github/workflows"));
    }

    @Test
    @Tag("spec-13")
    @Tag("req-5.2")
    @Tag("mf-39")
    void actionReferenzenErfordernVollstaendigeCommitSha(@TempDir Path verzeichnis) throws Exception {
        Path datei = verzeichnis.resolve("neu.yml");
        String sha = "a".repeat(40);
        Files.writeString(datei, "on: push\njobs:\n  test:\n    steps:\n"
                + "      - uses: beispiel/action@" + sha + "\n"
                + "      - uses: ./lokale-action\n  wiederverwendet:\n"
                + "    uses: beispiel/repo/.github/workflows/test.yml@" + sha + "\n");
        assertThatCode(() -> pruefeActionReferenzen(verzeichnis)).doesNotThrowAnyException();
        for (String referenz : List.of("beispiel/action@v1", "beispiel/action@" + "a".repeat(39),
                "beispiel/action@" + "g".repeat(40), "beispiel/action")) {
            Files.writeString(datei, "on: push\njobs:\n  test:\n    steps:\n      - uses: " + referenz + "\n");
            assertThatThrownBy(() -> pruefeActionReferenzen(verzeichnis)).isInstanceOf(AssertionError.class);
            Files.writeString(datei, "on: push\njobs:\n  test:\n    uses: " + referenz + "\n");
            assertThatThrownBy(() -> pruefeActionReferenzen(verzeichnis)).isInstanceOf(AssertionError.class);
        }
    }

    @Test
    @Tag("spec-13")
    @Tag("req-5.2")
    @Tag("mf-39")
    void lokaleCompositeActionsVerlangenGepinnteAbhaengigkeiten(@TempDir Path verzeichnis) throws Exception {
        Path actionOrdner = Files.createDirectories(verzeichnis.resolve("actions/probe"));
        Path action = actionOrdner.resolve("action.yml");
        String sha = "a".repeat(40);
        Files.writeString(action, """
                name: probe
                runs:
                  using: composite
                  steps:
                    - uses: beispiel/action@%s
                    - uses: ./lokale-action
                """.formatted(sha));

        assertThatCode(() -> pruefeLokaleActionReferenzen(verzeichnis)).doesNotThrowAnyException();
        assertThatCode(() -> pruefeLokaleActionReferenzen(GemeinsamSchritte.REPO.resolve(".github")))
                .doesNotThrowAnyException();

        Files.writeString(action, """
                name: probe
                runs:
                  using: composite
                  steps:
                    - uses: beispiel/action@v1
                """);
        assertThatThrownBy(() -> pruefeLokaleActionReferenzen(verzeichnis))
                .isInstanceOf(AssertionError.class);
    }

    /** Spec 13, 42.6 (W1): Die Betriebswerte kommen nie aus GitHub-Variablen. Variablen sind nur Schalter und
     *  Zuordnungen ohne Adressen, darunter die Zugangsvarianten aus Spec 16 (10.1, 7.2); deren Quellbereiche bleiben
     *  ein Geheimnis. */
    @Test
    @Tag("spec-13")
    void betriebswerteSindKeineVariablen() throws Exception {
        String inhalt = Files.readString(GemeinsamSchritte.REPO.resolve(".github/workflows/infomaniak-deploy.yml"));
        assertThat(java.util.regex.Pattern.compile("vars\\.([A-Z0-9_]+)").matcher(inhalt).results()
                .map(treffer -> treffer.group(1)).distinct().toList())
                .containsExactlyInAnyOrder("DEPLOY_AKTIV", "ARCHIV_SCAN_MANDANTEN", "ARCHIV_UEBERWACHUNG_SICHERUNG_AKTIV",
                        "ARCHIV_MANDANT_GESCHAEFTSJAHR_FOLGT_BELEGDATUM", "ARCHIV_LANDSPERRE",
                        "ARCHIV_ANMELDUNG_NUR_TAILNET", "ARCHIV_NUR_TAILNET_NOTAUS");
    }

    @Test
    @Tag("spec-13")
    @Tag("req-5.2")
    @Tag("mf-40")
    void prWorkflowsHabenNurLeserechte() throws Exception {
        Path verzeichnis = GemeinsamSchritte.REPO.resolve(".github/workflows");
        pruefeBestand(verzeichnis);
        pruefeRechte(verzeichnis);
    }

    @Test
    @Tag("spec-13")
    @Tag("req-5.2")
    @Tag("mf-40")
    void prWorkflowsVerwendenKeineSecrets() throws Exception {
        Path verzeichnis = GemeinsamSchritte.REPO.resolve(".github/workflows");
        pruefeBestand(verzeichnis);
        pruefeSecrets(verzeichnis);
    }

    @Test
    @Tag("spec-13")
    @Tag("req-5.2")
    @Tag("mf-40")
    void neuePrWorkflowsWerdenMitAllenAusloeserformenGeprueft(@TempDir Path verzeichnis) throws Exception {
        Path datei = verzeichnis.resolve("neu.yml");
        for (String ausloeser : List.of("pull_request", "[push, pull_request]", "{pull_request: {}}")) {
            Files.writeString(datei, "on: " + ausloeser + "\npermissions: {contents: read}\njobs: {test: {}}\n");
            assertThatCode(() -> pruefeRechte(verzeichnis)).doesNotThrowAnyException();
            Files.writeString(datei, "on: " + ausloeser + "\npermissions: {contents: write}\njobs: {test: {}}\n");
            assertThatThrownBy(() -> pruefeRechte(verzeichnis)).isInstanceOf(AssertionError.class);
        }
        Files.writeString(datei, "on: pull_request\npermissions: {contents: read}\n"
                + "jobs: {test: {permissions: {issues: write}}}\n");
        assertThatThrownBy(() -> pruefeRechte(verzeichnis)).isInstanceOf(AssertionError.class);
        Files.writeString(datei, "on: pull_request\npermissions: {contents: read}\n"
                + "jobs: {test: {permissions: {issues: read}}}\n");
        assertThatCode(() -> pruefeRechte(verzeichnis)).doesNotThrowAnyException();
        Files.writeString(datei, "on: pull_request\njobs: {test: {}}\n");
        assertThatThrownBy(() -> pruefeRechte(verzeichnis)).isInstanceOf(AssertionError.class);
        Files.writeString(datei, "on: pull_request_target\npermissions: {contents: read}\njobs: {test: {}}\n");
        assertThatThrownBy(() -> pruefeRechte(verzeichnis)).isInstanceOf(AssertionError.class);
    }

    @Test
    @Tag("spec-13")
    @Tag("req-5.2")
    @Tag("mf-40")
    void neuePrWorkflowsWerdenAufSecretsGeprueft(@TempDir Path verzeichnis) throws Exception {
        Path datei = verzeichnis.resolve("neu.yaml");
        for (String inhalt : List.of(
                "on: pull_request\njobs: {test: {secrets: inherit}}\n",
                "on: pull_request\njobs: {test: {env: {WERT: '${{ secrets.WERT }}'}}}\n",
                "on: pull_request\njobs: {test: {env: {WERT: '${{ secrets[\"WERT\"] }}'}}}\n",
                "on: pull_request\njobs: {test: {env: {WERT: '${{ toJSON(secrets) }}'}}}\n")) {
            Files.writeString(datei, inhalt);
            assertThatThrownBy(() -> pruefeSecrets(verzeichnis)).isInstanceOf(AssertionError.class);
        }
    }

    private static void pruefeRechte(Path verzeichnis) throws Exception {
        pruefeAusnahmen();
        for (Path datei : workflowDateien(verzeichnis)) {
            Map<?, ?> workflow = workflow(datei);
            Set<String> ausloeser = ausloeser(workflow);
            String name = verzeichnis.relativize(datei).toString();
            if (!ausnahme(name, Regel.PULL_REQUEST_TARGET)) {
                assertThat(ausloeser).as(name).doesNotContain("pull_request_target");
            }
            if (!ausloeser.contains("pull_request") || ausnahme(name, Regel.RECHTE)) {
                continue;
            }
            leserechte(workflow.get("permissions"), name);
            assertThat(workflow.get("jobs")).as(name).isInstanceOf(Map.class);
            Map<?, ?> jobs = (Map<?, ?>) workflow.get("jobs");
            for (var eintrag : jobs.entrySet()) {
                assertThat(eintrag.getValue()).as(name + ": " + eintrag.getKey()).isInstanceOf(Map.class);
                Map<?, ?> job = (Map<?, ?>) eintrag.getValue();
                if (job.containsKey("permissions")) {
                    leserechte(job.get("permissions"), name + ": " + eintrag.getKey());
                }
                if (BESTEHENDE_PR_WORKFLOWS.contains(name)) {
                    assertThat(job.containsKey("permissions")).as(name + ": " + eintrag.getKey()).isFalse();
                }
            }
            if (BESTEHENDE_PR_WORKFLOWS.contains(name)) {
                assertThat(workflow.get("permissions")).as(name).isEqualTo(Map.of("contents", "read"));
            }
        }
    }

    private static void pruefeSecrets(Path verzeichnis) throws Exception {
        pruefeAusnahmen();
        for (Path datei : workflowDateien(verzeichnis)) {
            Map<?, ?> workflow = workflow(datei);
            String name = verzeichnis.relativize(datei).toString();
            if (ausloeser(workflow).contains("pull_request") && !ausnahme(name, Regel.SECRETS)) {
                assertThat(SECRET_KONTEXT.matcher(Files.readString(datei)).find()).as(name).isFalse();
            }
        }
    }

    private static void pruefeActionReferenzen(Path verzeichnis) throws Exception {
        for (Path datei : workflowDateien(verzeichnis)) {
            Map<?, ?> workflow = workflow(datei);
            assertThat(workflow.get("jobs")).as(datei.toString()).isInstanceOf(Map.class);
            Map<?, ?> jobs = (Map<?, ?>) workflow.get("jobs");
            for (var eintrag : jobs.entrySet()) {
                assertThat(eintrag.getValue()).as(datei + ": " + eintrag.getKey()).isInstanceOf(Map.class);
                Map<?, ?> job = (Map<?, ?>) eintrag.getValue();
                if (job.containsKey("uses")) {
                    pruefeActionReferenz(job.get("uses"), datei);
                }
                if (job.containsKey("steps")) {
                    assertThat(job.get("steps")).as(datei.toString()).isInstanceOf(List.class);
                    for (Object schritt : (List<?>) job.get("steps")) {
                        assertThat(schritt).as(datei.toString()).isInstanceOf(Map.class);
                        Map<?, ?> daten = (Map<?, ?>) schritt;
                        if (daten.containsKey("uses")) {
                            pruefeActionReferenz(daten.get("uses"), datei);
                        }
                    }
                }
            }
        }
    }

    private static void pruefeLokaleActionReferenzen(Path verzeichnis) throws Exception {
        if (!Files.isDirectory(verzeichnis)) {
            return;
        }
        try (var dateien = Files.walk(verzeichnis)) {
            for (Path datei : dateien.filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().equals("action.yml")
                            || p.getFileName().toString().equals("action.yaml"))
                    .sorted().toList()) {
                Map<?, ?> metadata = workflow(datei);
                if (!(metadata.get("runs") instanceof Map<?, ?> runs)
                        || !"composite".equals(runs.get("using"))) {
                    continue;
                }
                assertThat(runs.get("steps")).as(datei.toString()).isInstanceOf(List.class);
                for (Object schritt : (List<?>) runs.get("steps")) {
                    assertThat(schritt).as(datei.toString()).isInstanceOf(Map.class);
                    Map<?, ?> daten = (Map<?, ?>) schritt;
                    if (daten.containsKey("uses")) {
                        pruefeActionReferenz(daten.get("uses"), datei);
                    }
                }
            }
        }
    }

    private static void pruefeActionReferenz(Object wert, Path datei) {
        assertThat(wert).as(datei.toString()).isInstanceOf(String.class);
        String referenz = (String) wert;
        if (!referenz.startsWith("./")) {
            assertThat(referenz).as(datei.toString())
                    .matches("[^\\s@]+/[^\\s@]+@[0-9a-f]{40}");
        }
    }

    private static List<Path> workflowDateien(Path verzeichnis) throws Exception {
        try (var dateien = Files.walk(verzeichnis)) {
            List<Path> ergebnis = dateien.filter(Files::isRegularFile).sorted().toList();
            assertThat(ergebnis).as("Workflow-Dateien").isNotEmpty();
            return ergebnis;
        }
    }

    private static void pruefeBestand(Path verzeichnis) throws Exception {
        for (String datei : BESTEHENDE_PR_WORKFLOWS) {
            assertThat(ausloeser(workflow(verzeichnis.resolve(datei)))).as(datei).contains("pull_request");
        }
    }

    private static Map<?, ?> workflow(Path datei) throws Exception {
        LoaderOptions optionen = new LoaderOptions();
        optionen.setAllowDuplicateKeys(false);
        Object inhalt = new Yaml(new SafeConstructor(optionen)).load(Files.readString(datei));
        assertThat(inhalt).as(datei.toString()).isInstanceOf(Map.class);
        return (Map<?, ?>) inhalt;
    }

    private static Set<String> ausloeser(Map<?, ?> workflow) {
        Object wert = workflow.containsKey(Boolean.TRUE) ? workflow.get(Boolean.TRUE) : workflow.get("on");
        if (wert instanceof Map<?, ?> map) {
            return map.keySet().stream().map(Object::toString).collect(java.util.stream.Collectors.toSet());
        }
        if (wert instanceof List<?> liste) {
            return liste.stream().map(Object::toString).collect(java.util.stream.Collectors.toSet());
        }
        assertThat(wert).isInstanceOf(String.class);
        return Set.of((String) wert);
    }

    private static void leserechte(Object wert, String name) {
        if ("read-all".equals(wert)) {
            return;
        }
        assertThat(wert).as(name).isInstanceOf(Map.class);
        Map<?, ?> rechte = (Map<?, ?>) wert;
        assertThat(rechte.values()).as(name).allSatisfy(recht -> assertThat(recht).isIn("read", "none"));
    }

    private static void pruefeAusnahmen() {
        assertThat(AUSNAHMEN.values()).allSatisfy(grund -> assertThat(grund).isNotBlank());
    }

    private static boolean ausnahme(String datei, Regel regel) {
        return AUSNAHMEN.containsKey(new Ausnahme(datei, regel));
    }

    private static java.util.List<String> aktionen(Map<?, ?> job) {
        return ((java.util.List<?>) job.get("steps")).stream().map(schritt -> ((Map<?, ?>) schritt).get("uses"))
                .filter(java.util.Objects::nonNull).map(uses -> uses.toString().replaceFirst("@.*", "")).toList();
    }
}
