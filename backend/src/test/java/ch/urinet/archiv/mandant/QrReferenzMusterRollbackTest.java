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
class QrReferenzMusterRollbackTest {

    @Inject
    AgroalDataSource datenbank;

    @Test
    void rollbackErlaubtNurUnbenutzteMuster() throws Exception {
        String schema = "qr_rollback_" + UUID.randomUUID().toString().replace("-", "");
        String wache = rollbackWache();
        try (Connection verbindung = datenbank.getConnection()) {
            verbindung.setAutoCommit(false);
            try (Statement befehl = verbindung.createStatement()) {
                befehl.execute("create schema " + schema);
                befehl.execute("set local search_path to " + schema);
                befehl.execute("create table dokumentart (qr_referenz_muster text)");
                befehl.execute("insert into dokumentart values (null)");
                assertThatCode(() -> befehl.execute(wache)).doesNotThrowAnyException();
                befehl.execute("update dokumentart set qr_referenz_muster = 'muster'");
                befehl.execute("savepoint gesetzt");
                assertThatThrownBy(() -> befehl.execute(wache)).isInstanceOf(SQLException.class)
                        .hasMessageContaining("Rollback 234");
                befehl.execute("rollback to savepoint gesetzt");
                try (var ergebnis = befehl.executeQuery("select qr_referenz_muster from dokumentart")) {
                    assertThat(ergebnis.next()).isTrue();
                    assertThat(ergebnis.getString(1)).isEqualTo("muster");
                }
            } finally {
                verbindung.rollback();
            }
        }
    }

    private static String rollbackWache() throws Exception {
        String changeset = "db/mandant/changesets/234-qr-referenz-muster.xml";
        try (InputStream xml = QrReferenzMusterRollbackTest.class.getClassLoader().getResourceAsStream(changeset)) {
            assertThat(xml).as(changeset).isNotNull();
            var dokument = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(xml);
            Element rollback = (Element) dokument.getElementsByTagName("rollback").item(0);
            return rollback.getElementsByTagName("sql").item(0).getTextContent();
        }
    }
}
