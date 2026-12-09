package ch.urinet.archiv.mandant.adapter.out.persistence;

import io.agroal.api.AgroalDataSource;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Optional;

/**
 * Verbindung mit der DB-Rolle für Schemaänderungen ({@code archiv_owner}, design.md «Secrets und Konfiguration»):
 * dieselbe wie für Liquibase ({@code quarkus.liquibase.username}). Nur ausserhalb der getrennten Produktionsmigration
 * darf ohne Eigentümerzugang die Datasource verwendet werden (z. B. Dev Services).
 */
@ApplicationScoped
public class EigentuemerVerbindung {

    private final Instance<AgroalDataSource> datenquelle;
    private final Optional<String> url;
    private final Optional<String> benutzer;
    private final Optional<String> passwort;
    private final boolean getrennteMigration;

    public EigentuemerVerbindung(Instance<AgroalDataSource> datenquelle,
                                 @ConfigProperty(name = "quarkus.datasource.jdbc.url") Optional<String> url,
                                 @ConfigProperty(name = "quarkus.liquibase.username") Optional<String> benutzer,
                                 @ConfigProperty(name = "quarkus.liquibase.password") Optional<String> passwort,
                                 @ConfigProperty(name = "archiv.db.migration-separat", defaultValue = "false")
                                 boolean getrennteMigration) {
        this.datenquelle = datenquelle;
        this.url = url;
        this.benutzer = benutzer;
        this.passwort = passwort;
        this.getrennteMigration = getrennteMigration;
    }

    Connection oeffnen() throws SQLException {
        if (getrennteMigration) {
            if (url.isEmpty() || benutzer.isEmpty() || passwort.isEmpty()
                    || url.get().isBlank() || benutzer.get().isBlank() || passwort.get().isBlank()) {
                throw new SQLException("Getrennte Migration verlangt einen konfigurierten Eigentümer-Zugang");
            }
            return DriverManager.getConnection(url.get(), benutzer.get(), passwort.get());
        }
        if (url.isPresent() && benutzer.isPresent()) {
            return DriverManager.getConnection(url.get(), benutzer.get(), passwort.orElse(""));
        }
        return datenquelle.get().getConnection();
    }
}
