package ch.urinet.archiv.mandant.adapter.out.persistence;

import io.agroal.api.AgroalDataSource;
import io.agroal.api.configuration.supplier.AgroalDataSourceConfigurationSupplier;
import io.quarkus.liquibase.LiquibaseFactory;
import io.quarkus.liquibase.runtime.LiquibaseConfig;
import jakarta.enterprise.inject.Instance;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.Driver;
import java.sql.DriverManager;
import java.sql.DriverPropertyInfo;
import java.sql.SQLException;
import java.util.Optional;
import java.util.Properties;
import java.util.logging.Logger;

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

    /** Migrationen haben keine Anweisungsfrist: eine lange Anweisung darf nicht an der Lesefrist der App abbrechen. */
    @Test
    void migrationDerMandantenSchemasErbtDieTreibereigenschaftenDerAppDatenquelleNicht() throws SQLException {
        EigentuemerVerbindung verbindung = new EigentuemerVerbindung(datenquelle(),
                Optional.of(MerkenderTreiber.URL), Optional.of("owner"), Optional.of("synthetisch"), true, false);

        assertThat(MerkenderTreiber.eigenschaftenBei(verbindung::oeffnen)).containsOnlyKeys("user", "password")
                .containsEntry("user", "owner");
    }

    /** Dasselbe für {@code db/public}: Quarkus nutzt mit eigenem Liquibase-Benutzer nur die Adresse der Datenquelle. */
    @Test
    void migrationVonPublicErbtDieTreibereigenschaftenDerAppDatenquelleNicht() throws SQLException {
        LiquibaseConfig konfiguration = new LiquibaseConfig();
        konfiguration.changeLog = "db/public/changelog.xml";
        konfiguration.searchPath = Optional.empty();
        konfiguration.username = Optional.of("owner");
        konfiguration.password = Optional.of("synthetisch");
        LiquibaseFactory fabrik = new LiquibaseFactory(konfiguration, nurAdresse(), "<default>");

        assertThat(MerkenderTreiber.eigenschaftenBei(fabrik::createLiquibase)).containsOnlyKeys("user", "password")
                .containsEntry("user", "owner");
    }

    /** Datenquelle, die nur ihre Adresse preisgibt; eine Verbindung aus dem Pool wäre ein Fehler. */
    private static AgroalDataSource nurAdresse() {
        return (AgroalDataSource) Proxy.newProxyInstance(AgroalDataSource.class.getClassLoader(),
                new Class<?>[]{AgroalDataSource.class}, (proxy, methode, argumente) -> switch (methode.getName()) {
                    case "unwrap" -> proxy;
                    case "getConfiguration" -> new AgroalDataSourceConfigurationSupplier()
                            .connectionPoolConfiguration(pool -> pool.maxSize(1)
                                    .connectionFactoryConfiguration(f -> f.jdbcUrl(MerkenderTreiber.URL)
                                            .jdbcProperty("socketTimeout", "600")))
                            .get();
                    default -> throw new AssertionError("App-Datenquelle darf nicht verwendet werden: "
                            + methode.getName());
                });
    }

    /** Merkt sich die Verbindungseigenschaften und lehnt die Verbindung ab. */
    private static final class MerkenderTreiber implements Driver {

        private static final String URL = "jdbc:merkend:archiv";
        private Properties eigenschaften;

        static Properties eigenschaftenBei(ThrowingCallable verbinden)
                throws SQLException {
            MerkenderTreiber treiber = new MerkenderTreiber();
            DriverManager.registerDriver(treiber);
            try {
                assertThatThrownBy(verbinden).hasStackTraceContaining("nur gemerkt");
            } finally {
                DriverManager.deregisterDriver(treiber);
            }
            return treiber.eigenschaften;
        }

        @Override
        public Connection connect(String url, Properties info) throws SQLException {
            if (!acceptsURL(url)) {
                return null;
            }
            eigenschaften = info;
            throw new SQLException("nur gemerkt");
        }

        @Override
        public boolean acceptsURL(String url) {
            return URL.equals(url);
        }

        @Override
        public DriverPropertyInfo[] getPropertyInfo(String url, Properties info) {
            return new DriverPropertyInfo[0];
        }

        @Override
        public int getMajorVersion() {
            return 1;
        }

        @Override
        public int getMinorVersion() {
            return 0;
        }

        @Override
        public boolean jdbcCompliant() {
            return false;
        }

        @Override
        public Logger getParentLogger() {
            return Logger.getGlobal();
        }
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
