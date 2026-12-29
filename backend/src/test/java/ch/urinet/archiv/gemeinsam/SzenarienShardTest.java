package ch.urinet.archiv.gemeinsam;

import ch.urinet.archiv.GoogleAnmeldungSzenarienTest;
import ch.urinet.archiv.MandantenIsolationSammelpostfachTest;
import ch.urinet.archiv.OeffentlicherChatParallelStressTest;
import ch.urinet.archiv.SzenarienRest2Test;
import ch.urinet.archiv.SzenarienRestTest;
import ch.urinet.archiv.SzenarienShards;
import ch.urinet.archiv.SzenarienTest;
import ch.urinet.archiv.integration.WebseitenDateiMessfallTest;
import ch.urinet.archiv.sicherheit.LeseStreamZeitlimitSzenarienTest;
import ch.urinet.archiv.steuer.SteuerChatSzenarienTest;
import ch.urinet.archiv.steuer.SteuerMarkierungenSzenarienTest;
import io.cucumber.gherkin.GherkinParser;
import io.cucumber.messages.types.Envelope;
import io.cucumber.messages.types.Pickle;
import io.cucumber.messages.types.PickleTag;
import io.cucumber.tagexpressions.Expression;
import io.cucumber.tagexpressions.TagExpressionParser;
import io.quarkiverse.cucumber.CucumberOptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Vollständigkeit der Szenario-Aufteilung ({@link SzenarienShards}): Jedes Backend-Szenario (bei Szenariogrundrissen
 * jede Beispielzeile, wie Cucumber sie zählt) läuft in genau einem Runner, auch ohne Spec-Tag. Ohne
 * Quarkus-Start, damit der Beweis auch im Job «Backend-Tests» ohne die Runner selbst steht.
 */
class SzenarienShardTest {

    private static final Path FEATURES = GemeinsamSchritte.REPO.resolve("backend/src/test/resources/features");

    @Test
    void jedesSzenarioLaeuftInGenauEinemShard() throws IOException {
        List<List<String>> szenarien = szenarien(FEATURES);

        Expression basis = TagExpressionParser.parse(SzenarienShards.AUSGENOMMEN);
        long gesamt = szenarien.stream().filter(basis::evaluate).count();
        long shard1 = szenarien.stream().filter(TagExpressionParser.parse(SzenarienShards.SHARD_1)::evaluate).count();
        long shard2 = szenarien.stream().filter(TagExpressionParser.parse(SzenarienShards.SHARD_2)::evaluate).count();
        long shard3 = szenarien.stream().filter(TagExpressionParser.parse(SzenarienShards.SHARD_3)::evaluate).count();
        long shard4 = szenarien.stream().filter(TagExpressionParser.parse(SzenarienShards.SHARD_4)::evaluate).count();
        long shard5 = szenarien.stream().filter(TagExpressionParser.parse(SzenarienShards.SHARD_5)::evaluate).count();
        Expression mandantenIsolation = TagExpressionParser.parse("@MandantenIsolationIT");
        long isolationTests = szenarien.stream().filter(mandantenIsolation::evaluate).count();

        assertThat(shard1).as("Szenarien in Shard 1 (SzenarienTest)").isPositive();
        assertThat(shard2).as("Szenarien in Shard 2 (SzenarienRestTest)").isPositive();
        assertThat(shard3).as("Szenarien im isolierten Messfall-Runner").isEqualTo(1);
        assertThat(shard4).as("Szenarien in Shard 4 (SzenarienRest2Test)").isPositive();
        assertThat(shard5).as("Szenarien im Lese-Stream-Zeitlimit-Runner").isEqualTo(2);
        assertThat(shard1 + shard2 + shard3 + shard4 + shard5)
                .as("Summe der Shards = Gesamtzahl der Backend-Szenarien (%s)", gesamt)
                .isEqualTo(gesamt);
        assertThat(isolationTests).as("Szenarien im Tag-Verbund MandantenIsolationIT").isEqualTo(3);
        assertThat(szenarien.stream().filter(mandantenIsolation::evaluate)
                .filter(tags -> TagExpressionParser.parse(SzenarienShards.SHARD_1).evaluate(tags)
                        || TagExpressionParser.parse(SzenarienShards.SHARD_2).evaluate(tags)
                        || TagExpressionParser.parse(SzenarienShards.SHARD_3).evaluate(tags)
                        || TagExpressionParser.parse(SzenarienShards.SHARD_4).evaluate(tags)
                        || TagExpressionParser.parse(SzenarienShards.SHARD_5).evaluate(tags)))
                .isEmpty();
        assertThat(szenarien.stream().filter(mandantenIsolation::evaluate)
                .filter(TagExpressionParser.parse(
                        MandantenIsolationSammelpostfachTest.class.getAnnotation(CucumberOptions.class).tags())
                        ::evaluate))
                .hasSize((int) isolationTests);
        assertThat(fehler(szenarien)).isEmpty();
    }

