package ch.urinet.archiv.gemeinsam;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

/** Negativtests zur Secret-Prüfung der Workflows (Req 16.7, Nachbesserung PR #42). */
@Tag("spec-01")
@Tag("req-16.7")
class WorkflowSecretsTest {

    private static final Set<String> ERLAUBT = Set.of("ARCHIV_DB_APP");

    @TempDir
    Path temporaer;

    @ParameterizedTest
    @ValueSource(strings = {
            "env:\n  X: ${{ secrets.ARCHIV_DB_APP }}",
            "env:\n  X: ${{ secrets.archiv_db_app }}",
            "run: printf '%s' \"$X\" > \"bundle/secrets/archiv_db_app\"",
            "run: ls bundle/secrets",
            "# Eine Datei je Secret"})
    void erlaubt(String workflow) {
        assertThat(WorkflowSecrets.funde(workflow, ERLAUBT)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "env:\n  X: ${{ toJSON(secrets.*) }}",
            "    secrets: inherit",
            "env:\n  X: ${{ secrets['ARCHIV_DB_APP'] }}",
            "env:\n  X: ${{ toJSON(secrets) }}",
            "env:\n  X: ${{ secrets.KEYCLOAK_ADMIN }}",
            "env:\n  X: ${{ secrets . KEYCLOAK_ADMIN }}",
            "env:\n  X: ${{ SECRETS.KEYCLOAK_ADMIN }}",
            "env:\n  X: ${{ format('{0}', secrets) }}",
            "run: cat bundle/secrets.json",
            "# Secrets im Fliesstext"})
    void unerlaubt(String workflow) {
        assertThat(WorkflowSecrets.funde(workflow, ERLAUBT)).hasSize(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"env:\n  X: ${{ secrets.ARCHIV_DB_APP }}", "run: ls bundle/secrets"})
    void ohneFreigabeIstJedesVorkommenEinFund(String workflow) {
        assertThat(WorkflowSecrets.funde(workflow, Set.of())).hasSize(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"GOOGLE_CLIENT_ID", "GOOGLE_CLIENT_SECRET",
            "KEYCLOAK_VERWALTUNG_SECRET", "KEYCLOAK_SMTP_PASSWORT"})
    void keycloakSecretsNurImDeployErlaubt(String name) {
        String workflow = "env:\n  X: ${{ secrets." + name + " }}";
        assertThat(WorkflowSecrets.funde(workflow, WorkflowSecrets.ERLAUBT.get("infomaniak-deploy.yml"))).isEmpty();
        assertThat(WorkflowSecrets.funde(workflow, WorkflowSecrets.ERLAUBT.getOrDefault("ci.yml", Set.of())))
                .hasSize(1);
    }

    @Test
    void vorgeschlageneFormatpruefungPrueftDieWerteVorDemBundle() throws Exception {
        String skript = vorgeschlagenesSkript();
        String ed25519 = schluessel("ED25519");
        String andereKurve = schluessel("ED448");
        String gueltig = Base64.getEncoder().encodeToString(new byte[32]);
        assertThat(ausfuehren(skript, gueltig, "", ed25519)).isZero();
        assertThat(ausfuehren(skript, gueltig, gueltig, ed25519)).isZero();
        for (String umrandet : List.of(" " + gueltig, gueltig + "\n", "\t" + gueltig + "\r\n")) {
            assertThat(ausfuehren(skript, umrandet, umrandet, ed25519)).as("Äusserer Leerraum").isZero();
        }
        for (String falsch : List.of("", "abcd", Base64.getEncoder().encodeToString(new byte[33]), gueltig + "!",
                gueltig.substring(0, 10) + " " + gueltig.substring(10), gueltig.replace('A', '_'))) {
            assertThat(ausfuehren(skript, falsch, "", ed25519)).as("Ungültiges Salz").isNotZero();
            if (!falsch.isEmpty()) {
                assertThat(ausfuehren(skript, gueltig, falsch, ed25519)).as("Ungültiger Datenschlüssel").isNotZero();
            }
        }
        assertThat(ausfuehren(skript, gueltig, "", andereKurve)).isNotZero();
        assertThat(ausfuehren(skript, gueltig, "", "kein-schluessel")).isNotZero();
    }

