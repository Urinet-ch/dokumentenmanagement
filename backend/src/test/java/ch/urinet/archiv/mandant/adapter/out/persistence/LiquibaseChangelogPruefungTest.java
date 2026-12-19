package ch.urinet.archiv.mandant.adapter.out.persistence;

import liquibase.Contexts;
import liquibase.changelog.ChangeSet;
import liquibase.changelog.filter.ChangeSetFilter;
import liquibase.changelog.filter.ContextChangeSetFilter;
import liquibase.changelog.filter.DbmsChangeSetFilter;
import liquibase.database.Database;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;

import static org.assertj.core.api.Assertions.assertThat;

class LiquibaseChangelogPruefungTest {

    @Test
    void nichtZutreffendeDbmsUndPflichtKontexteSindNichtErwartet() {
        Database datenbank = datenbank("postgresql");
        ChangeSetFilter dbmsFilter = new DbmsChangeSetFilter(datenbank);
        ChangeSetFilter kontextFilter = new ContextChangeSetFilter(new Contexts("laufzeit"));

        assertThat(LiquibaseChangelogPruefung.istAusfuehrbar(
                changeset("dbms", "", "mysql"), dbmsFilter, kontextFilter)).isFalse();
        assertThat(LiquibaseChangelogPruefung.istAusfuehrbar(
                changeset("context", "@nur-test", ""), dbmsFilter, kontextFilter)).isFalse();
        assertThat(LiquibaseChangelogPruefung.istAusfuehrbar(
                changeset("passend", "laufzeit", "postgresql"), dbmsFilter, kontextFilter)).isTrue();
    }

    private static ChangeSet changeset(String id, String kontexte, String dbms) {
        return new ChangeSet(id, "neutral", false, false, "synthetic.xml", kontexte, dbms, false, null);
    }

    private static Database datenbank(String shortName) {
        return (Database) Proxy.newProxyInstance(Database.class.getClassLoader(), new Class<?>[]{Database.class},
                (proxy, methode, argumente) -> {
                    if (methode.getName().equals("getShortName")) {
                        return shortName;
                    }
                    return switch (methode.getReturnType().getName()) {
                        case "boolean" -> false;
                        case "int" -> 0;
                        case "long" -> 0L;
                        default -> null;
                    };
                });
    }
}
