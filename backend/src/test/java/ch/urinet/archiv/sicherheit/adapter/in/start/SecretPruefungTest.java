package ch.urinet.archiv.sicherheit.adapter.in.start;

import ch.urinet.archiv.gemeinsam.LogMitschnitt;
import ch.urinet.archiv.gemeinsam.application.WerkzeugBetriebsart;
import io.smallrye.config.PropertiesConfigSource;
import io.smallrye.config.SmallRyeConfig;
import io.smallrye.config.SmallRyeConfigBuilder;
import io.smallrye.config.source.file.FileSystemConfigSource;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Secret-Prüfung in der Konfigurationsphase (tech.md Regel 7): Liest Quarkus einen Zugang, obwohl eine Datei fehlt, leer
 * ist oder der Zugang aus Umgebungsvariable/Systemproperty kommt, scheitert schon das Lesen – mit Dateinamen, ohne Wert.
 */
class SecretPruefungTest {

    private static final String DB_APP = "quarkus.datasource.password";
    private static final String DB_OWNER = "quarkus.liquibase.password";

    @TempDir
    Path verzeichnis;

    @Test
    void alleDateienVorhanden() throws IOException {
        alleDateien();
        SmallRyeConfig config = config("api", Map.of());
        assertThat(config.getValue(DB_APP, String.class)).isEqualTo("attrappe-archiv_db_app");
        assertThat(config.getValue(DB_OWNER, String.class)).isEqualTo("attrappe-archiv_db_owner");
        assertThat(config.getValue("archiv.api-token.pepper-datei", String.class))
                .isEqualTo("attrappe-archiv_api_token_pepper");
    }

    @Test
    void dateiFehlt() throws IOException {
        dateien("s3_app_zugang_id", "s3_app_zugang_geheimnis", "archiv_db_owner", "archiv_manifest_key");
        assertThatThrownBy(() -> config("api", Map.of()).getValue(DB_OWNER, String.class))
                .hasMessageContaining("archiv_db_app")
                .hasMessageContaining("archiv_api_token_pepper")
                .hasMessageContaining("infomaniak_ai_token")
                .hasMessageNotContaining(verzeichnis.toString())
                .satisfies(fehler -> assertThat(SecretPruefung.eigeneMeldung(fehler.getMessage())).isTrue())
                .satisfies(fehler -> assertThat(SecretPruefung.eigeneMeldung(fehler.toString())).isTrue())
                .satisfies(fehler -> assertThat(SecretPruefung.eigeneMeldung(
                        fehler.getMessage().replace("archiv_db_app", verzeichnis.toString()))).isFalse());
        assertThat(SecretPruefung.eigeneMeldung("Secret-Datei fehlt: " + verzeichnis)).isFalse();
    }

    @Test
    @Tag("spec-01")
    @Tag("req-2.5")
    void apiTokenSchluesselErfordertAppGeheimnisDatei() throws IOException {
        dateien("s3_app_zugang_id");
        Map<String, String> ohneAppGeheimnis = Map.of(SecretPruefung.PFLICHT, "s3_app_zugang_id",
                SecretPruefung.MIGRIEREN, "false", SecretPruefung.ADMIN_URL, "");

        assertThatThrownBy(() -> config("api", ohneAppGeheimnis)
                .getValue("quarkus.s3.aws.credentials.static-provider.access-key-id", String.class))
                .hasMessageContaining("archiv_db_app")
                .hasMessageContaining("archiv_api_token_pepper");
    }

    @Test
    @Tag("spec-01")
    @Tag("req-2.5")
    void fehlenderApiTokenPepperVerhindertProdStart() throws IOException {
        dateien("archiv_db_app", "archiv_db_owner", "s3_app_zugang_id", "s3_app_zugang_geheimnis",
                "infomaniak_ai_token", "archiv_manifest_key", "keycloak_verwaltung_secret");

        assertThatThrownBy(() -> config("api", Map.of()).getValue(DB_APP, String.class))
                .hasMessageContaining("archiv_api_token_pepper");
        assertThatThrownBy(() -> config("kommando", Map.of()).getValue(DB_APP, String.class))
                .hasMessageContaining("archiv_api_token_pepper");
    }