    @Test
    void jedesBrowserSzenarioLaeuftInGenauEinemShard() throws IOException {
        List<List<String>> szenarien = szenarien(FEATURES);
        Expression basis = TagExpressionParser.parse(SzenarienShards.BROWSER_BASIS);
        long gesamt = szenarien.stream().filter(basis::evaluate).count();
        long shard1 = szenarien.stream()
                .filter(TagExpressionParser.parse(SzenarienShards.BROWSER_SHARD_1)::evaluate).count();
        long shard2 = szenarien.stream()
                .filter(TagExpressionParser.parse(SzenarienShards.BROWSER_SHARD_2)::evaluate).count();

        assertThat(shard1).as("Browser-Szenarien in Shard 1").isPositive();
        assertThat(shard2).as("Browser-Szenarien in Shard 2").isPositive();
        assertThat(fehler(szenarien, SzenarienShards.BROWSER_BASIS,
                SzenarienShards.BROWSER_SHARD_1, SzenarienShards.BROWSER_SHARD_2)).isEmpty();
        assertThat(shard1 + shard2).as("Summe der Browser-Shards = %s Szenarien", gesamt).isEqualTo(gesamt);
    }

    @Test
    void runnerNutzenDieAusdruecke() {
        assertThat(SzenarienTest.class.getAnnotation(CucumberOptions.class).tags()).isEqualTo(SzenarienShards.SHARD_1);
        assertThat(SzenarienRestTest.class.getAnnotation(CucumberOptions.class).tags())
                .isEqualTo(SzenarienShards.SHARD_2);
        assertThat(SzenarienRest2Test.class.getAnnotation(CucumberOptions.class).tags())
                .isEqualTo(SzenarienShards.SHARD_4);
        assertThat(GoogleAnmeldungSzenarienTest.class.getAnnotation(CucumberOptions.class).tags())
                .isEqualTo("@google-oidc");
        assertThat(WebseitenDateiMessfallTest.class.getAnnotation(CucumberOptions.class).tags())
                .isEqualTo(SzenarienShards.SHARD_3);
        assertThat(LeseStreamZeitlimitSzenarienTest.class.getAnnotation(CucumberOptions.class).tags())
                .isEqualTo(SzenarienShards.SHARD_5);
        assertThat(MandantenIsolationSammelpostfachTest.class.getAnnotation(CucumberOptions.class).tags())
                .isEqualTo("@MandantenIsolationIT");
    }

    @Test
    void steuerChatLaeuftNurImEigenenRunner() throws IOException {
        List<List<String>> szenarien = szenarien(FEATURES);
        Expression chatRunner = TagExpressionParser.parse(
                SteuerChatSzenarienTest.class.getAnnotation(CucumberOptions.class).tags());
        Expression markierungenRunner = TagExpressionParser.parse(
                SteuerMarkierungenSzenarienTest.class.getAnnotation(CucumberOptions.class).tags());
        List<List<String>> steuerChat = szenarien.stream().filter(tags -> tags.contains("@steuer-chat")).toList();

        assertThat(steuerChat).isNotEmpty().allMatch(chatRunner::evaluate).noneMatch(markierungenRunner::evaluate);
    }

