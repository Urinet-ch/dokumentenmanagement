package ch.urinet.archiv.gemeinsam;

import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.stapel.application.ScanVerzeichnisse;
import io.smallrye.config.SmallRyeConfig;
import io.vertx.ext.mail.mailencoder.EmailAddress;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Mail-Versand und Alarm-Empfänger in prod (Aufgabe 5.6, Req 6.4, 16.5; Entscheid Fabian 14.11.2026): Versand über
 * Hostpoint mit dem Postfach {@code archiv@urinet.ch}, Passwort nur als Secret-Datei {@code archiv_smtp_passwort},
 * Empfänger aus den mandantenspezifischen GitHub-Variablen, die der Deploy als {@code .env} neben {@code compose.yml}
 * legt. Geprüft wird der Weg {@code .env} → Interpolation in {@code compose.yml} → Umgebung der API → jeweilige
 * {@code archiv.benachrichtigung.empfaenger.<mandant>}-Eigenschaft; ohne Wert bleibt es beim Log
 * (MailInhaberBenachrichtigung). Der noch nicht übernommene Workflow-Patch für den privaten Empfänger ist separat
 * dokumentiert. Dass prod ohne Passwort und Empfänger startet, zeigt {@link SecretDateienTest}.
 */
class DeployBenachrichtigungTest {

    private static final Path COMPOSE = GemeinsamSchritte.REPO.resolve("deploy/infomaniak/compose.yml");
    private static final Path WORKFLOW = GemeinsamSchritte.REPO.resolve(".github/workflows/infomaniak-deploy.yml");
    private static final Path SCHREIBE_ENV = GemeinsamSchritte.REPO.resolve(".github/scripts/schreibe-env.sh");
    private static final String VARIABLE_URINET = "ARCHIV_ALARM_EMPFAENGER_URINET";
    private static final String EMPFAENGER_URINET = "archiv.benachrichtigung.empfaenger.urinet";
    private static final String VARIABLE_FABIAN = "ARCHIV_ALARM_EMPFAENGER_FABIAN_ASCHWANDEN";
    private static final String EMPFAENGER_FABIAN = "archiv.benachrichtigung.empfaenger.fabian-aschwanden";
    private static final String SCAN_MANDANTEN = "ARCHIV_SCAN_MANDANTEN";
    private static final String SICHERUNG = "ARCHIV_UEBERWACHUNG_SICHERUNG_AKTIV";
    /** Interpolation von Compose, soweit compose.yml sie nutzt: {@code ${NAME:-vorgabe}}. */
    private static final Pattern INTERPOLATION = Pattern.compile("\\$\\{([A-Z0-9_]+):-([^}]*)}");

    @Test
    void empfaengerKommtAusDerEnvDesBundles() throws IOException {
        SmallRyeConfig config = DeployStufeTest.prodConfig(umgebung(Map.of(VARIABLE_URINET,
                "inhaber@example.invalid")));

        assertThat(config.getOptionalValue(EMPFAENGER_URINET, String.class)).contains("inhaber@example.invalid");
    }

    @Test
    void privaterEmpfaengerKommtAusDerEnvDesBundles() throws IOException {
        SmallRyeConfig config = DeployStufeTest.prodConfig(
                umgebung(Map.of(VARIABLE_FABIAN, "privat@example.invalid")));

        assertThat(config.getOptionalValue(EMPFAENGER_FABIAN, String.class)).contains("privat@example.invalid");
    }

    @Test
    void privateScanZuordnungKommtUeberComposeInDieApi() throws IOException {
        String mapping = "scan-urinet=urinet,scan-fabian=fabian-aschwanden";
        Map<String, String> apiUmgebung = umgebung(Map.of(SCAN_MANDANTEN, mapping));

        assertThat(apiUmgebung).containsEntry(SCAN_MANDANTEN, mapping);
        assertThat(ScanVerzeichnisse.lesen(apiUmgebung.get(SCAN_MANDANTEN)))
                .containsEntry("scan-fabian", new MandantCode("fabian-aschwanden"));
    }

    @Test
    void beideEmpfaengerKommenGleichzeitigAusDerEnv() throws IOException {
        SmallRyeConfig config = DeployStufeTest.prodConfig(umgebung(Map.of(
                VARIABLE_URINET, "inhaber@example.invalid", VARIABLE_FABIAN, "privat@example.invalid")));
        assertThat(config.getOptionalValue(EMPFAENGER_URINET, String.class)).contains("inhaber@example.invalid");
        assertThat(config.getOptionalValue(EMPFAENGER_FABIAN, String.class)).contains("privat@example.invalid");
    }

    @Test
    void ohneVariableBleibtEsBeimLog() throws IOException {
        SmallRyeConfig config = DeployStufeTest.prodConfig(umgebung(Map.of()));

        assertThat(config.getOptionalValue(EMPFAENGER_URINET, String.class)).isEmpty();
        assertThat(config.getOptionalValue(EMPFAENGER_FABIAN, String.class)).isEmpty();
    }