    @Test
    void werkzeugKommandoBrauchtKeineS3ZugaengeOderPepper() throws IOException {
        dateien("archiv_db_app");
        Map<String, String> pflichtMitS3UndPepper = Map.of(
                SecretPruefung.PFLICHT,
                "archiv_db_app,s3_app_zugang_id,s3_app_zugang_geheimnis,archiv_api_token_pepper",
                SecretPruefung.MIGRIEREN, "false",
                SecretPruefung.ADMIN_URL, "",
                SecretPruefung.KOMMANDO_API_TOKEN_AKTIV, "false");
        SmallRyeConfig werkzeug = config("kommando", "werkzeug", pflichtMitS3UndPepper);

        assertThat(werkzeug.getValue(DB_APP, String.class)).isEqualTo("attrappe-archiv_db_app");
        assertThatCode(() -> werkzeug.getOptionalValue(
                "quarkus.s3.aws.credentials.static-provider.access-key-id", String.class))
                .doesNotThrowAnyException();
        assertThatCode(() -> werkzeug.getOptionalValue("archiv.api-token.pepper-datei", String.class))
                .doesNotThrowAnyException();
    }

    @Test
    void s3ZugaengeBleibenFuerApiWorkerUndProduktionsKommandoPflicht() throws IOException {
        dateien("archiv_db_app", "archiv_api_token_pepper");
        Map<String, String> pflichtOhneS3 = Map.of(
                SecretPruefung.PFLICHT, "archiv_db_app,s3_app_zugang_id,s3_app_zugang_geheimnis",
                SecretPruefung.MIGRIEREN, "false",
                SecretPruefung.ADMIN_URL, "");

        for (String rolle : List.of("api", "worker", "kommando")) {
            assertThatThrownBy(() -> config(rolle, pflichtOhneS3).getValue(DB_APP, String.class))
                    .as("Rolle %s", rolle).hasMessageContaining("s3_app_zugang_id");
        }
    }

    @Test
    void werkzeugProfilIstFuerApiUndWorkerKeineAusnahme() throws IOException {
        dateien("archiv_db_app");
        Map<String, String> pflichtMitS3 = Map.of(
                SecretPruefung.PFLICHT, "archiv_db_app,s3_app_zugang_id,s3_app_zugang_geheimnis",
                SecretPruefung.MIGRIEREN, "false",
                SecretPruefung.ADMIN_URL, "");

        assertThatThrownBy(() -> config("api", "werkzeug", pflichtMitS3).getValue(DB_APP, String.class))
                .hasMessageContaining("s3_app_zugang_id")
                .hasMessageContaining("archiv_api_token_pepper");
        assertThatThrownBy(() -> config("worker", "werkzeug", pflichtMitS3).getValue(DB_APP, String.class))
                .hasMessageContaining("s3_app_zugang_id");
    }

    @Test
    void werkzeugMitZusatzprofilProdOderLokalBleibtBeiSecretsScharf() throws IOException {
        dateien("archiv_db_app", "archiv_api_token_pepper");
        Map<String, String> pflichtMitS3 = Map.of(
                SecretPruefung.PFLICHT, "archiv_db_app,s3_app_zugang_id,s3_app_zugang_geheimnis",
                SecretPruefung.MIGRIEREN, "false",
                SecretPruefung.ADMIN_URL, "");

        for (String zusaetzlichesProfil : List.of("prod", "lokal")) {
            assertThatThrownBy(() -> config("kommando", "werkzeug",
                    Map.of("quarkus.profile", "werkzeug," + zusaetzlichesProfil,
                            SecretPruefung.PFLICHT, pflichtMitS3.get(SecretPruefung.PFLICHT),
                            SecretPruefung.MIGRIEREN, "false", SecretPruefung.ADMIN_URL, ""))
                    .getValue(DB_APP, String.class))
                    .as("Zusatzprofil %s", zusaetzlichesProfil)
                    .hasMessageContaining("s3_app_zugang_id");
        }
    }

