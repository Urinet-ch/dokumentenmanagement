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
                for (String sql : changesetSql("198-dokument-archiviert-statusschutz.xml")) {
                    sqlAusfuehren(befehl, sql);
                }

                befehl.execute("insert into " + schema + ".dokument values ('NEU')");
                befehl.execute("update " + schema + ".dokument set status = 'ARCHIVIERT'");
                befehl.execute("update " + schema + ".dokument set status = 'ARCHIVIERT'");
                assertVerboten(verbindung, "update " + schema + ".dokument set status = 'FEHLER'");
                assertVerboten(verbindung, "delete from " + schema + ".dokument");

                befehl.execute("set local search_path to " + anderesSchema);
                assertVerboten(verbindung, "truncate table " + schema + ".dokument");

                befehl.execute("drop schema " + schema + " cascade");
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
