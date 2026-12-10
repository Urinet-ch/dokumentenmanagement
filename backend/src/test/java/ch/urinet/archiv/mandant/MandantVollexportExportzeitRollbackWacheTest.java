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
class MandantVollexportExportzeitRollbackWacheTest {

    @Inject
    AgroalDataSource datenbank;

    @Test
    void rollbackErlaubtNurDenVerlustEinerNichtVerwendetenExportzeit() throws Exception {
        String schema = "exportzeit_wache_" + UUID.randomUUID().toString().replace("-", "");
        String wache = rollbackWache();
        try (Connection verbindung = datenbank.getConnection()) {
            verbindung.setAutoCommit(false);
            try (Statement befehl = verbindung.createStatement()) {
                befehl.execute("create schema " + schema);
                befehl.execute("set local search_path to " + schema);
                befehl.execute("create table mandant_vollexport (exportzeit timestamptz)");
                befehl.execute("savepoint leer");
                assertThatCode(() -> befehl.execute(wache)).doesNotThrowAnyException();
                befehl.execute("insert into mandant_vollexport values ('2026-12-09T12:00:00Z')");
                assertThatThrownBy(() -> befehl.execute(wache)).isInstanceOf(SQLException.class)
                        .hasMessageContaining("ohne gespeicherte Exportzeiten");
                befehl.execute("rollback to savepoint leer");
            } finally {
                verbindung.rollback();
            }
        }
    }

    private static String rollbackWache() throws Exception {
        String changeset = "db/mandant/changesets/197-mandant-vollexport-exportzeit.xml";
        try (InputStream xml = MandantVollexportExportzeitRollbackWacheTest.class.getClassLoader()
                .getResourceAsStream(changeset)) {
            assertThat(xml).as(changeset).isNotNull();
            var dokument = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(xml);
            Element rollback = (Element) dokument.getElementsByTagName("rollback").item(0);
            return rollback.getElementsByTagName("sql").item(0).getTextContent();
        }
    }
}
