package ch.urinet.archiv.konfiguration;

import ch.urinet.archiv.gemeinsam.Testanmeldung;
import ch.urinet.archiv.mandant.domain.MandantCode;
import io.agroal.api.AgroalDataSource;
import io.cucumber.java.de.Dann;
import io.cucumber.java.de.Wenn;
import io.restassured.response.Response;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

public class KonfigurationsHistorieSchritte {
    private record Version(int nummer, String sha256) {
    }

    @Inject
    Instance<AgroalDataSource> datenbank;

    private final Map<String, List<Version>> versionenVorher = new HashMap<>();

    @Wenn("der Schemaeigentümer UPDATE, DELETE und TRUNCATE auf der Konfigurationshistorie versucht")
    public void aenderungenVersuchen() throws SQLException {
        for (String mandant : List.of("urinet", "vhf-gsk")) {
            String schema = new MandantCode(mandant).schema();
            List<Version> versionen = versionenLesen(schema);
            assertThat(versionen).isNotEmpty();
            schemaeigentumPruefen(schema);
            versionenVorher.put(mandant, versionen);

            int version = versionen.getFirst().nummer();
            eingriffAbweisen("UPDATE", "update " + schema + ".konfiguration_version set sha256 = repeat('0', 64) "
                    + "where version = ?", version);
            eingriffAbweisen("DELETE", "delete from " + schema + ".konfiguration_version where version = ?", version);
            eingriffAbweisen("TRUNCATE",
                    "truncate table " + schema + ".konfiguration_version cascade", null);
        }
    }

    @Dann("bleiben die Konfigurationsversionen beider Mandanten unverändert lesbar")
    public void versionenUnveraendertLesbar() throws SQLException {
        for (String mandant : List.of("urinet", "vhf-gsk")) {
            List<Version> erwartet = versionenVorher.get(mandant);
            String schema = new MandantCode(mandant).schema();
            assertThat(versionenLesen(schema)).containsExactlyElementsOf(erwartet);

            String token = Testanmeldung.token("inhaber-" + mandant);
            for (Version version : erwartet) {
                Response antwort = given().auth().oauth2(token).when()
                        .get("/api/v1/konfiguration/versionen/" + version.nummer());
                assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(200);
                assertThat(antwort.<Integer>path("version.version")).isEqualTo(version.nummer());
                assertThat(antwort.<String>path("version.sha256")).isEqualTo(version.sha256());
            }
        }
    }

    private void schemaeigentumPruefen(String schema) throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement("""
                     select current_user, pg_get_userbyid(c.relowner)
                     from pg_class c join pg_namespace n on n.oid = c.relnamespace
                     where n.nspname = ? and c.relname = 'konfiguration_version'
                     """)) {
            abfrage.setString(1, schema);
            try (ResultSet zeile = abfrage.executeQuery()) {
                assertThat(zeile.next()).isTrue();
                assertThat(zeile.getString(1)).isEqualTo(zeile.getString(2));
                assertThat(zeile.next()).isFalse();
            }
        }
    }

    private void eingriffAbweisen(String operation, String sql, Integer version) {
        assertThatThrownBy(() -> {
            try (Connection verbindung = datenbank.get().getConnection()) {
                verbindung.setAutoCommit(false);
                try {
                    try (PreparedStatement aendern = verbindung.prepareStatement(sql)) {
                        if (version != null) {
                            aendern.setInt(1, version);
                        }
                        aendern.executeUpdate();
                    }
                } catch (SQLException e) {
                    verbindung.rollback();
                    throw e;
                }
                verbindung.rollback();
            }
        }).hasMessageContaining("konfiguration_version: nur Einfügen erlaubt (" + operation + " verweigert)");
    }

    private List<Version> versionenLesen(String schema) throws SQLException {
        List<Version> versionen = new ArrayList<>();
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(
                     "select version, sha256 from " + schema + ".konfiguration_version order by version")) {
            try (ResultSet zeilen = abfrage.executeQuery()) {
                while (zeilen.next()) {
                    versionen.add(new Version(zeilen.getInt(1), zeilen.getString(2)));
                }
            }
        }
        return versionen;
    }
}
