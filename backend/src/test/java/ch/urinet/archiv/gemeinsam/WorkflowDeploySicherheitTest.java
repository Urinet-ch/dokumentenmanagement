package ch.urinet.archiv.gemeinsam;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

import java.nio.file.Files;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class WorkflowDeploySicherheitTest {

    @Test
    @Tag("spec-01")
    @Tag("req-16.10")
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

    /** Spec 13, 42.6 (W2): Gebaut wird ohne Umgebung und ohne Geheimnisse, ausgeliefert wird ohne Build und ohne Caches. */
    @Test
    @Tag("spec-13")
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

    /** Spec 13, 42.6 (W1): Die Betriebswerte kommen nie aus GitHub-Variablen. */
    @Test
    @Tag("spec-13")
    void betriebswerteSindKeineVariablen() throws Exception {
        String inhalt = Files.readString(GemeinsamSchritte.REPO.resolve(".github/workflows/infomaniak-deploy.yml"));
        assertThat(java.util.regex.Pattern.compile("vars\\.([A-Z0-9_]+)").matcher(inhalt).results()
                .map(treffer -> treffer.group(1)).distinct().toList())
                .containsExactlyInAnyOrder("DEPLOY_AKTIV", "ARCHIV_SCAN_MANDANTEN", "ARCHIV_UEBERWACHUNG_SICHERUNG_AKTIV",
                        "ARCHIV_MANDANT_GESCHAEFTSJAHR_FOLGT_BELEGDATUM");
    }

    @Test
    @Tag("spec-13")
    void prWorkflowsHabenNurLeserechte() throws Exception {
        for (String datei : java.util.List.of("ci.yml", "ceph.yml", "sicherheit.yml")) {
            String inhalt = Files.readString(GemeinsamSchritte.REPO.resolve(".github/workflows").resolve(datei));
            Map<?, ?> workflow = new Yaml(new SafeConstructor(new LoaderOptions())).load(inhalt);
            Map<?, ?> ausloeser = (Map<?, ?>) workflow.get(Boolean.TRUE);
            assertThat(ausloeser.containsKey("pull_request")).isTrue();
            assertThat(ausloeser.containsKey("pull_request_target")).isFalse();
            assertThat(workflow.get("permissions")).isEqualTo(Map.of("contents", "read"));
            Map<?, ?> jobs = (Map<?, ?>) workflow.get("jobs");
            assertThat(jobs.values()).allSatisfy(job -> assertThat(((Map<?, ?>) job).containsKey("permissions")).isFalse());
        }
    }

    @Test
    @Tag("spec-13")
    void prWorkflowsVerwendenKeineSecrets() throws Exception {
        for (String datei : java.util.List.of("ci.yml", "ceph.yml", "sicherheit.yml")) {
            String inhalt = Files.readString(GemeinsamSchritte.REPO.resolve(".github/workflows").resolve(datei));
            assertThat(inhalt).doesNotContain("secrets.");
        }
    }

    private static java.util.List<String> aktionen(Map<?, ?> job) {
        return ((java.util.List<?>) job.get("steps")).stream().map(schritt -> ((Map<?, ?>) schritt).get("uses"))
                .filter(java.util.Objects::nonNull).map(uses -> uses.toString().replaceFirst("@.*", "")).toList();
    }
}
