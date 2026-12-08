package ch.urinet.archiv.gemeinsam;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

class CucumberHookTagsTest {

    private static final Pattern JAVA_HOOK = Pattern.compile("@(?:Before|After|BeforeStep|AfterStep)\\s*\\(");
    private static final Pattern JAVA_SETUP_HOOK = Pattern.compile("@Before\\s*\\(");
    private static final Pattern JAVA_STRING = Pattern.compile("\"((?:\\\\.|[^\"\\\\])*)\"");
    private static final Pattern JAVASCRIPT_HOOK =
            Pattern.compile("\\b(?:Before|After|BeforeStep|AfterStep)\\s*\\(");
    private static final Pattern JAVASCRIPT_TAG = Pattern.compile("\\btags\\s*:\\s*(['\"])(.*?)\\1", Pattern.DOTALL);
    private static final Pattern JAVASCRIPT_STRING_ARGUMENT = Pattern.compile("^\\s*(['\"])(.*?)\\1\\s*$",
            Pattern.DOTALL);
    private static final Pattern REQUIREMENT_TAG = Pattern.compile("@(?:req|spec)-");
    // Bei Setup-Hooks gilt auch ein in «not @tag» genannter Tag als Fachtag.
    private static final Pattern SETUP_HOOK_FACHTAG = Pattern.compile("@(?!infra-)[\\w-]+");

    @Test
    void hookTagAusdrueckeVerwendenKeineAnforderungsTags() throws IOException {
        List<String> ausdruecke = new ArrayList<>();
        ausdruecke.addAll(hooksUnter(GemeinsamSchritte.REPO.resolve("backend/src/test/java"), true));
        ausdruecke.addAll(hooksUnter(GemeinsamSchritte.REPO.resolve("frontend/e2e"), false));

        assertThat(ausdruecke).noneMatch(ausdruck -> REQUIREMENT_TAG.matcher(ausdruck).find());
    }

    @Test
    void setupHooksVerwendenNurInfrastrukturTags() throws IOException {
        List<String> ausdruecke = hooksUnter(GemeinsamSchritte.REPO.resolve("backend/src/test/java"), true, true);

        assertThat(ausdruecke).noneMatch(CucumberHookTagsTest::enthaeltFachtag);
    }

    @Test
    void setupHookMitFachtagWirdAlsAbweichungErkannt() {
        String setupHook = "@" + "Before" + "(" + "\"@mac-eingang\"" + ") void vorbereiten() {}";
        assertThat(javaSetupHookAusdruecke(setupHook))
                .anyMatch(CucumberHookTagsTest::enthaeltFachtag);
    }

    @Test
    void setupHookMitNegiertemFachtagWirdAlsAbweichungErkannt() {
        String setupHook = "@" + "Before" + "(" + "\"not @mac-eingang\"" + ") void vorbereiten() {}";
        assertThat(javaSetupHookAusdruecke(setupHook))
                .anyMatch(CucumberHookTagsTest::enthaeltFachtag);
    }

    @Test
    void javaHookParserErkenntTagsInVerschachteltemAusdruck() {
        String ausdruck = "@" + "After" + "(" + "\"@cleanup and (@req-" + "1.2 or @spec-" + "01)\"" + ")";
        assertThat(javaHookAusdruecke(ausdruck)).containsExactly("@cleanup and (@req-1.2 or @spec-01)");
        assertThat(javaHookAusdruecke("@After(order = 1) void bereinigen() {}")).isEmpty();
    }

    @Test
    void javascriptHookParserErkenntDirekteUndKonfigurierteTags() {
        assertThat(javascriptHookAusdruecke(
                "After({ tags: '@cleanup and @req-1.2' }, async function() {})"))
                .containsExactly("@cleanup and @req-1.2");
        assertThat(javascriptHookAusdruecke("After('@spec-01', async function() {})"))
                .containsExactly("@spec-01");
        assertThat(javascriptHookAusdruecke("After(async function() {})")).isEmpty();
    }

    private static List<String> hooksUnter(Path wurzel, boolean java) throws IOException {
        return hooksUnter(wurzel, java, false);
    }

    private static List<String> hooksUnter(Path wurzel, boolean java, boolean nurSetupHooks) throws IOException {
        if (!Files.exists(wurzel)) {
            return List.of();
        }
        try (Stream<Path> dateien = Files.walk(wurzel)) {
            return dateien.filter(Files::isRegularFile)
                    .filter(datei -> java ? datei.toString().endsWith(".java")
                            : datei.toString().endsWith(".js") || datei.toString().endsWith(".mjs"))
                    .flatMap(datei -> {
                        try {
                            String inhalt = Files.readString(datei);
                            return (java ? (nurSetupHooks ? javaSetupHookAusdruecke(inhalt)
                                    : javaHookAusdruecke(inhalt)) : javascriptHookAusdruecke(inhalt)).stream();
                        } catch (IOException fehler) {
                            throw new IllegalStateException("Cucumber-Hooks konnten nicht gelesen werden: " + datei,
                                    fehler);
                        }
                    })
                    .toList();
        }
    }

