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
 * dieselbe wie für Liquibase ({@code quarkus.liquibase.username}). Bei getrennten Migrationen verwenden nur ausdrücklich
 * als eigentümerlos markierte Kommandos die App-Datasource; sonst ist sie nur zulässig, wenn keine Eigentümer-Zugangsdaten
 * gesetzt und die getrennte Migration deaktiviert sind. Eine automatisch bereitgestellte JDBC-URL allein ist kein
 * Eigentümerzugang. Teilkonfigurationen brechen ab, damit ein Produktionszugang nicht still auf die Laufzeitrolle
 * zurückfällt.
 */
@ApplicationScoped
public class EigentuemerVerbindung {

    private final Instance<AgroalDataSource> datenquelle;
    private final Optional<String> url;
    private final Optional<String> benutzer;
    private final Optional<String> passwort;
    private final boolean getrennteMigration;
    private final boolean kommandoOhneEigentuemer;

    public EigentuemerVerbindung(Instance<AgroalDataSource> datenquelle,
                                 @ConfigProperty(name = "quarkus.datasource.jdbc.url") Optional<String> url,
                                 @ConfigProperty(name = "quarkus.liquibase.username") Optional<String> benutzer,
                                 @ConfigProperty(name = "quarkus.liquibase.password") Optional<String> passwort,
                                 @ConfigProperty(name = "archiv.db.migration-separat", defaultValue = "false") boolean getrennteMigration,
                                 @ConfigProperty(name = "archiv.db.kommando-ohne-eigentuemer",
                                         defaultValue = "false") boolean kommandoOhneEigentuemer) {
        this.datenquelle = datenquelle;
        this.url = url;
        this.benutzer = benutzer;
        this.passwort = passwort;
        this.getrennteMigration = getrennteMigration;
        this.kommandoOhneEigentuemer = kommandoOhneEigentuemer;
    }

    Connection oeffnen() throws SQLException {
        if (kommandoOhneEigentuemer) {
            return datenquelle.get().getConnection();
        }
        if (benutzer.isPresent() || passwort.isPresent()) {
            if (url.isEmpty() || benutzer.isEmpty() || passwort.isEmpty()
                    || url.get().isBlank() || benutzer.get().isBlank() || passwort.get().isBlank()) {
                throw new SQLException("Eigentümer-Zugang ist unvollständig konfiguriert");
            }
            return DriverManager.getConnection(url.get(), benutzer.get(), passwort.orElse(""));
        }
        if (getrennteMigration) {
            throw new SQLException("Getrennte Migration verlangt einen konfigurierten Eigentümer-Zugang");
        }
        return datenquelle.get().getConnection();
    }
}