    @Test
    void formatpruefungPrueftVersionierteDatenschluessel() throws Exception {
        String skript = vorgeschlagenesSkript();
        String gueltig = Base64.getEncoder().encodeToString(new byte[32]);
        String falscheLaenge = Base64.getEncoder().encodeToString(new byte[31]);
        String manifest = schluessel("ED25519");

        assertThat(ausfuehren(skript, gueltig, gueltig, "", manifest)).isZero();
        assertThat(ausfuehren(skript, gueltig, "2:" + gueltig, "1:" + gueltig, manifest)).isZero();
        assertThat(ausfuehren(skript, gueltig, "2147483647:" + gueltig, "1:" + gueltig, manifest)).isZero();
        assertThat(ausfuehren(skript, gueltig, "1:" + gueltig, "1:" + gueltig, manifest)).isNotZero();
        assertThat(ausfuehren(skript, gueltig, gueltig, "1:" + gueltig, manifest)).isNotZero();
        assertThat(ausfuehren(skript, gueltig, "", "1:" + gueltig, manifest)).isNotZero();
        for (String version : List.of("0", "-1", "x", "2147483648", "99999999999")) {
            assertThat(ausfuehren(skript, gueltig, version + ":" + gueltig, "1:" + gueltig, manifest))
                    .as("Ungültige aktuelle Version").isNotZero();
            assertThat(ausfuehren(skript, gueltig, "2:" + gueltig, version + ":" + gueltig, manifest))
                    .as("Ungültige vorherige Version").isNotZero();
        }
        assertThat(ausfuehren(skript, gueltig, "2:" + falscheLaenge, "1:" + gueltig, manifest)).isNotZero();
        assertThat(ausfuehren(skript, gueltig, "2:" + gueltig, "1:" + falscheLaenge, manifest)).isNotZero();
    }

    @Test
    void formatpruefungBehandeltGrenzfaelleVersionierterDatenschluessel() throws Exception {
        String skript = vorgeschlagenesSkript();
        String schluessel = Base64.getEncoder().encodeToString(new byte[32]);
        String manifest = schluessel("ED25519");
        for (String wert : List.of("02:" + schluessel, " \t02: \t" + schluessel + "\n",
                "2:a" + schluessel.substring(1))) {
            assertThat(ausfuehren(skript, schluessel, wert, "1:" + schluessel, manifest)).isZero();
            assertThat(ausfuehren(skript, schluessel, "1:" + schluessel, wert, manifest)).isZero();
        }
        for (String wert : List.of("00000000002:" + schluessel, "+2:" + schluessel, "٢:" + schluessel,
                "2:" + schluessel.substring(0, 43), ":" + schluessel, "2::" + schluessel,
                "2 :" + schluessel, "2:" + schluessel.substring(0, 10) + " " + schluessel.substring(10))) {
            assertThat(ausfuehren(skript, schluessel, wert, "1:" + schluessel, manifest)).isNotZero();
            assertThat(ausfuehren(skript, schluessel, "1:" + schluessel, wert, manifest)).isNotZero();
        }
        assertThat(ausfuehren(skript, schluessel, "02:" + schluessel, "2:" + schluessel, manifest)).isNotZero();
    }

