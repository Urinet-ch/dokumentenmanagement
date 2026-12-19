package ch.urinet.archiv.mandant.adapter.in.start;

import io.smallrye.config.ConfigSourceInterceptor;
import io.smallrye.config.ConfigSourceInterceptorContext;
import io.smallrye.config.ConfigValue;
import io.smallrye.config.Priorities;
import jakarta.annotation.Priority;

import java.util.Set;

/**
 * Koppelt {@code quarkus.liquibase.migrate-at-start} an {@code archiv.rolle}: {@code db/public} migrieren nur die API
 * und das Admin-Kommando (design.md «Mandant»), der Worker nie und braucht darum kein {@code archiv_db_owner}.
 */
@Priority(Priorities.APPLICATION)
public class MigrationNachRolle implements ConfigSourceInterceptor {

    static final String MIGRIEREN = "quarkus.liquibase.migrate-at-start";
    static final String GETRENNTE_MIGRATION = "archiv.db.migration-separat";
    private static final Set<String> MIGRIERENDE_ROLLEN = Set.of("api", "kommando", "migration");
    private static final Set<String> EIGENTUEMER_ZUGANG = Set.of(
            "quarkus.liquibase.username", "quarkus.liquibase.password");
    private static final Set<String> KURZLEBIGE_ROLLEN = Set.of("kommando", "migration");

    @Override
    public ConfigValue getValue(ConfigSourceInterceptorContext context, String name) {
        ConfigValue getrennt = context.proceed(GETRENNTE_MIGRATION);
        boolean getrennteMigration = getrennt != null && Boolean.parseBoolean(getrennt.getValue());
        if (EIGENTUEMER_ZUGANG.contains(name) && getrennteMigration) {
            ConfigValue rolle = context.proceed("archiv.rolle");
            Set<String> rollen = rolle == null ? Set.of() : Rollen.lesen(rolle.getValue());
            boolean kurzlebigerProzess = rollen.size() == 1 && rollen.stream().anyMatch(KURZLEBIGE_ROLLEN::contains);
            ConfigValue ohneEigentuemer = context.proceed("archiv.db.kommando-ohne-eigentuemer");
            if (rollen.equals(Set.of("kommando")) && ohneEigentuemer != null
                    && Boolean.parseBoolean(ohneEigentuemer.getValue())) {
                return null;
            }
            return kurzlebigerProzess ? context.proceed(name) : null;
        }

        ConfigValue wert = context.proceed(name);
        if (!MIGRIEREN.equals(name) || wert == null || !Boolean.parseBoolean(wert.getValue())) {
            return wert;
        }
        ConfigValue rolle = context.proceed("archiv.rolle");
        Set<String> rollen = rolle == null ? Set.of() : Rollen.lesen(rolle.getValue());
        boolean migriert = getrennteMigration
                ? rollen.equals(Set.of("migration"))
                : rollen.stream().anyMatch(MIGRIERENDE_ROLLEN::contains);
        return migriert ? wert : wert.withValue("false");
    }
}