    @Test
    void parallelerChatStresslaufIstNurOptIn() throws IOException {
        List<List<String>> szenarien = szenarien(FEATURES);
        List<List<String>> stress = szenarien.stream()
                .filter(tags -> tags.contains("@chat-parallel-stress")).toList();
        assertThat(stress).hasSize(2);
        assertThat(stress).noneMatch(TagExpressionParser.parse(SzenarienShards.AUSGENOMMEN)::evaluate);
        assertThat(stress).noneMatch(TagExpressionParser.parse(SzenarienShards.SHARD_1)::evaluate);
        assertThat(stress).noneMatch(TagExpressionParser.parse(SzenarienShards.SHARD_2)::evaluate);
        assertThat(stress).noneMatch(TagExpressionParser.parse(SzenarienShards.SHARD_3)::evaluate);
        assertThat(stress).noneMatch(TagExpressionParser.parse(SzenarienShards.SHARD_4)::evaluate);
        assertThat(stress).noneMatch(TagExpressionParser.parse(SzenarienShards.SHARD_5)::evaluate);
        assertThat(stress).allMatch(TagExpressionParser.parse(
                OeffentlicherChatParallelStressTest.class.getAnnotation(CucumberOptions.class).tags())::evaluate);
        assertThat(OeffentlicherChatParallelStressTest.class.getAnnotation(EnabledIfSystemProperty.class))
                .isNotNull();

        List<List<String>> normalerNachweis = szenarien.stream()
                .filter(tags -> tags.contains("@oeffentlicher-chat") && tags.contains("@req-6.4")
                        && !tags.contains("@chat-parallel-stress")).toList();
        assertThat(normalerNachweis).isNotEmpty();
        assertThat(normalerNachweis).allMatch(tags -> TagExpressionParser.parse(SzenarienShards.SHARD_1)
                .evaluate(tags) || TagExpressionParser.parse(SzenarienShards.SHARD_2).evaluate(tags)
                || TagExpressionParser.parse(SzenarienShards.SHARD_3).evaluate(tags)
                || TagExpressionParser.parse(SzenarienShards.SHARD_4).evaluate(tags)
                || TagExpressionParser.parse(SzenarienShards.SHARD_5).evaluate(tags));
    }

    @Test
    void jahresfreigabeUebersichtLaeuftImMarkierungenRunner() throws IOException {
        List<List<String>> szenarien = szenarien(FEATURES);
        Expression markierungenRunner = TagExpressionParser.parse(
                SteuerMarkierungenSzenarienTest.class.getAnnotation(CucumberOptions.class).tags());
        List<List<String>> jahresfreigabe = szenarien.stream()
                .filter(tags -> tags.contains("@spec-11") && tags.contains("@steuer-uebersicht")
                        && tags.contains("@req-8.3")).toList();

        assertThat(jahresfreigabe).hasSizeGreaterThanOrEqualTo(2).allMatch(markierungenRunner::evaluate);
    }

