package ch.urinet.archiv.mandant.adapter.in.start;

import io.smallrye.config.PropertiesConfigSource;
import io.smallrye.config.SmallRyeConfig;
import io.smallrye.config.SmallRyeConfigBuilder;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Die Migrationsrolle führt in prod die getrennte Migration aus; Dev und Tests behalten den bisherigen Startpfad. */
class MigrationNachRolleTest {

    @Test
    void laufzeitrollenVerhaltenBleibtInDevUndTestKompatibel() {
        assertThat(migriert("api,worker", "true")).isTrue();
        assertThat(migriert("api", "true")).isTrue();
        assertThat(migriert("kommando", "true")).isTrue();
        assertThat(migriert("migration", "true")).isTrue();
        assertThat(migriert("worker", "true")).isFalse();
        assertThat(migriert(" worker ", "true")).isFalse();
        assertThat(migriert("worker , api ", "true")).isTrue();
        assertThat(Rollen.lesen("worker , api ,")).containsExactlyInAnyOrder("worker", "api");
    }

    @Test
    void ausgeschaltetBleibtAus() {
        assertThat(migriert("api", "false")).isFalse();
    }

    @Test
    void produktiveMigrationIstGetrenntUndZugaengeBleibenKurzlebig() {
        SmallRyeConfig api = produktivConfig("api,worker");
        assertThat(api.getValue(MigrationNachRolle.MIGRIEREN, Boolean.class)).isFalse();
        assertThat(api.getOptionalValue("quarkus.liquibase.username", String.class)).isEmpty();
        assertThat(api.getOptionalValue("quarkus.liquibase.password", String.class)).isEmpty();

        SmallRyeConfig migration = produktivConfig("migration");
        assertThat(migration.getValue(MigrationNachRolle.MIGRIEREN, Boolean.class)).isTrue();
        assertThat(migration.getValue("quarkus.liquibase.username", String.class)).isEqualTo("archiv_owner");
        assertThat(migration.getValue("quarkus.liquibase.password", String.class)).isEqualTo("synthetisch");

        SmallRyeConfig kommando = produktivConfig("kommando");
        assertThat(kommando.getValue(MigrationNachRolle.MIGRIEREN, Boolean.class)).isFalse();
        assertThat(kommando.getValue("quarkus.liquibase.username", String.class)).isEqualTo("archiv_owner");

        SmallRyeConfig gemischteRolle = produktivConfig("api,migration");
        assertThat(gemischteRolle.getValue(MigrationNachRolle.MIGRIEREN, Boolean.class)).isFalse();
        assertThat(gemischteRolle.getOptionalValue("quarkus.liquibase.username", String.class)).isEmpty();
    }

    @Test
    void profilwerteZaehlen() {
        Map<String, String> werte = new HashMap<>(Map.of(MigrationNachRolle.MIGRIEREN, "true", "archiv.rolle", "api,worker",
                "%worker.archiv.rolle", "worker"));
        SmallRyeConfig config = new SmallRyeConfigBuilder().addDefaultInterceptors().withProfile("worker")
                .withInterceptors(new MigrationNachRolle()).withSources(new PropertiesConfigSource(werte, "probe", 100))
                .build();
        assertThat(config.getValue(MigrationNachRolle.MIGRIEREN, Boolean.class)).isFalse();
    }

    @Test
    void restoreKommandoErhaeltKeinenEigentuemerzugang() {
        Map<String, String> werte = Map.of(
                MigrationNachRolle.GETRENNTE_MIGRATION, "true",
                "archiv.rolle", "kommando",
                "archiv.db.kommando-ohne-eigentuemer", "true",
                "quarkus.liquibase.username", "archiv_owner",
                "quarkus.liquibase.password", "synthetisch");
        SmallRyeConfig config = new SmallRyeConfigBuilder().addDefaultInterceptors()
                .withInterceptors(new MigrationNachRolle()).withSources(new PropertiesConfigSource(werte, "probe", 100))
                .build();
        assertThat(config.getOptionalValue("quarkus.liquibase.username", String.class)).isEmpty();
        assertThat(config.getOptionalValue("quarkus.liquibase.password", String.class)).isEmpty();
    }

    private static boolean migriert(String rolle, String migrieren) {
        SmallRyeConfig config = new SmallRyeConfigBuilder().addDefaultInterceptors().withInterceptors(new MigrationNachRolle())
                .withSources(new PropertiesConfigSource(Map.of(MigrationNachRolle.MIGRIEREN, migrieren, "archiv.rolle", rolle),
                        "probe", 100))
                .build();
        return config.getValue(MigrationNachRolle.MIGRIEREN, Boolean.class);
    }

    private static SmallRyeConfig produktivConfig(String rolle) {
        Map<String, String> werte = Map.of(
                MigrationNachRolle.MIGRIEREN, "true",
                MigrationNachRolle.GETRENNTE_MIGRATION, "true",
                "archiv.rolle", rolle,
                "quarkus.liquibase.username", "archiv_owner",
                "quarkus.liquibase.password", "synthetisch");
        return new SmallRyeConfigBuilder().addDefaultInterceptors().withInterceptors(new MigrationNachRolle())
                .withSources(new PropertiesConfigSource(werte, "probe", 100)).build();
    }
}
