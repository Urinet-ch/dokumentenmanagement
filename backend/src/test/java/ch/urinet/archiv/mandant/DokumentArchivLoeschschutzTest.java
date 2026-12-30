package ch.urinet.archiv.mandant;

import io.agroal.api.AgroalDataSource;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

import javax.xml.parsers.DocumentBuilderFactory;
import java.io.InputStream;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Savepoint;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@QuarkusTest
class DokumentArchivLoeschschutzTest {

    @Inject
    AgroalDataSource datenbank;

    @Test
    void archivierterStatusBleibtGesichertUndSchemaabbauBleibtMoeglich() throws Exception {
        String schema = "loeschschutz_" + UUID.randomUUID().toString().replace("-", "");
        String anderesSchema = "loeschschutz_anders_" + UUID.randomUUID().toString().replace("-", "");
        try (Connection verbindung = datenbank.getConnection()) {
            verbindung.setAutoCommit(false);
            try (Statement befehl = verbindung.createStatement()) {
                befehl.execute("create schema " + schema);
                befehl.execute("create schema " + anderesSchema);
                befehl.execute("create table " + schema + ".dokument (status text not null)");
                befehl.execute("create table " + anderesSchema + ".dokument (status text not null)");
                befehl.execute("set local search_path to " + schema);
                for (String sql : changesetSql("193-dokument-archiviert-loeschschutz.xml")) {
                    sqlAusfuehren(befehl, sql);
                }
                for (String sql : changesetSql("198-dokument-archiviert-truncate-schema.xml")) {
                    sqlAusfuehren(befehl, sql);
                }

                befehl.execute("insert into " + schema + ".dokument values ('ARCHIVIERT')");
                assertVerboten(verbindung, "delete from " + schema + ".dokument");

                befehl.execute("set local search_path to " + anderesSchema);
                assertVerboten(verbindung, "truncate table " + schema + ".dokument");

                befehl.execute("drop schema " + schema + " cascade");
            } finally {
                verbindung.rollback();
            }
        }
    }

    @Test
    void rollbackVon198StelltLoeschschutzVon193WiederHer() throws Exception {
        String schema = "rollback_" + UUID.randomUUID().toString().replace("-", "");
        try (Connection verbindung = datenbank.getConnection()) {
            verbindung.setAutoCommit(false);
            try (Statement befehl = verbindung.createStatement()) {
                befehl.execute("create schema " + schema);
                befehl.execute("set local search_path to " + schema);
                befehl.execute("create table dokument (status text not null, archiviert timestamp)");
                for (String sql : changesetSql("193-dokument-archiviert-loeschschutz.xml")) {
                    sqlAusfuehren(befehl, sql);
                }
                for (String sql : changesetSql("198-dokument-archiviert-truncate-schema.xml")) {
                    sqlAusfuehren(befehl, sql);
                }
                befehl.execute(rollbackSql("198-dokument-archiviert-truncate-schema.xml"));

                befehl.execute("insert into dokument values ('NEU', null)");
                assertThatCode(() -> befehl.execute("truncate table dokument")).doesNotThrowAnyException();
                befehl.execute("insert into dokument values ('ARCHIVIERT', null), "
                        + "('ARCHIVIERT', current_timestamp), ('NEU', null)");
                assertVerboten(verbindung, "delete from dokument where archiviert is null and status = 'ARCHIVIERT'");
                assertVerboten(verbindung, "delete from dokument where archiviert is not null");
                assertVerboten(verbindung, "truncate table dokument");
                assertThat(befehl.executeUpdate("delete from dokument where status = 'NEU'")).isEqualTo(1);
            } finally {
                verbindung.rollback();
            }
        }
    }

    @Test
    void direktesLoeschenArchivierterZeilenWirdVorUndNachAblaufDerFristAbgewiesen() throws Exception {
        String schema = "frist_loeschschutz_" + UUID.randomUUID().toString().replace("-", "");
        try (Connection verbindung = datenbank.getConnection()) {
            verbindung.setAutoCommit(false);
            try (Statement befehl = verbindung.createStatement()) {
                befehl.execute("create schema " + schema);
                befehl.execute("create table " + schema
                        + ".dokument (status text not null, aufbewahren_bis date not null)");
                befehl.execute("set local search_path to " + schema);
                for (String sql : changesetSql("193-dokument-archiviert-loeschschutz.xml")) {
                    sqlAusfuehren(befehl, sql);
                }
                for (String sql : changesetSql("198-dokument-archiviert-truncate-schema.xml")) {
                    sqlAusfuehren(befehl, sql);
                }

                // Der Schutz hängt am Status, nicht an der Frist: Auch nach deren Ablauf löscht kein direkter Befehl.
                befehl.execute("insert into dokument values ('ARCHIVIERT', current_date + 1), "
                        + "('ARCHIVIERT', current_date - 1)");
                assertVerboten(verbindung, "delete from dokument where aufbewahren_bis > current_date");
                assertVerboten(verbindung, "delete from dokument where aufbewahren_bis < current_date");
            } finally {
                verbindung.rollback();
            }
        }
    }

    private static void assertVerboten(Connection verbindung, String sql) throws SQLException {
        Savepoint savepoint = verbindung.setSavepoint();
        try (Statement befehl = verbindung.createStatement()) {
            assertThatThrownBy(() -> befehl.execute(sql))
                    .isInstanceOf(SQLException.class)
                    .hasMessageContaining("archivierte Zeilen dürfen nicht gelöscht werden");
        }
        verbindung.rollback(savepoint);
    }

    private static List<String> changesetSql(String datei) throws Exception {
        String resource = "db/mandant/changesets/" + datei;
        try (InputStream xml = DokumentArchivLoeschschutzTest.class.getClassLoader().getResourceAsStream(resource)) {
            assertThat(xml).as(resource).isNotNull();
            var dokument = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(xml);
            Element changeset = (Element) dokument.getElementsByTagName("changeSet").item(0);
            List<String> sql = new ArrayList<>();
            for (Node node = changeset.getFirstChild(); node != null; node = node.getNextSibling()) {
                if (node instanceof Element element && element.getTagName().equals("sql")) {
                    sql.add(element.getTextContent());
                }
            }
            return List.copyOf(sql);
        }
    }

    private static String rollbackSql(String datei) throws Exception {
        String resource = "db/mandant/changesets/" + datei;
        try (InputStream xml = DokumentArchivLoeschschutzTest.class.getClassLoader().getResourceAsStream(resource)) {
            assertThat(xml).as(resource).isNotNull();
            var dokument = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(xml);
            Element rollback = (Element) dokument.getElementsByTagName("rollback").item(0);
            return rollback.getElementsByTagName("sql").item(0).getTextContent();
        }
    }

    private static void sqlAusfuehren(Statement befehl, String fragment) throws SQLException {
        String sql = fragment.strip();
        if (sql.startsWith("create function") || sql.startsWith("create or replace function")) {
            befehl.execute(sql);
            return;
        }
        for (String teil : sql.split(";")) {
            if (!teil.isBlank()) {
                befehl.execute(teil);
            }
        }
    }
}
