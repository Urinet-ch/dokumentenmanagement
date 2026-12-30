package ch.urinet.archiv.stapel.adapter.out.persistence;

import jakarta.enterprise.inject.Instance;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class PanacheStapelWebSpeicherAbfrageTest {

    @Test
    void filtertStatusAlsParameterUndSortiertNeuesteZuerst() {
        List<String> sql = new ArrayList<>();
        Map<String, Object> parameter = new HashMap<>();
        Query abfrage = (Query) Proxy.newProxyInstance(Query.class.getClassLoader(), new Class<?>[]{Query.class},
                (proxy, methode, args) -> switch (methode.getName()) {
                    case "setParameter" -> {
                        parameter.put((String) args[0], args[1]);
                        yield proxy;
                    }
                    case "getResultList" -> List.of();
                    default -> throw new UnsupportedOperationException(methode.getName());
                });
        EntityManager em = (EntityManager) Proxy.newProxyInstance(EntityManager.class.getClassLoader(),
                new Class<?>[]{EntityManager.class}, (proxy, methode, args) -> {
                    if (methode.getName().equals("createNativeQuery")) {
                        sql.add((String) args[0]);
                        return abfrage;
                    }
                    throw new UnsupportedOperationException(methode.getName());
                });
        @SuppressWarnings("unchecked")
        Instance<EntityManager> datenbank = (Instance<EntityManager>) Proxy.newProxyInstance(
                Instance.class.getClassLoader(), new Class<?>[]{Instance.class}, (proxy, methode, args) -> {
                    if (methode.getName().equals("get")) {
                        return em;
                    }
                    throw new UnsupportedOperationException(methode.getName());
                });

        new PanacheStapelWebSpeicher(datenbank, null, null).listen(Optional.of("ANGEHALTEN"));

        assertThat(sql).singleElement().satisfies(abfrageSql -> {
            assertThat(abfrageSql).contains("where status = :status", "order by empfangen desc, id");
            assertThat(abfrageSql).doesNotContain("ANGEHALTEN");
        });
        assertThat(parameter).containsEntry("status", "ANGEHALTEN");
    }

    @Test
    void fehlenderStatusFiltertNichtUndVerwendetKeineStatusparameter() {
        List<String> sql = new ArrayList<>();
        Query abfrage = (Query) Proxy.newProxyInstance(Query.class.getClassLoader(), new Class<?>[]{Query.class},
                (proxy, methode, args) -> {
                    if (methode.getName().equals("getResultList")) {
                        return List.of();
                    }
                    throw new UnsupportedOperationException(methode.getName());
                });
        EntityManager em = (EntityManager) Proxy.newProxyInstance(EntityManager.class.getClassLoader(),
                new Class<?>[]{EntityManager.class}, (proxy, methode, args) -> {
                    if (methode.getName().equals("createNativeQuery")) {
                        sql.add((String) args[0]);
                        return abfrage;
                    }
                    throw new UnsupportedOperationException(methode.getName());
                });
        @SuppressWarnings("unchecked")
        Instance<EntityManager> datenbank = (Instance<EntityManager>) Proxy.newProxyInstance(
                Instance.class.getClassLoader(), new Class<?>[]{Instance.class}, (proxy, methode, args) -> {
                    if (methode.getName().equals("get")) {
                        return em;
                    }
                    throw new UnsupportedOperationException(methode.getName());
                });

        new PanacheStapelWebSpeicher(datenbank, null, null).listen(Optional.empty());

        assertThat(sql).singleElement().satisfies(abfrageSql -> {
            assertThat(abfrageSql).doesNotContain("where status");
            assertThat(abfrageSql).contains("order by empfangen desc, id");
        });
    }
}