    @Test
    void sicherungspruefungWirdDurchComposeGesteuert() throws IOException {
        assertThat(DeployStufeTest.prodConfig(umgebung(Map.of()))
                .getValue("archiv.ueberwachung.sicherung-aktiv", Boolean.class)).isFalse();
        assertThat(DeployStufeTest.prodConfig(umgebung(Map.of(SICHERUNG, "true")))
                .getValue("archiv.ueberwachung.sicherung-aktiv", Boolean.class)).isTrue();
        assertThat(DeployStufeTest.prodConfig(umgebung(Map.of(SICHERUNG, "false")))
                .getValue("archiv.ueberwachung.sicherung-aktiv", Boolean.class)).isFalse();
    }

    @Test
    void versandUeberDasPostfachDesArchivs() throws IOException {
        SmallRyeConfig config = DeployStufeTest.prodConfig(umgebung(Map.of()));

        assertThat(config.getValue("quarkus.mailer.host", String.class)).isEqualTo("asmtp.mail.hostpoint.ch");
        assertThat(config.getValue("quarkus.mailer.port", Integer.class)).isEqualTo(587);
        assertThat(config.getValue("quarkus.mailer.start-tls", String.class)).isEqualTo("REQUIRED");
        assertThat(config.getValue("quarkus.mailer.login", String.class)).isEqualTo("REQUIRED");
        assertThat(config.getValue("quarkus.mailer.username", String.class)).isEqualTo("archiv@urinet.ch");
        // Vert.x nimmt für MAIL FROM nur die Adresse; Hostpoint verlangt dort das angemeldete Postfach
        var absender = new EmailAddress(config.getValue("quarkus.mailer.from", String.class));
        assertThat(absender.getEmail()).isEqualTo("archiv@urinet.ch");
        assertThat(absender.getName()).isEqualTo("UriNet Archiv");
    }

    @Test
    @SuppressWarnings("unchecked")
    void passwortAlsSecretDateiAusDemDeploy() throws IOException {
        Map<String, Object> compose = new Yaml(new SafeConstructor(new LoaderOptions()))
                .load(Files.readString(COMPOSE, StandardCharsets.UTF_8));
        var api = ((Map<String, Map<String, Object>>) compose.get("services")).get("api");
        assertThat((List<String>) api.get("secrets")).contains("archiv_smtp_passwort");
        assertThat(((Map<String, Map<String, String>>) compose.get("secrets")).get("archiv_smtp_passwort"))
                .containsEntry("file", "./secrets/archiv_smtp_passwort");

        String workflow = Files.readString(WORKFLOW, StandardCharsets.UTF_8);
        assertThat(workflow)
                .contains("ARCHIV_SMTP_PASSWORT: ${{ secrets.ARCHIV_SMTP_PASSWORT }}")
                .contains("schreibe archiv_smtp_passwort \"$ARCHIV_SMTP_PASSWORT\"")
                .contains(VARIABLE_URINET + ": ${{ vars." + VARIABLE_URINET + " }}")
                .contains("bash .github/scripts/schreibe-env.sh bundle/.env");
    }

    /** Jeder Empfänger erhält eine Zeile; leere Empfänger bedeuten in Compose weiterhin nur Log. */
    @ParameterizedTest
    @ValueSource(strings = {"inhaber@example.invalid", "vorname.nachname+alarm@sub.example.invalid", ""})
    void envMitEmpfaengernUndStandardScanZuordnung(String wert, @TempDir Path ordner) throws Exception {
        Path env = ordner.resolve(".env");

        assertThat(schreibeEnv(wert, env)).isZero();
        assertThat(Files.readAllLines(env, StandardCharsets.UTF_8)).containsExactly(
                VARIABLE_URINET + "=" + wert, VARIABLE_FABIAN + "=", SCAN_MANDANTEN + "=scan-urinet=urinet",
                "ARCHIV_BASIS_URL=https://archiv.example.invalid", SICHERUNG + "=false");
    }

    @Test
    void privaterEmpfaengerWirdInDieEnvGeschrieben(@TempDir Path ordner) throws Exception {
        Path env = ordner.resolve(".env");

        assertThat(schreibeEnv("", "privat@example.invalid", "archiv.example.invalid", null, env)).isZero();
        assertThat(Files.readAllLines(env, StandardCharsets.UTF_8))
                .contains(VARIABLE_URINET + "=", VARIABLE_FABIAN + "=privat@example.invalid");
    }