    @Test
    @Tag("spec-01")
    @Tag("req-2.5")
    void apiTokenSchluesselIstFuerWorkerNichtPflicht() throws IOException {
        dateien("s3_app_zugang_id");
        Map<String, String> ohneAppGeheimnis = Map.of(SecretPruefung.PFLICHT, "s3_app_zugang_id",
                SecretPruefung.MIGRIEREN, "false");

        assertThatCode(() -> config("worker", ohneAppGeheimnis)
                .getValue("quarkus.s3.aws.credentials.static-provider.access-key-id", String.class))
                .doesNotThrowAnyException();
    }

    @Test
    void leereDatei() throws IOException {
        alleDateien();
        Files.writeString(verzeichnis.resolve("archiv_db_app"), "\n");
        assertThatThrownBy(() -> config("api", Map.of()).getValue(DB_APP, String.class))
                .hasMessageContaining("archiv_db_app");
    }

    @Test
    void dateischluesselAusUmgebung() throws IOException {
        alleDateien();
        assertThatThrownBy(() -> config("api", Map.of("archiv_db_app", "aus-umgebung")).getValue(DB_APP, String.class))
                .hasMessageContaining("archiv_db_app").hasMessageNotContaining("aus-umgebung");
    }

    @Test
    @Tag("spec-13")
    @Tag("req-5.2")
    @Tag("mf-37")
    void zugangAusUmgebungOderSystemproperty() throws IOException {
        alleDateien();
        for (var ziel : SecretPruefung.ZIELE.entrySet()) {
            assertThatThrownBy(() -> config("api", Map.of(ziel.getKey(), "geheim-aus-umgebung")).getValue(DB_APP, String.class))
                    .as(ziel.getKey()).hasMessageContaining(ziel.getValue()).hasMessageNotContaining("geheim-aus-umgebung");
        }
    }

    @Test
    @Tag("spec-13")
    @Tag("req-5.2")
    @Tag("mf-37")
    void werteDerUmgebungsueberschreibungFehlenAuchInFehlerobjektUndLog() throws IOException {
        alleDateien();
        String wert = "synthetischer-secret-marker";

        try (var log = LogMitschnitt.starten()) {
            assertThatThrownBy(() -> config("api", Map.of(DB_APP, wert)).getValue(DB_APP, String.class))
                    .hasMessageContaining("archiv_db_app")
                    .hasMessageNotContaining(wert)
                    .satisfies(fehler -> assertThat(fehler.toString()).doesNotContain(wert));
            assertThat(log.volltext()).doesNotContain(wert);
        }
    }

    @Test
    @Tag("spec-01")
    @Tag("teilnachweis-16.7")
    void manifestSchluesselMitFremderDateireferenzWirdAbgelehnt() throws IOException {
        alleDateien();
        assertThatThrownBy(() -> config("api", Map.of("archiv.manifest.schluessel", "${archiv_db_app}"))
                .getValue(DB_APP, String.class))
                .hasMessageContaining("archiv_manifest_key").hasMessageNotContaining("attrappe-archiv_db_app");
    }

    @Test
    @Tag("spec-01")
    @Tag("teilnachweis-16.7")
    void manifestSchluesselMitErsatzwertWirdAbgelehnt() throws IOException {
        alleDateien();
        assertThatThrownBy(() -> config("api", Map.of("archiv.manifest.schluessel",
                        "${archiv_manifest_key:synthetischer-ersatz}")).getValue(DB_APP, String.class))
                .hasMessageContaining("archiv_manifest_key").hasMessageNotContaining("synthetischer-ersatz");
    }

    @Test
    @Tag("spec-01")
    @Tag("req-16.7")
    void workerLehntZugaengeAusDerUmgebungOhneWertInDerMeldungAb() throws IOException {
        alleDateien();
        for (var ziel : SecretPruefung.ZIELE.entrySet()) {
            if (ziel.getValue().equals("keycloak_verwaltung_secret") || ziel.getValue().equals("archiv_db_owner")
                    || ziel.getValue().equals("archiv_api_token_pepper")
                    || ziel.getValue().equals("namenssperre_salz")) {
                continue;
            }
            assertThatThrownBy(() -> config("worker", Map.of(SecretPruefung.MIGRIEREN, "false",
                            ziel.getKey(), "synthetischer-wert"))
                    .getValue(DB_APP, String.class))
                    .as(ziel.getKey()).hasMessageContaining(ziel.getValue())
                    .hasMessageNotContaining("synthetischer-wert");
        }
    }

