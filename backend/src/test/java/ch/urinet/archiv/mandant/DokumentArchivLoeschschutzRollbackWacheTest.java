package ch.urinet.archiv.mandant;

import io.agroal.api.AgroalDataSource;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Element;

import javax.xml.parsers.DocumentBuilderFactory;
import java.io.InputStream;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@QuarkusTest
class DokumentArchivLoeschschutzRollbackWacheTest {

    @Inject
    AgroalDataSource datenbank;

    @Test
    void rollbackBrichtSobaldArchivierteDokumenteVorhandenSind() throws Exception {
        rollbackWache("193-dokument-archiviert-loeschschutz.xml",
                "Rollback nur ohne archivierte Dokumentzeilen");
    }

    @Test
    void rollbackDesStatusschutzesBrichtBeiArchiviertenDokumentenAb() throws Exception {
        rollbackWache("198-dokument-archiviert-statusschutz.xml",
                "Rollback nur ohne archivierte Dokumentzeilen");
    }

    private void rollbackWache(String datei, String meldung) throws Exception {
        String sql = rollbackWacheSql(datei);
        String schema = "wache_" + UUID.randomUUID().toString().replace("-", "");
        try (Connection verbindung = datenbank.getConnection()) {
            verbindung.setAutoCommit(false);
            try (Statement befehl = verbindung.createStatement()) {
                befehl.execute("create schema " + schema);
                befehl.execute("set local search_path to " + schema);
                befehl.execute("create table dokument (status text)");
                befehl.execute("savepoint leer");
                assertThatCode(() -> befehl.execute(sql)).doesNotThrowAnyException();
                befehl.execute("insert into dokument values ('ARCHIVIERT')");
                assertThatThrownBy(() -> befehl.execute(sql)).isInstanceOf(SQLException.class)
                        .hasMessageContaining(meldung);
                befehl.execute("rollback to savepoint leer");
            } finally {
                verbindung.rollback();
            }
        }
    }

    private static String rollbackWacheSql(String datei) throws Exception {
        String changeset = "db/mandant/changesets/" + datei;
        try (InputStream xml = DokumentArchivLoeschschutzRollbackWacheTest.class.getClassLoader()
                .getResourceAsStream(changeset)) {
            assertThat(xml).as(changeset).isNotNull();
            var dokument = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(xml);
            Element rollback = (Element) dokument.getElementsByTagName("rollback").item(0);
            return rollback.getElementsByTagName("sql").item(0).getTextContent();
        }
    }
}
