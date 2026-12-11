package ch.urinet.archiv.mandant.adapter.out.persistence;

import io.agroal.api.AgroalDataSource;
import jakarta.enterprise.inject.Instance;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class EigentuemerVerbindungTest {

    @Test
    void getrennteMigrationFaelltOhneEigentuemerZugangNichtAufAppDatenquelleZurueck() {
        EigentuemerVerbindung verbindung = new EigentuemerVerbindung(datenquelle(),
                Optional.empty(), Optional.empty(), Optional.empty(), true, false);

        assertThatThrownBy(verbindung::oeffnen)
                .isInstanceOf(SQLException.class)
                .hasMessageContaining("Getrennte Migration verlangt einen konfigurierten Eigentümer-Zugang");
    }

    @Test
    void teilweiseKonfigurierterEigentuemerZugangFaelltNieAufAppDatenquelleZurueck() {
        EigentuemerVerbindung verbindung = new EigentuemerVerbindung(datenquelle(),
                Optional.of("synthetic-url"), Optional.of("owner"), Optional.empty(), false, false);

        assertThatThrownBy(verbindung::oeffnen)
                .isInstanceOf(SQLException.class)
                .hasMessageContaining("Eigentümer-Zugang ist unvollständig konfiguriert");
    }

    @Test
    @SuppressWarnings("unchecked")
    void explizitEigentuemerlosesKommandoVerwendetAuchBeiGetrennterMigrationNurDieAppDatenquelle()
            throws SQLException {
        Connection appVerbindung = (Connection) Proxy.newProxyInstance(
                Connection.class.getClassLoader(), new Class<?>[]{Connection.class},
                (proxy, methode, argumente) -> null);
        AgroalDataSource appDatenquelle = (AgroalDataSource) Proxy.newProxyInstance(
                AgroalDataSource.class.getClassLoader(), new Class<?>[]{AgroalDataSource.class},
                (proxy, methode, argumente) -> methode.getName().equals("getConnection") ? appVerbindung : null);
        Instance<AgroalDataSource> instance = (Instance<AgroalDataSource>) Proxy.newProxyInstance(
                Instance.class.getClassLoader(), new Class<?>[]{Instance.class},
                (proxy, methode, argumente) -> methode.getName().equals("get") ? appDatenquelle : null);
        EigentuemerVerbindung verbindung = new EigentuemerVerbindung(instance,
                Optional.empty(), Optional.empty(), Optional.empty(), true, true);

        assertThat(verbindung.oeffnen()).isSameAs(appVerbindung);
    }

    @SuppressWarnings("unchecked")
    private static Instance<AgroalDataSource> datenquelle() {
        return (Instance<AgroalDataSource>) Proxy.newProxyInstance(
                Instance.class.getClassLoader(),
                new Class<?>[]{Instance.class},
                (proxy, methode, argumente) -> {
                    throw new AssertionError("App-Datenquelle darf bei getrennter Migration nicht verwendet werden");
                });
    }
}