    @Test
    void privaterEmpfaengerUndScanZuordnungWerdenInEnvGeschrieben(@TempDir Path ordner) throws Exception {
        Path env = ordner.resolve(".env");

        assertThat(schreibeEnv(Map.of(
                VARIABLE_URINET, "inhaber@example.invalid",
                VARIABLE_FABIAN, "privat@example.invalid",
                SCAN_MANDANTEN, "scan-urinet=urinet,scan-fabian=fabian-aschwanden"), env)).isZero();
        assertThat(Files.readAllLines(env, StandardCharsets.UTF_8))
                .contains(VARIABLE_URINET + "=inhaber@example.invalid",
                        VARIABLE_FABIAN + "=privat@example.invalid",
                        SCAN_MANDANTEN + "=scan-urinet=urinet,scan-fabian=fabian-aschwanden");
    }

    @Test
    void leereScanVariableVerwendetDenBisherigenStandard(@TempDir Path ordner) throws Exception {
        Path env = ordner.resolve(".env");

        assertThat(schreibeEnv(Map.of(SCAN_MANDANTEN, ""), env)).isZero();
        assertThat(Files.readAllLines(env, StandardCharsets.UTF_8))
                .contains(SCAN_MANDANTEN + "=scan-urinet=urinet");
    }

    @ParameterizedTest
    @ValueSource(strings = {"scan-fabian=fabian-aschwanden,scan-fabian=urinet", "scan-fabian=../urinet",
            "scan-fabian=fabian-aschwanden,", "scan-fabian =fabian-aschwanden"})
    void ungueltigeScanZuordnungBrichtAb(String mapping, @TempDir Path ordner) throws Exception {
        Path env = ordner.resolve(".env");

        assertThat(schreibeEnv(Map.of(SCAN_MANDANTEN, mapping), env)).isEqualTo(1);
        assertThat(env).doesNotExist();
    }

    @Test
    void abweichendeScanZuordnungWarntOhneWerteUndErlaubtAliase(@TempDir Path ordner) throws Exception {
        String mapping = "scan-vhf-gsk=urinet,scan-urinet=urinet";
        Path env = ordner.resolve(".env");
        ProcessBuilder pb = new ProcessBuilder("bash", SCHREIBE_ENV.toString(), env.toString())
                .redirectErrorStream(true);
        pb.environment().put("HOST_ARCHIV", "archiv.example.invalid");
        pb.environment().remove(VARIABLE_URINET);
        pb.environment().remove(VARIABLE_FABIAN);
        pb.environment().remove(SICHERUNG);
        pb.environment().put(SCAN_MANDANTEN, mapping);
        Process p = pb.start();
        assertThat(p.waitFor(30, TimeUnit.SECONDS)).isTrue();
        String ausgabe = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertThat(p.exitValue()).isZero();
        assertThat(ausgabe).contains("::warning::").doesNotContain("vhf-gsk", "urinet");
        assertThat(Files.readAllLines(env, StandardCharsets.UTF_8)).contains(SCAN_MANDANTEN + "=" + mapping);
    }

