package ch.urinet.archiv.mandant.adapter.out.persistence;

import ch.urinet.archiv.mandant.domain.MandantCode;
import io.agroal.api.AgroalDataSource;
import jakarta.enterprise.inject.Instance;
import org.junit.jupiter.api.Test;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class JdbcMandantVerzeichnisTest {

    private static final MandantCode CODE = new MandantCode("urinet");

    @Test
    void abweichendeSchemasWerdenAlsNichtVerfuegbarBehandelt() {
        JdbcMandantVerzeichnis verzeichnis = verzeichnisMitSchema("abweichend");

        assertThat(verzeichnis.aktivesSchema(CODE)).isEmpty();
        assertThat(verzeichnis.schemaInProvisionierung(CODE)).isEmpty();
    }

    @Test
    void passendesSchemaWirdFuerAktivenUndProvisionierendenMandantenGeliefert() {
        JdbcMandantVerzeichnis verzeichnis = verzeichnisMitSchema(CODE.schema());

        assertThat(verzeichnis.aktivesSchema(CODE)).contains(CODE.schema());
        assertThat(verzeichnis.schemaInProvisionierung(CODE)).contains(CODE.schema());
    }

    private static JdbcMandantVerzeichnis verzeichnisMitSchema(String schema) {
        ResultSet zeilen = proxy(ResultSet.class, (ziel, methode, argumente) -> switch (methode.getName()) {
            case "next" -> true;
            case "getString" -> schema;
            default -> null;
        });
        PreparedStatement abfrage = proxy(PreparedStatement.class, (ziel, methode, argumente) ->
                methode.getName().equals("executeQuery") ? zeilen : null);
        Connection verbindung = proxy(Connection.class, (ziel, methode, argumente) ->
                methode.getName().equals("prepareStatement") ? abfrage : null);
        AgroalDataSource datenquelle = proxy(AgroalDataSource.class, (ziel, methode, argumente) ->
                methode.getName().equals("getConnection") ? verbindung : null);
        @SuppressWarnings("unchecked")
        Instance<AgroalDataSource> datenquellen = proxy(Instance.class, (ziel, methode, argumente) ->
                methode.getName().equals("get") ? datenquelle : null);
        return new JdbcMandantVerzeichnis(datenquellen);
    }

    private static <T> T proxy(Class<T> typ, InvocationHandler handler) {
        return typ.cast(Proxy.newProxyInstance(typ.getClassLoader(), new Class<?>[]{typ}, handler));
    }
}
