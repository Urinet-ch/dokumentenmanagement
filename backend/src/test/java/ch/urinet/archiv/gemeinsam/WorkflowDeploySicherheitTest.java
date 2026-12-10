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
    void deployWorkflowWirdNichtDurchPullRequestsAusgeloestUndHatNurLeserechte() throws Exception {
        var datei = GemeinsamSchritte.REPO.resolve(".github/workflows/infomaniak-deploy.yml");
        Map<?, ?> workflow = new Yaml(new SafeConstructor(new LoaderOptions())).load(Files.readString(datei));

        assertThat(workflow.get(Boolean.TRUE)).isInstanceOf(Map.class);
        Map<?, ?> ausloeser = (Map<?, ?>) workflow.get(Boolean.TRUE);
        assertThat(ausloeser.keySet().stream().map(Object::toString).toList())
                .containsExactlyInAnyOrder("workflow_dispatch", "push");
        assertThat(ausloeser.get("push")).isInstanceOf(Map.class);
        assertThat(((Map<?, ?>) ausloeser.get("push")).get("tags")).isEqualTo(java.util.List.of("v*"));

        assertThat(workflow.get("permissions")).isInstanceOf(Map.class);
        Map<?, ?> rechte = (Map<?, ?>) workflow.get("permissions");
        assertThat(rechte.keySet().stream().map(Object::toString).toList())
                .containsExactlyInAnyOrder("contents", "actions", "pull-requests");
        assertThat(rechte.values().stream().map(Object::toString).toList()).containsOnly("read");
    }
}
