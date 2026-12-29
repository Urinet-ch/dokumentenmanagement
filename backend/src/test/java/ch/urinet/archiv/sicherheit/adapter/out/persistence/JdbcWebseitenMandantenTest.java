package ch.urinet.archiv.sicherheit.adapter.out.persistence;

import ch.urinet.archiv.mandant.domain.MandantCode;
import io.agroal.api.AgroalDataSource;
import jakarta.enterprise.inject.Instance;
import org.junit.jupiter.api.Test;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.Instant;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

class JdbcWebseitenMandantenTest {

    @Test
    void begrenztDieJedeMinuteAusgefuehrteMandantenabfrage() throws Exception {
        AtomicInteger zeitgrenze = new AtomicInteger();
        ResultSet ergebnis = proxy(ResultSet.class, (objekt, methode, argumente) -> switch (methode.getName()) {
            case "next" -> zeitgrenze.getAndIncrement() == 0;
            case "getString" -> "probe";
            case "close" -> null;
            default -> throw new UnsupportedOperationException(methode.getName());
        });
        AtomicInteger gesetzteZeitgrenze = new AtomicInteger();
        PreparedStatement anfrage = proxy(PreparedStatement.class, (objekt, methode, argumente) -> switch (methode.getName()) {
            case "setQueryTimeout" -> {
                gesetzteZeitgrenze.set((int) argumente[0]);
                yield null;
            }
            case "executeQuery" -> ergebnis;
            case "setString", "setTimestamp", "close" -> null;
            default -> throw new UnsupportedOperationException(methode.getName());
        });
        Connection verbindung = proxy(Connection.class, (objekt, methode, argumente) -> switch (methode.getName()) {
            case "prepareStatement" -> anfrage;
            case "close" -> null;
            default -> throw new UnsupportedOperationException(methode.getName());
        });
        AgroalDataSource datenquelle = proxy(AgroalDataSource.class, (objekt, methode, argumente) ->
                methode.getName().equals("getConnection") ? verbindung
                        : throwUnsupported(methode.getName()));
        @SuppressWarnings("unchecked")
        Instance<AgroalDataSource> instanz = (Instance<AgroalDataSource>) proxy(Instance.class,
                (objekt, methode, argumente) -> methode.getName().equals("get") ? datenquelle
                        : throwUnsupported(methode.getName()));

        Set<MandantCode> mandanten = new JdbcWebseitenMandanten(instanz).mitLeseSchluessel(Instant.EPOCH);

        assertThat(gesetzteZeitgrenze).hasValue(JdbcWebseitenMandanten.ZEITGRENZE_S);
        assertThat(mandanten).containsExactly(new MandantCode("probe"));
    }

    private static Object throwUnsupported(String methode) {
        throw new UnsupportedOperationException(methode);
    }

    private static <T> T proxy(Class<T> typ, InvocationHandler handler) {
        return typ.cast(Proxy.newProxyInstance(typ.getClassLoader(), new Class<?>[]{typ}, handler));
    }
}
