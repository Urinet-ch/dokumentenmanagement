package ch.urinet.archiv.steuer.adapter.out.persistence;

import jakarta.enterprise.inject.Instance;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class JdbcSteuerChatAbfrageTest {

    @Test
    void kategorieWirdAlsGebundenerParameterUebergeben() {
        String injection = "' OR 1=1 --";
        List<String> sql = new ArrayList<>();
        Map<String, Object> parameter = new HashMap<>();
        Query abfrage = (Query) Proxy.newProxyInstance(Query.class.getClassLoader(), new Class<?>[]{Query.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "setParameter" -> {
                        parameter.put((String) args[0], args[1]);
                        yield proxy;
                    }
                    case "getSingleResult" -> 0;
                    case "getResultList" -> List.of();
                    default -> throw new UnsupportedOperationException(method.getName());
                });
        EntityManager em = proxy(EntityManager.class, (method, args) -> {
            if (!method.equals("createNativeQuery")) {
                throw new UnsupportedOperationException(method);
            }
            sql.add((String) args[0]);
            return abfrage;
        });
        @SuppressWarnings("unchecked")
        Instance<EntityManager> datenbank = (Instance<EntityManager>) Proxy.newProxyInstance(
                Instance.class.getClassLoader(), new Class<?>[]{Instance.class}, (proxy, method, args) -> {
                    if (method.getName().equals("get")) {
                        return em;
                    }
                    throw new UnsupportedOperationException(method.getName());
                });

        assertThat(new JdbcSteuerChatAbfrage(datenbank).laden(2091, injection, false)).isEmpty();

        assertThat(sql).hasSize(2);
        assertThat(sql).allSatisfy(abfrageSql -> assertThat(abfrageSql).doesNotContain(injection));
        assertThat(sql.get(1)).contains("v.kategorie_code = :kategorie");
        assertThat(parameter).containsEntry("jahr", 2091)
                .containsEntry("kategorie", injection)
                .containsEntry("maxTreffer", 50)
                .containsEntry("alle", false);
        assertThat(sql.get(1)).contains("order by version desc limit 1",
                "where v.status = 'BESTAETIGT' and d.status = 'ARCHIVIERT'",
                "where :alle or stand.verborgen = 0",
                "order by kategorie_code, waehrung, id limit :maxTreffer");
    }

    private static <T> T proxy(Class<T> typ, Aufruf aufruf) {
        return typ.cast(Proxy.newProxyInstance(typ.getClassLoader(), new Class<?>[]{typ},
                (objekt, methode, args) -> aufruf.ausfuehren(methode.getName(), args)));
    }

    @FunctionalInterface
    private interface Aufruf {
        Object ausfuehren(String method, Object[] args);
    }
}