    @Test
    void eigentuemerNurBeiMigration() throws IOException {
        dateien("archiv_db_app", "archiv_api_token_pepper", "s3_app_zugang_id", "s3_app_zugang_geheimnis",
                "infomaniak_ai_token", "archiv_manifest_key", "keycloak_verwaltung_secret");
        assertThatCode(() -> config("worker", Map.of()).getValue(DB_APP, String.class)).as("Worker")
                .doesNotThrowAnyException();
        assertThatThrownBy(() -> config("api", Map.of()).getValue(DB_APP, String.class)).as("API")
                .hasMessageContaining("archiv_db_owner");
    }

    @Test
    void namenssperreSalzIstBeiGetrennterBestandsmigrationPflicht() throws IOException {
        dateien("archiv_db_app", "archiv_db_owner", "archiv_api_token_pepper", "s3_app_zugang_id",
                "s3_app_zugang_geheimnis", "infomaniak_ai_token", "archiv_manifest_key",
                "keycloak_verwaltung_secret");

        assertThatThrownBy(() -> config("migration", Map.of()).getValue(DB_OWNER, String.class))
                .hasMessageContaining("namenssperre_salz");

        dateien("namenssperre_salz");
        assertThatCode(() -> config("migration", Map.of()).getValue(DB_OWNER, String.class))
                .doesNotThrowAnyException();
        assertThatThrownBy(() -> config("migration", Map.of("archiv.verwaltung.namenssperre-salz",
                "synthetisch-uebersteuert")).getValue(DB_OWNER, String.class))
                .hasMessageContaining("namenssperre_salz")
                .hasMessageNotContaining("synthetisch-uebersteuert");
    }

    @Test
    void getrennteMigrationStartetMitNurDatenbankUndBestandsmigrationSecrets() throws IOException {
        dateien("archiv_db_app", "archiv_db_owner", "namenssperre_salz");
        SmallRyeConfig migration = config("migration", Map.of(SecretPruefung.PFLICHT, "archiv_db_app"));

        assertThat(migration.getValue(DB_APP, String.class)).isEqualTo("attrappe-archiv_db_app");
        assertThat(migration.getValue(DB_OWNER, String.class)).isEqualTo("attrappe-archiv_db_owner");
    }

    @Test
    void laufzeitrolleBrauchtBeiGetrennterMigrationKeinenEigentuemerZugang() throws IOException {
        dateien("archiv_db_app", "archiv_api_token_pepper", "s3_app_zugang_id", "s3_app_zugang_geheimnis", "infomaniak_ai_token",
                "archiv_manifest_key", "keycloak_verwaltung_secret");
        SmallRyeConfig laufzeit = config("api", Map.of("archiv.db.migration-separat", "true"));

        assertThatCode(() -> laufzeit.getValue(DB_APP, String.class)).doesNotThrowAnyException();
        assertThat(laufzeit.getOptionalValue(DB_OWNER, String.class)).isEmpty();
    }

    @Test
    void adminKommandoVerlangtEigentuemerdateiBeimZugriff() throws IOException {
        dateien("archiv_db_app", "archiv_api_token_pepper", "s3_app_zugang_id", "s3_app_zugang_geheimnis", "infomaniak_ai_token",
                "archiv_manifest_key", "keycloak_verwaltung_secret");
        SmallRyeConfig kommando = config("kommando", Map.of("archiv.db.migration-separat", "true"));

        assertThatThrownBy(() -> kommando.getValue(DB_OWNER, String.class))
                .hasMessageContaining("archiv_db_owner");
    }