    private static List<String> javaHookAusdruecke(String quelle) {
        return javaHookAusdruecke(quelle, JAVA_HOOK);
    }

    private static List<String> javaSetupHookAusdruecke(String quelle) {
        return javaHookAusdruecke(quelle, JAVA_SETUP_HOOK);
    }

    private static List<String> javaHookAusdruecke(String quelle, Pattern hookMuster) {
        List<String> ausdruecke = new ArrayList<>();
        Matcher hook = hookMuster.matcher(quelle);
        while (hook.find()) {
            int ende = klammerEnde(quelle, hook.end() - 1);
            Matcher zeichenfolge = JAVA_STRING.matcher(quelle.substring(hook.end(), ende));
            while (zeichenfolge.find()) {
                ausdruecke.add(zeichenfolge.group(1));
            }
            hook.region(ende + 1, quelle.length());
        }
        return ausdruecke;
    }

    private static boolean enthaeltFachtag(String ausdruck) {
        return SETUP_HOOK_FACHTAG.matcher(ausdruck).find();
    }

    private static int klammerEnde(String quelle, int start) {
        int tiefe = 0;
        boolean inZeichenfolge = false;
        boolean maskiert = false;
        for (int i = start; i < quelle.length(); i++) {
            char zeichen = quelle.charAt(i);
            if (inZeichenfolge) {
                if (maskiert) {
                    maskiert = false;
                } else if (zeichen == '\\') {
                    maskiert = true;
                } else if (zeichen == '"') {
                    inZeichenfolge = false;
                }
            } else if (zeichen == '"') {
                inZeichenfolge = true;
            } else if (zeichen == '(') {
                tiefe++;
            } else if (zeichen == ')' && --tiefe == 0) {
                return i;
            }
        }
        throw new IllegalStateException("Cucumber-Hook-Annotation ist nicht geschlossen");
    }

    private static List<String> javascriptHookAusdruecke(String quelle) {
        List<String> ausdruecke = new ArrayList<>();
        Matcher hook = JAVASCRIPT_HOOK.matcher(quelle);
        while (hook.find()) {
            JavaScriptHookBereich bereich = javascriptHookBereich(quelle, hook.end() - 1);
            String argument = quelle.substring(hook.end(), bereich.argumentEnde());
            Matcher direkterTag = JAVASCRIPT_STRING_ARGUMENT.matcher(argument);
            if (direkterTag.matches()) {
                ausdruecke.add(direkterTag.group(2));
            }
            Matcher tag = JAVASCRIPT_TAG.matcher(argument);
            while (tag.find()) {
                ausdruecke.add(tag.group(2));
            }
            hook.region(bereich.hookEnde() + 1, quelle.length());
        }
        return ausdruecke;
    }

    private static JavaScriptHookBereich javascriptHookBereich(String quelle, int start) {
        int runden = 0;
        int geschweifte = 0;
        int eckige = 0;
        int argumentEnde = -1;
        char zeichenfolge = 0;
        boolean maskiert = false;
        for (int i = start; i < quelle.length(); i++) {
            char zeichen = quelle.charAt(i);
            if (zeichenfolge != 0) {
                if (maskiert) {
                    maskiert = false;
                } else if (zeichen == '\\') {
                    maskiert = true;
                } else if (zeichen == zeichenfolge) {
                    zeichenfolge = 0;
                }
            } else if (zeichen == '\'' || zeichen == '"' || zeichen == '`') {
                zeichenfolge = zeichen;
            } else if (zeichen == '(') {
                runden++;
            } else if (zeichen == ')') {
                if (--runden == 0) {
                    return new JavaScriptHookBereich(argumentEnde < 0 ? i : argumentEnde, i);
                }
            } else if (zeichen == '{') {
                geschweifte++;
            } else if (zeichen == '}') {
                geschweifte--;
            } else if (zeichen == '[') {
                eckige++;
            } else if (zeichen == ']') {
                eckige--;
            } else if (zeichen == ',' && runden == 1 && geschweifte == 0 && eckige == 0
                    && argumentEnde < 0) {
                argumentEnde = i;
            }
        }
        throw new IllegalStateException("Cucumber-JavaScript-Hook ist nicht geschlossen");
    }

    private record JavaScriptHookBereich(int argumentEnde, int hookEnde) {
    }
}
