package ch.urinet.archiv.dokument.adapter.out.persistence;

import jakarta.enterprise.inject.Instance;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import org.junit.jupiter.api.Test;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class PanacheVolltextNfcTest {
    @Test
    void aktualisiertNurTextabhaengigeSeitenvermerkeNachVolltextaenderung() {
        List<Abfrage> abfragen = new ArrayList<>();
        EntityManager em = proxy(EntityManager.class, (objekt, methode, argumente) -> {
            if (methode.getName().equals("createNativeQuery")) {
                return abfrage((String) argumente[0], abfragen);
            }
            throw new UnsupportedOperationException(methode.getName());
        });
        Instance<EntityManager> instanz = proxy(Instance.class, (objekt, methode, argumente) -> {
            if (methode.getName().equals("get")) {
                return em;
            }
            throw new UnsupportedOperationException(methode.getName());
        });
        var seitenvermerke = new PanacheSeitenvermerke(instanz, true, "290", "20");
        var volltext = new PanacheVolltextNfc(instanz, seitenvermerke);
        UUID dokumentId = UUID.randomUUID();
        String vorher = "x".repeat(20) + "\fa\u0308" + "b".repeat(18) + "\f";
        String nachher = Normalizer.normalize(vorher, Normalizer.Form.NFC);

        assertThat(volltext.normalisieren(List.of(new ch.urinet.archiv.dokument.application.VolltextNfcPort.Aenderung(
                dokumentId, vorher, nachher)))).isEqualTo(1);

        assertThat(abfragen).anySatisfy(abfrage -> assertThat(abfrage.sql())
                .contains("delete from dokument_seite_vermerk")
                .contains("grund = 'WENIG_ZEICHEN'"));
        assertThat(abfragen).filteredOn(abfrage -> abfrage.sql().contains("insert into dokument_seite_vermerk"))
                .singleElement().satisfies(abfrage -> assertThat(abfrage.parameter())
                        .containsEntry("id", dokumentId)
                        .containsEntry("seite", 2)
                        .containsEntry("grund", "WENIG_ZEICHEN")
                        .containsEntry("wert", BigDecimal.valueOf(19)));
    }

    private static Query abfrage(String sql, List<Abfrage> abfragen) {
        Map<String, Object> parameter = new HashMap<>();
        return proxy(Query.class, (objekt, methode, argumente) -> switch (methode.getName()) {
            case "setParameter" -> {
                parameter.put((String) argumente[0], argumente[1]);
                yield objekt;
            }
            case "executeUpdate" -> {
                abfragen.add(new Abfrage(sql, Map.copyOf(parameter)));
                yield 1;
            }
            case "getResultList" -> {
                abfragen.add(new Abfrage(sql, Map.copyOf(parameter)));
                yield List.of(
                        new Object[]{1, "INHALT", BigDecimal.valueOf(150)},
                        new Object[]{2, "INHALT", BigDecimal.valueOf(300)});
            }
            default -> throw new UnsupportedOperationException(methode.getName());
        });
    }

    private static <T> T proxy(Class<T> typ, InvocationHandler handler) {
        return typ.cast(Proxy.newProxyInstance(typ.getClassLoader(), new Class<?>[]{typ}, handler));
    }

    private record Abfrage(String sql, Map<String, Object> parameter) {
    }
}