    @Test
    void restoreKommandoVerlangtKeineMigrationsSecrets() throws IOException {
        dateien("archiv_db_app");
        SmallRyeConfig kommando = config("kommando", Map.of(
                "archiv.db.migration-separat", "true",
                "archiv.db.kommando-ohne-eigentuemer", "true",
                SecretPruefung.PFLICHT, "archiv_db_app",
                SecretPruefung.MIGRIEREN, "false",
                SecretPruefung.KOMMANDO_API_TOKEN_AKTIV, "false",
                SecretPruefung.ADMIN_URL, ""));

        assertThatCode(() -> kommando.getOptionalValue(DB_OWNER, String.class)).doesNotThrowAnyException();
        assertThat(kommando.getValue(DB_APP, String.class)).isEqualTo("attrappe-archiv_db_app");
    }

    @Test
    void apiTokenPepperBleibtFuerApiRolleAuchBeiDeaktiviertemKommandoTokenPflicht() throws IOException {
        dateien("archiv_db_app");
        SmallRyeConfig api = config("api", Map.of(
                SecretPruefung.PFLICHT, "archiv_db_app",
                SecretPruefung.MIGRIEREN, "false",
                SecretPruefung.KOMMANDO_API_TOKEN_AKTIV, "false",
                SecretPruefung.ADMIN_URL, ""));

        assertThatThrownBy(() -> api.getValue(DB_APP, String.class)).hasMessageContaining("archiv_api_token_pepper");
    }

    @Test
    void secretPruefungUndAndereStartpruefungenLesenDieselbenWirksamenProfile() {
        SmallRyeConfig config = builder("kommando", Map.of(), "werkzeug,prod")
                .withProfile("werkzeug,prod").build();

        assertThat(WerkzeugBetriebsart.profile(config.getValue("quarkus.profile", String.class)))
                .containsExactlyInAnyOrderElementsOf(config.getProfiles());
    }

    @Test
    void keycloakSecretNurFuerApiUndKommando() throws IOException {
        dateien("archiv_db_app", "archiv_api_token_pepper");
        Map<String, String> ohneMigration = Map.of(SecretPruefung.PFLICHT, "archiv_db_app",
                SecretPruefung.MIGRIEREN, "false");

        assertThatThrownBy(() -> config("api", ohneMigration).getValue(DB_APP, String.class))
                .hasMessageContaining("keycloak_verwaltung_secret");
        assertThatThrownBy(() -> config("kommando", ohneMigration).getValue(DB_APP, String.class))
                .hasMessageContaining("keycloak_verwaltung_secret");
        assertThatCode(() -> config("worker", ohneMigration).getValue(DB_APP, String.class))
                .doesNotThrowAnyException();
        assertThat(config("worker", ohneMigration)
                .getOptionalValue("archiv.verwaltung.keycloak.client-secret", String.class)).isEmpty();
    }

    @Test
    void keycloakSecretErstMitAdminAdresse() throws IOException {
        dateien("archiv_db_app", "archiv_api_token_pepper");
        Map<String, String> ohneAdresse = Map.of(SecretPruefung.PFLICHT, "archiv_db_app",
                SecretPruefung.MIGRIEREN, "false", SecretPruefung.ADMIN_URL, "");

        assertThatCode(() -> config("api", ohneAdresse).getValue(DB_APP, String.class))
                .doesNotThrowAnyException();
        assertThatCode(() -> config("kommando", ohneAdresse).getValue(DB_APP, String.class))
                .doesNotThrowAnyException();
        assertThat(config("api", ohneAdresse)
                .getOptionalValue("archiv.verwaltung.keycloak.client-secret", String.class)).isEmpty();
    }

    @Test
    void ohnePflichtlisteKeinePruefung() {
        SmallRyeConfig config = builder("api", Map.of()).withProfile("dev").build();
        assertThatCode(() -> config.getOptionalValue(DB_APP, String.class)).doesNotThrowAnyException();
    }

