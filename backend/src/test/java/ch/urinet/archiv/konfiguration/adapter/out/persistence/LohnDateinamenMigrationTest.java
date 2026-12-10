package ch.urinet.archiv.konfiguration.adapter.out.persistence;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.agroal.api.AgroalDataSource;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Element;

import javax.xml.parsers.DocumentBuilderFactory;
import java.io.InputStream;
import java.sql.Connection;
import java.sql.Statement;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@QuarkusTest
class LohnDateinamenMigrationTest {

    private static final String CHANGESET = "db/mandant/changesets/156-lohn-dateinamen-regel-periode.xml";
    private static final String ALT = "^UriNet_Lohnabrechnung_(?<periode>\\d{4}-\\d{2})_(?<person>.+)\\.pdf$";
    private static final String NEU =
            "^UriNet_Lohnabrechnung_(?<periode>\\d{4}-(?:0[1-9]|1[0-2]))_(?<person>.+)\\.pdf$";
    @Inject AgroalDataSource datenbank;

    @Test
    void rollbackAendertNurDieEigeneAktuelleVersion() throws Exception {
        try (InputStream xml = getClass().getClassLoader().getResourceAsStream(CHANGESET);
             Connection verbindung = datenbank.getConnection()) {
            assertThat(xml).isNotNull();
            var seed = new ObjectMapper().readTree(
                    getClass().getClassLoader().getResourceAsStream("seed/urinet/konfiguration.json"));
            assertThat(seed.path("dateinamenRegeln").get(2).path("muster").asText()).isEqualTo(NEU);
            var dokument = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(xml);
            String update = dokument.getElementsByTagName("sql").item(0).getTextContent();
            var rollback = (Element) dokument.getElementsByTagName("rollback").item(0);
            String ruecknahme = rollback.getElementsByTagName("sql").item(0).getTextContent();
            verbindung.setAutoCommit(false);
            try (Statement sql = verbindung.createStatement()) {
                String schema = "probe_156_" + UUID.randomUUID().toString().replace("-", "");
                String fremdesSchema = "probe_156_fremd_" + UUID.randomUUID().toString().replace("-", "");
                sql.execute("create schema " + fremdesSchema);
                sql.execute("set local search_path to " + fremdesSchema);
                sql.execute("create table dateinamen_regel (nr int primary key, muster text)");
                sql.execute("create table konfiguration_version "
                        + "(version int primary key, wer text, grund text, quelle text, inhalt jsonb, sha256 text)");
                sql.execute("insert into dateinamen_regel values (3, '" + NEU + "')");
                try (var einfuegen = verbindung.prepareStatement(
                        "insert into konfiguration_version values (1, ?, null, 'MIGRATION', cast(? as jsonb), 'probe')")) {
                    einfuegen.setString(1, "system:migration:156-lohn-dateinamen-regel-periode");
                    einfuegen.setString(2, "{\"version\":1,\"dateinamenRegeln\":[{\"nr\":3,\"muster\":"
                            + new ObjectMapper().writeValueAsString(NEU) + "}]}");
                    einfuegen.executeUpdate();
                }
                String fremderStand = stand(sql);
                sql.execute(ruecknahme);
                assertThat(stand(sql)).as("fremdes Schema").isEqualTo(fremderStand);

                sql.execute("create schema " + schema);
                sql.execute("set local search_path to " + schema);
                sql.execute("create table dateinamen_regel (nr int primary key, muster text)");
                sql.execute("create table konfiguration_version "
                        + "(version int primary key, wer text, grund text, quelle text, inhalt jsonb, sha256 text)");
                // Das isolierte Testschema übernimmt nur für diesen Test die Rolle von m_urinet.
                update = update.replace("'m_urinet'", "'" + schema + "'");
                ruecknahme = ruecknahme.replace("'m_urinet'", "'" + schema + "'");

                for (String fall : new String[]{"migration", "bereits-neu", "angepasst", "spaetere-version",
                        "seed", "regel-geaendert"}) {
                    sql.execute("truncate dateinamen_regel, konfiguration_version");
                    String muster = fall.equals("angepasst") ? "^eigene-regel$"
                            : fall.equals("bereits-neu") || fall.equals("seed") ? NEU : ALT;
                    sql.execute("insert into dateinamen_regel values (3, '" + muster + "')");
                    try (var einfuegen = verbindung.prepareStatement(
                            "insert into konfiguration_version values (1, ?, null, ?, cast(? as jsonb), 'probe')")) {
                        einfuegen.setString(1, fall.equals("seed") ? "system:seed" : "inhaber");
                        einfuegen.setString(2, fall.equals("seed") ? "SEED" : "UI");
                        einfuegen.setString(3, fall.equals("seed") ? seed.toString()
                                : "{\"version\":1,\"dateinamenRegeln\":[{\"nr\":3,\"muster\":"
                                + new ObjectMapper().writeValueAsString(muster) + "}]}");
                        einfuegen.executeUpdate();
                    }
                    sql.execute(update);
                    if (fall.equals("bereits-neu") || fall.equals("seed") || fall.equals("angepasst")) {
                        assertThat(wert(sql, "select muster from dateinamen_regel where nr = 3")).isEqualTo(muster);
                        assertThat(wert(sql, "select count(*)::text from konfiguration_version")).isEqualTo("1");
                    }
                    if (fall.equals("spaetere-version")) {
                        sql.execute("insert into konfiguration_version select version + 1, 'inhaber', null, "
                                + "'UI', jsonb_set(inhalt, '{version}', to_jsonb(version + 1)), sha256 "
                                + "from konfiguration_version order by version desc limit 1");
                    } else if (fall.equals("regel-geaendert")) {
                        sql.execute("update dateinamen_regel set muster = 'angepasst' where nr = 3");
                    }
                    String vorher = stand(sql);
                    sql.execute(ruecknahme);
                    if (fall.equals("migration")) {
                        assertThat(wert(sql, "select muster from dateinamen_regel where nr = 3")).isEqualTo(ALT);
                        assertThat(wert(sql, "select inhalt->'dateinamenRegeln'->0->>'muster' "
                                + "from konfiguration_version order by version desc limit 1")).isEqualTo(ALT);
                        assertThat(wert(sql, "select count(*)::text from konfiguration_version")).isEqualTo("3");
                    } else {
                        assertThat(stand(sql)).as(fall).isEqualTo(vorher);
                    }
                    String nachRollback = stand(sql);
                    sql.execute(ruecknahme);
                    assertThat(stand(sql)).as(fall + ": zweiter Rollback").isEqualTo(nachRollback);
                }
            } finally {
                verbindung.rollback();
            }
        }
    }

    private static String stand(Statement sql) throws Exception {
        return wert(sql, "select (select jsonb_agg(to_jsonb(r) order by nr)::text from dateinamen_regel r) || "
                + "(select jsonb_agg(to_jsonb(v) order by version)::text from konfiguration_version v)");
    }

    private static String wert(Statement sql, String abfrage) throws Exception {
        try (var ergebnis = sql.executeQuery(abfrage)) {
            assertThat(ergebnis.next()).isTrue();
            return ergebnis.getString(1);
        }
    }
}
