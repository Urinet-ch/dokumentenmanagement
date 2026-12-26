package ch.urinet.archiv.gemeinsam;

import java.util.Map;

public final class StartfehlerProfil {

    private StartfehlerProfil() {
    }

    public static Map<String, String> ohneDatenbankUndOidc(String eigenschaft, String wert) {
        return Map.ofEntries(
                Map.entry("quarkus.datasource.devservices.enabled", "false"),
                Map.entry("quarkus.datasource.jdbc.url", "jdbc:postgresql://127.0.0.1:9/startfehler"),
                Map.entry("quarkus.datasource.health.enabled", "false"),
                Map.entry("quarkus.hibernate-orm.active", "false"),
                Map.entry("quarkus.liquibase.migrate-at-start", "false"),
                Map.entry("quarkus.keycloak.devservices.enabled", "false"),
                Map.entry("quarkus.oidc.tenant-enabled", "false"),
                Map.entry("quarkus.compose.devservices.enabled", "false"),
                Map.entry("quarkus.s3.aws.credentials.static-provider.access-key-id", "attrappe-schluessel-id"),
                Map.entry("quarkus.s3.aws.credentials.static-provider.secret-access-key", "attrappe-geheimnis"),
                Map.entry(eigenschaft, wert));
    }
}
