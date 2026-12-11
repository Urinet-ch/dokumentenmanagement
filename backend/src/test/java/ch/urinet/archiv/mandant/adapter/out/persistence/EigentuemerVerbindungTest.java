package ch.urinet.archiv.mandant.adapter.out.persistence;

import io.agroal.api.AgroalDataSource;
import jakarta.enterprise.inject.Instance;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.sql.SQLException;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

class EigentuemerVerbindungTest {

    @Test
    void getrennteMigrationFaelltOhneEigentuemerZugangNichtAufAppDatenquelleZurueck() {
        EigentuemerVerbindung verbindung = new EigentuemerVerbindung(datenquelle(),
                Optional.empty(), Optional.empty(), Optional.empty(), true);

        assertThatThrownBy(verbindung::oeffnen)
                .isInstanceOf(SQLException.class)
                .hasMessageContaining("Getrennte Migration verlangt einen konfigurierten Eigentümer-Zugang");
    }

    @Test
    void teilweiseKonfigurierterEigentuemerZugangFaelltNieAufAppDatenquelleZurueck() {
        EigentuemerVerbindung verbindung = new EigentuemerVerbindung(datenquelle(),
                Optional.of("synthetic-url"), Optional.of("owner"), Optional.empty(), false);

        assertThatThrownBy(verbindung::oeffnen)
                .isInstanceOf(SQLException.class)
                .hasMessageContaining("Eigentümer-Zugang ist unvollständig konfiguriert");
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
