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
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@QuarkusTest
class StapelRollbackWacheTest {

    private static final List<Wache> WACHEN = List.of(
            new Wache("db/mandant/changesets/174-stapel-aufloesung.xml",
                    "insert into stapel_seite values (150)", "würde Messwerte verlieren"),
            new Wache("db/mandant/changesets/175-dokument-seite-vermerk.xml",
                    "insert into dokument_seite_vermerk values "
                            + "('00000000-0000-0000-0000-000000000001', 1, 'AUFLOESUNG', 150)",
                    "würde Vermerke verlieren"),
            new Wache("db/mandant/changesets/250-stapel-dateiname.xml",
                    "insert into stapel (dateiname) values ('synthetisch.pdf')",
                    "nur vor dem Speichern von Dateinamen"));

    @Inject AgroalDataSource datenbank;

    @Test
    void rollbackBrichtSobaldStapelDatenVorhandenSind() throws Exception {
        String sql = wache("db/mandant/changesets/143-stapel-datenmodell.xml");
        String schema = "wache_" + UUID.randomUUID().toString().replace("-", "");
        List<String> nutzung = List.of(
                "insert into stapel values ('00000000-0000-0000-0000-000000000001')",
                "insert into stapel_seite values ('00000000-0000-0000-0000-000000000001')",
                "insert into dokument values ('00000000-0000-0000-0000-000000000001')");
        try (Connection verbindung = datenbank.getConnection()) {
            verbindung.setAutoCommit(false);
            try (Statement befehl = verbindung.createStatement()) {
                befehl.execute("create schema " + schema);
                befehl.execute("set local search_path to " + schema);
                befehl.execute("create table stapel (id uuid)");
                befehl.execute("create table stapel_seite (stapel_id uuid)");
                befehl.execute("create table dokument (stapel_id uuid)");
                befehl.execute("savepoint leer");
                assertThatCode(() -> befehl.execute(sql)).doesNotThrowAnyException();
                for (String schritt : nutzung) {
                    befehl.execute(schritt);
                    assertThatThrownBy(() -> befehl.execute(sql)).as(schritt).isInstanceOf(SQLException.class)
                            .hasMessageContaining("nur vor der ersten Nutzung");
                    befehl.execute("rollback to savepoint leer");
                }
            } finally {
                verbindung.rollback();
            }
        }
    }

    @Test
    void rollbackWachenBringenVorhandeneDatenNichtInVerlust() throws Exception {
        String schema = "wache_" + UUID.randomUUID().toString().replace("-", "");
        try (Connection verbindung = datenbank.getConnection()) {
            verbindung.setAutoCommit(false);
            try (Statement befehl = verbindung.createStatement()) {
                befehl.execute("create schema " + schema);
                befehl.execute("set local search_path to " + schema);
                befehl.execute("create table stapel (dateiname text constraint stapel_dateiname_ck "
                        + "check (dateiname is null or char_length(dateiname) between 1 and 255))");
                befehl.execute("create table stapel_seite (aufloesung_dpi numeric)");
                befehl.execute("create table dokument_seite_vermerk "
                        + "(dokument_id uuid, seite int, grund text, wert numeric)");
                befehl.execute("savepoint leer");
                for (Wache wache : WACHEN) {
                    String sql = wache.sql();
                    assertThat(sql).contains("raise exception");
                    assertThatCode(() -> befehl.execute(sql)).doesNotThrowAnyException();
                    befehl.execute(wache.nutzung());
                    assertThatThrownBy(() -> befehl.execute(sql)).as(wache.changeset())
                            .isInstanceOf(SQLException.class).hasMessageContaining(wache.erwartet());
                    befehl.execute("rollback to savepoint leer");
                }
            } finally {
                verbindung.rollback();
            }
        }
    }

    private static String wache(String changeset) throws Exception {
        try (InputStream xml = StapelRollbackWacheTest.class.getClassLoader().getResourceAsStream(changeset)) {
            assertThat(xml).as(changeset).isNotNull();
            var dokument = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(xml);
            Element rollback = (Element) dokument.getElementsByTagName("rollback").item(0);
            return rollback.getElementsByTagName("sql").item(0).getTextContent();
        }
    }

    private record Wache(String changeset, String nutzung, String erwartet) {
        private String sql() throws Exception {
            return StapelRollbackWacheTest.wache(changeset);
        }
    }
}