    @Test
    @Tag("req-16.24")
    void stufePOhneKiUndManifestSchluesselZulaessigUndStufeBVerlangtKiToken() throws IOException {
        dateien("archiv_db_app", "archiv_db_owner", "archiv_api_token_pepper", "s3_app_zugang_id",
                "s3_app_zugang_geheimnis", "keycloak_verwaltung_secret", "namenssperre_salz");
        String pflichtOhneKiOderManifest = "archiv_db_app,s3_app_zugang_id,s3_app_zugang_geheimnis";
        SmallRyeConfig stufeP = config("api", Map.of(SecretPruefung.PFLICHT, pflichtOhneKiOderManifest));

        assertThatCode(() -> stufeP.getValue(DB_APP, String.class)).doesNotThrowAnyException();
        assertThat(stufeP.getOptionalValue("infomaniak_ai_token", String.class)).isEmpty();
        assertThat(stufeP.getOptionalValue("archiv.manifest.schluessel", String.class)).isEmpty();

        SmallRyeConfig stufeB = config("api", Map.of());
        assertThat(stufeB.getValue(SecretPruefung.PFLICHT, String.class)).contains("infomaniak_ai_token");
        assertThatThrownBy(() -> stufeB.getValue(DB_APP, String.class))
                .hasMessageContaining("infomaniak_ai_token")
                .hasMessageContaining("archiv_manifest_key");
    }

    private void alleDateien() throws IOException {
        dateien("archiv_db_app", "archiv_db_owner", "archiv_api_token_pepper", "s3_app_zugang_id",
                "s3_app_zugang_geheimnis", "infomaniak_ai_token", "archiv_manifest_key",
                "keycloak_verwaltung_secret", "namenssperre_salz");
    }

    private void dateien(String... namen) throws IOException {
        for (String name : namen) {
            Files.writeString(verzeichnis.resolve(name), "attrappe-" + name + "\n");
        }
    }

    private SmallRyeConfig config(String rolle, Map<String, String> uebersteuert) {
        return builder(rolle, uebersteuert).withProfile("prod").build();
    }

    private SmallRyeConfig config(String rolle, String profil, Map<String, String> uebersteuert) {
        return builder(rolle, uebersteuert, profil).withProfile(profil).build();
    }

    /** Wie application.properties: Pflichtlisten und Zugänge nur in {@code %prod}; Übersteuerung mit Ordinal 300 (Umgebung). */
    private SmallRyeConfigBuilder builder(String rolle, Map<String, String> uebersteuert) {
        return builder(rolle, uebersteuert, "prod");
    }

    private SmallRyeConfigBuilder builder(String rolle, Map<String, String> uebersteuert, String profil) {
        Map<String, String> werte = new HashMap<>();
        werte.put("archiv.rolle", rolle);
        werte.put("quarkus.profile", profil);
        werte.put("%prod." + SecretPruefung.PFLICHT,
                "archiv_db_app,s3_app_zugang_id,s3_app_zugang_geheimnis,infomaniak_ai_token,archiv_manifest_key");
        werte.put("%prod." + SecretPruefung.PFLICHT_MIGRATION, "archiv_db_owner,namenssperre_salz");
        werte.put(SecretPruefung.MIGRIEREN, "true");
        werte.put("%prod." + SecretPruefung.ADMIN_URL, "http://kc:8080");
        werte.put("%prod.smallrye.config.source.file.locations", verzeichnis.toString());
        if (profil.equals("werkzeug")) {
            werte.put("%werkzeug.quarkus.datasource.password", "${archiv_db_app}");
        }
        SecretPruefung.ZIELE.forEach((ziel, datei) -> werte.put("%prod." + ziel,
                "${" + datei + (datei.equals("keycloak_verwaltung_secret")
                        || datei.equals("archiv_api_token_pepper") ? ":" : "") + "}"));
        return new SmallRyeConfigBuilder()
                .addDefaultInterceptors()
                .addDiscoveredInterceptors()
                .withInterceptors(new SecretPruefung(() -> true))
                .withSources(new PropertiesConfigSource(werte, "application.properties", 250),
                        new PropertiesConfigSource(uebersteuert, "EnvConfigSource", 300),
                        new FileSystemConfigSource(verzeichnis.toFile()));
    }
}
