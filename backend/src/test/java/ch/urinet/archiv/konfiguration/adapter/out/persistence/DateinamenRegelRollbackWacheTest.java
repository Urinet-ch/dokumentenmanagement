package ch.urinet.archiv.konfiguration.adapter.out.persistence;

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
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@QuarkusTest
class DateinamenRegelRollbackWacheTest {

    private static final String CHANGESET = "db/mandant/changesets/154-dateinamen-regeln.xml";
    @Inject AgroalDataSource datenbank;

    @Test
    void seedRegelnErlaubenRollbackAberAliasseUndDokumenttrefferNicht() throws Exception {
        String wache = wache();
        assertThat(wache).contains("raise exception");
        String schema = "wache_" + UUID.randomUUID().toString().replace("-", "");
        try (Connection verbindung = datenbank.getConnection()) {
            verbindung.setAutoCommit(false);
            try (Statement befehl = verbindung.createStatement()) {
                befehl.execute("create schema " + schema);
                befehl.execute("set local search_path to " + schema);
                befehl.execute("create table dateinamen_regel (nr int)");
                befehl.execute("create table belegnummer_alias (alias text)");
                befehl.execute("create table dokument (dateiname_regel jsonb)");
                befehl.execute("insert into dateinamen_regel values (1), (2), (3), (4), (5), (6)");
                befehl.execute("insert into dokument values (null)");
                befehl.execute("savepoint leer");
                assertThatCode(() -> befehl.execute(wache)).doesNotThrowAnyException();
                for (String schritt : List.of("insert into belegnummer_alias values ('synthetisch')",
                        "insert into dokument values ('{}')")) {
                    befehl.execute(schritt);
                    assertThatThrownBy(() -> befehl.execute(wache)).as(schritt).isInstanceOf(SQLException.class)
                            .hasMessageContaining("nur vor der ersten Nutzung");
                    befehl.execute("rollback to savepoint leer");
                }
            } finally {
                verbindung.rollback();
            }
        }
    }

    private static String wache() throws Exception {
        try (InputStream xml = DateinamenRegelRollbackWacheTest.class.getClassLoader().getResourceAsStream(CHANGESET)) {
            assertThat(xml).as(CHANGESET).isNotNull();
            var dokument = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(xml);
            Element rollback = (Element) dokument.getElementsByTagName("rollback").item(0);
            return rollback.getElementsByTagName("sql").item(0).getTextContent();
        }
    }
}