    @Test
    void gegenprobe() {
        List<List<String>> szenarien = List.of(
                List.of("@spec-01", "@req-1.1"),            // Shard 1
                List.of("@spec-02", "@chat-auswertung"),     // Shard 1
                List.of("@spec-02"),                         // Shard 2
                List.of(),                                   // ohne Tag: Shard 2, geht nicht verloren
                List.of("@spec-07", "@req-9.9"),            // neues Spec-Tag: Shard 2
                List.of("@spec-01", "@browser"),            // nie im Backend
                List.of("@spec-02", "@sicherung"),          // nie im Backend
                List.of("@spec-03", "@mandant-bericht"),   // nie im Backend
                List.of("@spec-04", "@wissen-sichtbarkeit"), // eigene Klasse
                List.of("@spec-03", "@wordpress"),           // eigener Runner
                List.of("@spec-03", "@webseiten-datei-messfall"), // eigener Runner
                List.of("@spec-15", "@lese-stream-zeitlimit"), // eigener Runner
                List.of("@spec-01", "@google-oidc"),          // eigener Runner
                List.of("@spec-11", "@req-8.3"),             // Jahresfreigabe in Shard 2
                List.of("@spec-09", "@req-1.1"),             // Shard 4
                List.of("@spec-02", "@spec-14"));            // ein Tag der Rest-Abgrenzung genügt: Shard 4

        assertThat(fehler(szenarien)).isEmpty();
        assertThat(szenarien.stream().filter(TagExpressionParser.parse(SzenarienShards.SHARD_2)::evaluate)).hasSize(4);
        assertThat(szenarien.stream().filter(TagExpressionParser.parse(SzenarienShards.SHARD_3)::evaluate)).hasSize(1);
        assertThat(szenarien.stream().filter(TagExpressionParser.parse(SzenarienShards.SHARD_4)::evaluate)).hasSize(2);
        assertThat(szenarien.stream().filter(TagExpressionParser.parse(SzenarienShards.SHARD_5)::evaluate)).hasSize(1);
        // ein Szenario in beiden oder keinem Shard wird gemeldet: Ausdruck von Shard 1 ohne Komplement
        assertThat(fehler(szenarien, SzenarienShards.AUSGENOMMEN, SzenarienShards.SHARD_1,
                SzenarienShards.AUSGENOMMEN + " and @spec-02", SzenarienShards.SHARD_3,
                SzenarienShards.SHARD_5)).hasSize(5);
        // ohne den vierten Runner fehlen dessen Szenarien
        assertThat(fehler(szenarien, SzenarienShards.AUSGENOMMEN, SzenarienShards.SHARD_1, SzenarienShards.SHARD_2,
                SzenarienShards.SHARD_3, SzenarienShards.SHARD_5)).hasSize(2);
    }

    static List<String> fehler(List<List<String>> szenarien) {
        return fehler(szenarien, SzenarienShards.AUSGENOMMEN,
                SzenarienShards.SHARD_1, SzenarienShards.SHARD_2, SzenarienShards.SHARD_3, SzenarienShards.SHARD_4,
                SzenarienShards.SHARD_5);
    }

    private static List<String> fehler(List<List<String>> szenarien, String basisAusdruck, String... ausdruecke) {
        Expression basis = TagExpressionParser.parse(basisAusdruck);
        List<Expression> runner = java.util.Arrays.stream(ausdruecke).map(TagExpressionParser::parse).toList();
        List<String> fehler = new ArrayList<>();
        for (List<String> tags : szenarien) {
            int treffer = (int) runner.stream().filter(ausdruck -> ausdruck.evaluate(tags)).count();
            int erwartet = basis.evaluate(tags) ? 1 : 0;
            if (treffer != erwartet) {
                fehler.add(tags + ": läuft in " + treffer + " Shards, erwartet " + erwartet);
            }
        }
        return fehler;
    }

    /** Tags (Feature, Regel, Szenario, Beispiele) je Szenario bzw. Beispielzeile aller .feature-Dateien. */
    static List<List<String>> szenarien(Path features) throws IOException {
        GherkinParser parser = GherkinParser.builder().includeSource(false).includeGherkinDocument(false)
                .includePickles(true).build();
        List<List<String>> ergebnis = new ArrayList<>();
        try (Stream<Path> dateien = Files.walk(features)) {
            for (Path datei : dateien.filter(p -> p.toString().endsWith(".feature")).sorted().toList()) {
                try (Stream<Envelope> nachrichten = parser.parse(datei)) {
                    nachrichten.map(Envelope::getPickle).filter(java.util.Optional::isPresent)
                            .map(java.util.Optional::get).map(Pickle::getTags)
                            .forEach(tags -> ergebnis.add(tags.stream().map(PickleTag::getName).toList()));
                }
            }
        }
        assertThat(ergebnis).as("Szenarien unter " + features).hasSizeGreaterThan(1000);
        return ergebnis;
    }
}