    @Test
    void formatpruefungVerlangtVollstaendigeMehrzeiligeOpenSshSchluessel() throws Exception {
        String skript = vorgeschlagenesSkript();
        String gueltig = Base64.getEncoder().encodeToString(new byte[32]);
        String manifest = schluessel("ED25519");
        String ssh = openSshSchluessel();
        for (String kaputt : List.of("attrappe", "-----BEGIN OPENSSH PRIVAT" + "E KEY-----", "scan-urinet ssh-rsa")) {
            assertThat(ausfuehren(skript, gueltig, "", manifest, Map.of("ARCHIV_SFTP_SCHLUESSEL", kaputt)))
                    .as("öffentlicher Schlüssel kaputt: " + kaputt).isNotZero();
        }
        for (String name : List.of("SSH_KEY", "ARCHIV_SFTP_HOSTKEY")) {
            assertThat(ausfuehren(skript, gueltig, "", manifest, Map.of(name, ssh + ssh))).as(name + " mit zwei Blöcken")
                    .isZero();
            for (String kaputt : List.of("attrappe", ssh.replace("\n", " "), ssh.substring(0, ssh.length() / 2),
                    ssh.replace("-----END", "-----ENDE"))) {
                assertThat(ausfuehren(skript, gueltig, "", manifest, Map.of(name, kaputt))).as(name + " kaputt")
                        .isNotZero();
            }
        }
    }

    private String vorgeschlagenesSkript() throws Exception {
        Path workflow = temporaer.resolve(".github/workflows/infomaniak-deploy.yml");
        Files.createDirectories(workflow.getParent());
        Files.copy(GemeinsamSchritte.REPO.resolve(".github/workflows/infomaniak-deploy.yml"), workflow);
        Path diff = GemeinsamSchritte.REPO.resolve("docs/betrieb/secretformate-workflow.diff");
        if (gitApply(diff, "--check") == 0) {
            assertThat(gitApply(diff)).as("Workflow-Diff anwenden").isZero();
        } else if (gitApply(diff, "--reverse", "--check") != 0) {
            // Der Diff ist übernommen und wurde seither weiterentwickelt (z. B. Datenschlüssel-Versionen, SSH-Schlüsselprüfung):
            // dann muss die Formatprüfung selbst im Workflow stehen.
            assertThat(Files.readString(workflow)).as("Workflow-Diff übernommen und weiterentwickelt")
                    .contains("pruefe_32()");
        }
        String abschnitt = Files.readString(workflow).split("      - name: Geheimnisse und Variablen vorhanden\n", 2)[1]
                .split("\n      - uses:", 2)[0];
        assertThat(abschnitt).contains("ARCHIV_DATA_KEY: ${{ secrets.ARCHIV_DATA_KEY }}",
                "ARCHIV_DATA_KEY_VORHER: ${{ secrets.ARCHIV_DATA_KEY_VORHER }}",
                "NAMENSSPERRE_SALZ: ${{ secrets.NAMENSSPERRE_SALZ }}",
                "ARCHIV_MANIFEST_KEY: ${{ secrets.ARCHIV_MANIFEST_KEY }}");
        String skript = abschnitt.split("        run: \\|\n", 2)[1].lines()
                .map(zeile -> zeile.substring(10)).collect(Collectors.joining("\n"));
        String gueltig = Base64.getEncoder().encodeToString(new byte[32]);
        String manifest = schluessel("ED25519");
        assertThat(ausfuehren(skript, gueltig, gueltig, manifest)).as("Formatprüfung mit gültigen Werten").isZero();
        assertThat(ausfuehren(skript, "ungültig", gueltig, manifest))
                .as("Formatprüfung mit ungültigem Salz").isNotZero();
        return skript;
    }

    private int gitApply(Path diff, String... optionen) throws IOException, InterruptedException {
        var befehl = new java.util.ArrayList<>(List.of("git", "apply"));
        befehl.addAll(List.of(optionen));
        befehl.add(diff.toAbsolutePath().toString());
        Process prozess = new ProcessBuilder(befehl).directory(temporaer.toFile())
                .redirectError(ProcessBuilder.Redirect.DISCARD).start();
        return prozess.waitFor();
    }

    private static String openSshSchluesselCache;