    @Test
    void passendeScanZuordnungWarntNicht(@TempDir Path ordner) throws Exception {
        Path env = ordner.resolve(".env");
        ProcessBuilder pb = new ProcessBuilder("bash", SCHREIBE_ENV.toString(), env.toString())
                .redirectErrorStream(true);
        pb.environment().put("HOST_ARCHIV", "archiv.example.invalid");
        pb.environment().remove(VARIABLE_URINET);
        pb.environment().remove(VARIABLE_FABIAN);
        pb.environment().remove(SICHERUNG);
        pb.environment().put(SCAN_MANDANTEN, "scan-urinet=urinet,scan-vhf-gsk=vhf-gsk");
        Process p = pb.start();
        assertThat(p.waitFor(30, TimeUnit.SECONDS)).isTrue();
        assertThat(p.exitValue()).isZero();
        assertThat(new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8)).doesNotContain("::warning::");
    }

    @Test
    void ungueltigerPrivaterEmpfaengerBrichtAbOhneEnvZuSchreiben(@TempDir Path ordner) throws Exception {
        Path env = ordner.resolve(".env");

        assertThat(schreibeEnv(Map.of(VARIABLE_FABIAN, "nicht-eine-adresse"), env)).isEqualTo(1);
        assertThat(env).doesNotExist();
    }

    @ParameterizedTest
    @ValueSource(strings = {"true", "false", ""})
    void sicherungsschalterWirdInEnvGeschrieben(String wert, @TempDir Path ordner) throws Exception {
        Path env = ordner.resolve(".env");
        assertThat(schreibeEnv("", "archiv.example.invalid", wert, env)).isZero();
        assertThat(Files.readAllLines(env, StandardCharsets.UTF_8))
                .contains(SICHERUNG + "=" + (wert.isEmpty() ? "false" : wert));
    }

    @ParameterizedTest
    @ValueSource(strings = {"TRUE", "ja", "true\nFREMD=wert", "${FREMD}", " false"})
    void ungueltigerSicherungsschalterBrichtAb(String wert, @TempDir Path ordner) throws Exception {
        Path env = ordner.resolve(".env");
        assertThat(schreibeEnv("", "archiv.example.invalid", wert, env)).isEqualTo(1);
        assertThat(env).doesNotExist();
    }

    /** Injektionsschutz: keine weitere Zeile, keine Interpolation, keine zweite Adresse; ohne .env kein Deploy. */
    @ParameterizedTest
    @ValueSource(strings = {"inhaber@example.invalid\nQUARKUS_MAILER_PASSWORD=x", "inhaber@example.invalid ",
            "a@example.invalid,b@example.invalid", "a$x@example.invalid", "a@example.invalid${X}",
            "\"a\"@example.invalid", "'a'@example.invalid", "a b@example.invalid", "keine-adresse",
            "inhaber@example", "inhaber@example.invalid\r"})
    void ungueltigeVariableBrichtAb(String wert, @TempDir Path ordner) throws Exception {
        Path env = ordner.resolve(".env");

        assertThat(schreibeEnv(wert, env)).isEqualTo(1);
        assertThat(env).doesNotExist();
    }

    @Test
    void ungueltigerPrivaterEmpfaengerBrichtAb(@TempDir Path ordner) throws Exception {
        Path env = ordner.resolve(".env");

        assertThat(schreibeEnv("", "privat@example.invalid\nFREMD=wert", "archiv.example.invalid", null, env))
                .isEqualTo(1);
        assertThat(env).doesNotExist();
    }

    /** Ohne gültigen Hostnamen schreibt das Skript keine .env; sonst startet Keycloak nach dem Deploy nicht. */
    @ParameterizedTest
    @ValueSource(strings = {"", "archiv", "archiv.example.invalid/pfad", "archiv.example.invalid:8443", "a b.example.invalid"})
    void ungueltigerHostBrichtAb(String host, @TempDir Path ordner) throws Exception {
        Path env = ordner.resolve(".env");

        assertThat(schreibeEnv("", host, env)).isEqualTo(1);
        assertThat(env).doesNotExist();
    }

    private static int schreibeEnv(String wert, Path env) throws Exception {
        return schreibeEnv(wert, "archiv.example.invalid", env);
    }

    private static int schreibeEnv(String wert, String host, Path env) throws Exception {
        return schreibeEnv(wert, host, null, env);
    }

    private static int schreibeEnv(String wert, String host, String sicherung, Path env) throws Exception {
        return schreibeEnv(wert, "", host, sicherung, env);
    }

    private static int schreibeEnv(String wert, String privat, String host, String sicherung, Path env) throws Exception {
        ProcessBuilder pb = new ProcessBuilder("bash", SCHREIBE_ENV.toString(), env.toString())
                .redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD);
        pb.environment().put(VARIABLE_URINET, wert);
        pb.environment().put(VARIABLE_FABIAN, privat);
        pb.environment().remove(SCAN_MANDANTEN);
        pb.environment().put("HOST_ARCHIV", host);
        if (sicherung == null) {
            pb.environment().remove(SICHERUNG);
        } else {
            pb.environment().put(SICHERUNG, sicherung);
        }
        Process p = pb.start();
        assertThat(p.waitFor(30, TimeUnit.SECONDS)).isTrue();
        return p.exitValue();
    }

    private static int schreibeEnv(Map<String, String> variablen, Path env) throws Exception {
        ProcessBuilder pb = new ProcessBuilder("bash", SCHREIBE_ENV.toString(), env.toString())
                .redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD);
        pb.environment().put("HOST_ARCHIV", "archiv.example.invalid");
        pb.environment().remove(VARIABLE_URINET);
        pb.environment().remove(VARIABLE_FABIAN);
        pb.environment().remove(SCAN_MANDANTEN);
        pb.environment().remove(SICHERUNG);
        pb.environment().putAll(variablen);
        Process p = pb.start();
        assertThat(p.waitFor(30, TimeUnit.SECONDS)).isTrue();
        return p.exitValue();
    }

    /** Umgebung der API, wie Compose sie mit der {@code .env} des Bundles interpoliert. */
    private static Map<String, String> umgebung(Map<String, String> env) throws IOException {
        Map<String, String> umgebung = new HashMap<>();
        DeployStufeTest.apiUmgebung().forEach((name, wert) -> {
            Matcher m = INTERPOLATION.matcher(wert);
            umgebung.put(name, m.replaceAll(r -> Matcher.quoteReplacement(
                    Optional.ofNullable(env.get(r.group(1))).filter(s -> !s.isEmpty()).orElse(r.group(2)))));
        });
        assertThat(umgebung).containsKeys(VARIABLE_URINET, VARIABLE_FABIAN, SCAN_MANDANTEN);
        return umgebung;
    }
}