    private static synchronized String openSshSchluessel() throws IOException, InterruptedException {
        if (openSshSchluesselCache == null) {
            Path ordner = Files.createTempDirectory("ssh-attrappe");
            Path datei = ordner.resolve("schluessel");
            Process prozess = new ProcessBuilder("ssh-keygen", "-q", "-t", "ed25519", "-N", "", "-f", datei.toString())
                    .redirectErrorStream(true).start();
            prozess.getInputStream().readAllBytes();
            assertThat(prozess.waitFor()).as("Synthetischen OpenSSH-Schlüssel erzeugen").isZero();
            openSshSchluesselCache = Files.readString(datei);
            Files.delete(datei);
            Files.deleteIfExists(ordner.resolve("schluessel.pub"));
            Files.delete(ordner);
        }
        return openSshSchluesselCache;
    }

    private static String schluessel(String algorithmus) throws IOException, InterruptedException {
        Process prozess = new ProcessBuilder("openssl", "genpkey", "-algorithm", algorithmus)
                .redirectError(ProcessBuilder.Redirect.DISCARD).start();
        String schluessel = new String(prozess.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertThat(prozess.waitFor()).as("Synthetischen Schlüssel erzeugen").isZero();
        return schluessel;
    }

    private static int ausfuehren(String skript, String salz, String daten, String manifest)
            throws IOException, InterruptedException {
        return ausfuehren(skript, salz, daten, "", manifest, Map.of());
    }

    private static int ausfuehren(String skript, String salz, String daten, String vorher, String manifest)
            throws IOException, InterruptedException {
        return ausfuehren(skript, salz, daten, vorher, manifest, Map.of());
    }

    private static int ausfuehren(String skript, String salz, String daten, String manifest,
                                  Map<String, String> abweichend) throws IOException, InterruptedException {
        return ausfuehren(skript, salz, daten, "", manifest, abweichend);
    }

    private static int ausfuehren(String skript, String salz, String daten, String vorher, String manifest,
                                  Map<String, String> abweichend) throws IOException, InterruptedException {
        ProcessBuilder builder = new ProcessBuilder("bash", "-e", "-o", "pipefail", "-c", skript)
                .redirectErrorStream(true);
        Map<String, String> umgebung = builder.environment();
        for (String name : List.of("SSH_KEY", "KNOWN_HOSTS", "ANDERE_APPS", "ARCHIV_DB_POSTGRES",
                "ARCHIV_DB_OWNER", "ARCHIV_DB_APP", "KEYCLOAK_DB", "KEYCLOAK_ADMIN", "S3_APP_ZUGANG_ID",
                "S3_APP_ZUGANG_GEHEIMNIS", "INFOMANIAK_AI_TOKEN", "KEYCLOAK_VERWALTUNG_SECRET",
                "KEYCLOAK_SMTP_PASSWORT", "ARCHIV_SFTP_HOSTKEY", "ARCHIV_SFTP_SCHLUESSEL",
                "ARCHIV_API_TOKEN_PEPPER")) {
            umgebung.put(name, "attrappe");
        }
        String ssh = openSshSchluessel();
        for (String name : List.of("SSH_KEY", "ARCHIV_SFTP_HOSTKEY")) {
            umgebung.put(name, ssh);
        }
        umgebung.put("ARCHIV_SFTP_SCHLUESSEL", "scan-urinet ssh-ed25519 AAAAC3NzaC1lZDI1NTE5AAAAIAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA");
        umgebung.putAll(abweichend);
        umgebung.put("NAMENSSPERRE_SALZ", salz);
        umgebung.put("ARCHIV_DATA_KEY", daten);
        umgebung.put("ARCHIV_DATA_KEY_VORHER", vorher);
        umgebung.put("ARCHIV_MANIFEST_KEY", manifest);
        Process prozess = builder.start();
        String ausgabe = new String(prozess.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        for (String wert : List.of(salz, daten, vorher, manifest)) {
            if (!wert.isEmpty()) {
                assertThat(ausgabe).doesNotContain(wert);
            }
        }
        for (String wert : List.of(daten, vorher)) {
            if (wert.contains(":") && !wert.substring(wert.indexOf(':') + 1).isEmpty()) {
                assertThat(ausgabe).doesNotContain(wert.substring(wert.indexOf(':') + 1));
            }
        }
        return prozess.waitFor();
    }
}
